import java.io.File
import java.util.Properties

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

    val keystoreProps = Properties().apply {
        listOf(
            rootProject.file("keystore.properties"),
            rootProject.file("signing.properties"),
            project.file("keystore.properties")
        ).firstOrNull { it.isFile }?.inputStream()?.use { load(it) }
    }

    fun resolveSigningValue(vararg keys: String): String? {
        for (key in keys) {
            System.getenv(key)?.takeIf { it.isNotBlank() }?.let { return it }
            (project.findProperty(key) as? String)?.takeIf { it.isNotBlank() }?.let { return it }
            keystoreProps.getProperty(key)?.takeIf { it.isNotBlank() }?.let { return it }
        }
        return null
    }

    fun resolveExistingFile(path: String?): File? {
        val clean = path?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val direct = File(clean)
        val candidates = if (direct.isAbsolute) {
            listOf(direct)
        } else {
            listOf(rootProject.file(clean), project.file(clean), direct.absoluteFile)
        }
        return candidates.firstOrNull { it.isFile }?.canonicalFile
    }

    val releaseKeystoreFile: File? = listOfNotNull(
        resolveExistingFile(
            resolveSigningValue(
                "SIGNING_STORE_FILE",
                "KEYSTORE_FILE",
                "KEYSTORE_PATH",
                "RELEASE_STORE_FILE",
                "RELEASE_KEYSTORE_FILE",
                "RELEASE_KEYSTORE_PATH",
                "ANDROID_KEYSTORE_FILE",
                "ANDROID_KEYSTORE_PATH",
                "UPLOAD_STORE_FILE",
                "MYAPP_UPLOAD_STORE_FILE",
                "android.injected.signing.store.file",
                "storeFile"
            )
        ),
        rootProject.file("release.keystore"),
        rootProject.file("release.jks"),
        project.file("release.keystore"),
        project.file("release.jks"),
        rootProject.file("upload-keystore.jks")
    ).firstOrNull { it.isFile && !it.name.equals("debug.keystore", ignoreCase = true) }

    val releaseStorePassword = resolveSigningValue(
        "SIGNING_STORE_PASSWORD",
        "KEYSTORE_PASSWORD",
        "RELEASE_STORE_PASSWORD",
        "RELEASE_KEYSTORE_PASSWORD",
        "ANDROID_KEYSTORE_PASSWORD",
        "UPLOAD_STORE_PASSWORD",
        "MYAPP_UPLOAD_STORE_PASSWORD",
        "android.injected.signing.store.password",
        "storePassword"
    )
    val releaseKeyAlias = resolveSigningValue(
        "SIGNING_KEY_ALIAS",
        "KEY_ALIAS",
        "RELEASE_KEY_ALIAS",
        "ANDROID_KEY_ALIAS",
        "UPLOAD_KEY_ALIAS",
        "MYAPP_UPLOAD_KEY_ALIAS",
        "android.injected.signing.key.alias",
        "keyAlias"
    )
    val releaseKeyPassword = resolveSigningValue(
        "SIGNING_KEY_PASSWORD",
        "KEY_PASSWORD",
        "RELEASE_KEY_PASSWORD",
        "ANDROID_KEY_PASSWORD",
        "UPLOAD_KEY_PASSWORD",
        "MYAPP_UPLOAD_KEY_PASSWORD",
        "android.injected.signing.key.password",
        "keyPassword"
    ) ?: releaseStorePassword

    val hasReleaseSigning = releaseKeystoreFile != null &&
        !releaseStorePassword.isNullOrBlank() &&
        !releaseKeyAlias.isNullOrBlank() &&
        !releaseKeyAlias.equals("androiddebugkey", ignoreCase = true) &&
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
            val enableMinification = System.getenv("GITHUB_ACTIONS") == "true" ||
                (project.findProperty("enableReleaseMinify") as? String)?.toBoolean() == true
            isDebuggable = false
            isMinifyEnabled = enableMinification
            isShrinkResources = enableMinification
            signingConfig = if (hasReleaseSigning) {
                signingConfigs.getByName("release")
            } else {
                null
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
