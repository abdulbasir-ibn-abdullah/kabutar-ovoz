// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
import java.io.FileInputStream
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// --- Signing (imzo) ---
// Credentials come ONLY from this repo's own configuration, in this order:
//   1) ./key.properties  (keys: storeFile, storePassword, keyAlias, keyPassword; relative storeFile is resolved
//      against ./app, then ./)
//   2) environment variables: KEYSTORE_FILE, KEYSTORE_PASSWORD, KEY_ALIAS, KEY_PASSWORD
// Debug builds ALWAYS use the machine's debug key unless -PsignDebugWithShared is passed. A RELEASE build without credentials FAILS (never silently
// signed with the debug key) unless -PallowDebugSigning is passed explicitly.
// The service is protected by a certificate allowlist checked per transaction (docs/PROTOCOL.md "Trust list v1");
// the app has its OWN release key, supplied by the maintainer out-of-band (see README, "Signing").
data class KeySource(val storeFile: File, val storePassword: String?, val keyAlias: String?, val keyPassword: String?)

fun loadKeySource(): KeySource? {
    val propsFile = rootProject.file("key.properties")
    // CI must use only the credentials the workflow injects through the environment; a key.properties that slipped
    // into the checkout (git add -f) must never take priority there.
    if (propsFile.exists() && System.getenv("CI") == "true") {
        throw GradleException("key.properties exists in a CI run: refusing to use it (CI signs only with the environment credentials)")
    }
    if (propsFile.exists()) {
        val p = Properties()
        FileInputStream(propsFile).use { p.load(it) }
        val raw = p.getProperty("storeFile")?.trim().orEmpty()
        if (raw.isEmpty()) throw GradleException("key.properties: storeFile missing")
        val found: File
        if (File(raw).isAbsolute) {
            found = File(raw)
            if (!found.isFile) throw GradleException("key.properties: storeFile '$raw' not found")
        } else {
            // Relative paths must stay inside this repo: no ".." segments, and the canonical path must not escape.
            if (raw.split('/', '\\').any { it == ".." }) throw GradleException("key.properties: storeFile must not contain '..'")
            val root = rootProject.projectDir.canonicalFile
            val tried = listOf(File(rootProject.file("app"), raw), File(root, raw)).map { it.canonicalFile }
            found = tried.firstOrNull { it.isFile && it.path.startsWith(root.path + File.separator) }
                ?: throw GradleException("key.properties: storeFile '$raw' not found inside the repo. Looked in: " + tried.joinToString { it.path })
        }
        fun need(key: String) = p.getProperty(key)?.takeIf { it.isNotEmpty() }
            ?: throw GradleException("key.properties: $key missing")
        return KeySource(found, need("storePassword"), need("keyAlias"), need("keyPassword"))
    }
    val envFile = System.getenv("KEYSTORE_FILE")?.trim().orEmpty()
    if (envFile.isNotEmpty()) {
        val f = File(envFile)
        if (!f.isFile) throw GradleException("KEYSTORE_FILE '$envFile' not found")
        fun need(key: String) = System.getenv(key)?.takeIf { it.isNotEmpty() }
            ?: throw GradleException("$key missing (KEYSTORE_FILE is set)")
        return KeySource(f, need("KEYSTORE_PASSWORD"), need("KEY_ALIAS"), need("KEY_PASSWORD"))
    }
    return null
}

val keySource = loadKeySource()
val allowDebugSigning = providers.gradleProperty("allowDebugSigning").isPresent
// Debug builds use the shared (production) key ONLY on explicit request: a debuggable APK signed with the production
// key would pass the callers' signature check and expose run-as/attach access.
val signDebugWithShared = providers.gradleProperty("signDebugWithShared").isPresent

// --- Haqiqiy dvigatel (TinyASR) faqat native/build_tinyasr.sh ishlagan bo'lsa ---
// Statik kutubxona bo'lmasa CMake ulanmaydi va ilova STUB dvigatel bilan yig'iladi (CI ham shu).
val tinyAsrPrebuilt = rootProject.file("native/prebuilt/arm64-v8a/libtinyasr.a")
val withTinyAsr = tinyAsrPrebuilt.exists()

// --- Text-to-speech (Piper): only when native/build_piper.sh has been run; otherwise the TTS screen says so ---
val ttsPrebuilt = rootProject.file("native/prebuilt-tts")
val withTts = ttsPrebuilt.resolve("jniLibs/arm64-v8a/libkabutar_tts.so").exists()

android {
    namespace = "uz.oqkabutar.speech"
    compileSdk = 36

    defaultConfig {
        applicationId = "uz.oqkabutar.speech"
        minSdk = 24
        targetSdk = 36 // Google Play: new apps and updates must target Android 16 (from 2026-08-31)
        // Release workflow passes -PverCode / -PverName (derived from the git tag); defaults keep local builds unchanged.
        versionCode = providers.gradleProperty("verCode").orNull?.toIntOrNull() ?: 1
        versionName = providers.gradleProperty("verName").orNull?.takeIf { it.isNotBlank() } ?: "0.1.0-prototype"
        if (withTinyAsr || withTts) {
            ndk { abiFilters += "arm64-v8a" } // ikkala native dvigatel ham hozircha faqat arm64 uchun yig'iladi
        }
    }

    // Ixtiyoriy: -PspeechNdkVersion=27.2.12479018 (aks holda AGP'ning standart NDK'si).
    providers.gradleProperty("speechNdkVersion").orNull?.let { ndkVersion = it }

    if (withTinyAsr) {
        externalNativeBuild {
            cmake {
                path = file("src/main/cpp/CMakeLists.txt")
                version = "3.22.1"
            }
        }
    }

    if (withTts) {
        sourceSets.getByName("main") {
            jniLibs.srcDir(ttsPrebuilt.resolve("jniLibs"))
            assets.srcDir(ttsPrebuilt.resolve("assets"))
        }
        // Already stripped (build_piper.sh) or shipped unmodified (ONNX Runtime): package byte for byte, release.yml checks it.
        packaging.jniLibs.keepDebugSymbols += setOf("**/libkabutar_tts.so", "**/libonnxruntime.so")
    }

    signingConfigs {
        if (keySource != null) {
            create("shared") {
                storeFile = keySource.storeFile
                storePassword = keySource.storePassword
                keyAlias = keySource.keyAlias
                keyPassword = keySource.keyPassword
            }
        }
    }

    buildTypes {
        getByName("debug") {
            // Debug-only extra trusted callers: -PspeechDevCallers=pkg:SHA256,pkg:SHA256. Release never gets this field.
            val dev = providers.gradleProperty("speechDevCallers").orNull.orEmpty()
                .filter { it.isLetterOrDigit() || it in ".:,_-" } // no quotes/backslashes: BuildConfig string stays valid
            if (providers.gradleProperty("speechDevCallers").isPresent && signDebugWithShared) {
                throw GradleException("-PspeechDevCallers must not be combined with -PsignDebugWithShared: a debuggable build signed with the production key would be trusted by Kabutar and could trust arbitrary callers.")
            }
            buildConfigField("String", "DEV_CALLERS", "\"$dev\"")
            if (keySource != null && signDebugWithShared) signingConfig = signingConfigs.getByName("shared")
        }
        getByName("release") {
            signingConfig = when {
                keySource != null -> signingConfigs.getByName("shared")
                allowDebugSigning -> signingConfigs.getByName("debug")
                else -> null // checked below: release tasks fail without credentials
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    // Play app bundle: keep every language in the base APK. The app switches its own UI language (uz/ru/en), which a
    // per-device language split would break.
    bundle {
        language { enableSplit = false }
    }

    buildFeatures {
        aidl = true // ISpeechService (public AIDL contract, docs/PROTOCOL.md)
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

// The app's own licence and notices travel inside the APK next to those of its parts (Settings > Licences).
abstract class PackLicences : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val sources: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun pack() {
        val dir = outputDir.get().dir("licenses").asFile
        dir.mkdirs()
        for (f in sources) f.copyTo(File(dir, if (f.extension.isEmpty()) f.name + ".txt" else f.name), overwrite = true)
    }
}
val packLicences = tasks.register<PackLicences>("packLicences") {
    sources.from(listOf("LICENSE", "NOTICE", "THIRD_PARTY_NOTICES.md").map { rootProject.file(it) })
}
androidComponents.onVariants { it.sources.assets?.addGeneratedSourceDirectory(packLicences, PackLicences::outputDir) }

println("kabutar-ovoz engine: " + if (withTinyAsr) "TinyASR (native/prebuilt)" else "STUB (native/build_tinyasr.sh not run)")
println("kabutar-ovoz tts: " + if (withTts) "Piper (native/prebuilt-tts)" else "NONE (native/build_piper.sh not run)")
println(
    "kabutar-ovoz signing: " + (keySource?.let { "key.properties/env (${it.storeFile.name})" }
        ?: if (allowDebugSigning) "debug key (-PallowDebugSigning)" else "debug key for debug builds only; release requires credentials")
)

// Fail loudly: a release APK must never be silently signed with the debug key. Checked per package/bundle task at
// execution time (covers assemble/install/bundle variants alike).
val releaseUnsigned = keySource == null && !allowDebugSigning
tasks.configureEach {
    if (releaseUnsigned && Regex("^(package|bundle).*Release$").matches(name)) {
        doFirst {
            throw GradleException(
                "Release build requires signing credentials (./key.properties or KEYSTORE_FILE/KEYSTORE_PASSWORD/" +
                    "KEY_ALIAS/KEY_PASSWORD). Pass -PallowDebugSigning to sign with the debug key (testing only).",
            )
        }
    }
}

dependencies {
    // Faqat JVM unit testlari (jonli mantiq: matn qo'yish, til almashtirish, hodisalarni o'qish).
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303") // android.jar'dagi org.json testda ishlamaydi
}
