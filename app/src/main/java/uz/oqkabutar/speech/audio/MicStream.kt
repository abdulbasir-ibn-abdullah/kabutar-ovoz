// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlin.concurrent.thread

/**
 * Mikrofondan 16 kHz mono ovozni bo'lak-bo'lak (har [CHUNK] namuna, 0.32 s) beradi — jonli tanish uchun.
 * Faqat RAMda, diskka yozilmaydi. Past ovoz sekin o'zgaruvchi kuchaytirish bilan ko'tariladi (shovqin emas).
 * Chaqiruvchi RECORD_AUDIO ruxsatini OLDIN tekshirishi kerak. [onChunk] mikrofon oqimida chaqiriladi.
 */
class MicStream(
    private val source: Int = MediaRecorder.AudioSource.VOICE_RECOGNITION,
    private val maxSeconds: Int = 15 * 60,
    private val onChunk: (FloatArray) -> Unit,
    private val onEnd: (End) -> Unit,
) {
    /** Nega to'xtadi: foydalanuvchi to'xtatdi, vaqt chegarasi yoki mikrofon xatosi. */
    enum class End { STOPPED, LIMIT, ERROR }

    companion object {
        const val SAMPLE_RATE = 16_000
        const val CHUNK = 5120
    }

    @Volatile
    private var running = false
    private var worker: Thread? = null

    val isRecording: Boolean get() = running

    @SuppressLint("MissingPermission") // ruxsat MainActivity'da tekshiriladi
    fun start(): Boolean {
        if (running) return true
        val minBuf = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (minBuf <= 0) return false
        val record = try {
            AudioRecord(source, SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(minBuf * 2, CHUNK * 4))
        } catch (e: Exception) {
            return false
        }
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            return false
        }
        running = true
        try {
            record.startRecording()
        } catch (e: Exception) {
            running = false
            record.release()
            return false
        }
        worker = thread(name = "speech-mic") {
            val buf = ShortArray(CHUNK)
            val gain = AutoGain()
            var total = 0L
            var end = End.STOPPED
            try {
                while (running) {
                    var got = 0
                    while (running && got < CHUNK) {
                        val n = record.read(buf, got, CHUNK - got)
                        if (n < 0) { end = End.ERROR; break }
                        if (n == 0) break
                        got += n
                    }
                    if (end == End.ERROR) break
                    if (got <= 0) { if (running) end = End.ERROR; break }
                    val f = FloatArray(got) { buf[it] / 32768f }
                    gain.apply(f)
                    onChunk(f)
                    total += got
                    if (total >= SAMPLE_RATE.toLong() * maxSeconds) {
                        end = End.LIMIT
                        break
                    }
                }
            } finally {
                running = false
                try { record.stop() } catch (_: Exception) {}
                record.release()
                onEnd(end)
            }
        }
        return true
    }

    /** To'xtatadi; oxirgi bo'lak [onChunk] orqali chiqib bo'lgach qaytadi. */
    fun stop() {
        running = false
        worker?.join(2_000)
        worker = null
    }
}
