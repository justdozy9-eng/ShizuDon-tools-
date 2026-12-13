plugins {
    id("com.android.application")
}

android {
    namespace = "id.shizukunext.toolkit"
    compileSdk = 34

    defaultConfig {
        applicationId = "id.shizukunext.toolkit"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0.0-liquid-glass"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.webkit:webkit:1.11.0")
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
}
