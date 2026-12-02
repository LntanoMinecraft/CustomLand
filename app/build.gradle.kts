import java.io.File
import java.security.KeyStore
import java.security.cert.X509Certificate
import java.util.Base64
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

    val dotEnvValues = linkedMapOf<String, String>()
    listOf(
        rootProject.file(".env"),
        project.file(".env")
    ).filter { it.isFile }.forEach { envFile ->
        envFile.readLines(Charsets.UTF_8).forEach { rawLine ->
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#")) return@forEach
            val normalized = trimmed.removePrefix("export ").trim()
            val sepIdx = normalized.indexOf('=')
            if (sepIdx <= 0) return@forEach
            val k = normalized.substring(0, sepIdx).trim()
            var v = normalized.substring(sepIdx + 1).trim()
            if (v.length >= 2 && ((v.startsWith("\"") && v.endsWith("\"")) || (v.startsWith("'") && v.endsWith("'")))) {
                v = v.substring(1, v.length - 1)
            }
            if (k.isNotEmpty() && v.isNotEmpty() && k !in dotEnvValues) {
                dotEnvValues[k] = v
            }
        }
    }

    val keystoreProps = Properties().apply {
        listOf(
            rootProject.file("keystore.properties"),
            rootProject.file("signing.properties"),
            project.file("keystore.properties")
        ).firstOrNull { it.isFile }?.inputStream()?.use { load(it) }
    }

    fun isUsableSecret(value: String?): Boolean {
        val trimmed = value?.trim() ?: return false
        if (trimmed.isEmpty()) return false
        val upper = trimmed.uppercase()
        if (upper.startsWith("YOUR_") && upper.endsWith("_HERE")) return false
        if (upper.endsWith("_DEFAULT_VALUE")) return false
        return true
    }

    fun resolveSigningValue(vararg keys: String): String? {
        for (key in keys) {
            System.getenv(key)?.takeIf(::isUsableSecret)?.let { return it.trim() }
            (project.findProperty(key) as? String)?.takeIf(::isUsableSecret)?.let { return it.trim() }
            dotEnvValues[key]?.takeIf(::isUsableSecret)?.let { return it.trim() }
            keystoreProps.getProperty(key)?.takeIf(::isUsableSecret)?.let { return it.trim() }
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

    fun decodeBase64Keystore(base64Content: String?): File? {
        val raw = base64Content?.trim()?.takeIf(::isUsableSecret) ?: return null
        return try {
            val normalized = raw.replace("\\n", "\n").replace("\\r", "")
            val decodedBytes = Base64.getMimeDecoder().decode(normalized)
            if (decodedBytes.size < 128) return null
            val outFile = layout.buildDirectory.file("tmp/signing/release.keystore").get().asFile
            outFile.parentFile?.mkdirs()
            if (!outFile.isFile || !outFile.readBytes().contentEquals(decodedBytes)) {
                outFile.writeBytes(decodedBytes)
            }
            outFile.canonicalFile
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    fun verifySigningProfile(
        storeFile: File?,
        storePassword: String?,
        preferredAlias: String?,
        preferredKeyPassword: String?
    ): Map<String, Any>? {
        if (storeFile == null || !storeFile.isFile) return null
        if (storeFile.name.equals("debug.keystore", ignoreCase = true)) return null
        if (storePassword.isNullOrBlank()) return null

        return try {
            val ks = KeyStore.getInstance(storeFile, storePassword.toCharArray())
            val availableAliases = ks.aliases().toList().filter {
                ks.isKeyEntry(it) && !it.equals("androiddebugkey", ignoreCase = true)
            }
            val alias = preferredAlias?.takeIf {
                !it.equals("androiddebugkey", ignoreCase = true) && ks.isKeyEntry(it)
            } ?: availableAliases.firstOrNull() ?: return null

            val cert = ks.getCertificate(alias) as? X509Certificate
            if (cert?.subjectX500Principal?.name?.contains("CN=Android Debug", ignoreCase = true) == true) {
                return null
            }

            val keyPassCandidates = listOfNotNull(preferredKeyPassword, storePassword).distinct()
            val matchedKeyPass = keyPassCandidates.firstOrNull { candidate ->
                try {
                    ks.getKey(alias, candidate.toCharArray()) != null
                } catch (_: Exception) {
                    false
                }
            } ?: return null

            mapOf(
                "storeFile" to storeFile.canonicalFile,
                "storePassword" to storePassword,
                "keyAlias" to alias,
                "keyPassword" to matchedKeyPass
            )
        } catch (_: Exception) {
            null
        }
    }

    // Resolve self-consistent signing profiles in strict priority order so keys/passwords never cross-pair:
    // 1. User / GitHub Actions SIGNING_* profile (consistent across AI Studio Secrets & GitHub CI)
    val signingProfile1 = run {
        val file = resolveExistingFile(resolveSigningValue("SIGNING_STORE_FILE"))
            ?: decodeBase64Keystore(resolveSigningValue("SIGNING_KEY_BASE64", "SIGNING_STORE_BASE64"))
        verifySigningProfile(
            storeFile = file,
            storePassword = resolveSigningValue("SIGNING_STORE_PASSWORD"),
            preferredAlias = resolveSigningValue("SIGNING_KEY_ALIAS"),
            preferredKeyPassword = resolveSigningValue("SIGNING_KEY_PASSWORD")
        )
    }

    // 2. AI Studio Play Publisher injected upload keystore profile (KEYSTORE_PATH / STORE_PASSWORD / KEY_PASSWORD)
    val signingProfile2 = signingProfile1 ?: run {
        val file = resolveExistingFile(resolveSigningValue("KEYSTORE_PATH", "KEYSTORE_FILE"))
            ?: decodeBase64Keystore(resolveSigningValue("KEYSTORE_BASE64"))
        verifySigningProfile(
            storeFile = file,
            storePassword = resolveSigningValue("STORE_PASSWORD", "KEYSTORE_PASSWORD"),
            preferredAlias = resolveSigningValue("KEY_ALIAS", "STORE_ALIAS"),
            preferredKeyPassword = resolveSigningValue("KEY_PASSWORD", "STORE_PASSWORD")
        )
    }

    // 3. Standard AGP android.injected.signing.* profile
    val signingProfile3 = signingProfile2 ?: verifySigningProfile(
        storeFile = resolveExistingFile(resolveSigningValue("android.injected.signing.store.file")),
        storePassword = resolveSigningValue("android.injected.signing.store.password"),
        preferredAlias = resolveSigningValue("android.injected.signing.key.alias"),
        preferredKeyPassword = resolveSigningValue("android.injected.signing.key.password")
    )

    // 4. Generic RELEASE_* / UPLOAD_* / local keystore.properties fallback profile
    val verifiedReleaseSigning = signingProfile3 ?: run {
        val file = listOfNotNull(
            resolveExistingFile(
                resolveSigningValue(
                    "RELEASE_STORE_FILE",
                    "RELEASE_KEYSTORE_FILE",
                    "RELEASE_KEYSTORE_PATH",
                    "ANDROID_KEYSTORE_FILE",
                    "ANDROID_KEYSTORE_PATH",
                    "UPLOAD_STORE_FILE",
                    "MYAPP_UPLOAD_STORE_FILE",
                    "storeFile"
                )
            ),
            decodeBase64Keystore(
                resolveSigningValue(
                    "RELEASE_KEYSTORE_BASE64",
                    "RELEASE_KEY_BASE64",
                    "ANDROID_KEYSTORE_BASE64",
                    "UPLOAD_KEYSTORE_BASE64"
                )
            ),
            rootProject.file("release.keystore"),
            rootProject.file("release.jks"),
            project.file("release.keystore"),
            project.file("release.jks"),
            rootProject.file("upload-keystore.jks")
        ).firstOrNull { it.isFile && !it.name.equals("debug.keystore", ignoreCase = true) }

        verifySigningProfile(
            storeFile = file,
            storePassword = resolveSigningValue(
                "RELEASE_STORE_PASSWORD",
                "RELEASE_KEYSTORE_PASSWORD",
                "ANDROID_KEYSTORE_PASSWORD",
                "UPLOAD_STORE_PASSWORD",
                "MYAPP_UPLOAD_STORE_PASSWORD",
                "storePassword"
            ),
            preferredAlias = resolveSigningValue(
                "RELEASE_KEY_ALIAS",
                "ANDROID_KEY_ALIAS",
                "UPLOAD_KEY_ALIAS",
                "MYAPP_UPLOAD_KEY_ALIAS",
                "keyAlias"
            ),
            preferredKeyPassword = resolveSigningValue(
                "RELEASE_KEY_PASSWORD",
                "ANDROID_KEY_PASSWORD",
                "UPLOAD_KEY_PASSWORD",
                "MYAPP_UPLOAD_KEY_PASSWORD",
                "keyPassword"
            )
        )
    }

    val hasReleaseSigning = verifiedReleaseSigning != null

    signingConfigs {
        if (verifiedReleaseSigning != null) {
            create("release") {
                storeFile = verifiedReleaseSigning["storeFile"] as File
                storePassword = verifiedReleaseSigning["storePassword"] as String
                keyAlias = verifiedReleaseSigning["keyAlias"] as String
                keyPassword = verifiedReleaseSigning["keyPassword"] as String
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
    implementation(libs.androidx.compose.material.icons.core)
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
