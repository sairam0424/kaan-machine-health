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
            // The model runtime and the libraries it brings carry native code for several CPU types (the debug APK is
            // 78 MB). The release keeps the two ARM types, so it still installs on 32-bit budget phones. The runtime's own
            // library (liblitertlm_jni.so) exists for 64-bit ARM only (and x86_64 in debug), so on a 32-bit phone the model
            // cannot load and Kaan shows its fixed text. Debug builds keep x86 so the emulator starts.
            ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
    }
}

dependencies {
    implementation(project(":domain"))

    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.core:core-ktx:1.20.0")
    // On-device language model runtime for the optional narrator. 0.21.0 is the newest release (17 Dec 2026); its classes carry
    // Kotlin 2.4 metadata (hence the Kotlin 2.4 plugins at the root) and ship native code for arm64-v8a and x86_64 only.
    implementation("com.google.ai.edge.litertlm:litertlm-android:0.21.0")
}
