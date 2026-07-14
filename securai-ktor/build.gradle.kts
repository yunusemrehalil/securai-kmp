import com.vanniktech.maven.publish.JavadocJar
import com.vanniktech.maven.publish.KotlinMultiplatform
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.vanniktech.mavenPublish)
    alias(libs.plugins.ktlint)
    alias(libs.plugins.dokka)
}

group = "io.github.yunusemrehalil"
// Defaults to the -SNAPSHOT dev version; the release workflow overrides it from the git
// tag with `-PsecuraiVersion=<tag>` (Central Portal rejects -SNAPSHOT artifacts).
version = providers.gradleProperty("securaiVersion").getOrElse("1.0.0-SNAPSHOT")

kotlin {
    explicitApi()

    jvm {
        compilerOptions {
            jvmTarget = JvmTarget.JVM_11
        }
    }
    androidLibrary {
        namespace = "io.github.yunusemrehalil.securai.ktor"
        compileSdk =
            libs.versions.android.compileSdk
                .get()
                .toInt()
        minSdk =
            libs.versions.android.minSdk
                .get()
                .toInt()

        withHostTestBuilder {}

        compilerOptions {
            jvmTarget = JvmTarget.JVM_11
        }
    }
    iosArm64()
    iosSimulatorArm64()
    iosX64()
    linuxX64()

    sourceSets {
        commonMain.dependencies {
            api(project(":securai-core"))
            // api, not implementation: the plugin's public API exposes Ktor types
            // (HttpStatusCode, Headers, Url), and every consumer is a Ktor client user.
            api(libs.ktor.client.core)
        }

        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.ktor.client.mock)
            implementation(libs.kotlinx.coroutines.test)
        }

        jvmTest.dependencies {
            implementation(libs.ktor.client.content.negotiation)
            implementation(libs.ktor.serialization.kotlinx.json)
        }
    }
}

dokka {
    moduleName.set("Securai Ktor")
    dokkaSourceSets.configureEach {
        // Link every documented declaration back to its source on GitHub.
        val moduleDir = projectDir.relativeTo(rootDir).invariantSeparatorsPath
        sourceLink {
            localDirectory.set(projectDir.resolve("src"))
            remoteUrl("https://github.com/yunusemrehalil/securai-kmp/tree/main/$moduleDir/src")
            remoteLineSuffix.set("#L")
        }
    }
}

// End-to-end smoke test: runs the plugin with the real embedded model over a call-counting
// MockEngine and asserts a <script> POST is blocked (403) with zero network I/O.
val jvmTestCompilation = kotlin.jvm().compilations.getByName("test")
tasks.register<JavaExec>("jvmSmoke") {
    group = "verification"
    description = "Posts a <script> payload and verifies it is blocked with 403 and no network I/O."
    dependsOn(jvmTestCompilation.compileTaskProvider)
    classpath(jvmTestCompilation.output.allOutputs, jvmTestCompilation.runtimeDependencyFiles)
    mainClass.set("io.github.yunusemrehalil.securai.ktor.SmokeMainKt")
}

mavenPublishing {
    // Ship the real API docs as the -javadoc.jar: jar the module's Dokka HTML instead of the
    // empty stub vanniktech produces by default. (DGP v2 task: dokkaGeneratePublicationHtml.)
    configure(
        KotlinMultiplatform(
            javadocJar = JavadocJar.Dokka("dokkaGeneratePublicationHtml"),
            sourcesJar = true,
        ),
    )

    publishToMavenCentral(automaticRelease = true)

    signAllPublications()

    coordinates(group.toString(), "securai-ktor", version.toString())

    pom {
        name = "Securai Ktor"
        description =
            "Ktor client plugin that inspects outgoing requests with the Securai on-device ML XSS detection engine."
        inceptionYear = "2026"
        url = "https://github.com/yunusemrehalil/securai-kmp"
        licenses {
            license {
                name = "The Apache License, Version 2.0"
                url = "https://www.apache.org/licenses/LICENSE-2.0.txt"
                distribution = "repo"
            }
        }
        developers {
            developer {
                id = "yunusemrehalil"
                name = "Yunus Emre Halil"
                url = "https://github.com/yunusemrehalil"
            }
        }
        scm {
            url = "https://github.com/yunusemrehalil/securai-kmp"
            connection = "scm:git:git://github.com/yunusemrehalil/securai-kmp.git"
            developerConnection = "scm:git:ssh://git@github.com/yunusemrehalil/securai-kmp.git"
        }
    }
}
