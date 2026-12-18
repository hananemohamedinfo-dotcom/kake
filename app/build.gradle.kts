import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val keystoreProperties = Properties()
val keystorePropertiesFile = rootProject.file("keystore.properties")
val hasReleaseKeystore = if (keystorePropertiesFile.exists()) {
    keystorePropertiesFile.readText(Charsets.UTF_8).removePrefix("\uFEFF").reader().use { reader ->
        keystoreProperties.load(reader)
    }
    val storeFilePath = keystoreProperties.getProperty("storeFile")?.trim().orEmpty()
    storeFilePath.isNotEmpty() &&
        rootProject.file(storeFilePath).exists() &&
        !keystoreProperties.getProperty("storePassword").isNullOrBlank() &&
        !keystoreProperties.getProperty("keyAlias").isNullOrBlank() &&
        !keystoreProperties.getProperty("keyPassword").isNullOrBlank()
} else {
    false
}

val googleServicesFile = file("google-services.json")
val googleServicesContent = if (googleServicesFile.exists()) googleServicesFile.readText() else ""
val hasMatchingGoogleServices =
    googleServicesContent.contains("\"package_name\": \"com.kakeatelier.bridges\"") ||
        googleServicesContent.contains("\"package_name\": \"com.kakeatelier.bridges.debug\"")

android {
    namespace = "com.kakeatelier.bridges"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.kakeatelier.bridges"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    androidResources {
        localeFilters += listOf("en", "de", "fr", "ja", "es", "ar")
    }

    signingConfigs {
        if (hasReleaseKeystore) {
            create("release") {
                storeFile = rootProject.file(keystoreProperties.getProperty("storeFile").trim())
                storePassword = keystoreProperties.getProperty("storePassword").trim()
                keyAlias = keystoreProperties.getProperty("keyAlias").trim()
                keyPassword = keystoreProperties.getProperty("keyPassword").trim()
            }
        }
    }

    buildTypes {
        debug {
            isDebuggable = true
            isMinifyEnabled = false
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isDebuggable = false
            isMinifyEnabled = true
            isShrinkResources = true
            if (hasReleaseKeystore) {
                signingConfig = signingConfigs.getByName("release")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    buildFeatures {
        buildConfig = true
        viewBinding = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        abortOnError = false
        warningsAsErrors = false
        checkReleaseBuilds = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation("com.google.android.material:material:1.13.0")
    implementation("androidx.constraintlayout:constraintlayout:2.2.1")
    implementation("androidx.recyclerview:recyclerview:1.2.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3")

    // Zero-cost monetization & GDPR/CCPA consent (Google Play policy compliant)
    implementation("com.google.android.gms:play-services-ads:23.6.0")
    implementation("com.google.android.ump:user-messaging-platform:3.1.0")

    // Firebase Remote Config (full AdMob live control) & Analytics — safe offline/no-config fallback
    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-config")
    implementation("com.google.firebase:firebase-analytics")

    testImplementation("junit:junit:4.13.2")
}

// Automatically activate Firebase Google Services when app/google-services.json matches com.kakeatelier.bridges
if (hasMatchingGoogleServices) {
    apply(plugin = "com.google.gms.google-services")
    tasks.matching { it.name == "processDebugGoogleServices" }.configureEach {
        enabled = googleServicesContent.contains("\"package_name\": \"com.kakeatelier.bridges.debug\"")
    }
}
