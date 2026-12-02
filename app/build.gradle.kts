import java.io.File

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.lntano.customland"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.lntano.customland"
        minSdk = 30
        targetSdk = 36
        versionCode = 7
        versionName = "2.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    val releaseKeystoreFile: File? = listOfNotNull(
        System.getenv("SIGNING_STORE_FILE")?.takeIf { it.isNotBlank() }?.let(::File),
        System.getenv("KEYSTORE_PATH")?.takeIf { it.isNotBlank() }?.let(::File),
        System.getenv("RELEASE_STORE_FILE")?.takeIf { it.isNotBlank() }?.let(::File),
        (project.findProperty("RELEASE_STORE_FILE") as? String)?.takeIf { it.isNotBlank() }?.let(::File),
        rootProject.file("release.jks"),
        rootProject.file("release.keystore")
    ).firstOrNull { it.isFile }

    val releaseStorePassword = System.getenv("SIGNING_STORE_PASSWORD")
        ?: System.getenv("KEYSTORE_PASSWORD")
        ?: System.getenv("RELEASE_STORE_PASSWORD")
        ?: (project.findProperty("RELEASE_STORE_PASSWORD") as? String)
    val releaseKeyAlias = System.getenv("SIGNING_KEY_ALIAS")
        ?: System.getenv("KEY_ALIAS")
        ?: System.getenv("RELEASE_KEY_ALIAS")
        ?: (project.findProperty("RELEASE_KEY_ALIAS") as? String)
    val releaseKeyPassword = System.getenv("SIGNING_KEY_PASSWORD")
        ?: System.getenv("KEY_PASSWORD")
        ?: System.getenv("RELEASE_KEY_PASSWORD")
        ?: (project.findProperty("RELEASE_KEY_PASSWORD") as? String)

    val hasReleaseSigning = releaseKeystoreFile != null &&
        !releaseStorePassword.isNullOrBlank() &&
        !releaseKeyAlias.isNullOrBlank() &&
        !releaseKeyPassword.isNullOrBlank()

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = releaseKeystoreFile
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("debug")
            ndk {
                abiFilters += listOf("arm64-v8a", "x86_64")
            }
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = when {
                hasReleaseSigning -> signingConfigs.getByName("release")
                System.getenv("GITHUB_ACTIONS") != "true" -> signingConfigs.getByName("debug")
                else -> null
            }
            ndk {
                abiFilters += listOf("arm64-v8a")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)

    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.okhttp)
    implementation(libs.mlkit.text.recognition.chinese)
    implementation(libs.libsu.core)
    implementation(libs.coil.compose)

    testImplementation(libs.junit)
}

// GitHub Actions dual-track version decoupling: keep defaultConfig static for AI Studio preview.
if (System.getenv("GITHUB_ACTIONS") == "true") {
    val runNumber = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
    val ciVersionCode = 10 + runNumber
    val releaseVersion = System.getenv("RELEASE_VERSION")?.removePrefix("v")?.takeIf { it.isNotBlank() }
    val shortSha = System.getenv("GITHUB_SHA")?.take(7).orEmpty()

    androidComponents {
        onVariants { variant ->
            val resolvedName = releaseVersion ?: if (shortSha.isNotEmpty()) "dev-$shortSha" else "2.0.0-dev"
            variant.outputs.forEach { output ->
                output.versionCode.set(ciVersionCode)
                output.versionName.set(resolvedName)
            }
        }
    }
}
