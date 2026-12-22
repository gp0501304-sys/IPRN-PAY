plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.gms.google-services")
}

val releaseKeystorePath = System.getenv("IPRN_KEYSTORE_FILE")
val releaseKeystorePassword = System.getenv("IPRN_KEYSTORE_PASSWORD")
val releaseKeyAlias = System.getenv("IPRN_KEY_ALIAS")
val releaseKeyPassword = System.getenv("IPRN_KEY_PASSWORD")

android {
    namespace = "com.iprnpay.app"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.iprnpay.app"
        minSdk = 29
        targetSdk = 35
        versionCode = 18
        versionName = "2.7"
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64")
        }
    }

    signingConfigs {
        create("release") {
            storeFile = file(requireNotNull(releaseKeystorePath) {
                "IPRN_KEYSTORE_FILE environment variable is required"
            })
            storePassword = requireNotNull(releaseKeystorePassword) {
                "IPRN_KEYSTORE_PASSWORD environment variable is required"
            }
            keyAlias = requireNotNull(releaseKeyAlias) {
                "IPRN_KEY_ALIAS environment variable is required"
            }
            keyPassword = requireNotNull(releaseKeyPassword) {
                "IPRN_KEY_PASSWORD environment variable is required"
            }
        }
    }

    buildTypes {
        getByName("release") {
            signingConfig = signingConfigs.getByName("release")
            // Shrink unused bytecode and resources in the distributable release APK.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.mediarouter:mediarouter:1.7.0")
    implementation("androidx.browser:browser:1.8.0")
    implementation("androidx.webkit:webkit:1.15.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")


    // Firebase BoM 35.0.0 includes the October 2026 protobuf/gRPC dependency alignment.
    // Keep Auth and Firestore on the BoM so Firebase's runtime dependencies stay consistent.
    implementation(platform("com.google.firebase:firebase-bom:35.0.0"))
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-firestore")
    implementation("com.google.firebase:firebase-functions")

    debugImplementation("androidx.compose.ui:ui-tooling")
}
