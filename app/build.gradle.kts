import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.lineageos.generatebp)
}

/**
 * Release signing: put a keystore.properties file next to settings.gradle.kts (it's not
 * committed) with storeFile, storePassword, keyAlias and keyPassword.
 */
val keystoreProperties = Properties().apply {
    rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use {
        load(it)
    }
}

android {
    namespace = "com.android.rhythm"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.android.rhythm"
        minSdk = 30
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
    }

    signingConfigs {
        if (keystoreProperties.isNotEmpty()) {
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
            signingConfigs.findByName("release")?.let { signingConfig = it }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }

        debug {
            applicationIdSuffix = ".dev"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17

        // NewPipe Extractor needs java.nio on minSdk < 33
        isCoreLibraryDesugaringEnabled = true
    }

    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.runtime)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.service)
    implementation(libs.androidx.media3.database)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.exoplayer.hls)
    implementation(libs.androidx.media3.session)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.palette)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.kotlinx.coroutines.guava)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.newpipe.extractor)
    coreLibraryDesugaring(libs.android.desugar)
}

/**
 * Coil's Compose module is multiplatform and pulls JetBrains' Compose artifacts, which on
 * Android only point to AndroidX Compose. The app uses AndroidX Compose directly, and the
 * ROM build (Soong) has only AndroidX, so leave them out.
 */
configurations.configureEach {
    listOf(
        "org.jetbrains.compose.animation",
        "org.jetbrains.compose.annotation-internal",
        "org.jetbrains.compose.collection-internal",
        "org.jetbrains.compose.components",
        "org.jetbrains.compose.foundation",
        "org.jetbrains.compose.material",
        "org.jetbrains.compose.material3",
        "org.jetbrains.compose.runtime",
        "org.jetbrains.compose.ui",
        "org.jetbrains.androidx.core",
        "org.jetbrains.androidx.lifecycle",
        "org.jetbrains.androidx.savedstate",
    ).forEach { exclude(group = it) }
}

/**
 * ROM build: ./gradlew generateBp downloads the libraries AOSP doesn't have into app/libs
 * and fills the generated sections of app/Android.bp and app/libs/Android.bp.
 */
generateBp {
    targetSdk = android.defaultConfig.targetSdk!!
    minSdk = android.defaultConfig.minSdk!!
    versionCode = android.defaultConfig.versionCode!!
    versionName = android.defaultConfig.versionName!!
    availableInAOSP = { module ->
        when {
            // Media3 comes with the app, like LineageOS's Twelve
            module.group.startsWith("androidx") -> !module.group.startsWith("androidx.media3")
            module.group.startsWith("org.jetbrains") -> true
            module.group == "com.google.errorprone" -> true
            module.group == "com.google.guava" -> true
            else -> false
        }
    }
}

// generateBp has no quirk for the Compose BOM and maps JetBrains Compose to modules AOSP
// doesn't have: drop those from the generated Android.bp files
val generatedBpFiles = listOf(file("Android.bp"), file("libs/Android.bp"))
tasks.named("generateBp") {
    doLast {
        val dropped = setOf(
            "\"androidx.compose_compose-bom\",",
            "\"org.jetbrains.compose.foundation_foundation\",",
        )
        generatedBpFiles.filter { it.exists() }.forEach { bp ->
            bp.writeText(
                bp.readLines().filterNot { it.trim() in dropped }.joinToString("\n", postfix = "\n")
            )
        }
    }
}
