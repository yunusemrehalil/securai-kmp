package io.github.yunusemrehalil.securai.ktor.internal

import io.ktor.http.ContentType
import io.ktor.http.charset
import io.ktor.util.DeflateEncoder
import io.ktor.util.GZipEncoder
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.charsets.Charsets
import io.ktor.utils.io.charsets.decode
import io.ktor.utils.io.readRemaining
import kotlinx.coroutines.CoroutineScope
import kotlinx.io.Buffer
import kotlinx.io.readByteArray
import kotlinx.io.write

/**
 * Decodes [bytes] for classification when the request declares a `Content-Encoding` of
 * `gzip` or `deflate`; any other or absent encoding is returned unchanged. Ktor only
 * compresses a request body when the caller opts in via `compress()`, so most requests
 * reach here uncompressed.
 *
 * Uses Ktor's multiplatform [GZipEncoder]/[DeflateEncoder]. No decoded-size cap is
 * applied: only outbound bodies produced by the application itself are inspected, so a
 * decompression bomb would be self-inflicted.
 */
internal suspend fun decodeForInspection(
    bytes: ByteArray,
    contentEncoding: String?,
    scope: CoroutineScope,
): ByteArray {
    val encoder =
        when (contentEncoding?.trim()?.lowercase()) {
            "gzip" -> GZipEncoder
            "deflate" -> DeflateEncoder
            else -> return bytes
        }
    return encoder.decode(ByteReadChannel(bytes), scope.coroutineContext).readRemaining().readByteArray()
}

/**
 * Decodes [bytes] to text using the charset declared in [contentType], defaulting to
 * UTF-8 when none is declared. The common UTF-8 path uses the stdlib decoder.
 */
internal fun decodeText(
    bytes: ByteArray,
    contentType: ContentType?,
): String {
    val charset = contentType?.charset()
    return if (charset == null || charset == Charsets.UTF_8) {
        bytes.decodeToString()
    } else {
        charset.newDecoder().decode(Buffer().apply { write(bytes) })
    }
}
