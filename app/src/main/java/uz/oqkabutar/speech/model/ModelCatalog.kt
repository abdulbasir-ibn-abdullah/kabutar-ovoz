// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.model

/**
 * Yuklab olinadigan modellar ro'yxati. Fayllar TinyASR repozitoriysidagi `models/` papkasidagi `.gz` fayllar
 * (commit 27a9038, kutubxona API 9) bilan aynan bir xil; sha256 — OCHILGAN (gunzip) fayl uchun.
 * Modellar GPL-3.0 (TinyASR), Silero VAD — MIT.
 */
object ModelCatalog {
    /**
     * Model host (build-time constant; forks may change it). Layout and checksums: docs/MODELS.md.
     * Fallback without network: "install from file" in the app.
     */
    const val MODEL_BASE_URL = "https://oq-kabutar.uz/speech-models/tinyasr-27a9038/"

    val VAD = ModelFile(
        name = "silero_vad.onnx",
        remote = "silero_vad.onnx.gz",
        sha256 = "f6f4407b41e05e277e7f5cfd9b9ae957b1dfe763c6076a934734c0b448e09b31",
        size = 2_204_103,
        download = 1_936_861,
    )

    /** tinylid — gapirilgan tilni aniqlash (78 til, ~4 MB). Jonli rejimda har pauzadan keyin til qayta aniqlanadi. */
    val LID = ModelFile(
        name = "tinylid.bin",
        remote = "tinylid.bin.gz",
        sha256 = "fd4535843d26625a3267b5ca269e145007c62188da718672930bb409653e64bc",
        size = 4_443_098,
        download = 3_878_012,
    )

    val UZ = ModelPack(
        id = "uz",
        asr = ModelFile(
            name = "uz.tzf",
            remote = "uz.tzf.gz",
            sha256 = "1d792a998e99f902e9fb5222efcbf9c0672bcd933f7b547f796dc5e29586058a",
            size = 39_151_265,
            download = 34_192_850,
        ),
        downloadMb = 39, // + VAD va tinylid (birinchi paket bilan birga)
        // Model tillari: en, uz-Latn, uz-Latin-Russian, uz-Cyrl. Standart — lotin yozuvi.
        langMap = mapOf("en" to listOf("en"), "auto" to listOf("uz-Latn")),
        defaultLangs = listOf("uz-Latn"),
    )

    val EN_RU = ModelPack(
        id = "en-ru-uk",
        asr = ModelFile(
            name = "en-ru-uk.tzf",
            remote = "en-ru-uk.tzf.gz",
            sha256 = "78ab8bfdf294829dcc804ec9403283bb9ce4e69483ea59812c49ea5934b7ee69",
            size = 38_257_705,
            download = 33_400_935,
        ),
        downloadMb = 33,
        langMap = mapOf("ru" to listOf("ru"), "en" to listOf("en"), "uk" to listOf("uk")),
        defaultLangs = listOf("ru", "en"), // ikkalasida o'tadi, ishonchlisi tanlanadi (2x vaqt)
    )

    val PACKS = listOf(UZ, EN_RU)

    /** Host directory of the text-to-speech voice (docs/MODELS.md). */
    const val VOICE_BASE_URL = "https://oq-kabutar.uz/speech-models/piper-uz-cv30fd02/"

    /** Uzbek voice (Piper VITS, 22 050 Hz). Needs the espeak-ng data built by native/build_piper.sh. */
    val VOICE_UZ = ModelFile(
        name = "uz_UZ-cv30fd02-medium.onnx",
        remote = "uz_UZ-cv30fd02-medium.onnx.gz",
        sha256 = "17f58be9ccfdb33330a7cee6ebb4729458779f62fe030f8d1147f6135ba65e27",
        size = 63_221_984,
        download = 58_279_918,
        baseUrl = VOICE_BASE_URL,
    )

    fun pack(id: String?): ModelPack? = PACKS.firstOrNull { it.id == id }

    /** Telefon tiliga qarab birinchi ishga tushishda taklif qilinadigan model. */
    fun suggestFor(locale: String): ModelPack = if (locale in setOf("ru", "en", "uk", "be", "kk")) EN_RU else UZ

    /** Nutqni aniqlash fayllari: asosiy ekrandagi "Fayldan o'rnatish" shularni sha256 bo'yicha taniydi. */
    val SPEECH_FILES: List<ModelFile> get() = PACKS.map { it.asr } + VAD + LID

    val ALL_FILES: List<ModelFile> get() = SPEECH_FILES + VOICE_UZ

    /** O'zbek yozuvi sozlamasi -> `uz.tzf` ichidagi til kodi. */
    fun uzModelLang(script: String): String = when (script) {
        SpeechPrefs.SCRIPT_CYRL -> "uz-Cyrl"
        SpeechPrefs.SCRIPT_MIXED -> "uz-Latin-Russian"
        else -> "uz-Latn" // ikkala lotin yozuvi bir model; farqi UzOrthography'da
    }
}

data class ModelFile(
    val name: String,
    val remote: String,
    val sha256: String,
    val size: Long,
    val baseUrl: String = ModelCatalog.MODEL_BASE_URL,
    /** Bytes that travel over the network (the .gz on our host); only shown to the user, never checked. */
    val download: Long = size,
)

data class ModelPack(
    val id: String,
    val asr: ModelFile,
    val downloadMb: Int,
    val langMap: Map<String, List<String>>,
    val defaultLangs: List<String>,
) {
    fun langsFor(language: String): List<String> = langMap[language] ?: defaultLangs
}
