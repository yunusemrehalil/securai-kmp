package io.github.yunusemrehalil.securai.ktor

import io.github.yunusemrehalil.securai.core.Classification
import io.github.yunusemrehalil.securai.core.Field
import io.github.yunusemrehalil.securai.core.TextClassifier
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.contentType
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import io.ktor.util.GZipEncoder
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readRemaining
import kotlinx.coroutines.runBlocking
import kotlinx.io.readByteArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Integration matrix over MockEngine: body byte-identity downstream, ContentNegotiation
 * serialization visibility, gzip round-trip, oversize policy, and DSL attribute plumbing.
 * JVM-only for the same reason as [SecuraiPluginTest]: the hook is pure common code,
 * unit-tested per-component on all targets.
 */
class SecuraiIntegrationTest {
    private class FakeClassifier(
        private val threats: Set<String> = emptySet(),
    ) : TextClassifier {
        override fun classify(text: String): Classification {
            val isThreat = threats.any { text.contains(it) }
            return Classification(if (isThreat) 0.99f else 0.01f, isThreat)
        }
    }

    /** MockEngine capturing each request's body bytes and Content-Encoding header. */
    private class RecordingHarness {
        var receivedBodies = mutableListOf<ByteArray>()
        var receivedEncodings = mutableListOf<String?>()

        fun client(configure: HttpClientConfig<*>.() -> Unit): HttpClient {
            val engine =
                MockEngine { request ->
                    receivedBodies += request.body.toByteArray()
                    receivedEncodings += request.headers[HttpHeaders.ContentEncoding]
                    respond("OK", HttpStatusCode.OK, headersOf())
                }
            return HttpClient(engine) { configure() }
        }
    }

    // --- clean → proceeds, body intact downstream ------------------------------------

    @Test
    fun channelBodyReachesEngineByteIdentical() =
        runBlocking {
            val payload = "channel body that must survive inspection".encodeToByteArray()
            val harness = RecordingHarness()
            val client =
                harness.client {
                    install(Securai) { classifier = FakeClassifier(threats = setOf("<script>")) }
                }

            val response =
                client.post("https://api.example.com/x") {
                    secured { fields = setOf(Field.BODY) }
                    setBody(
                        object : OutgoingContent.ReadChannelContent() {
                            override val contentType = ContentType.Text.Plain

                            override fun readFrom(): ByteReadChannel = ByteReadChannel(payload)
                        },
                    )
                }
            response.bodyAsText()

            assertEquals(HttpStatusCode.OK, response.status)
            assertEquals(1, harness.receivedBodies.size)
            // Inspection drained the one-shot channel; the engine must still receive the
            // exact original bytes via the replacement body.
            assertContentEquals(payload, harness.receivedBodies.single())
        }

    // --- ContentNegotiation: serialized JSON is what the classifier sees --------------

    @Test
    fun serializedJsonThreatIsBlocked() =
        runBlocking {
            val harness = RecordingHarness()
            val client =
                harness.client {
                    install(Securai) { classifier = FakeClassifier(threats = setOf("<script>")) }
                    install(ContentNegotiation) { json() }
                }

            val response =
                client.post("https://api.example.com/comment") {
                    secured { fields = setOf(Field.BODY) }
                    contentType(ContentType.Application.Json)
                    setBody(buildJsonObject { put("comment", "<script>alert('XSS')</script>") })
                }
            response.bodyAsText()

            // The threat lives inside a JSON field; blocking proves the classifier saw the
            // ContentNegotiation-serialized body (Send runs after the Transform phase).
            assertEquals(HttpStatusCode.Forbidden, response.status)
            assertEquals(0, harness.receivedBodies.size)
        }

    @Test
    fun serializedJsonCleanBodyReachesEngine() =
        runBlocking {
            val harness = RecordingHarness()
            val client =
                harness.client {
                    install(Securai) { classifier = FakeClassifier(threats = setOf("<script>")) }
                    install(ContentNegotiation) { json() }
                }

            val response =
                client.post("https://api.example.com/comment") {
                    secured { fields = setOf(Field.BODY) }
                    contentType(ContentType.Application.Json)
                    setBody(buildJsonObject { put("comment", "a benign remark") })
                }
            response.bodyAsText()

            assertEquals(HttpStatusCode.OK, response.status)
            val sent = harness.receivedBodies.single().decodeToString()
            assertTrue(sent.contains("\"comment\"") && sent.contains("a benign remark"), sent)
        }

    // --- gzip round-trip ---------------------------------------------------------------

    private suspend fun gzip(text: String): ByteArray =
        runBlocking {
            GZipEncoder
                .encode(ByteReadChannel(text.encodeToByteArray()), coroutineContext)
                .readRemaining()
                .readByteArray()
        }

    @Test
    fun gzipThreatIsDecodedAndBlocked() =
        runBlocking {
            val harness = RecordingHarness()
            val client =
                harness.client {
                    install(Securai) { classifier = FakeClassifier(threats = setOf("<script>")) }
                }
            val gzipped = gzip("<script>alert('XSS')</script>")

            val response =
                client.post("https://api.example.com/x") {
                    secured { fields = setOf(Field.BODY) }
                    header(HttpHeaders.ContentEncoding, "gzip")
                    setBody(
                        object : OutgoingContent.ByteArrayContent() {
                            override val contentType = ContentType.Text.Plain

                            override fun bytes(): ByteArray = gzipped
                        },
                    )
                }
            response.bodyAsText()

            // Blocked despite the payload being gzip-compressed on the wire.
            assertEquals(HttpStatusCode.Forbidden, response.status)
            assertEquals(0, harness.receivedBodies.size)
        }

    @Test
    fun gzipCleanBodyStaysCompressedOnTheWire() =
        runBlocking {
            val harness = RecordingHarness()
            val client =
                harness.client {
                    install(Securai) { classifier = FakeClassifier(threats = setOf("<script>")) }
                }
            val gzipped = gzip("a perfectly benign compressed comment")

            val response =
                client.post("https://api.example.com/x") {
                    secured { fields = setOf(Field.BODY) }
                    header(HttpHeaders.ContentEncoding, "gzip")
                    setBody(
                        object : OutgoingContent.ByteArrayContent() {
                            override val contentType = ContentType.Text.Plain

                            override fun bytes(): ByteArray = gzipped
                        },
                    )
                }
            response.bodyAsText()

            assertEquals(HttpStatusCode.OK, response.status)
            // Inspection decodes a copy; the wire must still carry the original gzip bytes.
            assertContentEquals(gzipped, harness.receivedBodies.single())
            assertEquals("gzip", harness.receivedEncodings.single())
        }

    // --- oversize-body policy ------------------------------------------------------------

    @Test
    fun oversizeBodyFailOpenProceeds() =
        runBlocking {
            val harness = RecordingHarness()
            val client =
                harness.client {
                    install(Securai) {
                        classifier = FakeClassifier(threats = setOf("<script>"))
                        maxBodyBytes = 8
                        failClosed = false
                    }
                }

            val response =
                client.post("https://api.example.com/x") {
                    secured { fields = setOf(Field.BODY) }
                    setBody("<script>alert('XSS')</script> plus enough text to exceed the limit")
                }
            response.bodyAsText()

            // Un-inspectable (too large) + fail-open -> proceeds even though it contains a payload.
            assertEquals(HttpStatusCode.OK, response.status)
            assertEquals(1, harness.receivedBodies.size)
        }

    // --- DSL attribute plumbing ----------------------------------------------------------

    @Test
    fun securedAttributeIsVisibleAtTheEngine() =
        runBlocking {
            var attributeFields: Set<Field>? = null
            val engine =
                MockEngine { request ->
                    attributeFields = request.attributes.getOrNull(SecuredRequestConfigKey)?.fields
                    respond("OK", HttpStatusCode.OK, headersOf())
                }
            val client =
                HttpClient(engine) {
                    install(Securai) { classifier = FakeClassifier() }
                }

            client
                .post("https://api.example.com/x") {
                    secured { fields = setOf(Field.HEADER) }
                    setBody("anything")
                }.bodyAsText()

            assertNotNull(attributeFields, "secured{} attribute must propagate to HttpRequestData")
            assertEquals(setOf(Field.HEADER), attributeFields)
        }
}
