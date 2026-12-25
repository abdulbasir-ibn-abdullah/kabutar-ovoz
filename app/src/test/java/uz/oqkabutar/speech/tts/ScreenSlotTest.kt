// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.tts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ScreenSlotTest {
    private val heard = ArrayList<String>()
    private val first = { heard += "first"; Unit }
    private val second = { heard += "second"; Unit }
    private val slot = ScreenSlot()

    @Test fun `a screen that stops late does not silence the newer one`() {
        assertFalse(slot.attach(first))
        assertFalse(slot.attach(first))
        assertTrue(slot.attach(second))
        assertFalse(slot.detach(first))
        slot.notifyOwner()
        assertEquals(listOf("second"), heard)
        assertTrue(slot.detach(second))
        assertTrue(slot.isEmpty)
        slot.notifyOwner()
        assertEquals(1, heard.size)
    }

    private val app = if (File("src/main").isDirectory) File(".") else File("app")
    private fun source(name: String) = File(app, "src/main/java/uz/oqkabutar/speech/tts/$name.kt").readText()

    @Test fun `the play button checks for a recording before it asks for the sound`() {
        val play = source("TtsActivity").substringAfter("private fun play()").substringBefore("\n    }\n")
        assertTrue(play.indexOf("EngineLease.isHeld") in 0 until play.indexOf("focus.request()"))
        // And once more after taking the turn: a recording may have started in between.
        val speak = source("TtsSession").substringAfter("fun speak(").substringBefore("\n    }\n")
        assertTrue(speak.indexOf("TtsFloor.take") in 0 until speak.indexOf("EngineLease.isHeld"))
        assertTrue(speak.indexOf("EngineLease.isHeld") < speak.indexOf("worker.execute"))
    }
}
