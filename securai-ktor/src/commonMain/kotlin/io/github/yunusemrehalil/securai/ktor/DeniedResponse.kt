package io.github.yunusemrehalil.securai.ktor

import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf

/**
 * The synthetic response returned to the caller when a request is blocked. A plain value
 * type: the plugin turns it into an [io.ktor.client.call.HttpClientCall] internally, so
 * users never touch call fabrication.
 *
 * @property status HTTP status of the blocked response (default `403 Forbidden`).
 * @property headers response headers (default `Content-Type: text/plain; charset=utf-8`).
 * @property body response body bytes (default a short plain-text notice). Defensively
 *   copied on construction and on every read, so mutating the passed-in or returned array
 *   never affects this response or the shared default body.
 */
public class DeniedResponse(
    public val status: HttpStatusCode = HttpStatusCode.Forbidden,
    public val headers: Headers = DEFAULT_HEADERS,
    body: ByteArray = DEFAULT_BODY,
) {
    public val body: ByteArray = body.copyOf()
        get() = field.copyOf()

    public companion object {
        private val DEFAULT_HEADERS: Headers =
            headersOf(HttpHeaders.ContentType, "text/plain; charset=utf-8")

        private val DEFAULT_BODY: ByteArray =
            "Request blocked by Securai: potential security threat detected.".encodeToByteArray()
    }
}
