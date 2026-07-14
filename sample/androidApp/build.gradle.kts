import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    // AGP 9 has built-in Kotlin support, so no Kotlin platform plugin is applied here — only
    // the Android application plugin and the Compose compiler plugin.
    alias(libs.plugins.android.application)
    alias(libs.plugins.composeCompiler)
}

// Thin Android application host for the shared Compose UI in :sample. AGP 9 does not allow
// the Android application plugin inside a KMP module, so the launchable app lives here and
// depends on the shared module; Compose runtime/UI come transitively from :sample.

android {
    namespace = "io.github.yunusemrehalil.securai.sample.android"
    compileSdk =
        libs.versions.android.compileSdk
            .get()
            .toInt()

    defaultConfig {
        applicationId = "io.github.yunusemrehalil.securai.sample"
        // Compose Multiplatform requires minSdk 23; the securai libraries themselves support 21.
        minSdk = 23
        targetSdk =
            libs.versions.android.compileSdk
                .get()
                .toInt()
        versionCode = 1
        versionName = "1.0.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

kotlin {
    compilerOptions { jvmTarget = JvmTarget.JVM_11 }
}

dependencies {
    implementation(project(":sample"))
    implementation(libs.ktor.client.okhttp)
    implementation(libs.androidx.activity.compose)
}
