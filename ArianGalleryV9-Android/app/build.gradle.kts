plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.arian.gallery"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.arian.gallery"
        minSdk = 26
        targetSdk = 35
        versionCode = 9
        versionName = "9.0"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
