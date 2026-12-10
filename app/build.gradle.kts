plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// CI keeps one stable signing key in ~/.android/debug.keystore (restored from the Actions
// cache), so successive builds share a signature and install over each other. Without it the
// runner generates a new key per run, which makes every update fail with "App not installed".
val stableKeystore = File(System.getProperty("user.home"), ".android/debug.keystore")

android {
    namespace = "com.terravox.mobcraft"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.terravox.mobcraft"
        minSdk = 26
        targetSdk = 36
        versionCode = 3
        versionName = "1.0.2"
    }

    signingConfigs {
        if (stableKeystore.exists()) {
            create("stable") {
                storeFile = stableKeystore
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
    }

    buildTypes {
        debug {
            // Same key as release: otherwise installing one over the other fails
            if (stableKeystore.exists()) {
                signingConfig = signingConfigs.getByName("stable")
            }
        }
        release {
            isMinifyEnabled = false
            // An unsigned release APK cannot be installed ("App not installed"): sign it too.
            if (stableKeystore.exists()) {
                signingConfig = signingConfigs.getByName("stable")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    lint {
        abortOnError = false
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
