// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.tts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class TtsSpeakerTest {
    private val rate = 1000

    /** Each sentence becomes `length` samples of value 0.5. */
    private open inner class FakeSynth : TtsSynth {
        val asked = ArrayList<String>()
        override fun synthesize(sentence: String, onAudio: (FloatArray, Int) -> Boolean) {
            asked += sentence
            onAudio(FloatArray(sentence.length) { 0.5f }, rate)
        }
    }

    /** With [block], write() waits like a full AudioTrack buffer until stop(). */
    private class FakeSink(private val block: Boolean = false, private val fail: Boolean = false) : PcmSink {
        val heard = ArrayList<Int>()
        val writing = CountDownLatch(1)
        private val stopped = CountDownLatch(1)
        @Volatile var drained = false
        @Volatile var released = 0
        override fun write(samples: FloatArray): Boolean {
            writing.countDown()
            if (fail) return false
            if (block) {
                stopped.await()
                return false
            }
            heard += samples.size
            return true
        }
        override fun drain() { drained = true }
        override fun stop() = stopped.countDown()
        override fun release() { released++ }
    }

    @Test fun `speaks all sentences in order with pauses and drains`() {
        val sink = FakeSink()
        val synth = FakeSynth()
        var starts = 0
        var sinkRate = 0
        TtsSpeaker(synth) { r -> sinkRate = r; sink }.speak(listOf("a", "bbb", "cc", "dddd", "e", "f")) { starts++ }
        assertEquals(listOf("a", "bbb", "cc", "dddd", "e", "f"), synth.asked)
        assertEquals(listOf(1, 200, 3, 200, 2, 200, 4, 200, 1, 200, 1), sink.heard)
        assertEquals(1, starts)
        assertEquals(rate, sinkRate)
        assertTrue(sink.drained)
        assertEquals(1, sink.released)
    }

    @Test(timeout = 10_000) fun `stop wakes a blocked output and ends quickly`() {
        val sink = FakeSink(block = true)
        val synth = FakeSynth()
        val speaker = TtsSpeaker(synth) { sink }
        val t = thread { speaker.speak(List(100) { "gap" }) {} }
        assertTrue(sink.writing.await(5, TimeUnit.SECONDS))
        speaker.stop()
        speaker.stop()
        t.join(5000)
        assertFalse(t.isAlive)
        assertTrue(synth.asked.size < 100)
        assertFalse(sink.drained)
        assertEquals(1, sink.released)
    }

    @Test(timeout = 10_000) fun `stop before start says nothing`() {
        val synth = FakeSynth()
        val speaker = TtsSpeaker(synth) { error("no output expected") }
        speaker.stop()
        speaker.speak(listOf("a")) { error("must not start") }
        assertTrue(synth.asked.isEmpty())
    }

    @Test(timeout = 10_000) fun `synthesis error stops playback and is reported`() {
        val sink = FakeSink()
        val synth = object : FakeSynth() {
            override fun synthesize(sentence: String, onAudio: (FloatArray, Int) -> Boolean) {
                if (sentence == "bad") throw IllegalStateException("synthesis_failed")
                super.synthesize(sentence, onAudio)
            }
        }
        val e = assertThrows(IllegalStateException::class.java) { TtsSpeaker(synth) { sink }.speak(listOf("ok", "bad")) {} }
        assertEquals("synthesis_failed", e.message)
        assertEquals(1, sink.released)
    }

    @Test(timeout = 10_000) fun `output error is reported and stops synthesis`() {
        val synth = FakeSynth()
        val e = assertThrows(IllegalStateException::class.java) {
            TtsSpeaker(synth) { FakeSink(fail = true) }.speak(List(100) { "x" }) {}
        }
        assertEquals("audio_output", e.message)
        assertTrue(synth.asked.size < 100)
    }

    @Test fun `silent sentences still finish`() {
        val synth = object : TtsSynth {
            override fun synthesize(sentence: String, onAudio: (FloatArray, Int) -> Boolean) = Unit
        }
        TtsSpeaker(synth) { error("no output expected") }.speak(listOf("a", "b", "c", "d", "e")) {}
    }

    @Test fun `pcm conversion clips`() =
        assertEquals(listOf<Short>(0, 32767, -32767, 32767, -32767), toPcm16(floatArrayOf(0f, 1f, -1f, 2f, -9f)).toList())
}
