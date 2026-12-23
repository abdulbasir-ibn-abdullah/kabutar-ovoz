// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.live

/**
 * Tanilgan matnni mavjud matn ichiga qo'shish qoidalari (bo'shliq, bosh harf) — ilova ekrani ([LiveTextInserter]) va
 * ovozli klaviatura (`ime/ImeComposer`) uchun BITTA manba.
 */
object TextJoin {
    val WS = Regex("\\s+")
    private val SENTENCE_END = setOf('.', '!', '?', '\n', '…')
    private val NO_SPACE_BEFORE = setOf(',', '.', '!', '?', ';', ':', ')', '…', '»', '"')

    /** Qo'yiladigan joy atrofi: oxirgi bo'sh bo'lmagan belgi (yoki `\n`), bevosita oldingi va keyingi belgi. */
    data class Around(val lastNonSpace: Char?, val charBefore: Char?, val charAfter: Char?)

    /** [before] — qo'yiladigan joygacha bo'lgan matn (oxiri yetarli), [after] — undan keyingisi. */
    fun around(before: CharSequence, after: CharSequence): Around =
        Around(lastNonSpace(before), before.lastOrNull(), after.firstOrNull())

    data class Shaped(val prefix: String, val body: String, val suffix: String)

    fun shape(text: String, around: Around): Shaped {
        if (text.isEmpty()) return Shaped("", "", "")
        val last = around.lastNonSpace
        val body = if (last == null || last in SENTENCE_END) capFirst(text) else lowerFirst(text)
        val before = around.charBefore
        val after = around.charAfter
        val prefix = if (before != null && !before.isWhitespace() && body[0] !in NO_SPACE_BEFORE) " " else ""
        val suffix = if (after != null && !after.isWhitespace() && after !in NO_SPACE_BEFORE) " " else ""
        return Shaped(prefix, body, suffix)
    }

    private fun lastNonSpace(s: CharSequence): Char? {
        for (i in s.indices.reversed()) {
            val c = s[i]
            if (c == '\n' || !c.isWhitespace()) return c
        }
        return null
    }

    private fun capFirst(s: String): String = if (s[0].isLowerCase()) s[0].uppercaseChar() + s.substring(1) else s

    /** "Salom" -> "salom", lekin "NATO", "I" kabi qisqartmalarga tegmaydi. */
    private fun lowerFirst(s: String): String {
        if (!s[0].isUpperCase()) return s
        if (s.length == 1 || s[1].isUpperCase()) return s
        return s[0].lowercaseChar() + s.substring(1)
    }
}
