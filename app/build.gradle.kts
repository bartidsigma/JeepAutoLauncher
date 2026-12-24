plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Klucz podpisu przychodzi z GitHub Secrets (workflow ustawia te zmienne).
// Bez nich (np. build lokalny) używamy klucza debugowego.
val ksFile: String? = System.getenv("KEYSTORE_FILE")

android {
    namespace = "pl.barti.jeeplauncher"
    compileSdk = 35

    defaultConfig {
        applicationId = "pl.barti.jeeplauncher"
        minSdk = 29
        targetSdk = 35
        versionCode = 12
        versionName = "1.8.1"
    }

    signingConfigs {
        if (ksFile != null) {
            create("release") {
                storeFile = file(ksFile)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = if (ksFile != null) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
        }
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        buildConfig = true
    }
}
