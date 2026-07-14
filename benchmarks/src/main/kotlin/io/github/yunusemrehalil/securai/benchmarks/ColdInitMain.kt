package io.github.yunusemrehalil.securai.benchmarks

import io.github.yunusemrehalil.securai.core.XssClassifier
import java.io.File
import java.util.Locale

/**
 * Measures Securai's **cold start**: the time for the first [XssClassifier.classify] call
 * in a fresh JVM. That first call triggers the one-time work a real app pays at startup —
 * Base64-decoding and binary-parsing the embedded model (~640 KB), building the vocabulary
 * and preprocessor, and running the first (still interpreted) forward pass.
 *
 * This work is process-global: the model is decoded once per JVM through a lazy holder
 * that cannot be reset, so it cannot be re-measured within one process, which is why the
 * JMH steady-state benchmarks can't capture it. An honest sample needs a cold JVM.
 *
 * Run without arguments (`./gradlew :benchmarks:coldInit`), this orchestrator launches
 * [DEFAULT_RUNS] fresh child JVMs — inheriting this exact classpath — each of which
 * measures one cold start in `--measure` mode, then reports min / median / mean. Override
 * the count with `-Psecurai.coldInitRuns=N`.
 */
fun main(args: Array<String>) {
    if (args.firstOrNull() == "--measure") measureOnce() else orchestrate()
}

/** Child process: measure one genuinely cold `classify()` and emit a parseable line. */
private fun measureOnce() {
    val start = System.nanoTime()
    val result = XssClassifier().classify(PROBE)
    val elapsedMs = (System.nanoTime() - start) / 1_000_000.0
    // Reference the result so the classify() call can't be optimized away.
    println("$MARKER$elapsedMs;${result.isThreat}")
}

/** Orchestrator: fork fresh JVMs, collect one cold-start sample from each, summarize. */
private fun orchestrate() {
    val runs = System.getProperty("securai.coldInitRuns")?.toIntOrNull()?.coerceAtLeast(1) ?: DEFAULT_RUNS
    val javaBin = File(File(System.getProperty("java.home"), "bin"), "java").absolutePath
    val classpath = System.getProperty("java.class.path")

    println("Measuring cold start over $runs fresh JVM(s)…")
    val samples =
        (1..runs).map { run ->
            val process =
                ProcessBuilder(javaBin, "-cp", classpath, MAIN_CLASS, "--measure")
                    .redirectErrorStream(true)
                    .start()
            val output = process.inputStream.bufferedReader().use { it.readText() }
            process.waitFor()
            val line =
                output.lineSequence().firstOrNull { it.startsWith(MARKER) }
                    ?: error("cold-init child #$run produced no measurement; output:\n$output")
            val ms = line.removePrefix(MARKER).substringBefore(';').toDouble()
            println("  run $run/$runs: ${ms.format()} ms")
            ms
        }

    val sorted = samples.sorted()
    println(
        "cold start over $runs fresh JVM(s): " +
            "min=${sorted.first().format()} ms  " +
            "median=${sorted[sorted.size / 2].format()} ms  " +
            "mean=${samples.average().format()} ms",
    )
}

private fun Double.format(): String = String.format(Locale.ROOT, "%.1f", this)

private const val DEFAULT_RUNS = 10
private const val MARKER = "COLD_INIT_MS="
private const val MAIN_CLASS = "io.github.yunusemrehalil.securai.benchmarks.ColdInitMainKt"
private const val PROBE = "<script>alert('XSS')</script>"
