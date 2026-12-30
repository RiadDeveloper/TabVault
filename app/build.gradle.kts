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
        versionCode = 4
        versionName = "1.0.1"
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
}
