package io.github.yunusemrehalil.securai.benchmarks

import io.github.yunusemrehalil.securai.core.Classification
import io.github.yunusemrehalil.securai.core.XssClassifier
import kotlinx.benchmark.Benchmark
import kotlinx.benchmark.Param
import kotlinx.benchmark.Scope
import kotlinx.benchmark.Setup
import kotlinx.benchmark.State

/**
 * Steady-state cost of a single [XssClassifier.classify] call — tokenize + forward pass —
 * after the process-wide model has been decoded and the JIT has warmed. (The one-time
 * load cost is measured separately by the `coldInit` task.)
 *
 * The [input] parameter sweeps representative shapes: an ordinary comment, HTML-ish
 * benign text (classic false-positive bait), a real XSS payload, and a long body — so the
 * table shows how cost tracks input length rather than a single cherry-picked string.
 */
@State(Scope.Benchmark)
class ClassifyBenchmark {
    @Param("benign", "htmlish", "payload", "long")
    var input: String = ""

    private lateinit var classifier: XssClassifier
    private lateinit var text: String

    @Setup
    fun setup() {
        classifier = XssClassifier()
        text = INPUTS.getValue(input)
        // First call forces the lazy model decode/parse; measured iterations are steady-state.
        classifier.classify(text)
    }

    @Benchmark
    fun classify(): Classification = classifier.classify(text)

    private companion object {
        val INPUTS: Map<String, String> =
            mapOf(
                "benign" to "hello world, this is a perfectly ordinary user comment",
                "htmlish" to "<b>hello</b> it's John's & co. — 50% off <em>today</em>!",
                "payload" to "<script>alert('XSS')</script>",
                "long" to "lorem ipsum dolor sit amet consectetur adipiscing elit ".repeat(40),
            )
    }
}
