plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "fr.parkguard.securite"
    compileSdk = 35

    defaultConfig {
        applicationId = "fr.parkguard.securite"
        minSdk = 24
        targetSdk = 35
        versionCode = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionName = "1.0." + (System.getenv("GITHUB_RUN_NUMBER") ?: "0")
    }

    // Clé de signature propre à cette application (interne, installée à la main sur les PDA) :
    // toujours la même, pour que chaque nouvelle version s'installe par-dessus l'ancienne.
    signingConfigs {
        create("interne") {
            storeFile = file("securite-cottages.keystore")
            storePassword = "securite-cottages"
            keyAlias = "securite"
            keyPassword = "securite-cottages"
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("interne")
        }
        debug { signingConfig = signingConfigs.getByName("interne") }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
}

dependencies {
    val bom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(bom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    // lecture des codes-barres à l'appareil photo (téléphones sans lecteur intégré)
    implementation("com.google.android.gms:play-services-code-scanner:16.1.0")
}
