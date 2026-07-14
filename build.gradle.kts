plugins {
    alias(libs.plugins.android.kotlin.multiplatform.library) apply false
    alias(libs.plugins.kotlinMultiplatform) apply false
    // kotlin.jvm shares the Kotlin Gradle plugin artifact with kotlin.multiplatform;
    // declaring it here (apply false) pins both to one version on the shared classpath so
    // the :benchmarks module can request it without a version conflict.
    alias(libs.plugins.kotlinJvm) apply false
    alias(libs.plugins.kotlinAllopen) apply false
    alias(libs.plugins.kotlinxBenchmark) apply false
    // Declared here (apply false) so the :sample app pins them to one version on the shared
    // classpath — android.application shares the AGP artifact with the KMP library plugin.
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.composeMultiplatform) apply false
    alias(libs.plugins.composeCompiler) apply false
    alias(libs.plugins.vanniktech.mavenPublish) apply false
    alias(libs.plugins.binary.compatibility.validator)
    // Applied (not apply-false) so the root project aggregates the modules' API docs into
    // one multi-module HTML site; `./gradlew dokkaGenerate` writes it to build/dokka/html.
    alias(libs.plugins.dokka)
}

// Aggregate both library modules into a single documentation site rooted here.
dependencies {
    dokka(project(":securai-core"))
    dokka(project(":securai-ktor"))
}

dokka {
    moduleName.set("Securai")
}

apiValidation {
    // :benchmarks and the :sample app are dev-only; none has a published, stable API surface.
    ignoredProjects += listOf("benchmarks", "sample", "androidApp")

    // Also freeze the klib (common/native) ABI, not just JVM — iOS and other native
    // consumers depend on it. The public API lives entirely in commonMain.
    @OptIn(kotlinx.validation.ExperimentalBCVApi::class)
    klib {
        enabled = true
    }
}
