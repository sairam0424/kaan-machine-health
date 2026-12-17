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
// Laptop tools that analyse the raw recordings the phone saves (field results, threshold calibration).
include(":tools")
// The Android app.
include(":app")
