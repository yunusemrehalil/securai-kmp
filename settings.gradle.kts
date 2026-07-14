pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "securai-kmp"
include(":securai-core")
include(":securai-ktor")
include(":benchmarks")
include(":sample")
include(":sample:androidApp")
