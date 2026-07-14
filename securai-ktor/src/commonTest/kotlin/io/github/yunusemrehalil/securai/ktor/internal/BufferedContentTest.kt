package io.github.yunusemrehalil.securai.ktor.internal

import io.ktor.http.ContentType
import io.ktor.http.content.OutgoingContent
import io.ktor.utils.io.ByteReadChannel
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

class BufferedContentTest {
    /** A one-shot channel body carrying a content type and a custom header. */
    private fun originalChannelBody() =
        object : OutgoingContent.ReadChannelContent() {
            override val contentType: ContentType = ContentType.Application.Json
            override val headers = io.ktor.http.headersOf("X-Custom", "kept")

            override fun readFrom(): ByteReadChannel = ByteReadChannel("original".encodeToByteArray())
        }

    @Test
    fun preservesContentTypeAndHeaders() {
        val replacement = originalChannelBody().buffered("captured".encodeToByteArray())
        assertEquals(ContentType.Application.Json, replacement.contentType)
        assertEquals("kept", replacement.headers["X-Custom"])
    }

    @Test
    fun carriesCapturedBytesAndLength() {
        val bytes = "captured body".encodeToByteArray()
        val replacement = originalChannelBody().buffered(bytes)
        assertContentEquals(bytes, replacement.bytes())
        assertEquals(bytes.size.toLong(), replacement.contentLength)
    }

    @Test
    fun bytesAreReReadable() {
        // ByteArrayContent.bytes() must return the same body every time, so proceed() can
        // send it after inspection already read it.
        val replacement = originalChannelBody().buffered("stable".encodeToByteArray())
        assertContentEquals(replacement.bytes(), replacement.bytes())
        assertEquals("stable", replacement.bytes().decodeToString())
    }

    @Test
    fun nullContentTypeIsPreserved() {
        val original =
            object : OutgoingContent.ReadChannelContent() {
                override fun readFrom(): ByteReadChannel = ByteReadChannel(ByteArray(0))
            }
        assertEquals(null, original.buffered("x".encodeToByteArray()).contentType)
    }
}
