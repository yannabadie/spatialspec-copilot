plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "com.yannabadie.spatialspeccopilot"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.yannabadie.spatialspeccopilot"
        minSdk = 35
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk { abiFilters.add("arm64-v8a") }
    }

    // Optional jury signing: keystore stays outside the repo and its password is passed at
    // build time from macOS Keychain via env vars; never hardcode secrets in this file.
    val juryKeystorePath = providers.environmentVariable("SPATIALSPEC_KEYSTORE").orNull
    val juryKeystorePass = providers.environmentVariable("SPATIALSPEC_KEYSTORE_PASS").orNull
    val juryKeyAlias = providers.environmentVariable("SPATIALSPEC_KEY_ALIAS").orNull
        ?: "spatialspec-jury"
    signingConfigs {
        if (!juryKeystorePath.isNullOrBlank() && !juryKeystorePass.isNullOrBlank()) {
            create("jury") {
                storeFile = file(juryKeystorePath)
                storePassword = juryKeystorePass
                keyAlias = juryKeyAlias
                keyPassword = juryKeystorePass
                enableV1Signing = false
                enableV2Signing = true
                enableV3Signing = true
                enableV4Signing = true
            }
        }
    }

    buildTypes {
        debug {
            // Debug-only live Gemini relay config; release source set has no HTTP client.
            buildConfigField("String", "GEMINI_API_KEY", "\"\"")
            buildConfigField("String", "GEMINI_ENDPOINT", "\"\"")
        }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("jury")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions {
        jvmTarget = "11"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    androidResources {
        noCompress += listOf("usdz", "usd", "usda", "usdc", "wav", "ogg", "mp3")
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(platform(libs.spatial.bom))
    implementation(libs.spatial.core)
    implementation(libs.spatial.foundation)
    implementation(libs.spatial.ui.platform)
    implementation(libs.spatial.ui.foundation)
    implementation(libs.spatial.ui.design)
    implementation(libs.spatial.ui.sense)
    implementation(libs.spatial.ui.tracking)
    debugImplementation(libs.androidx.ui.tooling)
    implementation(libs.androidx.annotation)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activity.compose)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    debugImplementation(libs.androidx.ui.tooling.preview)
}

configurations.all {
    resolutionStrategy {
        exclude("androidx.compose.ui", "ui")
        exclude("androidx.compose.ui", "ui-graphics")
        exclude("androidx.compose.ui", "ui-text")
        exclude("androidx.compose.foundation", "foundation")
    }
}
