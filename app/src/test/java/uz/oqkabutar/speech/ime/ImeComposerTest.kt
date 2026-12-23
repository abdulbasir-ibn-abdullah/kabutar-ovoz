// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.ime

import org.junit.Assert.assertEquals
import org.junit.Test

/** InputConnection o'rniga: matn + kursor/belgilash + composing oralig'i (Android semantikasi). */
private class FakeEditor(initial: String = "", cursor: Int = initial.length) : ImeEditor {
    val sb = StringBuilder(initial)
    var s0 = cursor
    var s1 = cursor
    var c0 = -1
    var c1 = -1
    var calls = 0

    override fun textBefore(n: Int): CharSequence = sb.substring(maxOf(0, s0 - n), s0)
    override fun textAfter(n: Int): CharSequence = sb.substring(s1, minOf(sb.length, s1 + n))
    override fun hasSelection() = s0 != s1

    private fun put(text: String): Int {
        calls++
        val a = if (c0 >= 0) c0 else s0
        val b = if (c0 >= 0) c1 else s1
        sb.replace(a, b, text)
        return a
    }

    override fun setComposing(text: String) {
        val a = put(text)
        c0 = a; c1 = a + text.length; s0 = c1; s1 = c1
    }

    override fun commit(text: String, cursorAtEnd: Boolean) {
        val a = put(text)
        c0 = -1; c1 = -1
        s0 = if (cursorAtEnd) a + text.length else a
        s1 = s0
    }

    override fun finishComposing() { calls++; c0 = -1; c1 = -1 }

    fun userCursor(pos: Int) { s0 = pos; s1 = pos }
    override fun toString() = sb.toString()
}

class ImeComposerTest {
    @Test fun partialIsComposingThenCommitted() {
        val e = FakeEditor()
        val c = ImeComposer(e)
        c.partial(0, "salom")
        assertEquals("Salom", e.toString())
        assertEquals(0, e.c0)
        c.partial(0, "salom do'stim")
        assertEquals("Salom do'stim", e.toString())
        c.commit(0, "Salom, do'stim.")
        assertEquals("Salom, do'stim.", e.toString())
        assertEquals(-1, e.c0)
        c.partial(1, "qalaysan")
        c.commit(1, "Qalaysan?")
        assertEquals("Salom, do'stim. Qalaysan?", e.toString())
    }

    @Test fun midSentenceInsertKeepsCursorBeforeTrailingSpace() {
        val e = FakeEditor("Bugun yaxshi.", 5)
        val c = ImeComposer(e)
        c.commit(0, "Havo")
        assertEquals("Bugun havo yaxshi.", e.toString())
        assertEquals("Bugun havo".length, e.s0)
        c.commit(0, ",")
        assertEquals("Bugun havo, yaxshi.", e.toString())
    }

    @Test fun selectionIsReplaced() {
        val e = FakeEditor("Men Toshkentga bordim.")
        e.s0 = 4; e.s1 = 14
        val c = ImeComposer(e)
        c.partial(0, "Samarqandga")
        c.commit(0, "Samarqandga")
        assertEquals("Men samarqandga bordim.", e.toString())
    }

    @Test fun emptyPartialDoesNotDeleteSelection() {
        val e = FakeEditor("abc")
        e.s0 = 0; e.s1 = 3
        val c = ImeComposer(e)
        c.partial(0, "")
        assertEquals("abc", e.toString())
        assertEquals(0, e.calls)
    }

    @Test fun emptyPartialClearsOwnComposingText() {
        val e = FakeEditor("Abc.")
        val c = ImeComposer(e)
        c.partial(0, "xato")
        c.partial(0, "")
        assertEquals("Abc.", e.toString())
        assertEquals(-1, e.c0)
    }

    @Test fun userCursorMoveDoesNotDuplicateWords() {
        val e = FakeEditor("Oxiri.")
        e.userCursor(0)
        val c = ImeComposer(e)
        c.partial(0, "bugun havo")
        e.userCursor(e.sb.length)
        c.onSelectionUpdate(e.s0, e.s1, e.c0, e.c1)
        assertEquals(-1, e.c0)
        c.commit(0, "bugun havo yaxshi.")
        assertEquals("Bugun havo Oxiri. Yaxshi.", e.toString())
    }

    @Test fun movedCursorIsDetectedEvenWithoutSelectionCallback() {
        val e = FakeEditor("Oxiri.")
        e.userCursor(0)
        val c = ImeComposer(e)
        c.partial(0, "bugun")
        e.userCursor(e.sb.length)
        c.partial(0, "bugun havo")
        assertEquals("Bugun Oxiri. Havo", e.toString())
    }

    @Test fun staleSelectionCallbackWithoutComposingRegionIsIgnored() {
        val e = FakeEditor()
        val c = ImeComposer(e)
        c.commit(0, "Bir.")
        c.partial(0, "ikki")
        c.onSelectionUpdate(4, 4, -1, -1) // commit'dan kechikib kelgan xabar
        c.partial(0, "ikki uch")
        assertEquals("Bir. Ikki uch", e.toString())
        assertEquals(4, e.c0)
    }

    @Test fun clearedFieldDoesNotGetOldWordsAgain() {
        val e = FakeEditor()
        val c = ImeComposer(e)
        c.partial(0, "salom dunyo")
        e.sb.setLength(0); e.userCursor(0); e.c0 = -1; e.c1 = -1 // ilova "yuborish"dan keyin tozaladi
        c.commit(0, "salom dunyo")
        assertEquals("", e.toString())
        c.commit(1, "yangi")
        assertEquals("Yangi", e.toString())
    }

    @Test fun skippedWordsAreConsumedAcrossSplitCommits() {
        val e = FakeEditor()
        val c = ImeComposer(e)
        c.partial(0, "bir ikki uch")
        c.detach()
        c.commit(0, "bir")
        c.commit(0, "ikki uch to'rt")
        assertEquals("Bir ikki uch to'rt", e.toString())
    }

    @Test fun endKeepsTextAndIgnoresLaterEvents() {
        val e = FakeEditor()
        val c = ImeComposer(e)
        c.partial(0, "salom")
        c.end()
        assertEquals(-1, e.c0)
        c.commit(0, "Salom.")
        assertEquals("Salom", e.toString())
    }

    @Test fun abandonedComposerNeverTouchesTheEditor() {
        val e = FakeEditor()
        val c = ImeComposer(e)
        c.partial(0, "salom")
        val calls = e.calls
        c.abandon()
        c.partial(0, "salom maxfiy")
        c.commit(0, "Salom maxfiy.")
        c.detach()
        c.end()
        c.onSelectionUpdate(0, 0, 0, 5)
        assertEquals(calls, e.calls)
    }

    @Test fun partialsCanBeDisabled() {
        val e = FakeEditor()
        val c = ImeComposer(e, partials = false)
        c.partial(0, "salom")
        assertEquals("", e.toString())
        c.commit(0, "salom.")
        assertEquals("Salom.", e.toString())
    }

    private fun FakeEditor.appClears() { sb.setLength(0); userCursor(0); c0 = -1; c1 = -1 }

    @Test fun appClearingCommittedTextIsDetected() {
        val e = FakeEditor()
        val c = ImeComposer(e)
        c.commit(0, "salom")
        assertEquals(false, c.clearedByApp(5, 5))
        e.appClears()
        assertEquals(true, c.clearedByApp(0, 0))
    }

    @Test fun appClearingComposingTextIsDetected() {
        val e = FakeEditor()
        val c = ImeComposer(e)
        c.partial(0, "salom")
        e.appClears()
        assertEquals(true, c.clearedByApp(0, 0))
    }

    @Test fun emptyFieldBeforeAnyTextIsNotAClear() {
        assertEquals(false, ImeComposer(FakeEditor()).clearedByApp(0, 0))
    }

    @Test fun cursorAtStartOfNonEmptyFieldIsNotAClear() {
        val e = FakeEditor()
        val c = ImeComposer(e)
        c.commit(0, "salom")
        e.userCursor(0)
        assertEquals(false, c.clearedByApp(0, 0))
    }

    @Test fun removingOwnComposingTextIsNotAClear() {
        val e = FakeEditor()
        val c = ImeComposer(e)
        c.partial(0, "xato")
        c.partial(0, "")
        assertEquals(false, c.clearedByApp(0, 0))
    }

    @Test fun keyboardBackspaceThatEmptiesTheFieldIsNotAClear() {
        val e = FakeEditor()
        val c = ImeComposer(e)
        c.commit(0, "a")
        c.beforeDelete()
        e.appClears()
        assertEquals(false, c.clearedByApp(0, 0))
    }

    @Test fun backspaceThatLeavesTextKeepsClearDetection() {
        val e = FakeEditor()
        val c = ImeComposer(e)
        c.commit(0, "salom")
        c.beforeDelete()
        e.appClears() // keyin ilova "Yuborish" bilan tozaladi
        assertEquals(true, c.clearedByApp(0, 0))
    }
}
