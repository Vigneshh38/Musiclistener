plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.vignesh.musiclistener"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.vignesh.musiclistener"
        minSdk = 29          // Android 10+: needed to capture app sound for sharing
        targetSdk = 34
        versionCode = (System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1)
        versionName = "1.0." + (System.getenv("GITHUB_RUN_NUMBER") ?: "0")
        if (System.getenv("LARA_PHONE_ONLY") == "true") {
            ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
        }
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        testInstrumentationRunnerArguments["useTestStorageService"] = "true"
    }

    // One fixed key for every build, so new versions install over old ones (no uninstall needed).
    // The key is NOT in this repo: GitHub Actions writes it from the LARA_KEYSTORE_B64 / LARA_KEY_PASSWORD secrets.
    val laraKey = System.getenv("LARA_KEYSTORE_FILE")?.let { file(it) }?.takeIf { it.exists() }
    signingConfigs {
        if (laraKey != null) {
            create("lara") {
                storeFile = laraKey
                storePassword = System.getenv("LARA_KEY_PASSWORD")
                keyAlias = "lara"
                keyPassword = System.getenv("LARA_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            if (laraKey != null) signingConfig = signingConfigs.getByName("lara")
        }
        release {
            isMinifyEnabled = false
            signingConfig = if (laraKey != null) signingConfigs.getByName("lara") else signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
    }
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

dependencies {
    // UI (Jetpack Compose)
    implementation(platform("androidx.compose:compose-bom:2024.09.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.5")

    // Rooms + signaling (Firebase Realtime Database, free plan)
    implementation(platform("com.google.firebase:firebase-bom:33.3.0"))
    implementation("com.google.firebase:firebase-database")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.8.1")

    // Tests
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:rules:1.6.1")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
    androidTestImplementation("androidx.test.services:storage:1.5.0")
    androidTestUtil("androidx.test.services:test-services:1.5.0")
    androidTestImplementation(platform("androidx.compose:compose-bom:2024.09.00"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    // Voice + screen video between phones (WebRTC)
    implementation("io.getstream:stream-webrtc-android:1.3.8")
}
