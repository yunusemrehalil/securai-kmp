package io.github.yunusemrehalil.securai.ktor.internal

import io.github.yunusemrehalil.securai.ktor.DeniedResponse
import io.ktor.client.HttpClient
import io.ktor.client.call.HttpClientCall
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpProtocolVersion
import io.ktor.util.date.GMTDate
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.InternalAPI

/**
 * Fabricates a completed [HttpClientCall] carrying [denied], so a blocked request returns
 * a normal response to the caller with **no network I/O** — the engine is never invoked.
 *
 * This is the plugin's single dependency on Ktor internals: [HttpResponseData] is fully
 * public, but the secondary [HttpClientCall] constructor is `@InternalAPI`. It is the same
 * mechanism Ktor's own HttpCache and MockEngine use to synthesize a call, and it is
 * isolated in this file so any breakage on a Ktor upgrade is confined here.
 * `SecuraiMode.THROW` raises `SecuraiBlockedException` at the call site without
 * fabricating any call and uses no internal API.
 */
@OptIn(InternalAPI::class)
internal fun HttpClient.deniedCall(
    request: HttpRequestData,
    denied: DeniedResponse,
): HttpClientCall {
    val response =
        HttpResponseData(
            statusCode = denied.status,
            requestTime = GMTDate(),
            headers = denied.headers,
            version = HttpProtocolVersion.HTTP_1_1,
            body = ByteReadChannel(denied.body),
            // Scope the synthetic call to the request's own context, not the whole client's,
            // so it never entangles the client's lifecycle.
            callContext = request.executionContext,
        )
    return HttpClientCall(this, request, response)
}
