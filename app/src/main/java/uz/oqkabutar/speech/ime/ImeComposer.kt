// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.ime

import uz.oqkabutar.speech.live.TextJoin

/** Boshqa ilovaning matn maydoni (Android'da InputConnection, testda oddiy satr). */
interface ImeEditor {
    /** Null — maydon matnni bermaydi. */
    fun textBefore(n: Int): CharSequence?
    fun textAfter(n: Int): CharSequence?
    fun hasSelection(): Boolean
    fun setComposing(text: String)

    /** [cursorAtEnd] false — kursor qo'shilgan matn OLDIDA qoladi. */
    fun commit(text: String, cursorAtEnd: Boolean)
    fun finishComposing()
}

/**
 * Bitta yozish sessiyasining matn holati. Bitta [ImeEditor]ga bog'lanadi: maydon almashsa [abandon] qilinadi va eski
 * matn hech qayerga yozilmaydi.
 *
 * Yakuniy bo'lmagan matn "composing" sifatida turadi. Foydalanuvchi kursorni sursa, o'zi tahrirlasa yoki ilova
 * maydonni tozalasa, ko'ringan so'zlar joyida qoladi va dvigatel ularni qayta yuborganda tashlab ketiladi.
 */
class ImeComposer(private val editor: ImeEditor, private val partials: Boolean = true) {
    private var dead = false
    private var shown = "" // hozirgi composing matni; bo'sh — composing yo'q
    private var shownWords = 0
    private var around: TextJoin.Around? = null // composing boshlanishidagi atrof
    private var skip = 0
    private var segment = 0

    fun partial(segment: Int, text: String) = apply(segment, text, final = false)

    fun commit(segment: Int, text: String) = apply(segment, text, final = true)

    /** `InputMethodService.onUpdateSelection`: kursor composing oxiridan boshqa joyga o'tgan bo'lsa uziladi. */
    fun onSelectionUpdate(selStart: Int, selEnd: Int, candStart: Int, candEnd: Int) {
        // candStart < 0 kechikkan xabar bo'lishi mumkin — u holatni [stillAtComposing] tekshiradi.
        if (dead || shown.isEmpty() || candStart < 0) return
        if (selStart != selEnd || selEnd != candEnd) detach()
    }

    /** Foydalanuvchi harakati (tugma, kursor): composing matn shundayligicha qoladi va takrorlanmaydi. */
    fun detach() {
        if (dead || shown.isEmpty()) return
        editor.finishComposing()
        skip = shownWords
        forget()
    }

    /** Sessiya tugadi (shu maydon): tugallanmagan matn ham qoladi. */
    fun end() {
        if (dead) return
        if (shown.isNotEmpty()) editor.finishComposing()
        abandon()
    }

    /** Maydon almashdi: maydonga umuman tegilmaydi. */
    fun abandon() {
        dead = true
        forget()
    }

    private fun forget() {
        shown = ""
        shownWords = 0
        around = null
    }

    private fun apply(segment: Int, raw: String, final: Boolean) {
        if (dead) return
        if (segment != this.segment) {
            this.segment = segment
            skip = 0
        }
        if (shown.isNotEmpty() && !stillAtComposing()) detach()
        var words = raw.split(TextJoin.WS).filter { it.isNotEmpty() }
        if (skip > 0) {
            val dropped = minOf(skip, words.size)
            words = words.drop(dropped)
            if (final) skip -= dropped
        }
        if (!final && !partials) return
        if (words.isEmpty()) {
            if (shown.isNotEmpty()) {
                editor.setComposing("") // faqat o'z matnimizni o'chiramiz (belgilangan matnga tegilmaydi)
                editor.finishComposing()
                forget()
            }
            return
        }
        val ctx = around ?: TextJoin.around(editor.textBefore(LOOK_BEHIND) ?: "", editor.textAfter(1) ?: "")
        val (prefix, body, suffix) = TextJoin.shape(words.joinToString(" "), ctx)
        if (final) {
            editor.commit(prefix + body, cursorAtEnd = true)
            // Keyingi matn qo'shilgan probeldan OLDIN davom etadi (tinish belgisi so'zga yopishadi).
            if (suffix.isNotEmpty()) editor.commit(suffix, cursorAtEnd = false)
            forget()
        } else {
            around = ctx
            shown = prefix + body + suffix
            shownWords = words.size
            editor.setComposing(shown)
        }
    }

    private fun stillAtComposing(): Boolean {
        if (editor.hasSelection()) return false
        val before = editor.textBefore(shown.length) ?: return true
        return before.toString().equals(shown, ignoreCase = true)
    }

    private companion object {
        const val LOOK_BEHIND = 64
    }
}
