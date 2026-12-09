plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jlleitschuh.gradle.ktlint")
    id("io.gitlab.arturbosch.detekt")
}

android {
    namespace = "dev.quiet.phone"
    compileSdk = 35

    defaultConfig {
        applicationId = "dev.quiet.phone"
        minSdk = 26
        targetSdk = 35
        // A release passes its own number and name: -PversionCode=7 -PversionName=0.2
        versionCode = (findProperty("versionCode") as String?)?.toInt() ?: 1
        versionName = (findProperty("versionName") as String?) ?: "dev"
    }

    // Releases are signed with one fixed key, so a new version installs over
    // the old one. The Release workflow hands the keystore over in these two
    // environment variables. Without them (a build on your own machine) the
    // release build is signed with the debug key instead.
    val keystore: String? = System.getenv("QUIET_KEYSTORE")
    signingConfigs {
        if (keystore != null) {
            create("release") {
                storeFile = file(keystore)
                storePassword = System.getenv("QUIET_KEYSTORE_PASSWORD")
                keyAlias = "quiet"
                keyPassword = System.getenv("QUIET_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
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

// detekt: more checks, among them that every `if` has braces. See config/detekt.yml.
detekt {
    buildUponDefaultConfig = true
    config.setFrom(rootProject.file("config/detekt.yml"))
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
