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
        versionCode = 1
        versionName = "0.2.0"
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildTypes {
        release {
            isMinifyEnabled = false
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
}
