// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.service

import org.junit.Assert.assertEquals
import org.junit.Test

class StreamWatchdogTest {
    private val none = StreamWatchdog.Action.NONE
    private val cancel = StreamWatchdog.Action.CANCEL
    private val end = StreamWatchdog.Action.FORCE_END

    @Test fun silentPipeIsCancelledOnce() {
        val w = StreamWatchdog(0)
        assertEquals(none, w.check(9_999))
        assertEquals(cancel, w.check(10_000))
        assertEquals(none, w.check(10_500))
    }

    @Test fun bytesPostponeTheCancel() {
        val w = StreamWatchdog(0)
        w.onBytes(8_000)
        assertEquals(none, w.check(17_999))
        assertEquals(cancel, w.check(18_000))
    }

    @Test fun stoppedSessionIsForceEndedAfterFiveSeconds() {
        val w = StreamWatchdog(0)
        w.onBytes(9_000)
        w.onStop(9_500)
        w.onStop(12_000) // takroriy stop muddatni surmaydi
        assertEquals(none, w.check(14_499))
        assertEquals(end, w.check(14_500))
        assertEquals(none, w.check(30_000))
    }

    @Test fun cancelledStuckSessionIsForceEnded() {
        val w = StreamWatchdog(0)
        assertEquals(cancel, w.check(10_000))
        w.onStop(10_000)
        assertEquals(end, w.check(15_000))
    }
}
