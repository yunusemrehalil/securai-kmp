package io.github.yunusemrehalil.securai.ktor

import io.github.yunusemrehalil.securai.core.Field
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking

/**
 * End-to-end smoke test: a client with the Securai plugin installed blocks an XSS payload
 * with a `403` and no network I/O (run via `./gradlew :securai-ktor:jvmSmoke`).
 *
 * Uses the real embedded [io.github.yunusemrehalil.securai.core.XssClassifier] and a
 * call-counting MockEngine so "no network I/O" is directly observable: the engine block
 * only runs if a request is actually sent.
 */
fun main(): Unit =
    runBlocking {
        var networkCalls = 0
        val engine =
            MockEngine {
                networkCalls++
                respond("this response should never be produced", HttpStatusCode.OK, headersOf())
            }
        val client = HttpClient(engine) { install(Securai) } // defaults: real XssClassifier, threshold 0.8

        val response =
            client.post("https://api.example.com/comment") {
                secured { fields = setOf(Field.BODY) }
                setBody("<script>alert('XSS')</script>")
            }
        val body = response.bodyAsText()

        println("status       = ${response.status}")
        println("network I/O  = $networkCalls call(s)")
        println("response body= $body")

        check(response.status == HttpStatusCode.Forbidden) { "expected 403 Forbidden, got ${response.status}" }
        check(networkCalls == 0) { "expected zero network I/O, but the engine was invoked $networkCalls time(s)" }

        println("SMOKE OK: <script>alert('XSS')</script> blocked with 403 and no network I/O")
    }
