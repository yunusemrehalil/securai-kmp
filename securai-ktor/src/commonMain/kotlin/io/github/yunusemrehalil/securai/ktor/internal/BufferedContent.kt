package io.github.yunusemrehalil.securai.ktor.internal

import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.content.OutgoingContent

/**
 * A re-readable [OutgoingContent.ByteArrayContent] holding an already-captured body.
 *
 * A channel-based request body is one-shot: once [snapshot] drains it, the original can no
 * longer be sent. Replacing the request body with this — `request.setBody(original.buffered(bytes))`
 * — lets `proceed()` send an identical body, preserving the original [contentType] and
 * [headers].
 */
internal class BufferedContent(
    private val data: ByteArray,
    override val contentType: ContentType?,
    override val headers: Headers,
) : OutgoingContent.ByteArrayContent() {
    override val contentLength: Long = data.size.toLong()

    override fun bytes(): ByteArray = data
}

/** Builds a [BufferedContent] carrying [bytes] with this content's type and headers. */
internal fun OutgoingContent.buffered(bytes: ByteArray): BufferedContent = BufferedContent(bytes, contentType, headers)
