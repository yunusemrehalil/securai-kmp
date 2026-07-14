package io.github.yunusemrehalil.securai.ktor

import io.github.yunusemrehalil.securai.core.Classification
import io.github.yunusemrehalil.securai.core.Field
import io.github.yunusemrehalil.securai.core.RequestInspector
import io.github.yunusemrehalil.securai.core.SecuraiLogger
import io.github.yunusemrehalil.securai.core.SecuraiPolicy
import io.github.yunusemrehalil.securai.core.TextClassifier
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.content.OutgoingContent
import io.ktor.http.content.TextContent
import io.ktor.util.GZipEncoder
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readRemaining
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.runTest
import kotlinx.io.readByteArray
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class InspectRequestTest {
    private class FakeClassifier(
        private val threats: Set<String> = emptySet(),
    ) : TextClassifier {
        override fun classify(text: String): Classification {
            val isThreat = threats.any { text.contains(it) }
            return Classification(if (isThreat) 0.99f else 0.01f, isThreat)
        }
    }

    private fun inspectorOf(vararg threats: String) = RequestInspector(FakeClassifier(threats.toSet()), SecuraiPolicy())

    private suspend fun HttpRequestBuilder.inspect(
        inspector: RequestInspector,
        fields: Set<Field>,
        scope: CoroutineScope,
        maxBodyBytes: Long = 1L shl 20,
        failClosed: Boolean = true,
        logger: SecuraiLogger = SecuraiLogger.None,
    ) = inspectRequest(this, fields, inspector, SecuraiPolicy(failClosed, maxBodyBytes, logger), scope)

    @Test
    fun detectsThreatInBody() =
        runTest {
            val request =
                HttpRequestBuilder().apply {
                    url("https://api.example.com/x")
                    setBody(TextContent("<script>alert('XSS')</script>", ContentType.Text.Plain))
                }
            val result = request.inspect(inspectorOf("<script>"), setOf(Field.BODY), this)
            assertTrue(result.threat)
            assertEquals(Field.BODY, result.offendingField)
        }

    @Test
    fun detectsThreatInHeader() =
        runTest {
            val request =
                HttpRequestBuilder().apply {
                    url("https://api.example.com/x")
                    headers.append("X-Note", "safe")
                    headers.append("X-Payload", "onerror=alert(1)")
                }
            val result = request.inspect(inspectorOf("onerror"), setOf(Field.HEADER), this)
            assertTrue(result.threat)
            assertEquals(Field.HEADER, result.offendingField)
            assertEquals("onerror=alert(1)", result.offendingValue)
        }

    @Test
    fun detectsThreatInQueryParam() =
        runTest {
            val request =
                HttpRequestBuilder().apply {
                    url("https://api.example.com/search")
                    url.parameters.append("q", "<img onerror=alert(1)>")
                }
            val result = request.inspect(inspectorOf("onerror"), setOf(Field.PARAM), this)
            assertTrue(result.threat)
            assertEquals(Field.PARAM, result.offendingField)
        }

    @Test
    fun cleanRequestIsNotAThreat() =
        runTest {
            val request =
                HttpRequestBuilder().apply {
                    url("https://api.example.com/x")
                    setBody(TextContent("a benign comment", ContentType.Text.Plain))
                    headers.append("X-Note", "hello")
                }
            val result = request.inspect(inspectorOf("<script>"), setOf(Field.ALL), this)
            assertFalse(result.threat)
            assertFalse(result.error)
            assertNull(result.offendingField)
        }

    @Test
    fun fieldSelectionLimitsInspection() =
        runTest {
            // Threat in body, but only PARAM is inspected -> clean.
            val request =
                HttpRequestBuilder().apply {
                    url("https://api.example.com/x")
                    setBody(TextContent("<script>", ContentType.Text.Plain))
                }
            val result = request.inspect(inspectorOf("<script>"), setOf(Field.PARAM), this)
            assertFalse(result.threat)
        }

    @Test
    fun oversizeBodyResolvesPerFailClosed() =
        runTest {
            val request =
                HttpRequestBuilder().apply {
                    url("https://api.example.com/x")
                    setBody(TextContent("x".repeat(1000), ContentType.Text.Plain))
                }
            val blocked = request.inspect(inspectorOf(), setOf(Field.BODY), this, maxBodyBytes = 16, failClosed = true)
            assertTrue(blocked.threat)
            assertTrue(blocked.error)
            assertEquals(Field.BODY, blocked.offendingField)
        }

    @Test
    fun oversizeBodyIsLogged() =
        runTest {
            // The pre-buffer oversize short-circuit must emit a diagnostic, mirroring the
            // inspector's own maxBodyBytes log so the decision is never silent.
            val messages = mutableListOf<String>()
            val request =
                HttpRequestBuilder().apply {
                    url("https://api.example.com/x")
                    setBody(TextContent("x".repeat(1000), ContentType.Text.Plain))
                }
            request.inspect(inspectorOf(), setOf(Field.BODY), this, maxBodyBytes = 16, logger = { messages += it })
            assertTrue(messages.any { "maxBodyBytes" in it }, "oversize body must be logged, got $messages")
        }

    @Test
    fun gzipBodyIsDecodedBeforeClassification() =
        runTest {
            val payload = "<script>alert('XSS')</script>"
            val gzipped =
                GZipEncoder
                    .encode(ByteReadChannel(payload.encodeToByteArray()), coroutineContext)
                    .readRemaining()
                    .readByteArray()
            val content =
                object : OutgoingContent.ByteArrayContent() {
                    override val contentType = ContentType.Text.Plain

                    override fun bytes(): ByteArray = gzipped
                }
            val request =
                HttpRequestBuilder().apply {
                    url("https://api.example.com/x")
                    setBody(content)
                    headers.append(HttpHeaders.ContentEncoding, "gzip")
                }
            // The classifier only sees "<script>" if the gzip body was decoded first.
            val result = request.inspect(inspectorOf("<script>"), setOf(Field.BODY), this)
            assertTrue(result.threat)
            assertEquals(Field.BODY, result.offendingField)
        }

    @Test
    fun channelBodyIsReplacedSoItCanBeResent() =
        runTest {
            val payload = "<harmless channel body>"
            val request =
                HttpRequestBuilder().apply {
                    url("https://api.example.com/x")
                    setBody(
                        object : OutgoingContent.ReadChannelContent() {
                            override val contentType = ContentType.Text.Plain

                            override fun readFrom(): ByteReadChannel = ByteReadChannel(payload.encodeToByteArray())
                        },
                    )
                }
            request.inspect(inspectorOf("<script>"), setOf(Field.BODY), this)

            // After inspection drained the one-shot channel, the body is a re-readable copy.
            val replaced = request.body as OutgoingContent.ByteArrayContent
            assertEquals(payload, replaced.bytes().decodeToString())
        }
}
