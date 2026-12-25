// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import uz.oqkabutar.speech.tts.TtsActivity
import java.io.File

/** The public contract is frozen (docs/PROTOCOL.md); clients write the Binder transactions by hand. */
class WireContractTest {
    private val app = if (File("src/main").isDirectory) File(".") else File("app")
    private fun read(path: String) = File(app.absoluteFile.normalize().parentFile, path).readText()

    /** The order gives the transaction codes: only ever add at the end. */
    private val methods = listOf(
        "int apiVersion()",
        "String transcribe(in Uri audio, String language)",
        "String startStream(in ParcelFileDescriptor pcm, String options, IBinder callback)",
        "void stopStream(String session)",
        "void cancelStream(String session)",
        "void setStreamOptions(String session, String options)",
        "String startSpeech(String text, String options, IBinder callback)",
        "void stopSpeech(String session)",
    )

    @Test fun `method order and signatures are frozen`() {
        val aidl = read("app/src/main/aidl/uz/oqkabutar/speech/ISpeechService.aidl").lines()
            .map { it.trim() }.filter { it.endsWith(");") && !it.startsWith("//") }.map { it.removeSuffix(";") }
        assertEquals(methods, aidl)
        assertEquals(5, SpeechService.API_VERSION)
    }

    @Test fun `the document lists the same methods and every speech code`() {
        val doc = read("docs/PROTOCOL.md")
        methods.forEachIndexed { i, m -> assertTrue(m, doc.contains("| $i | `$m` |")) }
        val section = doc.substringAfter("## Reading aloud").substringBefore("\n## ")
        for (code in listOf(
            "bad_args", "too_long", "tts_unavailable", "no_voice", "nothing_to_read", "busy", "recording", "audio_busy",
            "voice_damaged", "audio_output", "engine_failed", "client", "replaced", "audio_focus", "headphones", "app", "service",
        )) assertTrue(code, section.contains("`$code`"))
        assertTrue(section.contains(SpeechDesk.MAX_TEXT.toString()))
        assertTrue(section.contains(TtsActivity.ACTION_VOICE))
    }

    @Test fun `engine codes are reduced to the documented ones`() {
        assertEquals("voice_damaged", PhoneSpeechOutput.publicCode("voice_damaged"))
        assertEquals("audio_output", PhoneSpeechOutput.publicCode("audio_output"))
        for (c in listOf("voice_not_loaded", "synthesis_failed", "error", "anything")) assertEquals("engine_failed", PhoneSpeechOutput.publicCode(c))
    }

    @Test fun `the voice screen can be opened by its action`() {
        val activity = read("app/src/main/AndroidManifest.xml").substringAfter("android:name=\".tts.TtsActivity\"").substringBefore("</activity>")
        assertTrue(activity.contains("android:exported=\"true\""))
        assertTrue(activity.contains("android:name=\"${TtsActivity.ACTION_VOICE}\""))
        assertTrue(activity.contains("android.intent.category.DEFAULT"))
        // Exported: nothing from the caller's intent may be used except its action.
        val screen = read("app/src/main/java/uz/oqkabutar/speech/tts/TtsActivity.kt")
        assertFalse(Regex("""intent\??\.(data|extras|get\w*Extra|clipData)|getIntent""").containsMatchIn(screen))
    }

    @Test fun `log lines about reading carry no text`() {
        for (f in listOf("SpeechDesk", "SpeechPlayback", "SpeechEventJson", "PhoneSpeechOutput", "SpeechService")) {
            read("app/src/main/java/uz/oqkabutar/speech/service/$f.kt").lines()
                .filter { it.contains("Log.") }
                .forEach { assertFalse(it, Regex("sentence|text|chunk|message|options").containsMatchIn(it)) }
        }
    }

    @Test fun `speech ends when the service loses its clients`() {
        val unbind = read("app/src/main/java/uz/oqkabutar/speech/service/SpeechService.kt").substringAfter("fun onUnbind").substringBefore("return false")
        assertTrue(unbind.contains("stopAll("))
        assertTrue(read("app/src/main/java/uz/oqkabutar/speech/service/SpeechService.kt").substringAfter("fun onDestroy").contains("speechDesk.close()"))
    }
}
