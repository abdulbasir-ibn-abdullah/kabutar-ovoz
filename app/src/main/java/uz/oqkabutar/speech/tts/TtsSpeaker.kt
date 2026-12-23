// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.tts

import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Where the audio goes (AudioTrack on the phone, a fake in tests). */
interface PcmSink {
    /** Blocks until the samples are accepted; returns false when playback failed or was stopped. */
    fun write(samples: FloatArray): Boolean

    /** Waits until everything written has been heard. */
    fun drain()

    /** Stops the sound at once and wakes a blocked [write] or [drain]. Safe from any thread, more than once. */
    fun stop()

    /** Frees the output; called once, after the last [write] or [drain] has returned. */
    fun release()
}

/**
 * Reads sentences aloud: the calling (engine) thread synthesizes while a second thread plays, a few pieces ahead,
 * so there is no gap between sentences. One instance is one "Play" press.
 */
class TtsSpeaker(private val synth: TtsSynth, private val newSink: (sampleRate: Int) -> PcmSink) {
    private companion object {
        const val QUEUE = 3 // pieces synthesized ahead of the one playing
        const val POLL_MS = 100L
        const val PAUSE_SEC = 0.2f // silence between sentences
    }

    private val queue = ArrayBlockingQueue<FloatArray>(QUEUE)
    private val end = FloatArray(0)
    private val lock = Any()
    private var sink: PcmSink? = null

    @Volatile private var stopped = false
    @Volatile private var sinkFailed = false

    /** Any thread: silence now. The engine finishes the sentence it is working on and then returns. */
    fun stop() {
        synchronized(lock) {
            stopped = true
            sink?.stop()
        }
    }

    /**
     * Speaks everything; returns when it has been heard or [stop] was called. [onStart] runs when the first audio is
     * ready. Throws if synthesis or the audio output fails.
     */
    fun speak(sentences: List<String>, onStart: () -> Unit) {
        var player: Thread? = null
        try {
            for ((index, sentence) in sentences.withIndex()) {
                if (halted) break
                synth.synthesize(sentence) { samples, rate ->
                    if (player == null && !stopped) {
                        player = startPlayer(rate)
                        onStart()
                    }
                    offer(samples)
                    !halted
                }
                if (index < sentences.lastIndex) lastRate?.let { offer(FloatArray((it * PAUSE_SEC).toInt())) }
            }
            offer(end)
        } catch (e: Throwable) {
            stop()
            throw e
        } finally {
            player?.join()
        }
        if (sinkFailed && !stopped) throw IllegalStateException("audio_output")
    }

    private var lastRate: Int? = null
    private val halted: Boolean get() = stopped || sinkFailed

    private fun offer(samples: FloatArray) {
        while (!halted && !queue.offer(samples, POLL_MS, TimeUnit.MILLISECONDS)) Unit
    }

    private fun startPlayer(rate: Int): Thread {
        lastRate = rate
        val out = newSink(rate)
        synchronized(lock) {
            sink = out
            if (stopped) out.stop()
        }
        return thread(name = "tts-player") {
            try {
                while (!halted) {
                    val samples = queue.poll(POLL_MS, TimeUnit.MILLISECONDS) ?: continue
                    if (samples === end) {
                        out.drain()
                        break
                    }
                    if (!out.write(samples)) sinkFailed = true
                }
            } catch (e: Exception) {
                sinkFailed = true
            } finally {
                synchronized(lock) { sink = null }
                out.release()
            }
        }
    }
}
