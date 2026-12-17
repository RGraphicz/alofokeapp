plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.alofoke.incognito"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.alofoke.incognito"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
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
    // Si 1.9.0 no resuelve, usa "1.9.0-alpha02"
    implementation("androidx.browser:browser:1.9.0")
    implementation("androidx.core:core-ktx:1.15.0")
}
