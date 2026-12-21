plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Optional release signing. Provide these env vars (the release workflow does) to sign with your own key;
// otherwise the release build falls back to the debug key so the APK is still installable.
val ksFile: String? = System.getenv("KEYSTORE_FILE")

android {
    namespace = "com.apex.island"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.apex.island"
        minSdk = 26
        targetSdk = 34
        versionCode = 6
        versionName = "2.3.1"
    }

    signingConfigs {
        if (ksFile != null && file(ksFile).exists()) {
            create("release") {
                storeFile = file(ksFile)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    lint { abortOnError = false }
}

dependencies {
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.dynamicanimation:dynamicanimation:1.0.0")
}
