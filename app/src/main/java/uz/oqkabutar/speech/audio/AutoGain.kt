// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.audio

/**
 * Jonli ovoz uchun sekin o'zgaruvchi kuchaytirish: konvert tez ko'tariladi, sekin pasayadi — kuchaytirish keskin
 * sakramaydi; sukunat (shovqin) ko'tarilmaydi. Mikrofon (MicStream) ham, Kabutar'dan kelgan oqim ham shuni ishlatadi.
 */
class AutoGain {
    private companion object {
        const val TARGET = 0.6f
        const val MAX_GAIN = 20f
        const val FLOOR = 3e-3f // shundan past — sukunat, kuchaytirish oshirilmaydi
    }

    private var env = 0f

    /** [f] ni joyida kuchaytiradi. */
    fun apply(f: FloatArray, n: Int = f.size) {
        var peak = 0f
        for (i in 0 until n) {
            val a = if (f[i] < 0) -f[i] else f[i]
            if (a > peak) peak = a
        }
        env = if (peak > env) peak else env * 0.97f + peak * 0.03f
        val gain = if (env < FLOOR) 1f else (TARGET / env).coerceIn(1f, MAX_GAIN)
        if (gain > 1f) for (i in 0 until n) f[i] = (f[i] * gain).coerceIn(-1f, 1f)
    }
}
