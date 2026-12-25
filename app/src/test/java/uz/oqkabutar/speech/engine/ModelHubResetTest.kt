// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.engine

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** M2: reset() jonli sessiya ketayotganda native tutqichlarni bo'shatmasligi kerak. */
class ModelHubResetTest {
    private val freed = mutableListOf<Long>()

    @Before
    fun setUp() {
        freed.clear()
        ModelHub.nativeFree = { synchronized(freed) { freed += it } }
        ModelHub.nativeLidFree = { }
        ModelHub.run { ModelHub.putAsrForTest("p", 42L) }
    }

    @After
    fun tearDown() {
        ModelHub.run { while (ModelHub.isResetPending()) ModelHub.sessionEnded() }
        ModelHub.reset()
        ModelHub.run { }
    }

    private fun drain() = ModelHub.run { }

    @Test
    fun resetWithoutSessionFreesNow() {
        ModelHub.reset(); drain()
        assertEquals(listOf(42L), freed)
        assertEquals(0, ModelHub.run { ModelHub.asrCountForTest() })
    }

    @Test
    fun resetDuringSessionIsDeferredUntilEnd() {
        ModelHub.run { ModelHub.sessionStarted() }
        ModelHub.reset(); drain()
        assertTrue(freed.isEmpty())
        assertTrue(ModelHub.run { ModelHub.isResetPending() })
        assertEquals(1, ModelHub.run { ModelHub.asrCountForTest() })
        ModelHub.run { ModelHub.sessionEnded() }
        assertEquals(listOf(42L), freed)
        assertFalse(ModelHub.run { ModelHub.isResetPending() })
    }

    @Test
    fun aHoldCountsOnceHoweverOftenItIsReleased() {
        val screen = SessionHold()
        val stream = SessionHold()
        screen.take(); screen.take(); stream.take()
        ModelHub.reset(); drain()
        screen.release(); screen.release() // stop va abort ikkalasi ham bo'shatishi mumkin
        assertTrue("the other session still uses the model", freed.isEmpty())
        stream.release()
        assertEquals(listOf(42L), freed)
        SessionHold().release()
    }

    /** Ekrandagi yozish ham modelni ushlasin: har tugash yo'li (stopLive, abortLive) bo'shatadi. */
    @Test
    fun theScreenHoldsTheModelOnEveryPath() {
        val app = if (java.io.File("src/main").isDirectory) java.io.File(".") else java.io.File("app")
        val src = java.io.File(app, "src/main/java/uz/oqkabutar/speech/MainActivity.kt").readText()
        fun body(name: String) = src.substringAfter("private fun $name(").substringBefore("\n    }\n")
        val start = body("startLive")
        assertTrue(start.indexOf("hold.take()") in 0 until start.indexOf("NativeLive(app)"))
        for (end in listOf("stopLive", "abortLive")) assertTrue(end, body(end).substringAfter("finally").contains("hold.release()"))
    }

    @Test
    fun resetWaitsForAllSessions() {
        ModelHub.run { ModelHub.sessionStarted(); ModelHub.sessionStarted() }
        ModelHub.reset(); drain()
        ModelHub.run { ModelHub.sessionEnded() }
        assertTrue(freed.isEmpty())
        ModelHub.run { ModelHub.sessionEnded() }
        assertEquals(listOf(42L), freed)
    }
}
