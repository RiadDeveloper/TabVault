plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.riaddeveloper.isolatedbrowser"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.riaddeveloper.isolatedbrowser"
        minSdk = 24
        targetSdk = 35
        versionCode = 11
        versionName = "1.0.7"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    // Multi-profile WebView: each tab gets its own cookie/storage profile.
    implementation("androidx.webkit:webkit:1.14.0")
    // Lightweight QR code matrix generator for URL sharing.
    implementation("com.google.zxing:core:3.5.3")
}
