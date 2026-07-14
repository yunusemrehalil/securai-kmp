package io.github.yunusemrehalil.securai.benchmarks

import io.github.yunusemrehalil.securai.core.Field
import io.github.yunusemrehalil.securai.ktor.Securai
import io.github.yunusemrehalil.securai.ktor.secured
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.benchmark.Benchmark
import kotlinx.benchmark.Scope
import kotlinx.benchmark.Setup
import kotlinx.benchmark.State
import kotlinx.benchmark.TearDown
import kotlinx.coroutines.runBlocking

/**
 * End-to-end overhead the [Securai] Ktor plugin adds to one outgoing request: resolving
 * per-request config, snapshotting + decoding the body, and inspecting it. A no-network
 * [MockEngine] stands in for the transport, so the numbers are the plugin's own cost, not
 * the network's. Three paths let the README report Securai's *added* cost as a delta
 * rather than a figure dominated by the mock round-trip:
 *
 * - [baselineClean] — the same request through a client **without** Securai; the mock
 *   round-trip cost to subtract off;
 * - [interceptClean] — a benign body that passes inspection and proceeds to the engine
 *   (Securai overhead ≈ `interceptClean − baselineClean`);
 * - [interceptThreat] — an XSS body Securai blocks with a synthetic 403; it short-circuits
 *   before the engine, so this is the full cost to detect and deny (no round-trip at all).
 *
 * `runBlocking` is part of the measured cost on purpose: it is what a caller pays to drive
 * the plugin's suspend Send hook, including the `Dispatchers.Default` hop classification
 * runs on. It is present in the baseline too, so it cancels out of the delta.
 */
@State(Scope.Benchmark)
class InterceptBenchmark {
    private lateinit var securedClient: HttpClient
    private lateinit var plainClient: HttpClient

    @Setup
    fun setup() {
        securedClient = HttpClient(mockEngine()) { install(Securai) }
        plainClient = HttpClient(mockEngine())
        // Warm the model + pipeline so measured requests don't pay the one-time decode.
        runBlocking {
            securedPost(BENIGN)
            plainPost(BENIGN)
        }
    }

    @TearDown
    fun teardown() {
        securedClient.close()
        plainClient.close()
    }

    @Benchmark
    fun baselineClean(): HttpStatusCode = runBlocking { plainPost(BENIGN) }

    @Benchmark
    fun interceptClean(): HttpStatusCode = runBlocking { securedPost(BENIGN) }

    @Benchmark
    fun interceptThreat(): HttpStatusCode = runBlocking { securedPost(PAYLOAD) }

    private suspend fun securedPost(body: String): HttpStatusCode =
        securedClient
            .post(URL) {
                secured { fields = setOf(Field.BODY) }
                setBody(body)
            }.status

    private suspend fun plainPost(body: String): HttpStatusCode =
        plainClient
            .post(URL) { setBody(body) }
            .status

    private companion object {
        const val URL = "https://api.example.com/comment"
        const val BENIGN = "hello world, this is a perfectly ordinary user comment"
        const val PAYLOAD = "<script>alert('XSS')</script>"

        fun mockEngine(): MockEngine = MockEngine { respond("ok", HttpStatusCode.OK, headersOf()) }
    }
}
