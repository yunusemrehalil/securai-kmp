package io.github.yunusemrehalil.securai.sample

import io.github.yunusemrehalil.securai.ktor.Securai
import io.github.yunusemrehalil.securai.ktor.SecuraiBlockedException
import io.github.yunusemrehalil.securai.ktor.SecuraiMode
import io.github.yunusemrehalil.securai.ktor.secured
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngineConfig
import io.ktor.client.engine.HttpClientEngineFactory
import io.ktor.client.request.post
import io.ktor.client.request.setBody

/** Public test API the demo posts to; it echoes back a `201 Created`. */
private const val DEMO_ENDPOINT = "https://jsonplaceholder.typicode.com/posts"

/**
 * Builds the demo's Ktor client with Securai installed. Each platform calls this with its
 * own engine (OkHttp on Android/desktop, Darwin on iOS); the Securai configuration lives
 * here, once, in shared code.
 *
 * [SecuraiMode.THROW] makes a block unambiguous: an allowed request returns a normal
 * response, a blocked one throws [SecuraiBlockedException] — never confused with a server
 * status code.
 */
fun <T : HttpClientEngineConfig> securaiClient(engine: HttpClientEngineFactory<T>): HttpClient =
    HttpClient(engine) {
        install(Securai) {
            mode = SecuraiMode.THROW
        }
    }

/** Outcome of sending the current text through the Securai-guarded client. */
sealed interface SendResult {
    /** The request passed inspection and reached the server, which replied with [status]. */
    data class Allowed(val status: String) : SendResult

    /** Securai recognized a payload in [field] and stopped the request before the network. */
    data class Blocked(val field: String?) : SendResult

    /** The request was allowed but the network call itself failed. */
    data class Failed(val message: String) : SendResult
}

/**
 * Posts [text] through [client]. A recognized XSS payload never leaves the device — it
 * surfaces as [SendResult.Blocked]; otherwise the request is sent and the server's status
 * is reported.
 */
suspend fun send(
    client: HttpClient,
    text: String,
): SendResult =
    try {
        val response =
            client.post(DEMO_ENDPOINT) {
                secured()
                setBody(text)
            }
        SendResult.Allowed(response.status.toString().trim())
    } catch (e: SecuraiBlockedException) {
        SendResult.Blocked(e.context.result.offendingField?.name)
    } catch (e: Exception) {
        SendResult.Failed(e.message ?: e::class.simpleName ?: "unknown error")
    }
