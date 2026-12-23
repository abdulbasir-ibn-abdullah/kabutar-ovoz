// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.tts

import android.content.ComponentCallbacks2
import android.media.AudioManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TtsAudioRulesTest {
    @Test fun `speaks only when the sound was granted`() {
        var spoken = 0
        var refused = 0
        fun run(result: Int) = TtsRules.playIfGranted(result, { spoken++ }, { refused++ })
        run(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
        run(AudioManager.AUDIOFOCUS_REQUEST_DELAYED)
        assertEquals(0 to 2, spoken to refused)
        run(AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        assertEquals(1 to 2, spoken to refused)
    }

    @Test fun `every focus loss stops speech, also the one that allows ducking`() {
        for (c in listOf(AudioManager.AUDIOFOCUS_LOSS, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK)) {
            assertTrue(TtsRules.stopsOnFocus(c))
        }
        assertFalse(TtsRules.stopsOnFocus(AudioManager.AUDIOFOCUS_GAIN))
    }

    @Suppress("DEPRECATION")
    @Test fun `memory pressure frees the voice, merely leaving the screen does not`() {
        for (l in listOf(
            ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW, ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL,
            ComponentCallbacks2.TRIM_MEMORY_BACKGROUND, ComponentCallbacks2.TRIM_MEMORY_COMPLETE,
        )) assertTrue("$l", TtsRules.releasesOnTrim(l))
        assertFalse(TtsRules.releasesOnTrim(ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE))
        assertFalse(TtsRules.releasesOnTrim(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN))
    }
}
