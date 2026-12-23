// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import uz.oqkabutar.speech.engine.LeaseSlot
import uz.oqkabutar.speech.model.SpeechPrefs

class VoiceChoicesTest {
    @Test fun onlyOneHolderAtATime() {
        val slot = LeaseSlot()
        val a = slot.tryAcquire()
        assertNotNull(a)
        assertNull(slot.tryAcquire())
        slot.release(a)
        assertNotNull(slot.tryAcquire())
    }

    @Test fun staleReleaseDoesNotFreeTheNewHolder() {
        val slot = LeaseSlot()
        val a = slot.tryAcquire()
        slot.release(a)
        slot.tryAcquire()
        slot.release(a)
        slot.release(null)
        assertNull(slot.tryAcquire())
    }

    @Test fun languageCyclesThroughAutoAndThree() {
        assertEquals(listOf("uz", "ru", "en", "auto"), generateSequence("auto") { VoiceChoices.nextLang(it) }.drop(1).take(4).toList())
        assertEquals("auto", VoiceChoices.nextLang("garbage"))
    }

    @Test fun scriptCycles() {
        assertEquals(SpeechPrefs.SCRIPT_LATN2027, VoiceChoices.nextScript(SpeechPrefs.SCRIPT_LATN))
        assertEquals(SpeechPrefs.SCRIPT_CYRL, VoiceChoices.nextScript(SpeechPrefs.SCRIPT_LATN2027))
        assertEquals(SpeechPrefs.SCRIPT_LATN, VoiceChoices.nextScript(SpeechPrefs.SCRIPT_CYRL))
        assertEquals(SpeechPrefs.SCRIPT_LATN, VoiceChoices.nextScript(SpeechPrefs.SCRIPT_MIXED))
    }
}
