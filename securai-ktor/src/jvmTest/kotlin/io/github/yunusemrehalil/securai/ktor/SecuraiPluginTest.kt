package io.github.yunusemrehalil.securai.ktor

import io.github.yunusemrehalil.securai.core.Classification
import io.github.yunusemrehalil.securai.core.Field
import io.github.yunusemrehalil.securai.core.TextClassifier
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * End-to-end block/proceed behavior of the [Securai] plugin over a MockEngine.
 *
 * JVM-only: the hook is pure common code (no expect/actual), so JVM exercises the same
 * logic every target runs; the individual pieces (resolveFields, body snapshot, decoding,
 * inspectRequest) are unit-tested in commonTest across JVM, Android, and iOS.
 * `runBlocking` avoids `runTest`'s teardown-cancellation false failures when closing an
 * HttpClient.
 */
class SecuraiPluginTest {
    private class FakeClassifier(
        private val threats: Set<String> = emptySet(),
        private val errorsOn: Set<String> = emptySet(),
    ) : TextClassifier {
        override fun classify(text: String): Classification {
            if (text in errorsOn) throw IllegalStateException("boom")
            val isThreat = threats.any { text.contains(it) }
            return Classification(if (isThreat) 0.99f else 0.01f, isThreat)
        }
    }

    private fun pluginTest(
        configure: SecuraiPluginConfig.() -> Unit = {},
        block: suspend (client: HttpClient, calls: () -> Int) -> Unit,
    ) = runBlocking {
        var calls = 0
        val engine =
            MockEngine { request ->
                calls++
                respond("OK: ${request.url}", HttpStatusCode.OK, headersOf())
            }
        // Not closed on purpose: HttpClient.close() completes the client job and launches
        // async cleanup that outlives this runBlocking and cancels coroutines on shared
        // dispatcher threads, surfacing spurious "Parent job is Completed" in sibling tests.
        // Each test's client is short-lived and GC-collected.
        val client = HttpClient(engine) { install(Securai) { configure() } }
        block(client) { calls }
    }

    private suspend fun HttpResponse.drain(): Pair<HttpStatusCode, String> = status to bodyAsText()

    @Test
    fun blocksThreatWithoutHittingNetwork() =
        pluginTest({ classifier = FakeClassifier(threats = setOf("<script>")) }) { client, calls ->
            val (status, body) =
                client
                    .post("https://api.example.com/comment") {
                        secured { fields = setOf(Field.BODY) }
                        setBody("<script>alert('XSS')</script>")
                    }.drain()
            assertEquals(HttpStatusCode.Forbidden, status)
            assertEquals(0, calls(), "network must not be hit for a blocked request")
            assertTrue(body.contains("blocked", ignoreCase = true))
        }

    @Test
    fun cleanRequestProceedsOnce() =
        pluginTest({ classifier = FakeClassifier(threats = setOf("<script>")) }) { client, calls ->
            val (status, _) =
                client
                    .post("https://api.example.com/comment") {
                        secured { fields = setOf(Field.BODY) }
                        setBody("a perfectly benign comment")
                    }.drain()
            assertEquals(HttpStatusCode.OK, status)
            assertEquals(1, calls(), "a clean request must proceed exactly once")
        }

    @Test
    fun requestWithoutOptInIsNotInspected() =
        pluginTest({ classifier = FakeClassifier(threats = setOf("<script>")) }) { client, calls ->
            val (status, _) =
                client
                    .post("https://api.example.com/comment") {
                        setBody("<script>alert('XSS')</script>")
                    }.drain()
            assertEquals(HttpStatusCode.OK, status)
            assertEquals(1, calls())
        }

    @Test
    fun inspectAllRequestsBlocksWithoutOptIn() =
        pluginTest({
            classifier = FakeClassifier(threats = setOf("<script>"))
            inspectAllRequests = true
        }) { client, calls ->
            val (status, _) =
                client
                    .post("https://api.example.com/comment") {
                        setBody("<script>alert('XSS')</script>")
                    }.drain()
            assertEquals(HttpStatusCode.Forbidden, status)
            assertEquals(0, calls())
        }

    @Test
    fun detectsThreatInQueryParameters() =
        pluginTest({ classifier = FakeClassifier(threats = setOf("onerror")) }) { client, calls ->
            val (status, _) =
                client
                    .get("https://api.example.com/search?q=<img+onerror=alert(1)>") {
                        secured { fields = setOf(Field.PARAM) }
                    }.drain()
            assertEquals(HttpStatusCode.Forbidden, status)
            assertEquals(0, calls())
        }

    @Test
    fun classifierErrorBlocksWhenFailClosed() =
        pluginTest({
            classifier = FakeClassifier(errorsOn = setOf("boom"))
            failClosed = true
        }) { client, calls ->
            val (status, _) =
                client
                    .post("https://api.example.com/x") {
                        secured { fields = setOf(Field.BODY) }
                        setBody("boom")
                    }.drain()
            assertEquals(HttpStatusCode.Forbidden, status)
            assertEquals(0, calls())
        }

    @Test
    fun classifierErrorProceedsWhenFailOpen() =
        pluginTest({
            classifier = FakeClassifier(errorsOn = setOf("boom"))
            failClosed = false
        }) { client, calls ->
            val (status, _) =
                client
                    .post("https://api.example.com/x") {
                        secured { fields = setOf(Field.BODY) }
                        setBody("boom")
                    }.drain()
            assertEquals(HttpStatusCode.OK, status)
            assertEquals(1, calls())
        }

    @Test
    fun customOnDeniedControlsResponse() =
        pluginTest({
            classifier = FakeClassifier(threats = setOf("<script>"))
            onDenied = { ctx ->
                DeniedResponse(
                    status = HttpStatusCode(422, "Unprocessable"),
                    body = "denied:${ctx.result.offendingField}".encodeToByteArray(),
                )
            }
        }) { client, _ ->
            val (status, body) =
                client
                    .post("https://api.example.com/x") {
                        secured { fields = setOf(Field.BODY) }
                        setBody("<script>")
                    }.drain()
            assertEquals(422, status.value)
            assertEquals("denied:BODY", body)
        }

    @Test
    fun throwModeThrowsAtCallSiteWithoutHittingNetwork() =
        pluginTest({
            classifier = FakeClassifier(threats = setOf("<script>"))
            mode = SecuraiMode.THROW
        }) { client, calls ->
            val failure =
                kotlin.test.assertFailsWith<SecuraiBlockedException> {
                    client.post("https://api.example.com/comment") {
                        secured { fields = setOf(Field.BODY) }
                        setBody("<script>alert('XSS')</script>")
                    }
                }
            assertEquals(0, calls(), "network must not be hit in THROW mode")
            assertEquals(Field.BODY, failure.context.result.offendingField)
            assertEquals("POST", failure.context.method.value)
            assertTrue(failure.message!!.contains("threat detected in BODY"), failure.message)
        }

    @Test
    fun throwModeAlsoAppliesToFailClosedErrors() =
        pluginTest({
            classifier = FakeClassifier(errorsOn = setOf("boom"))
            failClosed = true
            mode = SecuraiMode.THROW
        }) { client, calls ->
            val failure =
                kotlin.test.assertFailsWith<SecuraiBlockedException> {
                    client.post("https://api.example.com/x") {
                        secured { fields = setOf(Field.BODY) }
                        setBody("boom")
                    }
                }
            assertEquals(0, calls())
            assertTrue(failure.context.result.error)
            assertTrue(failure.message!!.contains("fail-closed"), failure.message)
        }

    @Test
    fun realClassifierBlocksActualXssPayload() =
        pluginTest { client, calls ->
            val (blockedStatus, _) =
                client
                    .post("https://api.example.com/x") {
                        secured { fields = setOf(Field.BODY) }
                        setBody("<script>alert('XSS')</script>")
                    }.drain()
            assertEquals(HttpStatusCode.Forbidden, blockedStatus)
            assertEquals(0, calls())

            val (allowedStatus, _) =
                client
                    .post("https://api.example.com/x") {
                        secured { fields = setOf(Field.BODY) }
                        setBody("hello world")
                    }.drain()
            assertEquals(HttpStatusCode.OK, allowedStatus)
            assertEquals(1, calls())
        }
}
