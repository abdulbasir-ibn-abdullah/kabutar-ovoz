// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.tts

/**
 * Writes numbers and common symbols as Uzbek words, because espeak-ng reads Uzbek numbers digit by digit
 * ("2026" -> "ikki nol ikki olti"). Input is already Latin (see [TtsText]).
 */
object TtsNumbers {
    /** Non-ASCII symbols that [expand] understands. */
    const val SYMBOLS = "№€£₽°×÷§"

    private const val MAX_DIGITS = 15 // longer digit strings (card numbers, ids) are read digit by digit

    private val ONES = listOf("nol", "bir", "ikki", "uch", "to'rt", "besh", "olti", "yetti", "sakkiz", "to'qqiz")
    private val TENS = listOf("", "o'n", "yigirma", "o'ttiz", "qirq", "ellik", "oltmish", "yetmish", "sakson", "to'qson")
    private val SCALES = listOf("", "ming", "million", "milliard", "trillion")
    private val FRACTIONS = mapOf(1 to "o'ndan", 2 to "yuzdan", 3 to "mingdan")

    private val SYMBOL_WORDS = listOf(
        "%" to " foiz ", "№" to " raqam ", "&" to " va ", "+" to " plyus ", "=" to " teng ", "$" to " dollar ",
        "€" to " yevro ", "£" to " funt ", "₽" to " rubl ", "°" to " gradus ", "×" to " ko'paytirilgan ",
        "÷" to " bo'lingan ", "§" to " paragraf ",
    )

    // 15 000 / 15.000.000 / 1,000 — groups of exactly three digits, not part of a longer list of numbers (a phone).
    private val GROUPED = Regex("""(?<![\d.,])(?<!\d )[1-9]\d{0,2}(?:( )\d{3}(?: \d{3})*|([.,])\d{3}(?:\2\d{3})*)(?![.,]?\d)(?! \d)""")
    private val DATE = Regex("""(?<![\d.])(\d{1,4})\.(\d{1,2})\.(\d{1,4})(?![\d]|\.\d)""")
    private val TIME = Regex("""(?<!\d)(\d{1,2}):(\d{2})(?!\d)""")
    private val DECIMAL = Regex("""(?<![\d.,])(\d{1,15})[.,](\d{1,3})(?!\d|[.,]\d)""")
    private val CURRENCY_FIRST = Regex("""([$€£₽])\s?(\d+(?:[ .,]\d+)*)""")
    // "23-dekabr", "5-sinf": a hyphen after a number makes it ordinal, except before a case ending ("5-ga").
    private val ORDINAL = Regex("""(?<![\d-])(\d{1,15})-(?=\p{L})(?!(?:ga|da|dan|ni|ning|ta|tadan|tacha)(?!\p{L}))""")
    private val SUFFIXED = Regex("""(\d)-(?=\p{L})""")
    private val NEGATIVE = Regex("""(?<![\p{L}\d)])-(?=\d)""")
    private val NUMBER = Regex("""\d+""")

    fun expand(text: String): String {
        var s = CURRENCY_FIRST.replace(text) { "${it.groupValues[2]}${it.groupValues[1]}" }
        s = DATE.replace(s) { "${it.groupValues[1]} ${it.groupValues[2]} ${it.groupValues[3]}" }
        s = GROUPED.replace(s) { m -> m.value.filter { it.isDigit() } }
        s = TIME.replace(s, "$1 $2")
        s = NEGATIVE.replace(s, "minus ")
        s = DECIMAL.replace(s) { decimal(it.groupValues[1], it.groupValues[2]) }
        s = ORDINAL.replace(s) { ordinal(cardinal(it.groupValues[1])) + " " }
        s = SUFFIXED.replace(s, "$1")
        s = NUMBER.replace(s) { m ->
            val before = s.getOrNull(m.range.first - 1)
            val after = s.getOrNull(m.range.last + 1)
            val lead = if (before != null && before.isLetter()) " " else ""
            // "5ta", "10ga" are one word; other letters ("5kg") are a unit.
            val tail = if (after == '-') " " else ""
            lead + cardinal(m.value) + tail
        }
        for ((symbol, word) in SYMBOL_WORDS) s = s.replace(symbol, word)
        return s
    }

    fun cardinal(digits: String): String {
        // 007, phone parts like 05, and very long ids are read digit by digit.
        if (digits.length > MAX_DIGITS || (digits.length > 1 && digits[0] == '0')) {
            return digits.map { ONES[it - '0'] }.joinToString(" ")
        }
        val value = digits.toLong()
        if (value == 0L) return ONES[0]
        val parts = ArrayList<String>()
        var rest = value
        var scale = 0
        while (rest > 0) {
            val group = (rest % 1000).toInt()
            if (group > 0) {
                // "ming", not "bir ming", for exactly one thousand.
                val words = if (scale == 1 && group == 1) "ming" else (hundreds(group) + " " + SCALES[scale]).trim()
                parts.add(0, words)
            }
            rest /= 1000
            scale++
        }
        return parts.joinToString(" ")
    }

    private fun hundreds(n: Int): String {
        val words = ArrayList<String>()
        if (n >= 100) words += if (n / 100 == 1) "yuz" else ONES[n / 100] + " yuz"
        if (n % 100 >= 10) words += TENS[n % 100 / 10]
        if (n % 10 > 0) words += ONES[n % 10]
        return words.joinToString(" ")
    }

    /** bir -> birinchi, ikki -> ikkinchi. */
    fun ordinal(cardinal: String): String = cardinal + if (cardinal.last() in "aeiou") "nchi" else "inchi"

    /** 3,5 -> uch butun o'ndan besh. */
    private fun decimal(whole: String, fraction: String): String {
        val numerator = fraction.trimStart('0').ifEmpty { "0" }
        return "${cardinal(whole)} butun ${FRACTIONS.getValue(fraction.length)} ${cardinal(numerator)}"
    }
}
