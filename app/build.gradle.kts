plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.alofoke.incognito"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.alofoke.incognito"
        minSdk = 26
        targetSdk = 35
        versionCode = 3
        versionName = "3.0"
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

dependencies {
    // Perfiles de WebView: dan cookies y almacenamiento separados a cada cuadro
    implementation("androidx.webkit:webkit:1.12.1")
}
