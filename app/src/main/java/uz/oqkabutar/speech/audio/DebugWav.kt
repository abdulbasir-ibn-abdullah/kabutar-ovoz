// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.audio

import android.content.Context
import android.content.pm.ApplicationInfo
import android.util.Log
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * TASHXIS uchun: dvigatelga berilgan oxirgi ovozni `files/debug/last_<nom>.wav` (16 kHz mono 16-bit) qilib saqlaydi.
 * FAQAT debuggable build'da (release'da hech narsa yozilmaydi). Olish:
 *   adb shell run-as uz.oqkabutar.speech cat files/debug/last_service.wav > last_service.wav
 * Har yangi yozuv oldingisining ustidan yoziladi (bittadan ortiq saqlanmaydi).
 */
object DebugWav {
    fun save(ctx: Context, name: String, samples: FloatArray, rate: Int) {
        if (ctx.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0) return
        try {
            val dir = File(ctx.filesDir, "debug").apply { mkdirs() }
            val data = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
            for (s in samples) data.putShort((s.coerceIn(-1f, 1f) * 32767f).toInt().toShort())
            val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("RIFF".toByteArray()); putInt(36 + data.capacity()); put("WAVE".toByteArray())
                put("fmt ".toByteArray()); putInt(16); putShort(1); putShort(1); putInt(rate); putInt(rate * 2)
                putShort(2); putShort(16)
                put("data".toByteArray()); putInt(data.capacity())
            }
            File(dir, "last_$name.wav").outputStream().use { it.write(header.array()); it.write(data.array()) }
        } catch (e: Exception) {
            Log.w("KabutarSpeech", "debug_wav failed: ${e.javaClass.simpleName}")
        }
    }
}
