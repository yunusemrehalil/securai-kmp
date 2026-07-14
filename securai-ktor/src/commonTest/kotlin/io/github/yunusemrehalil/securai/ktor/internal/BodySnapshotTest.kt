package io.github.yunusemrehalil.securai.ktor.internal

import io.ktor.http.content.OutgoingContent
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.ByteWriteChannel
import io.ktor.utils.io.writeFully
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class BodySnapshotTest {
    private val generousLimit = 1024L

    private fun byteArrayContent(text: String) =
        object : OutgoingContent.ByteArrayContent() {
            override fun bytes(): ByteArray = text.encodeToByteArray()
        }

    private fun readChannelContent(text: String) =
        object : OutgoingContent.ReadChannelContent() {
            override fun readFrom(): ByteReadChannel = ByteReadChannel(text.encodeToByteArray())
        }

    private fun writeChannelContent(text: String) =
        object : OutgoingContent.WriteChannelContent() {
            override suspend fun writeTo(channel: ByteWriteChannel) {
                channel.writeFully(text.encodeToByteArray())
            }
        }

    private fun wrapper(delegate: OutgoingContent): OutgoingContent.ContentWrapper =
        object : OutgoingContent.ContentWrapper(delegate) {
            override fun copy(delegate: OutgoingContent): ContentWrapper = wrapper(delegate)
        }

    private fun BodySnapshot.captured(): String {
        assertIs<BodySnapshot.Captured>(this)
        return bytes.decodeToString()
    }

    // --- ladder captures bodies within the limit ------------------------------------

    @Test
    fun byteArrayContentReturnsItsBytes() =
        runTest {
            assertEquals("hello body", byteArrayContent("hello body").snapshot(generousLimit, this).captured())
        }

    @Test
    fun readChannelContentIsDrained() =
        runTest {
            assertEquals(
                "from read channel",
                readChannelContent("from read channel").snapshot(generousLimit, this).captured(),
            )
        }

    @Test
    fun writeChannelContentIsDrained() =
        runTest {
            assertEquals(
                "from write channel",
                writeChannelContent("from write channel").snapshot(generousLimit, this).captured(),
            )
        }

    @Test
    fun contentWrapperRecursesIntoDelegate() =
        runTest {
            assertEquals(
                "wrapped body",
                wrapper(byteArrayContent("wrapped body")).snapshot(generousLimit, this).captured(),
            )
        }

    @Test
    fun nestedContentWrapperRecurses() =
        runTest {
            assertEquals("deep", wrapper(wrapper(byteArrayContent("deep"))).snapshot(generousLimit, this).captured())
        }

    @Test
    fun noContentReturnsNone() =
        runTest {
            val content = object : OutgoingContent.NoContent() {}
            assertIs<BodySnapshot.None>(content.snapshot(generousLimit, this))
        }

    // --- maxBodyBytes enforcement ---------------------------------------------------

    @Test
    fun byteArrayOverLimitIsOversize() =
        runTest {
            assertIs<BodySnapshot.Oversize>(byteArrayContent("x".repeat(100)).snapshot(limit = 10, scope = this))
        }

    @Test
    fun captureAtExactlyLimitIsKept() =
        runTest {
            // 10-byte body, limit 10 -> inclusive, captured.
            assertEquals("xxxxxxxxxx", byteArrayContent("x".repeat(10)).snapshot(limit = 10, scope = this).captured())
        }

    @Test
    fun knownContentLengthOverLimitIsOversizeWithoutReading() =
        runTest {
            // contentLength alone triggers oversize; bytes() must never be called.
            val content =
                object : OutgoingContent.ByteArrayContent() {
                    override val contentLength: Long = 1_000_000

                    override fun bytes(): ByteArray = throw AssertionError("oversize body must not be read")
                }
            assertIs<BodySnapshot.Oversize>(content.snapshot(limit = 10, scope = this))
        }

    @Test
    fun unboundedReadChannelOverLimitIsOversize() =
        runTest {
            // No contentLength; the capped read must detect oversize.
            assertIs<BodySnapshot.Oversize>(readChannelContent("x".repeat(100)).snapshot(limit = 10, scope = this))
        }

    @Test
    fun unboundedWriteChannelOverLimitIsOversize() =
        runTest {
            assertIs<BodySnapshot.Oversize>(writeChannelContent("x".repeat(100)).snapshot(limit = 10, scope = this))
        }

    @Test
    fun readChannelWithinLimitIsCaptured() =
        runTest {
            assertTrue(readChannelContent("short").snapshot(limit = 10, scope = this) is BodySnapshot.Captured)
        }
}
