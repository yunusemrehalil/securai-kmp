package io.github.yunusemrehalil.securai.ktor

import io.github.yunusemrehalil.securai.core.Field
import io.github.yunusemrehalil.securai.core.InspectionResult
import io.github.yunusemrehalil.securai.core.RequestInspector
import io.github.yunusemrehalil.securai.core.SecuraiPolicy
import io.github.yunusemrehalil.securai.core.SecuraiRequest
import io.github.yunusemrehalil.securai.ktor.internal.BodySnapshot
import io.github.yunusemrehalil.securai.ktor.internal.buffered
import io.github.yunusemrehalil.securai.ktor.internal.decodeForInspection
import io.github.yunusemrehalil.securai.ktor.internal.decodeText
import io.github.yunusemrehalil.securai.ktor.internal.deniedCall
import io.github.yunusemrehalil.securai.ktor.internal.snapshot
import io.ktor.client.plugins.api.ClientPlugin
import io.ktor.client.plugins.api.Send
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.setBody
import io.ktor.http.HttpHeaders
import io.ktor.http.content.OutgoingContent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Ktor client plugin that inspects outgoing requests with the Securai on-device XSS
 * detector and blocks those that carry a detected payload.
 *
 * A request is inspected when it opts in via [secured], or for every request when
 * [SecuraiPluginConfig.inspectAllRequests] is set.
 *
 * ### Plugin ordering — install Securai before Auth and HttpRequestRetry
 *
 * Send interceptors nest in installation order: the **first-installed plugin runs
 * outermost** (see [HttpSend](https://ktor.io/docs/client-http-send.html)). Installed
 * first, Securai decides before Auth/Retry ever run, so a blocked request cannot trigger
 * a token refresh and cannot be retried. Installed *after* HttpRequestRetry, a blocked
 * request would be re-inspected — and re-denied — once per retry attempt.
 */
public val Securai: ClientPlugin<SecuraiPluginConfig> =
    createClientPlugin("Securai", ::SecuraiPluginConfig) {
        val policy = pluginConfig.buildPolicy()
        val inspector = RequestInspector(pluginConfig.resolveClassifier(), policy)
        val inspectAllRequests = pluginConfig.inspectAllRequests
        val mode = pluginConfig.mode
        val onDenied = pluginConfig.onDenied
        val httpClient = client

        on(Send) { request ->
            val fields = resolveFields(request, inspectAllRequests)
            if (fields.isNullOrEmpty()) {
                return@on proceed(request)
            }

            val result = inspectRequest(request, fields, inspector, policy, httpClient)
            if (!result.threat) {
                return@on proceed(request)
            }

            val context = DeniedContext(request.method, request.url.build(), result)
            when (mode) {
                SecuraiMode.THROW -> throw SecuraiBlockedException(context)
                SecuraiMode.BLOCK -> httpClient.deniedCall(request.build(), onDenied(context))
            }
        }
    }

/**
 * The fields to inspect for this request:
 * - the per-request [secured] configuration when present;
 * - otherwise [Field.ALL] when [inspectAllRequests] is set;
 * - otherwise `null`, meaning the request is not inspected.
 */
internal fun resolveFields(
    request: HttpRequestBuilder,
    inspectAllRequests: Boolean,
): Set<Field>? =
    when (val perRequest = request.attributes.getOrNull(SecuredRequestConfigKey)) {
        null -> if (inspectAllRequests) setOf(Field.ALL) else null
        else -> perRequest.fields
    }

private fun Set<Field>.includes(field: Field): Boolean = Field.ALL in this || field in this

/**
 * Assembles a [SecuraiRequest] from [request] and inspects it:
 * - headers/params are taken from the request when their field is selected;
 * - the body (when selected) is snapshotted; a one-shot channel body is replaced with its
 *   captured bytes so `proceed` can still send it, while a decompressed + charset-decoded
 *   copy feeds the classifier;
 * - an oversize body short-circuits to a fail-open/closed result without inspection.
 */
internal suspend fun inspectRequest(
    request: HttpRequestBuilder,
    fields: Set<Field>,
    inspector: RequestInspector,
    policy: SecuraiPolicy,
    scope: CoroutineScope,
): InspectionResult {
    val headers =
        if (fields.includes(Field.HEADER)) {
            request.headers.entries().associate { it.key to it.value }
        } else {
            emptyMap()
        }
    val queryParams =
        if (fields.includes(Field.PARAM)) {
            request.url.parameters
                .entries()
                .associate { it.key to it.value }
        } else {
            emptyMap()
        }

    var body: String? = null
    if (fields.includes(Field.BODY)) {
        val content = request.body as? OutgoingContent
        if (content != null) {
            when (val snapshot = content.snapshot(policy.maxBodyBytes, scope)) {
                BodySnapshot.Oversize -> {
                    policy.logger.log(
                        "Securai: request body exceeds maxBodyBytes (${policy.maxBodyBytes}), treated as un-inspectable",
                    )
                    return InspectionResult(
                        threat = policy.failClosed,
                        error = true,
                        offendingField = Field.BODY,
                        offendingValue = null,
                    )
                }
                BodySnapshot.None -> {}
                is BodySnapshot.Captured -> {
                    // Send the app's original body onward; inspect a decoded copy of it.
                    if (content !is OutgoingContent.ByteArrayContent) {
                        request.setBody(content.buffered(snapshot.bytes))
                    }
                    val decoded =
                        decodeForInspection(snapshot.bytes, request.headers[HttpHeaders.ContentEncoding], scope)
                    body = decodeText(decoded, content.contentType)
                }
            }
        }
    }

    // Body snapshot/decode above is IO-bound; the classification is CPU-bound, so run it
    // off the send-pipeline thread.
    val securaiRequest = SecuraiRequest(body, headers, queryParams)
    return withContext(Dispatchers.Default) { inspector.inspect(securaiRequest, fields) }
}
