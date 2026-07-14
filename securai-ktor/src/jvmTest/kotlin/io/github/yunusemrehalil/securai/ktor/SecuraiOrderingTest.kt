package io.github.yunusemrehalil.securai.ktor

import io.github.yunusemrehalil.securai.core.Classification
import io.github.yunusemrehalil.securai.core.Field
import io.github.yunusemrehalil.securai.core.TextClassifier
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.HttpRequestRetry
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Proves the documented ordering contract: Send interceptors nest in installation order
 * (first installed = outermost), so Securai must be installed before HttpRequestRetry —
 * otherwise every retry attempt re-runs inspection on an already-denied request.
 */
class SecuraiOrderingTest {
    private class CountingClassifier(
        private val threat: String,
    ) : TextClassifier {
        var classifications = 0
            private set

        override fun classify(text: String): Classification {
            classifications++
            val isThreat = text.contains(threat)
            return Classification(if (isThreat) 0.99f else 0.01f, isThreat)
        }
    }

    /** Retry aggressively on 403 — the denied status — to expose the ordering difference. */
    private fun HttpClientConfig<*>.retryOn403(maxRetries: Int) {
        install(HttpRequestRetry) {
            retryIf(maxRetries) { _, response -> response.status == HttpStatusCode.Forbidden }
            delayMillis { 0 }
        }
    }

    private fun orderingTest(
        configure: HttpClientConfig<*>.(CountingClassifier) -> Unit,
        block: suspend (client: HttpClient, classifier: CountingClassifier, engineCalls: () -> Int) -> Unit,
    ) = runBlocking {
        var engineCalls = 0
        val engine =
            MockEngine {
                engineCalls++
                respond("OK", HttpStatusCode.OK, headersOf())
            }
        val classifier = CountingClassifier("<script>")
        val client = HttpClient(engine) { configure(classifier) }
        block(client, classifier) { engineCalls }
    }

    @Test
    fun securaiFirstBlocksOnceWithNoRetries() =
        orderingTest({ classifier ->
            install(Securai) { this.classifier = classifier } // first = outermost
            retryOn403(maxRetries = 3)
        }) { client, classifier, engineCalls ->
            val response =
                client.post("https://api.example.com/x") {
                    secured { fields = setOf(Field.BODY) }
                    setBody("<script>alert('XSS')</script>")
                }
            response.bodyAsText()

            assertEquals(HttpStatusCode.Forbidden, response.status)
            assertEquals(0, engineCalls())
            assertEquals(1, classifier.classifications, "outermost Securai must deny before Retry ever runs")
        }

    @Test
    fun securaiAfterRetryIsReInspectedPerAttempt() =
        orderingTest({ classifier ->
            retryOn403(maxRetries = 3) // first = outermost
            install(Securai) { this.classifier = classifier } // inside the retry loop
        }) { client, classifier, engineCalls ->
            val response =
                client.post("https://api.example.com/x") {
                    secured { fields = setOf(Field.BODY) }
                    setBody("<script>alert('XSS')</script>")
                }
            response.bodyAsText()

            // Still denied and still no network — but inspection ran for the initial attempt
            // plus every retry: the waste the documented ordering avoids.
            assertEquals(HttpStatusCode.Forbidden, response.status)
            assertEquals(0, engineCalls())
            assertEquals(4, classifier.classifications, "inner Securai is re-run by each retry attempt")
        }

    @Test
    fun cleanRequestUnaffectedByOrdering() =
        orderingTest({ classifier ->
            install(Securai) { this.classifier = classifier }
            retryOn403(maxRetries = 3)
        }) { client, classifier, engineCalls ->
            val response =
                client.post("https://api.example.com/x") {
                    secured { fields = setOf(Field.BODY) }
                    setBody("a benign comment")
                }
            response.bodyAsText()

            assertEquals(HttpStatusCode.OK, response.status)
            assertEquals(1, engineCalls())
            assertEquals(1, classifier.classifications)
        }
}
