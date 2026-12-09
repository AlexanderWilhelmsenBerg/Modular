plugins { id("com.android.application") }

android {
    namespace = "io.github.alexanderwilhelmsenberg.modular.contacts"
    compileSdk = 37
    defaultConfig {
        applicationId = "io.github.alexanderwilhelmsenberg.modular.contacts"
        minSdk = 29
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation("io.github.alexanderwilhelmsenberg.modular:module-sdk:0.4.2")
}
