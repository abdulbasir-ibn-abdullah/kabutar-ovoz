// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import uz.oqkabutar.speech.model.ModelCatalog.LID
import uz.oqkabutar.speech.model.ModelCatalog.UZ
import uz.oqkabutar.speech.model.ModelCatalog.VAD
import uz.oqkabutar.speech.model.ModelCatalog.VOICE_UZ
import java.io.File

class AutoInstallTest {
    private val none = emptySet<ModelFile>()

    private fun plan(present: Set<ModelFile> = none, removed: Set<ModelFile> = none, asr: Boolean = true, tts: Boolean = true) =
        AutoInstallPlan.missing({ asr }, { tts }, { it in present }, { it in removed })

    // --- What is missing ---

    @Test fun `a new phone gets Uzbek recognition with its helpers and the voice`() {
        assertEquals(listOf(InstallPart(UZ.asr, listOf(VAD, LID, UZ.asr)), InstallPart(VOICE_UZ, listOf(VOICE_UZ))), plan())
    }

    @Test fun `only what is missing is counted`() {
        val parts = plan(present = setOf(VAD, LID))
        assertEquals(listOf(UZ.asr), parts[0].files)
        assertEquals(UZ.asr.download + VOICE_UZ.download, parts.sumOf { it.bytes })
        assertTrue(plan(present = setOf(VAD, LID, UZ.asr, VOICE_UZ)).isEmpty())
        // The language-id file alone is fetched by the older ensureLid path.
        assertTrue(plan(present = setOf(VAD, UZ.asr, VOICE_UZ)).isEmpty())
    }

    @Test fun `what the user deleted stays deleted`() {
        assertEquals(listOf(VOICE_UZ), plan(removed = setOf(UZ.asr)).map { it.main })
        assertEquals(listOf(UZ.asr), plan(removed = setOf(VOICE_UZ)).map { it.main })
        assertTrue(plan(removed = setOf(UZ.asr, VOICE_UZ)).isEmpty())
    }

    @Test fun `nothing is downloaded for an engine this build does not have`() {
        assertEquals(listOf(UZ.asr), plan(tts = false).map { it.main })
        assertEquals(listOf(VOICE_UZ), plan(asr = false).map { it.main })
        assertTrue(plan(asr = false, tts = false).isEmpty())
    }

    @Test fun `native libraries are loaded only when a file is really missing`() {
        val unused = { error("must not load the library") }
        assertTrue(AutoInstallPlan.missing(unused, unused, { true }, { false }).isEmpty())
        assertTrue(AutoInstallPlan.missing(unused, unused, { false }, { true }).isEmpty())
    }

    @Test fun `the run says what it contains`() {
        assertEquals(InstallContent.BOTH, AutoInstallPlan.content(plan()))
        assertEquals(InstallContent.SPEECH, AutoInstallPlan.content(plan(removed = setOf(VOICE_UZ))))
        assertEquals(InstallContent.VOICE, AutoInstallPlan.content(plan(removed = setOf(UZ.asr))))
        assertNull(AutoInstallPlan.content(emptyList()))
        // The voice screen offers cancel only for a run that brings the voice.
        assertTrue(source("tts/TtsActivity.kt").substringAfter("fun voiceIsComing()").substringBefore("\n").contains("bringsVoice"))
    }

    @Test fun `a voice-only run does not promise speech recognition`() {
        assertEquals(listOf(true, false, true), InstallContent.entries.map { it.speech })
        assertEquals(listOf(false, true, true), InstallContent.entries.map { it.voice })
        // The main screen: the status line, the Speak button and "open models" all ask for a run that brings speech.
        val main = source("MainActivity.kt")
        assertFalse(main.contains("AutoInstaller.isRunning"))
        assertTrue(main.substringAfter("fun waitingForUzbek()").substringBefore("\n").contains("AutoInstaller.bringsSpeech"))
        assertTrue(main.substringAfter("fun onMicPressed()").substringBefore("hasMicPermission").contains("!waitingForUzbek()) showModelDialog()"))
        assertTrue(main.substringAfter("fun openModelsIfAsked(").substringBefore("\n    }").contains("!waitingForUzbek()"))
        assertTrue(main.substringAfter("fun showIdle()").substringBefore("\n    }").contains("if (waitingForUzbek()) R.string.auto_wait"))
    }

    @Test fun `the size shown is the real transfer size`() {
        assertEquals(98, AutoInstallPlan.megabytes(plan()))
        for (f in ModelCatalog.ALL_FILES) assertTrue(f.name, f.download in 1..f.size)
    }

    // --- When it may start ---

    @Test fun `cancel lasts for the session, a later open starts again`() {
        var now = 0L
        val policy = AutoInstallPolicy { now }
        policy.screenStarted()
        policy.opened(fresh = true)
        assertTrue(policy.mayStart)
        policy.cancelled()
        assertFalse(policy.mayStart)
        policy.screenStopped()
        now += 60_000
        policy.screenStarted() // came back a minute later, or rotated
        assertFalse(policy.mayStart)
        policy.screenStopped()
        now += AutoInstallPolicy.LATER_MS
        policy.screenStarted()
        assertTrue(policy.mayStart)
        policy.cancelled()
        policy.opened(fresh = true)
        assertTrue(policy.mayStart)
    }

    @Test fun `time spent on the app's other screens is not time away`() {
        var now = 0L
        val policy = AutoInstallPolicy { now }
        policy.screenStarted()
        policy.cancelled()
        policy.screenStarted() // the next screen starts before the old one stops
        policy.screenStopped()
        now += 2 * AutoInstallPolicy.LATER_MS
        policy.screenStarted()
        policy.screenStopped()
        assertFalse(policy.mayStart)
        policy.screenStopped()
        now += AutoInstallPolicy.LATER_MS
        policy.screenStarted()
        assertTrue(policy.mayStart)
    }

    @Test fun `every screen of the app is counted, start and stop`() {
        val screens = File(app, "src/main/java/uz/oqkabutar/speech").walk().filter { it.extension == "kt" }
            .map { it.name to it.readText() }.filter { Regex(""": Activity\(\)""").containsMatchIn(it.second) }.toList()
        assertEquals(4, screens.size)
        for ((name, src) in screens) {
            fun body(f: String) = src.substringAfter("override fun $f() {", "").substringBefore("\n    }")
            assertTrue(name, body("onStart").contains("AutoInstaller.screenStarted()"))
            assertTrue(name, body("onStop").contains("AutoInstaller.screenStopped()"))
        }
    }

    @Test fun `another app opening the voice screen does not undo a cancel`() {
        val call = source("tts/TtsActivity.kt").substringAfter("AutoInstaller.opened(").substringBefore("\n")
        assertTrue(call, call.contains("fresh = false"))
    }

    @Test fun `no network is retried on the next return, other failures on a later open`() {
        val policy = AutoInstallPolicy { 0 }
        policy.opened(fresh = true)
        policy.failed("network")
        assertTrue(policy.mayStart)
        for (code in listOf("bad_checksum", "no_space", "http_404")) {
            policy.failed(code) // must not fetch the same megabytes again and again
            assertFalse(code, policy.mayStart)
            policy.opened(fresh = true)
            assertTrue(code, policy.mayStart)
        }
    }

    @Test fun `a broken transfer is not repeated on every return`() {
        var now = 0L
        val policy = AutoInstallPolicy { now }
        policy.opened(fresh = true)
        policy.failed("interrupted")
        policy.opened(fresh = true)
        assertFalse(policy.mayStart)
        now += 2 * 60_000
        assertTrue(policy.mayStart)
        policy.failed("interrupted")
        now += 2 * 60_000
        assertFalse("the pause doubles", policy.mayStart)
        now += 2 * 60_000
        assertTrue(policy.mayStart)
        repeat(20) { policy.failed("interrupted") }
        now += AutoInstallPolicy.LATER_MS
        assertTrue("never longer than half an hour", policy.mayStart)
    }

    // --- Running ---

    private val background = ArrayDeque<() -> Unit>()
    private val main = ArrayDeque<() -> Unit>()
    private var changes = 0
    private val policy = AutoInstallPolicy { 0 }
    private val runner = AutoInstallRunner({ background += it }, { main += it }, policy).apply { listeners += { changes++ } }
    private fun drain(q: ArrayDeque<() -> Unit>) { while (q.isNotEmpty()) q.removeFirst()() }
    private fun job(bytes: Long, work: ((Int) -> Unit) -> Unit) = AutoInstallRunner.Job(bytes) { progress, _ -> work(progress) }

    @Test fun `progress covers all parts by size`() {
        val seen = ArrayList<Int?>()
        runner.listeners += { seen += runner.percent }
        runner.start(listOf(job(300) { p -> p(50); p(100) }, job(700) { p -> p(0); p(50) }))
        runner.start(listOf(job(1) { error("a second run must not start") }))
        assertEquals(0, runner.percent)
        drain(background); drain(main)
        assertEquals(listOf(0, 15, 30, 65, null), seen.distinct())
        assertNull(runner.problem)
    }

    @Test fun `cancel is immediate, stops the work and is no failure`() {
        var reached = false
        runner.start(listOf(job(10) { p -> p(10); reached = true }, job(10) { reached = true }))
        runner.cancel()
        assertNull(runner.percent)
        assertFalse(policy.mayStart)
        drain(background); drain(main)
        assertFalse(reached)
        assertNull(runner.percent)
        assertNull(runner.problem)
    }

    @Test fun `cancel closes a waiting connection, but not on the main thread`() {
        var closed = 0
        lateinit var signal: CancelSignal
        runner.start(listOf(AutoInstallRunner.Job(10) { _, s -> signal = s; s.onCancel { closed++ } }))
        background.removeFirst()()
        runner.cancel()
        assertTrue(signal.isCancelled)
        assertEquals(0, closed)
        drain(background)
        assertEquals(1, closed)
        signal.onCancel { closed++ } // the next file connects after the cancel
        assertEquals(2, closed)
        signal.onCancel(null)
    }

    @Test fun `success forgets earlier interruptions`() {
        var now = 0L
        val policy = AutoInstallPolicy { now }
        repeat(4) { policy.failed("interrupted") }
        now += AutoInstallPolicy.LATER_MS
        policy.succeeded()
        policy.failed("interrupted")
        now += 2 * 60_000
        assertTrue(policy.mayStart)
    }

    @Test fun `errors in the middle of a file are not taken for a missing network`() {
        assertEquals("interrupted", ModelManager.transferCode(java.net.SocketTimeoutException()))
        assertEquals("interrupted", ModelManager.transferCode(java.io.EOFException()))
        assertEquals("bad_checksum", ModelManager.transferCode(java.util.zip.ZipException()))
        assertEquals("error", ModelManager.transferCode(IllegalStateException()))
    }

    @Test fun `the engine is reloaded also after a failed or cancelled pack`() {
        assertTrue(source("model/AutoInstaller.kt").substringAfter("finally").substringBefore("}").contains("EngineProvider.reset()"))
    }

    @Test fun `a cancelled run cannot disturb the next one`() {
        runner.start(listOf(job(10) { p -> p(10) }))
        runner.cancel()
        policy.opened(fresh = true)
        runner.start(listOf(job(10) { p -> p(40) }))
        background.removeFirst()()
        drain(main)
        assertEquals(0, runner.percent)
        drain(background); repeat(2) { main.removeFirst()() } // 0 %, 40 %
        assertEquals(40, runner.percent)
    }

    @Test fun `a failure is reported and the rest is not tried`() {
        runner.start(listOf(job(10) { throw ModelManager.ModelException("no_space") }, job(10) { error("must not run") }))
        drain(background); drain(main)
        assertNull(runner.percent)
        assertEquals("no_space", runner.problem)
        assertFalse(policy.mayStart)
        runner.forgetProblem()
        assertNull(runner.problem)
        policy.opened(fresh = true)
        runner.start(listOf(job(10) { }))
        assertNull(runner.problem)
    }

    // --- Wiring (text checks) ---

    private val app = if (File("src/main").isDirectory) File(".") else File("app")
    private fun source(path: String) = File(app, "src/main/java/uz/oqkabutar/speech/$path").readText()

    @Test fun `deleting is remembered, installing forgets it, a damaged file is not a deletion`() {
        val m = source("model/ModelManager.kt")
        fun body(start: String) = m.substringAfter(start).substringBefore("\n    }")
        assertTrue(body("fun delete(ctx").contains("setRemoved(ctx, pack.asr, true)"))
        assertTrue(body("fun deleteVoice(ctx").contains("setRemoved(ctx, ModelCatalog.VOICE_UZ, true)"))
        assertTrue(body("private fun downloadFiles").contains("setRemoved(ctx, f, false)"))
        assertTrue(body("fun importFrom").contains("setRemoved(ctx, match, false)"))
        assertFalse(m.substringAfter("fun deleteVoiceIfDamaged").substringBefore("\n\n").contains("setRemoved"))
    }

    @Test fun `both ways into the app start the download`() {
        assertTrue(source("MainActivity.kt").contains("AutoInstaller.opened("))
        assertTrue(source("tts/TtsActivity.kt").contains("AutoInstaller.opened("))
    }
}
