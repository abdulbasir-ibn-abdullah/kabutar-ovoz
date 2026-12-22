// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.engine

import android.content.Context
import uz.oqkabutar.speech.model.ModelManager

/**
 * Qaysi dvigatel ishlatilishini BITTA joyda hal qiladi (UI ham, Kabutar servisi ham shu yerdan oladi):
 * native kutubxona bor + model o'rnatilgan va yuklandi -> [TinyAsrEngine], aks holda [StubEngine].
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
            if (pack == null || !TinyAsrNative.available) {
                // Model yoki native kutubxona yo'q — STUB (matni "[STUB]" bilan boshlanadi, prototip sinovi uchun).
                return StubEngine().also { engine = it }
            }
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
            pack == null -> "stub"
            !TinyAsrNative.available -> "stub (native yo'q)"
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

/** Model o'rnatilgan, lekin yuklanmagan holat: hech qachon matn qaytarmaydi. */
private class UnavailableEngine(override val id: String) : SpeechEngine {
    override fun isReady(): Boolean = false
    override fun transcribe(samples: FloatArray, sampleRate: Int, language: String): Transcript =
        throw IllegalStateException("engine_not_ready")
}
