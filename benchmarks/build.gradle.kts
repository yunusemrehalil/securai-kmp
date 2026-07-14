import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinJvm)
    alias(libs.plugins.kotlinAllopen)
    alias(libs.plugins.kotlinxBenchmark)
    alias(libs.plugins.ktlint)
}

// Dev-only JVM benchmark module: never published and not part of the public API surface.
// Kept in its own module so kotlinx-benchmark + JMH + allopen stay out of the library
// builds and out of binary-compatibility validation.

allOpen {
    // JMH generates a subclass per @State class, so those classes (and their @Benchmark
    // methods) must be open. allopen opens them without hand-written `open` modifiers.
    // On JVM, kotlinx.benchmark.State is a typealias to the JMH annotation, so key on that.
    annotation("org.openjdk.jmh.annotations.State")
}

kotlin {
    compilerOptions {
        // Match the libraries (JVM 11) so their 11-target bytecode inlines cleanly.
        jvmTarget = JvmTarget.JVM_11
    }
}

java {
    // The JMH sources kotlinx-benchmark generates are Java; compile them to 11 too.
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
}

dependencies {
    implementation(project(":securai-core"))
    implementation(project(":securai-ktor"))
    implementation(libs.kotlinx.benchmark.runtime)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.ktor.client.mock)
}

benchmark {
    configurations {
        named("main") {
            // Average time per operation, reported in microseconds. Cold-init is measured
            // separately (see the `coldInit` task) because it is a one-shot cost the JMH
            // steady-state loop cannot isolate.
            mode = "avgt"
            outputTimeUnit = "us"
            warmups = 6
            iterations = 8
            iterationTime = 1
            iterationTimeUnit = "s"
            // Run the measurement across several JVM forks so the result is not an artifact
            // of a single fork's JIT/GC behavior; the warmups let C2 settle before measuring.
            advanced("jvmForks", 4)
        }
    }
    targets {
        register("main")
    }
}

// Cold start is process-global (the embedded model decodes once per JVM via a lazy
// holder that cannot be reset), so each measurement needs a fresh JVM. This runner
// spawns N of them; see ColdInitMain.kt.
tasks.register<JavaExec>("coldInit") {
    group = "benchmark"
    description = "Measure cold start (first classify() in a fresh JVM) over N runs; -Psecurai.coldInitRuns=N."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("io.github.yunusemrehalil.securai.benchmarks.ColdInitMainKt")
    providers.gradleProperty("securai.coldInitRuns").orNull?.let {
        systemProperty("securai.coldInitRuns", it)
    }
}
