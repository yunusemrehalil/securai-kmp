import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

// Shared Compose Multiplatform UI for the demo app (text field → POST through a
// Securai-installed Ktor client → allowed / blocked). One shared implementation runs on
// desktop (runnable from here), iOS (exported as a framework), and Android (consumed by the
// thin :sample:androidApp application module — AGP 9 does not allow the Android *application*
// plugin in a KMP module, only the library plugin).
//
// The shared code installs Securai once; each platform only supplies its Ktor engine, so
// there is no expect/actual.

kotlin {
    jvm("desktop") {
        compilerOptions { jvmTarget = JvmTarget.JVM_11 }
    }
    androidLibrary {
        namespace = "io.github.yunusemrehalil.securai.sample"
        compileSdk =
            libs.versions.android.compileSdk
                .get()
                .toInt()
        // Compose Multiplatform requires minSdk 23; the securai libraries themselves
        // support 21 — this floor applies to the sample app only.
        minSdk = 23
        compilerOptions { jvmTarget = JvmTarget.JVM_11 }
    }
    // Compose Multiplatform publishes only the Apple-silicon iOS targets (device + simulator),
    // not the deprecated iosX64 Intel simulator, so the sample targets these two.
    listOf(iosArm64(), iosSimulatorArm64()).forEach { iosTarget ->
        // Export the shared Compose UI as a static framework for the Xcode sample app.
        iosTarget.binaries.framework {
            baseName = "SampleApp"
            isStatic = true
        }
    }

    sourceSets {
        commonMain.dependencies {
            api(project(":securai-ktor"))
            api(compose.runtime)
            api(compose.foundation)
            api(compose.material3)
            api(compose.ui)
            implementation(libs.kotlinx.coroutines.core)
        }
        val desktopMain by getting
        desktopMain.dependencies {
            implementation(compose.desktop.currentOs)
            implementation(libs.ktor.client.okhttp)
        }
        iosMain.dependencies {
            implementation(libs.ktor.client.darwin)
        }
    }
}

compose.desktop {
    application {
        mainClass = "io.github.yunusemrehalil.securai.sample.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
            packageName = "SecuraiDemo"
            packageVersion = "1.0.0"
        }
    }
}
