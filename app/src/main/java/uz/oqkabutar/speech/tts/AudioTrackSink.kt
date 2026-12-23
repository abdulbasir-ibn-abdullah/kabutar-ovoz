// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.tts

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack

/** Plays mono float samples through the media volume. */
class AudioTrackSink(private val sampleRate: Int) : PcmSink {
    companion object {
        val ATTRIBUTES: AudioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        private const val BYTES_PER_SAMPLE = 2
        private const val DRAIN_POLL_MS = 30L
        private const val DRAIN_STALL_POLLS = 50 // 1.5 s without progress: the output died
    }

    private val track: AudioTrack
    private var written = 0L

    @Volatile private var stopped = false

    init {
        val min = AudioTrack.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        track = AudioTrack.Builder()
            .setAudioAttributes(ATTRIBUTES)
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setBufferSizeInBytes(maxOf(min, sampleRate * BYTES_PER_SAMPLE / 2)) // half a second
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        if (track.state != AudioTrack.STATE_INITIALIZED) {
            track.release()
            throw IllegalStateException("audio_output")
        }
        track.play()
    }

    override fun write(samples: FloatArray): Boolean {
        val pcm = toPcm16(samples)
        var offset = 0
        while (offset < pcm.size) {
            if (stopped) return false
            val n = track.write(pcm, offset, pcm.size - offset)
            if (n < 0) return false
            // A paused track accepts nothing more: that is our own stop().
            if (n == 0 && stopped) return false
            offset += n
        }
        written += pcm.size
        return true
    }

    override fun drain() {
        if (stopped) return
        track.stop() // plays what is still in the buffer
        var last = -1L
        var stalled = 0
        while (!stopped && stalled < DRAIN_STALL_POLLS) {
            val head = track.playbackHeadPosition.toLong() and 0xFFFFFFFFL
            if (head >= written) return
            // After stop() some devices reset the position to 0 when the buffer has been played.
            if (head < last) return
            stalled = if (head == last) stalled + 1 else 0
            last = head
            Thread.sleep(DRAIN_POLL_MS)
        }
    }

    override fun stop() {
        stopped = true
        try {
            track.pause()
            track.flush()
        } catch (e: IllegalStateException) {
            // already released
        }
    }

    override fun release() = track.release()
}

/** -1..1 floats to 16-bit PCM; louder samples are clipped instead of wrapping around. */
internal fun toPcm16(samples: FloatArray): ShortArray =
    ShortArray(samples.size) { i -> (samples[i].coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort() }
