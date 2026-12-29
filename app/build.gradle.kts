import java.net.URI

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
        versionCode = 3
        versionName = "1.2"

        val aiRelayBaseUrl = providers.gradleProperty("spatialspec.aiRelayBaseUrl")
            .orElse("")
            .get()
        val escapedAiRelayBaseUrl = aiRelayBaseUrl
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
        buildConfigField("String", "AI_RELAY_BASE_URL", "\"$escapedAiRelayBaseUrl\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk {
            abiFilters.add("arm64-v8a")
            abiFilters.add("x86_64")
        }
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
            val aiFakeRelay = providers.gradleProperty("spatialspec.aiFakeRelay")
                .map { it.toBoolean() }
                .getOrElse(false)
            buildConfigField("boolean", "AI_FAKE_RELAY", aiFakeRelay.toString())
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

// The unit tests read these texts of the repository: when a page changes, they have to run again.
tasks.withType<Test>().configureEach {
    inputs.files(
        rootProject.files("README.md", "PRIVACY.md"),
        rootProject.fileTree("docs") { include("*.md", "evidence/*.json") },
        rootProject.fileTree("contracts"),
        rootProject.fileTree("relay/app") { include("*.py") }
    ).withPropertyName("repositoryTexts").withPathSensitivity(PathSensitivity.RELATIVE)
}

// The signed release may only embed an HTTPS Cloud Run relay URL (or none at all, the default).
// Debug builds may point at the local loopback relay instead; this check runs for release tasks.
tasks.register("validateReleaseAiRelayBaseUrl") {
    doLast {
        val url = providers.gradleProperty("spatialspec.aiRelayBaseUrl").orElse("").get()
        val valid = if (url.isEmpty()) {
            true
        } else {
            runCatching {
                val uri = URI(url)
                val host = uri.host
                uri.scheme == "https" &&
                    uri.userInfo == null &&
                    uri.query == null &&
                    uri.fragment == null &&
                    (uri.path.isNullOrEmpty() || uri.path == "/") &&
                    (uri.port == -1 || uri.port == 443) &&
                    host != null &&
                    host.endsWith(".run.app") &&
                    host.length > ".run.app".length
            }.getOrDefault(false)
        }
        if (!valid) {
            throw GradleException(
                "spatialspec.aiRelayBaseUrl must be empty or an https://<service>.run.app origin (no path/query/fragment/userinfo) for release builds"
            )
        }
    }
}

tasks.configureEach {
    if (name == "preReleaseBuild") {
        dependsOn("validateReleaseAiRelayBaseUrl")
    }
}
