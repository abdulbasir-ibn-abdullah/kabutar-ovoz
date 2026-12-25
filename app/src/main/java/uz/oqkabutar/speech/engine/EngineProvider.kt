// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.engine

import android.content.Context
import uz.oqkabutar.speech.BuildConfig
import uz.oqkabutar.speech.model.ModelManager

/** [STUB]ning soxta matni foydalanuvchiga haqiqiy natija bo'lib ko'rinmasin: faqat native qismsiz DEBUG build'da. */
internal enum class EngineChoice {
    REAL, STUB, UNAVAILABLE;

    companion object {
        fun of(hasNative: Boolean, hasPack: Boolean, debug: Boolean): EngineChoice = when {
            hasNative && hasPack -> REAL
            !hasNative && debug -> STUB
            else -> UNAVAILABLE
        }
    }
}

/**
 * Qaysi dvigatel ishlatilishini BITTA joyda hal qiladi (UI ham, Kabutar servisi ham shu yerdan oladi):
 * native kutubxona bor + model o'rnatilgan va yuklandi -> [TinyAsrEngine]; aks holda "tayyor emas"
 * (servis `engine_not_ready` qaytaradi). [StubEngine] — faqat native qismsiz debug build'da ([EngineChoice]).
 */
object EngineProvider {
    @Volatile
    private var engine: SpeechEngine? = null

    /** Dvigatelni oladi; birinchi chaqiruvda modelni yuklaydi (sekin) — UI oqimida chaqirmang. */
    fun get(context: Context): SpeechEngine {
        engine?.let { return it }
        synchronized(this) {
            engine?.let { return it }
            val ctx = context.applicationContext
            val pack = ModelManager.installedPack(ctx)
            // Tayyor emas dvigatel keshlanmaydi: model o'rnatilgach keyingi chaqiruv uni topadi.
            when (EngineChoice.of(TinyAsrNative.available, pack != null, BuildConfig.DEBUG)) {
                EngineChoice.REAL -> Unit
                EngineChoice.STUB, EngineChoice.UNAVAILABLE -> {
                    // DEBUG bu yerda ham aniq yozilgan: R8 soxta dvigatelni release'dan butunlay olib tashlaydi.
                    if (BuildConfig.DEBUG && !TinyAsrNative.available) return StubEngine().also { engine = it }
                    return UnavailableEngine("none")
                }
            }
            checkNotNull(pack)
            // Model bor, lekin yuklanmadi (buzilgan fayl, xotira) — soxta matn QAYTARILMAYDI: tayyor emas dvigatel,
            // keshlanmaydi (keyingi chaqiruv qayta urinadi). Servis `engine_not_ready` qaytaradi.
            val loaded = TinyAsrEngine.load(ctx, pack)
                ?: return UnavailableEngine("tinyasr-${pack.id}")
            engine = loaded
            return loaded
        }
    }

    /** Yuklamasdan: hozirgi (yoki keyingi) dvigatel nomi — UI holat qatori uchun. */
    fun describe(context: Context): String {
        engine?.let { return it.id }
        val pack = ModelManager.installedPack(context.applicationContext)
        return when {
            !TinyAsrNative.available -> if (BuildConfig.DEBUG) "stub (native yo'q)" else "none"
            pack == null -> "none"
            else -> "tinyasr-${pack.id}"
        }
    }

    /** Model o'zgarganda: keyingi [get] qayta yuklaydi. */
    fun reset() {
        synchronized(this) {
            engine = null
            ModelHub.reset() // jonli rejim modellari ham qayta yuklanadi
        }
    }
}

/** Model yo'q yoki yuklanmadi: hech qachon matn qaytarmaydi. */
internal class UnavailableEngine(override val id: String) : SpeechEngine {
    override fun isReady(): Boolean = false
    override fun transcribe(samples: FloatArray, sampleRate: Int, language: String): Transcript =
        throw IllegalStateException("engine_not_ready")
}
