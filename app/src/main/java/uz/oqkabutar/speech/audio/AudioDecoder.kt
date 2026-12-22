// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.audio

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.SystemClock
import java.io.FileDescriptor
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Audio faylni (m4a/aac, ogg/opus, mp3, wav, 3gp — telefon dekoderlari qo'llagani) 16 kHz mono float PCMga o'giradi.
 * Faqat platformaning MediaExtractor/MediaCodec'i — qo'shimcha kutubxona yo'q.
 *
 * Xotira: har chiqish buferi KELISHI BILAN mono'ga va 16 kHz'ga o'giriladi (oqimli), natija oldindan ajratilgan
 * `maxSeconds * 16000` massivga yoziladi — 48 kHz Opus ham asl tezlikda to'liq xotirada saqlanmaydi.
 */
object AudioDecoder {
    const val TARGET_RATE = 16_000

    class DecodeException(val code: String) : Exception(code)

    fun decodeToMono16k(fd: FileDescriptor, maxSeconds: Int, timeoutMs: Long = 60_000): FloatArray {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            try {
                extractor.setDataSource(fd)
            } catch (e: Exception) {
                throw DecodeException("decode_failed")
            }
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: throw DecodeException("no_audio_track")
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: throw DecodeException("no_audio_track")

            var rate = format.intOr(MediaFormat.KEY_SAMPLE_RATE, 0)
            var channels = format.intOr(MediaFormat.KEY_CHANNEL_COUNT, 1).coerceAtLeast(1)
            var floatPcm = false

            val c = try {
                MediaCodec.createDecoderByType(mime).also {
                    codec = it
                    it.configure(format, null, null, 0)
                    it.start()
                }
            } catch (e: DecodeException) {
                throw e
            } catch (e: Exception) {
                throw DecodeException("decode_failed")
            }

            val out = FloatArray(maxSeconds * TARGET_RATE)
            var resampler: Resampler16k? = null
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            val deadline = SystemClock.elapsedRealtime() + timeoutMs

            while (!outputDone) {
                if (SystemClock.elapsedRealtime() > deadline) throw DecodeException("decode_failed")
                if (!inputDone) {
                    val inIdx = c.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val buf = c.getInputBuffer(inIdx) ?: throw DecodeException("decode_failed")
                        val n = extractor.readSampleData(buf, 0)
                        if (n < 0) {
                            c.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            c.queueInputBuffer(inIdx, 0, n, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIdx = c.dequeueOutputBuffer(info, 10_000)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val f = c.outputFormat
                        rate = f.intOr(MediaFormat.KEY_SAMPLE_RATE, rate)
                        channels = f.intOr(MediaFormat.KEY_CHANNEL_COUNT, channels).coerceAtLeast(1)
                        floatPcm = f.intOr(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT) ==
                            AudioFormat.ENCODING_PCM_FLOAT
                    }
                    outIdx >= 0 -> {
                        if (info.size > 0) {
                            if (rate <= 0) throw DecodeException("decode_failed")
                            // Tezlik birinchi chiqishdan keyin o'zgarsa ham (juda kam) dastlabkisi qoladi.
                            val r = resampler ?: Resampler16k(rate, out).also { resampler = it }
                            val buf = c.getOutputBuffer(outIdx) ?: throw DecodeException("decode_failed")
                            buf.position(info.offset)
                            buf.limit(info.offset + info.size)
                            val bb = buf.slice().order(ByteOrder.nativeOrder())
                            if (floatPcm) {
                                val fb = bb.asFloatBuffer()
                                val frames = fb.remaining() / channels
                                for (i in 0 until frames) {
                                    var s = 0f
                                    for (ch in 0 until channels) s += fb.get(i * channels + ch)
                                    r.push(s / channels)
                                }
                            } else {
                                val sb = bb.asShortBuffer()
                                val frames = sb.remaining() / channels
                                for (i in 0 until frames) {
                                    var s = 0
                                    for (ch in 0 until channels) s += sb.get(i * channels + ch)
                                    r.push(s / (32768f * channels))
                                }
                            }
                        }
                        c.releaseOutputBuffer(outIdx, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                    }
                }
            }
            return out.copyOf(resampler?.outLen ?: 0)
        } catch (e: DecodeException) {
            throw e
        } catch (e: Exception) {
            // MediaCodec.CodecException, IllegalStateException/IllegalArgumentException va h.k. — hujjatdagi kod.
            throw DecodeException("decode_failed")
        } finally {
            try { codec?.stop() } catch (_: Exception) {}
            try { codec?.release() } catch (_: Exception) {}
            extractor.release()
        }
    }

    private fun MediaFormat.intOr(key: String, default: Int): Int =
        if (containsKey(key)) try { getInteger(key) } catch (_: Exception) { default } else default

    /**
     * Oqimli resampler -> 16 kHz: pasaytirishda avval low-pass FIR (windowed-sinc, Hamming, ~7.2 kHz, 33 koeffitsient —
     * aliasing nutq diapazoniga qaytmasin), keyin chiziqli interpolyatsiya. Natija [out]ga, to'lsa `too_long`.
     */
    private class Resampler16k(fromRate: Int, private val out: FloatArray) {
        var outLen = 0
            private set
        private val step = fromRate.toDouble() / TARGET_RATE
        private val taps: FloatArray? = if (fromRate > TARGET_RATE) lowPass(7_200.0 / fromRate, 33) else null
        private val hist = FloatArray(taps?.size ?: 1)
        private var hpos = 0
        private var inIndex = 0L
        private var prev = 0f
        private var nextOut = 0.0

        fun push(x: Float) {
            val y = filter(x)
            while (nextOut <= inIndex) {
                val v = if (inIndex == 0L) y else prev + (y - prev) * (nextOut - (inIndex - 1)).toFloat()
                if (outLen >= out.size) throw DecodeException("too_long")
                out[outLen++] = v
                nextOut += step
            }
            prev = y
            inIndex++
        }

        private fun filter(x: Float): Float {
            val t = taps ?: return x
            hist[hpos] = x
            var acc = 0f
            var j = hpos
            for (k in t.indices) {
                acc += t[k] * hist[j]
                j = if (j == 0) hist.size - 1 else j - 1
            }
            hpos = (hpos + 1) % hist.size
            return acc
        }

        companion object {
            /** fc — kesish chastotasi (namunaga nisbatan, 0..0.5). Koeffitsientlar yig'indisi 1. */
            fun lowPass(fc: Double, n: Int): FloatArray {
                val m = (n - 1) / 2.0
                val h = DoubleArray(n) { i ->
                    val x = i - m
                    val sinc = if (x == 0.0) 2 * fc else sin(2 * PI * fc * x) / (PI * x)
                    sinc * (0.54 - 0.46 * cos(2 * PI * i / (n - 1)))
                }
                val sum = h.sum()
                return FloatArray(n) { (h[it] / sum).toFloat() }
            }
        }
    }
}
