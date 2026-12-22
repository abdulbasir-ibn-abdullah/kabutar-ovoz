// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.engine

import kotlin.math.log10
import kotlin.math.sqrt

/** Ovoz darajasi (peak/RMS) va past yozuvni kuchaytirish — VAD sust ovozda nutqni sezmay qolmasin. */
data class AudioLevel(val peak: Float, val rms: Float) {
    fun peakDb(): Double = toDb(peak)
    fun rmsDb(): Double = toDb(rms)

    companion object {
        private const val TARGET_PEAK = 0.9f
        private const val MAX_GAIN = 30f
        private const val MIN_PEAK = 1e-4f // bundan past — amalda sukunat, kuchaytirilmaydi (shovqin ko'tarilmasin)

        fun of(samples: FloatArray): AudioLevel {
            var peak = 0f
            var sum = 0.0
            for (s in samples) {
                val a = if (s < 0) -s else s
                if (a > peak) peak = a
                sum += s * s
            }
            val rms = if (samples.isEmpty()) 0f else sqrt(sum / samples.size).toFloat()
            return AudioLevel(peak, rms)
        }

        fun gainFor(level: AudioLevel): Float =
            if (level.peak < MIN_PEAK || level.peak >= TARGET_PEAK / 2) 1f else minOf(TARGET_PEAK / level.peak, MAX_GAIN)

        /** Kuchaytirish kerak bo'lmasa asl massiv qaytadi. */
        fun normalized(samples: FloatArray, level: AudioLevel): FloatArray {
            val g = gainFor(level)
            if (g == 1f) return samples
            return FloatArray(samples.size) { (samples[it] * g).coerceIn(-1f, 1f) }
        }

        private fun toDb(v: Float): Double =
            if (v <= 0f) -120.0 else Math.round(20 * log10(v.toDouble()) * 10) / 10.0
    }
}
