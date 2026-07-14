package io.github.yunusemrehalil.securai.benchmarks

import io.github.yunusemrehalil.securai.core.Field
import io.github.yunusemrehalil.securai.core.InspectionResult
import io.github.yunusemrehalil.securai.core.RequestInspector
import io.github.yunusemrehalil.securai.core.SecuraiRequest
import io.github.yunusemrehalil.securai.core.XssClassifier
import kotlinx.benchmark.Benchmark
import kotlinx.benchmark.Param
import kotlinx.benchmark.Scope
import kotlinx.benchmark.Setup
import kotlinx.benchmark.State

/**
 * Per-request inspection cost in [RequestInspector.inspect] — field selection, ordering,
 * and the single [XssClassifier.classify] call per value — measured directly on the core,
 * with no HTTP client, coroutines, or transport in the loop.
 *
 * This is the stable CPU cost Securai adds to a request. The end-to-end plugin figure
 * ([InterceptBenchmark]) adds body snapshotting, a `Dispatchers.Default` hop, and the
 * `runBlocking` driver on top; on the allow path most of a real request's time is its own
 * network I/O, which this number is independent of.
 */
@State(Scope.Benchmark)
class InspectBenchmark {
    @Param("benign", "payload")
    var input: String = ""

    private lateinit var inspector: RequestInspector
    private lateinit var request: SecuraiRequest

    @Setup
    fun setup() {
        inspector = RequestInspector(XssClassifier())
        request = SecuraiRequest(body = INPUTS.getValue(input))
        inspector.inspect(request, FIELDS) // force the lazy model decode before measuring
    }

    @Benchmark
    fun inspect(): InspectionResult = inspector.inspect(request, FIELDS)

    private companion object {
        val FIELDS = setOf(Field.BODY)

        val INPUTS: Map<String, String> =
            mapOf(
                "benign" to "hello world, this is a perfectly ordinary user comment",
                "payload" to "<script>alert('XSS')</script>",
            )
    }
}
