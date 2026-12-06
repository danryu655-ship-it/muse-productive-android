plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.danryu.museproductive"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.danryu.museproductive"
        minSdk = 26
        targetSdk = 35
        versionCode = 2
        versionName = "1.0.1"
    }

    // Release signing: pakai keystore tetap dari secret repo bila ada,
    // kalau belum diisi fallback ke debug signing (JANGAN rilis APK itu
    // sebagai update resmi — tanda tangannya beda dan HP menolak update).
    // Secret: ANDROID_KEYSTORE_BASE64, ANDROID_KEYSTORE_PASSWORD,
    // ANDROID_KEY_PASSWORD, ANDROID_KEY_ALIAS.
    signingConfigs {
        create("release") {
            val ksFile = file("muse-productive-release.keystore")
            if (ksFile.exists()) {
                storeFile = ksFile
                storePassword = project.findProperty("MP_STORE_PASSWORD") as String? ?: ""
                keyAlias = project.findProperty("MP_KEY_ALIAS") as String? ?: ""
                keyPassword = project.findProperty("MP_KEY_PASSWORD") as String? ?: ""
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
        }
        debug {
            applicationIdSuffix = ".debug"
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
        viewBinding = true
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.webkit:webkit:1.12.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.google.code.gson:gson:2.10.1")
}
