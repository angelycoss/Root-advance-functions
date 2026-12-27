import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val ver = Properties().apply { file("../version.properties").inputStream().use { load(it) } }

android {
    namespace = "com.claude.rootcam"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.claude.rootcam"
        minSdk = 26
        targetSdk = 34
        versionCode = ver.getProperty("versionCode").trim().toInt()
        versionName = ver.getProperty("versionName").trim()
    }

    // Clave PUBLICA a proposito, igual que en Root-tem: el keystore y su contraseña
    // están en el repositorio (keystore/rootcam-public.jks, contraseña "rootcam-public",
    // alias "rootcam-public"). Así todas las versiones llevan siempre la misma firma
    // y se actualizan sin desinstalar.
    signingConfigs {
        create("release") {
            storeFile = rootProject.file("keystore/rootcam-public.jks")
            storePassword = "rootcam-public"
            keyAlias = "rootcam-public"
            keyPassword = "rootcam-public"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { buildConfig = true }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-ktx:1.9.3")
}
