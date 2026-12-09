plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jlleitschuh.gradle.ktlint")
}

android {
    namespace = "dev.quiet.phone"
    compileSdk = 35

    defaultConfig {
        applicationId = "dev.quiet.phone"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1"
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

    // Android Lint: mistakes specific to Android. Errors fail the build.
    lint {
        abortOnError = true
        // The interface text lives in the code on purpose: one language, few strings.
        disable += setOf("SetTextI18n", "HardcodedText")
    }
}

// ktlint: Kotlin style. `gradle ktlintCheck` reports, `gradle ktlintFormat` fixes.
ktlint {
    version.set("1.5.0")
    android.set(true)
}
