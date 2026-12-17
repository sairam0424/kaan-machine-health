rootProject.name = "kaan"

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

// Pure-Kotlin signal-processing core. No Android dependency, so it is unit-tested on a laptop.
include(":core-dsp")
// Machines, baselines, verdicts, explanations and storage. Also pure Kotlin, also tested on a laptop.
include(":domain")
