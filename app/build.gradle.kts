import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt.android)
}

// Release signing credentials live in the gitignored keystore.properties (repo root), never in
// this file. Keeps assembleDebug/testDebugUnitTest working with no keystore present at all —
// only assembleRelease/bundleRelease need it.
val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties().apply {
    if (keystorePropertiesFile.exists()) {
        keystorePropertiesFile.inputStream().use { load(it) }
    }
}

android {
    namespace = "at.designer2k2.nearscan"
    // 37.1: Compose 1.13 requires it. targetSdk stays at the major release.
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "at.designer2k2.nearscan"
        minSdk = 26
        targetSdk = 37
        versionCode = 5
        versionName = "0.1.4"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    signingConfigs {
        if (keystorePropertiesFile.exists()) {
            create("release") {
                storeFile = rootProject.file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (keystorePropertiesFile.exists()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    lint {
        // Existing findings are recorded in lint-baseline.xml; CI fails only on NEW issues.
        // Regenerate after intentionally clearing items: ./gradlew updateLintBaseline
        baseline = file("lint-baseline.xml")
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
        jniLibs {
            // DataStore ships this for MultiProcessDataStoreFactory only, built with a 2019 NDK
            // (clang 8) that Play Console flags as a 16 KB-page-size crash risk — even in 1.3.0-rc01
            // it's still NDK r27. NearScan only uses single-process preferencesDataStore, whose
            // code path never loads it (only NativeSharedCounter via MultiProcessCoordinator does).
            // Drop this exclude if multi-process DataStore is ever adopted.
            excludes += "**/libdatastore_shared_counter.so"
        }
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    // AGP embeds an encrypted dependency-metadata block (readable only by Google) in the APK
    // signing block. F-Droid's scanner flags it, so keep it out of APKs; the Play bundle keeps
    // it for Play Console's SDK advisories.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = true
    }
}

// Must match compileOptions above. AGP 9 only derives Kotlin's jvmTarget from compileOptions in
// its built-in Kotlin mode, which gradle.properties opts out of (android.builtInKotlin=false), so
// without this Kotlin targets whatever JDK runs the build — JDK 21 (e.g. F-Droid's build server)
// then fails with "Inconsistent JVM-target compatibility ... (17) and (21)".
kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)

    // Hilt
    implementation(libs.hilt.android)
    implementation(libs.hilt.navigation.compose)
    ksp(libs.hilt.compiler)

    // Room
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    // DataStore
    implementation(libs.datastore.preferences)

    // Coroutines
    implementation(libs.kotlinx.coroutines.android)

    // MQTT
    implementation("org.eclipse.paho:org.eclipse.paho.client.mqttv3:1.2.5")

    // Unit testing
    testImplementation(libs.junit4)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
}
