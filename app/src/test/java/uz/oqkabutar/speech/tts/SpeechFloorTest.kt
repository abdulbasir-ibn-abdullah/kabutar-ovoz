// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.tts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import uz.oqkabutar.speech.engine.LeaseSlot

class SpeechFloorTest {
    private val floor = SpeechFloor()
    private val lost = ArrayList<String>()

    @Test fun `only one turn at a time`() {
        val turn = floor.tryTake { lost += it }
        assertNotNull(turn)
        assertNull(floor.tryTake { })
        floor.release(turn)
        assertNotNull(floor.tryTake { })
        assertEquals(emptyList<String>(), lost)
    }

    @Test fun `the app's own screen takes the turn over`() {
        floor.tryTake { lost += "client:$it" }
        val screen = floor.take { lost += "screen:$it" }
        assertEquals(listOf("client:app"), lost)
        assertNull(floor.tryTake { })
        floor.release(screen)
        assertNotNull(floor.tryTake { })
    }

    @Test fun `interrupt tells the holder once and frees the floor`() {
        floor.tryTake { lost += it }
        floor.interrupt("recording")
        floor.interrupt("recording")
        assertEquals(listOf("recording"), lost)
        assertNotNull(floor.tryTake { })
    }

    @Test fun `an old turn cannot free a newer one`() {
        val old = floor.tryTake { }
        floor.interrupt("recording")
        floor.tryTake { }
        floor.release(old)
        floor.release(null)
        assertNull(floor.tryTake { })
    }

    @Test fun `starting to record silences speech, a refused attempt does not`() {
        val lease = LeaseSlot { floor.interrupt("recording") }
        val first = lease.tryAcquire()
        assertEquals(true, lease.isHeld)
        floor.tryTake { lost += it }
        assertNull(lease.tryAcquire())
        assertEquals(emptyList<String>(), lost)
        lease.release(first)
        assertEquals(false, lease.isHeld)
        lease.tryAcquire()
        assertEquals(listOf("recording"), lost)
    }
}
