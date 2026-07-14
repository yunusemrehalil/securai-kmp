package io.github.yunusemrehalil.securai.ktor.internal

import io.ktor.util.DeflateEncoder
import io.ktor.util.Encoder
import io.ktor.util.GZipEncoder
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readRemaining
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.runTest
import kotlinx.io.readByteArray
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

class ContentDecodingTest {
    private val payload = "<script>alert('XSS')</script> and some more text to make it worth compressing"

    private suspend fun Encoder.encodeToBytes(
        text: String,
        scope: CoroutineScope,
    ): ByteArray =
        encode(ByteReadChannel(text.encodeToByteArray()), scope.coroutineContext).readRemaining().readByteArray()

    @Test
    fun decodesGzip() =
        runTest {
            val gzipped = GZipEncoder.encodeToBytes(payload, this)
            assertEquals(payload, decodeForInspection(gzipped, "gzip", this).decodeToString())
        }

    @Test
    fun decodesDeflate() =
        runTest {
            val deflated = DeflateEncoder.encodeToBytes(payload, this)
            assertEquals(payload, decodeForInspection(deflated, "deflate", this).decodeToString())
        }

    @Test
    fun contentEncodingIsCaseInsensitiveAndTrimmed() =
        runTest {
            val gzipped = GZipEncoder.encodeToBytes(payload, this)
            assertEquals(payload, decodeForInspection(gzipped, " GZIP ", this).decodeToString())
        }

    @Test
    fun absentEncodingReturnsBytesUnchanged() =
        runTest {
            val bytes = payload.encodeToByteArray()
            assertContentEquals(bytes, decodeForInspection(bytes, null, this))
        }

    @Test
    fun identityEncodingReturnsBytesUnchanged() =
        runTest {
            val bytes = payload.encodeToByteArray()
            assertContentEquals(bytes, decodeForInspection(bytes, "identity", this))
        }

    @Test
    fun unknownEncodingIsPassedThrough() =
        runTest {
            // Undecodable encodings (e.g. brotli) are passed through rather than dropped.
            val bytes = payload.encodeToByteArray()
            assertContentEquals(bytes, decodeForInspection(bytes, "br", this))
        }
}
