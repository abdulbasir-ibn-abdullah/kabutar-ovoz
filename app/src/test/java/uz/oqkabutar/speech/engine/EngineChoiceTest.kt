// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/** The stub's invented text may only ever appear in a debug build that has no engine at all. */
class EngineChoiceTest {
    @Test fun `the stub is for debug builds without the native engine`() {
        for (native in listOf(false, true)) for (pack in listOf(false, true)) for (debug in listOf(false, true)) {
            val expected = when {
                native && pack -> EngineChoice.REAL
                !native && debug -> EngineChoice.STUB
                else -> EngineChoice.UNAVAILABLE
            }
            assertEquals("native=$native pack=$pack debug=$debug", expected, EngineChoice.of(native, pack, debug))
        }
    }

    @Test fun `an engine that is not ready never returns text`() {
        val engine = UnavailableEngine("none")
        assertEquals(false, engine.isReady())
        val e = assertThrows(IllegalStateException::class.java) { engine.transcribe(FloatArray(16_000), 16_000, "uz") }
        assertEquals("engine_not_ready", e.message)
    }
}
