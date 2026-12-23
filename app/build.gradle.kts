plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "app.kaan"
    // The current AndroidX libraries (Compose 1.13, core 1.20) require compiling against API 37.
    // targetSdk stays at 36: compileSdk only decides which APIs the code may use.
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "app.kaan"
        // 26 is the floor for the APIs used (java.time, VibrationEffect). Older phones such as the
        // 2019 Realme 3 Pro may still run Android 9 or 10.
        minSdk = 26
        targetSdk = 36
        versionCode = 5
        versionName = "0.5.1"
        // Only the instrumented accessibility tests under src/androidTest use this; the shipped app does not.
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // The release key is read from the environment, never from the repository: set KAAN_KEYSTORE_FILE,
    // KAAN_KEYSTORE_PASSWORD, KAAN_KEY_ALIAS and KAAN_KEY_PASSWORD to sign a release. Without them the
    // release build is produced unsigned (it cannot be installed until it is signed).
    val keystoreFile: String? = System.getenv("KAAN_KEYSTORE_FILE")
    signingConfigs {
        if (keystoreFile != null) {
            create("release") {
                storeFile = file(keystoreFile)
                storePassword = System.getenv("KAAN_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KAAN_KEY_ALIAS")
                keyPassword = System.getenv("KAAN_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            // R8 shrinks and optimises the code and drops unused resources: a smaller, faster app on a
            // budget phone. Measure on this build, not on the debug one.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
    }
}

dependencies {
    implementation(project(":domain"))

    val composeBom = platform("androidx.compose:compose-bom:2026.12.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.core:core-ktx:1.20.0")

    // Plain JVM tests (src/test): the palette's contrast and colour-blind distances, the voice-print arithmetic and the theme choice.
    // They need no device. Test-only: none of this is in the release app.
    testImplementation(kotlin("test"))
    testImplementation("junit:junit:4.13.2")

    // Instrumented accessibility tests (src/androidTest). Test-only: none of these is in the release app, and
    // ui-test-manifest only adds the test host activity to the debug build.
    androidTestImplementation(composeBom)
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

// A connected test run installs the debug app and the test app on every device it can see and removes them afterwards,
// which deletes the app's data there. Refuse to start unless one emulator is named, so a bare run can never reach a
// real phone: ANDROID_SERIAL=emulator-5560 ./gradlew :app:connectedDebugAndroidTest
tasks.matching { it.name.startsWith("connected") && it.name.endsWith("AndroidTest") }.configureEach {
    doFirst {
        val serial = System.getenv("ANDROID_SERIAL").orEmpty()
        check(serial.startsWith("emulator-")) {
            "Set ANDROID_SERIAL to one emulator (for example emulator-5560) before running the connected tests. " +
                "Got '${serial}'. Running without it would install on every connected device, including a real phone."
        }
    }
}
