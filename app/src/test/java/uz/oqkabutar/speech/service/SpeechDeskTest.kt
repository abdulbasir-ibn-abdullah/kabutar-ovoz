// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.service

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import uz.oqkabutar.speech.tts.SpeechFloor

/** startSpeech/stopSpeech (apiVersion 5) without a phone: the wire format, ownership and every way speech can end. */
class SpeechDeskTest {
    private val owner = 10_001
    private val other = 10_002

    private class FakeOutput : SpeechOutput {
        class Run(val sentences: List<String>, val onStart: () -> Unit, val onEnd: (String?) -> Unit) { var silenced = 0 }

        var problem: String? = null
        var refuseAudio = false
        var duringAcquire: () -> Unit = {}
        var audioHeld = 0
        var focusRequested: Boolean? = null
        var whileFreeing: () -> Unit = {}
        lateinit var loseAudio: (String) -> Unit
        val runs = ArrayList<Run>()

        override fun problem() = problem
        override fun acquireAudio(requestFocus: Boolean, onLost: (String) -> Unit): (() -> Unit)? {
            duringAcquire()
            focusRequested = requestFocus
            if (refuseAudio) return null
            loseAudio = onLost
            audioHeld++
            return { audioHeld--; whileFreeing() }
        }
        override fun speak(sentences: List<String>, onStart: () -> Unit, onEnd: (String?) -> Unit): () -> Unit {
            val run = Run(sentences, onStart, onEnd)
            runs += run
            return { run.silenced++ }
        }
    }

    private class FakeClient(private val dead: Boolean = false) : SpeechClient {
        val events = ArrayList<String>()
        lateinit var die: () -> Unit
        var linked = 0
        override fun send(json: String) { events += json }
        override fun linkToDeath(onDeath: () -> Unit): (() -> Unit)? {
            if (dead) return null
            die = onDeath
            linked++
            return { linked-- }
        }
    }

    private val out = FakeOutput()
    private val floor = SpeechFloor()
    private var recording = false
    private val desk = SpeechDesk(out, floor) { recording }
    private val client = FakeClient()

    private fun start(text: String? = "Salom. Dunyo.", uid: Int = owner, to: SpeechClient? = client, options: String? = null) =
        JSONObject(desk.start(uid, text, options, to))
    private fun startOk(uid: Int = owner, to: SpeechClient = client): String = start(uid = uid, to = to).also { assertTrue("$it", it.getBoolean("ok")) }.getString("session")
    private fun JSONObject.fields(): Map<String, String> = keys().asSequence().associateWith { get(it).toString() }
    private fun assertRefused(code: String, reply: JSONObject) {
        assertEquals(setOf("ok", "error"), reply.fields().keys)
        assertFalse(reply.getBoolean("ok"))
        assertEquals(code, reply.getString("error"))
    }
    private fun assertEvents(c: FakeClient, vararg expected: Map<String, String>) =
        assertEquals(expected.toList(), c.events.map { JSONObject(it).fields() })
    private fun assertEverythingFreed(run: FakeOutput.Run? = out.runs.lastOrNull()) {
        assertEquals(0, out.audioHeld)
        assertEquals(0, client.linked)
        if (run != null) assertTrue(run.silenced > 0)
        floor.release(floor.tryTake { }.also { assertTrue("floor is still taken", it != null) })
    }

    @Test fun `reads to the end`() {
        val reply = start()
        assertEquals(setOf("ok", "session"), reply.fields().keys)
        val id = reply.getString("session")
        assertEquals(listOf("Salom.", "Dunyo."), out.runs.single().sentences)
        assertEvents(client)
        out.runs[0].onStart()
        out.runs[0].onEnd(null)
        assertEvents(client, mapOf("t" to "started", "session" to id), mapOf("t" to "done", "session" to id))
        assertEverythingFreed()
    }

    @Test fun `engine errors end the session, nothing follows them`() {
        val id = startOk()
        out.runs[0].onEnd("voice_damaged")
        out.runs[0].onStart()
        out.runs[0].onEnd(null)
        desk.stop(owner, id)
        assertEvents(client, mapOf("t" to "error", "session" to id, "error" to "voice_damaged"))
        assertEverythingFreed()
    }

    @Test fun `client stop is confirmed once`() {
        val id = startOk()
        out.runs[0].onStart()
        desk.stop(owner, id)
        desk.stop(owner, id)
        out.runs[0].onEnd(null)
        assertEvents(client, mapOf("t" to "started", "session" to id), mapOf("t" to "stopped", "session" to id, "reason" to "client"))
        assertEverythingFreed()
    }

    @Test fun `only the owner may stop`() {
        val id = startOk()
        val e = assertThrows(SecurityException::class.java) { desk.stop(other, id) }
        assertEquals("caller_not_allowed", e.message)
        desk.stop(other, "unknown")
        desk.stop(owner, null)
        assertEvents(client)
        assertEquals(0, out.runs[0].silenced)
    }

    @Test fun `a new message of the same client replaces the old one, another client is refused`() {
        val first = startOk()
        val second = FakeClient()
        assertRefused("busy", start(uid = other, to = second))
        assertEvents(client)
        val id = startOk(to = second)
        assertNotEquals(first, id)
        assertEvents(client, mapOf("t" to "stopped", "session" to first, "reason" to "replaced"))
        assertEquals(1, out.runs[0].silenced)
        out.runs[0].onEnd(null) // the old engine job finishes late
        out.runs[1].onEnd(null)
        assertEvents(second, mapOf("t" to "done", "session" to id))
    }

    @Test fun `refusals`() {
        assertRefused("bad_args", start(text = null))
        assertRefused("bad_args", start(to = null))
        assertRefused("too_long", start(text = "a".repeat(SpeechDesk.MAX_TEXT + 1)))
        assertRefused("nothing_to_read", start(text = " 🙂 \n"))
        assertRefused("bad_args", start(to = FakeClient(dead = true)))
        assertEverythingFreed()
        out.problem = "no_voice"
        assertRefused("no_voice", start())
        out.problem = null
        out.refuseAudio = true
        assertRefused("audio_busy", start())
        out.refuseAudio = false
        recording = true
        assertRefused("recording", start())
        assertEverythingFreed()
        assertEvents(client)
        assertTrue(out.runs.isEmpty())
        recording = false
        assertTrue(start(text = "a".repeat(SpeechDesk.MAX_TEXT)).getBoolean("ok"))
    }

    @Test fun `the client may hold the audio focus itself`() {
        for ((options, requested) in listOf(null to true, "" to true, "not json" to true, "{}" to true, """{"focus":"service","new":1}""" to true, """{"focus":"client"}""" to false)) {
            assertTrue(start(options = options).getBoolean("ok"))
            assertEquals("$options", requested, out.focusRequested)
        }
    }

    @Test fun `a refused request leaves the current reading alone`() {
        startOk()
        assertRefused("nothing_to_read", start(text = "..."))
        assertRefused("too_long", start(text = "a".repeat(SpeechDesk.MAX_TEXT + 1)))
        assertEvents(client)
        assertEquals(0, out.runs[0].silenced)
    }

    @Test fun `busy while the app's own screen reads`() {
        val turn = floor.take { }
        assertRefused("busy", start())
        floor.release(turn)
        startOk()
    }

    @Test fun `every outside interruption stops speech with its reason`() {
        val causes = listOf<Pair<String, () -> Unit>>(
            "audio_focus" to { out.loseAudio("audio_focus") },
            "recording" to { floor.interrupt("recording") },
            "app" to { floor.release(floor.take { }) },
            "service" to { desk.stopAll("service") },
            "client" to { client.die() },
        )
        for ((reason, cause) in causes) {
            client.events.clear()
            val id = startOk()
            cause()
            assertEvents(client, mapOf("t" to "stopped", "session" to id, "reason" to reason))
            assertEverythingFreed()
        }
    }

    @Test fun `interrupted while starting - refused means no events, accepted means one end event and no sound`() {
        out.duringAcquire = { floor.interrupt("recording") }
        out.refuseAudio = true
        assertRefused("audio_busy", start())
        assertEvents(client)
        out.refuseAudio = false
        val id = startOk()
        assertEvents(client, mapOf("t" to "stopped", "session" to id, "reason" to "recording"))
        assertTrue(out.runs.isEmpty())
        assertEverythingFreed()
    }

    @Test fun `a new message just as the old reading ends is never refused`() {
        for (end in listOf<() -> Unit>({ out.runs.last().onEnd(null) }, { out.loseAudio("audio_focus") })) {
            startOk()
            var reply: JSONObject? = null
            // Another thread asks while the finished session is still being cleaned up.
            out.whileFreeing = {
                out.whileFreeing = {}
                kotlin.concurrent.thread { reply = start(to = FakeClient()) }.join()
            }
            end()
            assertTrue("$reply", reply!!.getBoolean("ok"))
            desk.stop(owner, reply!!.getString("session"))
        }
        assertEquals("busy only while somebody really reads", true, start(uid = other).getBoolean("ok"))
    }

    @Test fun `the client may start again from inside the end event`() {
        var again: JSONObject? = null
        val eager = object : SpeechClient {
            override fun send(json: String) { if (again == null) again = start(to = client) }
            override fun linkToDeath(onDeath: () -> Unit): () -> Unit = {}
        }
        start(to = eager)
        out.runs[0].onEnd(null)
        assertTrue(again!!.getBoolean("ok"))
    }

    @Test fun `a start that is overtaken by the last unbind never plays`() {
        out.duringAcquire = { desk.stopAll("service") }
        val id = startOk()
        assertTrue(out.runs.isEmpty())
        assertEvents(client, mapOf("t" to "stopped", "session" to id, "reason" to "service"))
        assertEverythingFreed()
        out.duringAcquire = {}
        client.events.clear()
        startOk() // still bound through another intent: works again
        assertEquals(1, out.runs.size)
    }

    @Test fun `after the service is destroyed nothing plays any more`() {
        val first = startOk()
        desk.close()
        assertEvents(client, mapOf("t" to "stopped", "session" to first, "reason" to "service"))
        client.events.clear()
        val id = startOk()
        assertEvents(client, mapOf("t" to "stopped", "session" to id, "reason" to "service"))
        assertEquals(1, out.runs.size)
        assertEverythingFreed()
    }

    @Test fun `an unexpected failure while starting leaves nothing taken`() {
        out.duringAcquire = { throw IllegalStateException("receiver") }
        assertRefused("audio_busy", start())
        assertEverythingFreed()
        assertEvents(client)
    }

    @Test fun `one failing clean-up does not keep the others from running`() {
        val events = ArrayList<String>()
        val playback = SpeechPlayback(owner, events::add)
        var freed = false
        playback.accept()
        playback.onEnd { freed = true }
        playback.onEnd { throw IllegalStateException("unregister") }
        playback.done()
        assertTrue(freed)
        assertEquals(1, events.size)
    }

    @Test fun `the longest text is far below the Binder limit`() = assertTrue(SpeechDesk.MAX_TEXT * 2 <= 64 * 1024)
}
