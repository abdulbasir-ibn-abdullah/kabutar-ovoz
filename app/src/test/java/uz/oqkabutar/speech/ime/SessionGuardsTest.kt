// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import uz.oqkabutar.speech.audio.PendingLimit
import uz.oqkabutar.speech.live.LiveEvent
import java.io.File

class SessionGuardsTest {
    @Test fun pendingChunksAreBounded() {
        val p = PendingLimit(2)
        assertTrue(p.tryEnter())
        assertTrue(p.tryEnter())
        assertFalse(p.tryEnter())
        p.leave()
        assertTrue(p.tryEnter())
        assertFalse(p.tryEnter())
    }

    @Test fun onlyNewTextCountsAsSpeech() {
        val f = SpeechActivity()
        assertFalse(f.isSpeech(LiveEvent.Partial(0, "uz", "")))
        assertTrue(f.isSpeech(LiveEvent.Partial(0, "uz", "salom")))
        assertFalse(f.isSpeech(LiveEvent.Partial(0, "uz", "salom")))
        assertTrue(f.isSpeech(LiveEvent.Commit(0, "uz", "salom")))
        assertFalse(f.isSpeech(LiveEvent.Commit(0, "uz", " ")))
        assertFalse(f.isSpeech(LiveEvent.LanguageChanged(1, "ru")))
        assertFalse(f.isSpeech(LiveEvent.PackMissing("ru")))
    }

    @Test fun setupScreenIsNotExported() {
        val manifest = listOf("app/src/main/AndroidManifest.xml", "src/main/AndroidManifest.xml").map(::File).first { it.isFile }.readText()
        val activity = manifest.substringAfter(".ime.VoiceSetupActivity").substringBefore("/>")
        assertEquals("false", Regex("""android:exported="(\w+)"""").find(activity)?.groupValues?.get(1))
    }
}
