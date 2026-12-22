// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.engine

import android.os.SystemClock

/**
 * !!! STUB — SOXTA DVIGATEL !!!
 *
 * Ovozni TANIMAYDI: har doim bir xil sinov matnini qaytaradi (oxirida audio uzunligi bilan).
 * Faqat zanjirni sinash uchun: mikrofon -> PCM -> dvigatel -> matn -> nusxalash, va Kabutar <-> servis aloqasi.
 * Haqiqiy dvigatel (TinyASR) tayyor bo'lganda [EngineProvider] uni tanlaydi.
 */
class StubEngine : SpeechEngine {
    override val id: String = "stub"

    override fun isReady(): Boolean = true

    override fun transcribe(samples: FloatArray, sampleRate: Int, language: String): Transcript {
        val t0 = SystemClock.elapsedRealtime()
        val audioMs = if (sampleRate > 0) samples.size * 1000L / sampleRate else 0L
        val seconds = audioMs / 1000.0
        val text = "[STUB] Salom! Bu sinov matni — haqiqiy tanish hali ulanmagan. " +
            "Audio: %.1f s, til: %s".format(seconds, language)
        return Transcript(text, id, audioMs, SystemClock.elapsedRealtime() - t0)
    }
}
