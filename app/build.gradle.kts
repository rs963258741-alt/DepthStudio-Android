plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// Build number: CI sets APP_BUILD_NUMBER (GITHUB_RUN_NUMBER + 100). Local builds use 1.
val appBuildNumber = System.getenv("APP_BUILD_NUMBER")?.toIntOrNull() ?: 1

// Release signing: a real key from GitHub Secrets when present (see CLAUDE.md),
// otherwise the committed preview key so every CI build can install over the last one.
val releaseKeystore = System.getenv("ANDROID_KEYSTORE_PATH")?.takeIf { file(it).exists() }

android {
    namespace = "com.bananaflow.depthstudio"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.bananaflow.depthstudio"
        minSdk = 26
        targetSdk = 36
        // The only place the user-visible version is maintained.
        versionName = "1.10.0"
        versionCode = appBuildNumber
    }

    signingConfigs {
        create("preview") {
            storeFile = file("preview.keystore")
            storePassword = "depthstudio"
            keyAlias = "preview"
            keyPassword = "depthstudio"
        }
        if (releaseKeystore != null) {
            create("upload") {
                storeFile = file(releaseKeystore)
                storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("ANDROID_KEY_ALIAS")
                keyPassword = System.getenv("ANDROID_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            // Not shrunk: R8 could remove code the video libraries reach by reflection, and the
            // APK is installed directly (size matters little).
            isMinifyEnabled = false
            isShrinkResources = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName(if (releaseKeystore != null) "upload" else "preview")
        }
        debug {
            signingConfig = signingConfigs.getByName("preview")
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
    lint {
        // Media3 marks most of its API @UnstableApi; the app opts in where it uses it.
        disable += "UnsafeOptInUsageError"
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(project(":core"))
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    // Video: ExoPlayer for the preview, Transformer + effects for the export (HUD overlay).
    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-ui:1.4.1")
    implementation("androidx.media3:media3-transformer:1.4.1")
    implementation("androidx.media3:media3-effect:1.4.1")
    implementation("androidx.media3:media3-common:1.4.1")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation("junit:junit:4.13.2")
}
