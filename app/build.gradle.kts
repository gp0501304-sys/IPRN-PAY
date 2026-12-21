plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.gms.google-services")
}

val releaseKeystorePath = System.getenv("IPRN_KEYSTORE_FILE")
val releaseKeystorePassword = System.getenv("IPRN_KEYSTORE_PASSWORD")
val releaseKeyAlias = System.getenv("IPRN_KEY_ALIAS")
val releaseKeyPassword = System.getenv("IPRN_KEY_PASSWORD")

android {
    namespace = "com.iprnpay.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.iprnpay.app"
        minSdk = 23
        targetSdk = 35
        versionCode = 7
        versionName = "1.6"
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
            isMinifyEnabled = false
        }
    }

    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")

    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-firestore")
    implementation("com.google.firebase:firebase-functions")
    implementation("com.google.firebase:firebase-database")

    debugImplementation("androidx.compose.ui:ui-tooling")
}
