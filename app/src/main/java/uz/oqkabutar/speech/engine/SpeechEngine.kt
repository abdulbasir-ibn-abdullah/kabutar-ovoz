// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.engine

/**
 * Ovozni matnga o'giruvchi dvigatel interfeysi.
 *
 * Kirish: 16 kHz (yoki [sampleRate]) mono float PCM, qiymatlar [-1, 1].
 * Chiqish: [Transcript]. Dvigatel UI oqimida chaqirilmaydi (sekin bo'lishi mumkin).
 */
interface SpeechEngine {
    /** Jurnal va javoblarda ko'rinadigan qisqa nom, masalan "stub" yoki "tinyasr-uz". */
    val id: String

    /** Model yuklanganmi va chaqirishga tayyormi. */
    fun isReady(): Boolean

    fun transcribe(samples: FloatArray, sampleRate: Int, language: String): Transcript
}

data class Transcript(
    val text: String,
    val engineId: String,
    /** Audio uzunligi, ms. */
    val audioMs: Long,
    /** Faqat tanish (dvigatel ichi) vaqti, ms. */
    val recognizeMs: Long,
    /** Kirish ovozining eng baland nuqtasi, dBFS (0 — maksimum; juda past bo'lsa nutq topilmasligi mumkin). */
    val peakDb: Double? = null,
)
