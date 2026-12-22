// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.live

import org.junit.Assert.assertEquals
import org.junit.Test

/** Oddiy satr ustidagi [TextTarget] — EditText o'rniga. */
private class FakeTarget(initial: String = "", cursor: Int = initial.length) : TextTarget {
    val sb = StringBuilder(initial)
    var s0 = cursor
    var s1 = cursor
    var live: IntRange? = null
    lateinit var ins: LiveTextInserter

    override val text: CharSequence get() = sb
    override val selStart: Int get() = s0
    override val selEnd: Int get() = s1
    override fun replace(start: Int, end: Int, with: String) {
        sb.replace(start, end, with)
        // EditText kabi: kursor o'zgarishi xabari (inserter o'z tahririni e'tiborsiz qoldiradi)
        if (s0 > end) { s0 += with.length - (end - start); s1 = s0 } else if (s0 > start) { s0 = start + with.length; s1 = s0 }
        ins.onSelectionChanged()
    }
    override fun select(pos: Int) { s0 = pos; s1 = pos; ins.onSelectionChanged() }
    override fun markLive(start: Int, end: Int) { live = if (end > start) start until end else null }

    /** Foydalanuvchi kursorni qo'ydi. */
    fun userCursor(pos: Int) { s0 = pos; s1 = pos; ins.onSelectionChanged() }
    fun userSelect(a: Int, b: Int) { s0 = a; s1 = b; ins.onSelectionChanged() }
    /** Foydalanuvchi o'zi yozdi/o'chirdi. */
    fun userReplace(start: Int, end: Int, with: String) {
        sb.replace(start, end, with)
        ins.onTextChanged(start, end - start, with.length)
        userCursor(start + with.length)
    }
}

private fun setup(initial: String = "", cursor: Int = initial.length): Pair<FakeTarget, LiveTextInserter> {
    val t = FakeTarget(initial, cursor)
    val i = LiveTextInserter(t)
    t.ins = i
    return t to i
}

class LiveTextInserterTest {
    @Test
    fun partialReplacedThenCommitted() {
        val (t, i) = setup()
        i.partial("Salom")
        assertEquals("Salom", t.sb.toString())
        assertEquals(0 until 5, t.live)
        i.partial("Salom do'stim")
        assertEquals("Salom do'stim", t.sb.toString())
        i.commit("Salom, do'stim.")
        assertEquals("Salom, do'stim.", t.sb.toString())
        assertEquals(null, t.live)
        i.partial("Qalaysan")
        assertEquals("Salom, do'stim. Qalaysan", t.sb.toString())
        i.commit("Qalaysan?")
        assertEquals("Salom, do'stim. Qalaysan?", t.sb.toString())
        assertEquals(t.sb.length, t.s0)
    }

    @Test
    fun continuesFromMovedCursorAndLowercasesMidSentence() {
        val (t, i) = setup()
        i.commit("Bugun havo yaxshi.")
        // Foydalanuvchi kursorni "havo" dan keyin qo'ydi va gapirdi
        t.userCursor("Bugun havo".length)
        i.partial("Juda")
        i.commit("Juda")
        assertEquals("Bugun havo juda yaxshi.", t.sb.toString())
        // keyingi matn ham shu joydan davom etadi
        i.commit("Ham")
        assertEquals("Bugun havo juda ham yaxshi.", t.sb.toString())
    }

    @Test
    fun selectedWordIsReplaced() {
        val (t, i) = setup("Men Toshkentga bordim.")
        t.userSelect(4, 14) // "Toshkentga"
        i.partial("Samarqandga")
        i.commit("Samarqandga")
        assertEquals("Men samarqandga bordim.", t.sb.toString())
    }

    @Test
    fun cursorMovedDuringPartialTakesEffectAfterCommit() {
        val (t, i) = setup("Oxiri.")
        t.userCursor(0)
        i.partial("Boshi")
        assertEquals("Boshi Oxiri.", t.sb.toString())
        t.userCursor(t.sb.length) // gapirayotganda oxiriga o'tdi
        i.commit("Boshi.")
        assertEquals("Boshi. Oxiri.", t.sb.toString())
        assertEquals(t.sb.length, t.s0) // kursor foydalanuvchi qo'ygan joyda qoldi
        i.commit("Yana")
        assertEquals("Boshi. Oxiri. Yana", t.sb.toString())
    }

    @Test
    fun userEditBeforeRegionShiftsAnchor() {
        val (t, i) = setup("abc")
        t.userCursor(3)
        i.partial("salom")
        assertEquals("abc salom", t.sb.toString())
        t.userReplace(0, 0, "XY ") // oldinga yozdi, keyin kursor u yerda
        t.userCursor(t.sb.length) // ... va oxiriga qaytdi
        i.commit("salom")
        assertEquals("XY abc salom", t.sb.toString())
    }

    @Test
    fun editInsideLiveRegionDoesNotDuplicate() {
        val (t, i) = setup()
        i.partial("Bugun havo")
        t.userReplace(6, 10, "kun") // "havo" -> "kun" qo'lda (gap hali yakunlanmagan)
        assertEquals("Bugun kun", t.sb.toString())
        i.partial("Bugun havo yaxshi") // dvigatel gapni yana boshidan yuboradi
        assertEquals("Bugun kun yaxshi", t.sb.toString())
        i.commit("Bugun havo yaxshi.")
        assertEquals("Bugun kun yaxshi.", t.sb.toString())
    }

    @Test
    fun emptyPartialClearsRegion() {
        val (t, i) = setup()
        i.partial("noto'g'ri")
        i.partial("")
        assertEquals("", t.sb.toString())
        i.partial("Привет")
        i.commit("Привет.")
        assertEquals("Привет.", t.sb.toString())
    }

    @Test
    fun punctuationGetsNoSpaceAndAcronymsKept() {
        val (t, i) = setup("Salom")
        i.commit(",")
        assertEquals("Salom,", t.sb.toString())
        i.commit("NATO")
        assertEquals("Salom, NATO", t.sb.toString())
    }

    @Test
    fun insertBeforeExistingWordAddsSpaceAfter() {
        val (t, i) = setup("dunyo")
        t.userCursor(0)
        i.commit("Salom")
        assertEquals("Salom dunyo", t.sb.toString())
    }
}
