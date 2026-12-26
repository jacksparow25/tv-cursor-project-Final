plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.tvcursor"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.tvcursor"
        minSdk = 24
        targetSdk = 34
        versionCode = 28
        versionName = "3.16"
        // filled in by the GitHub Actions build; used by the in-app updater
        buildConfigField("String", "UPDATE_REPO", "\"" + (System.getenv("GITHUB_REPOSITORY") ?: "") + "\"")
        buildConfigField("int", "BUILD_NUM", (System.getenv("GITHUB_RUN_NUMBER") ?: "0"))
    }

    buildFeatures {
        buildConfig = true
    }

    // Fixed signing key: every build is signed the same way, so new versions
    // install over the old one and keep your settings.
    val keystoreFile = file("tvcursor.keystore")
    if (keystoreFile.exists()) {
        signingConfigs {
            create("tvcursor") {
                storeFile = keystoreFile
                storePassword = "android"
                keyAlias = "tvcursor"
                keyPassword = "android"
            }
        }
        buildTypes {
            getByName("debug") {
                signingConfig = signingConfigs.getByName("tvcursor")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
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
