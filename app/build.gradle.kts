plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// Local/PR builds use Android's disposable debug signer. The manual signed
// workflow supplies the persistent private keystore through environment variables.
val modularKeystorePath = providers.environmentVariable("MODULAR_KEYSTORE_PATH").orNull
val modularKeystorePassword = providers.environmentVariable("MODULAR_KEYSTORE_PASSWORD").orNull
if (modularKeystorePath != null) {
    require(!modularKeystorePassword.isNullOrBlank()) { "MODULAR_KEYSTORE_PASSWORD is required" }
    require(file(modularKeystorePath).isFile) { "MODULAR_KEYSTORE_PATH must point to a keystore" }
}

android {
    namespace = "io.github.alexanderwilhelmsenberg.modular"
    compileSdk = 37

    defaultConfig {
        applicationId = "io.github.alexanderwilhelmsenberg.modular"
        minSdk = 29
        targetSdk = 36
        versionCode = 12
        versionName = "0.1.11"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    signingConfigs {
        if (modularKeystorePath != null) {
            create("persistentDebug") {
                storeFile = file(modularKeystorePath)
                storePassword = modularKeystorePassword
                keyAlias = "modular-debug"
                keyPassword = modularKeystorePassword
                storeType = "PKCS12"
            }
            create("persistentRelease") {
                storeFile = file(modularKeystorePath)
                storePassword = modularKeystorePassword
                keyAlias = "modular-release"
                keyPassword = modularKeystorePassword
                storeType = "PKCS12"
            }
        }
    }

    buildTypes {
        getByName("debug") {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            if (modularKeystorePath != null) signingConfig = signingConfigs.getByName("persistentDebug")
        }
        getByName("release") {
            if (modularKeystorePath != null) signingConfig = signingConfigs.getByName("persistentRelease")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(project(":module-api"))
    implementation(project(":module-home-features"))

    implementation("androidx.core:core-ktx:1.19.0")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.11.0")
    implementation("androidx.window:window:1.5.0")
    implementation("androidx.datastore:datastore-preferences:1.2.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")

    val composeBom = platform("androidx.compose:compose-bom:2026.09.00")
    implementation(composeBom)
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")

    androidTestImplementation("androidx.test:core-ktx:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
    androidTestImplementation(composeBom)
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
