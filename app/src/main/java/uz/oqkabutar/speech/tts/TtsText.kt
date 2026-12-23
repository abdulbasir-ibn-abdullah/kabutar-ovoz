// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.tts

import java.text.Normalizer

/**
 * Prepares user text for the Uzbek voice. The voice was trained on Latin text with the ASCII apostrophe, so:
 *  - every apostrophe variant (oʻ, o‘, o`) becomes `'`;
 *  - the 2027 Latin letters (ş, ç, ö, ğ) and Uzbek Cyrillic become current Latin;
 *  - numbers and common symbols become words ([TtsNumbers]): the pronunciation engine reads them digit by digit;
 *  - foreign Latin letters get their nearest Uzbek sound (w -> v, é -> e, a lone c -> k or s);
 *  - everything else (other scripts, emoji, control characters) is dropped: the voice has no sounds for it, and the
 *    pronunciation engine would look for a dictionary that is not in the app.
 * Then [chunks] cuts the text into sentences, so playback starts after the first one and memory stays small.
 */
object TtsText {
    /** Longest piece given to the engine at once (about 20 seconds of speech). */
    const val MAX_CHUNK = 250

    private const val APOSTROPHES = "’‘ʻʼ`´′＇"
    private const val CYRILLIC_VOWELS = "аеёиоуўэюяы"
    private const val SENTENCE_ENDS = ".!?"
    private const val SPOKEN_PUNCTUATION = ".,!?:;-'\"()"
    private const val INVISIBLE = "\u00AD\u200B\u200C\u200D\u2060\uFEFF" // soft hyphen, zero-width characters
    private const val DASHES = "‐‑‒–—―−"
    private const val QUOTES = "«»“”„"
    private val SPACES = Regex("\\s+")
    private val SPACE_BEFORE_MARK = Regex(" (?=[.,!?:;])")

    private val LATIN_2027 = mapOf('ş' to "sh", 'ç' to "ch", 'ö' to "o'", 'ğ' to "g'", 'ñ' to "ng", 'ı' to "i")

    private val CYRILLIC = mapOf(
        'а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'д' to "d", 'ё' to "yo", 'ж' to "j", 'з' to "z",
        'и' to "i", 'й' to "y", 'к' to "k", 'л' to "l", 'м' to "m", 'н' to "n", 'о' to "o", 'п' to "p", 'р' to "r",
        'с' to "s", 'т' to "t", 'у' to "u", 'ф' to "f", 'х' to "x", 'ч' to "ch", 'ш' to "sh", 'щ' to "sh",
        'ъ' to "'", 'ы' to "i", 'ь' to "", 'э' to "e", 'ю' to "yu", 'я' to "ya",
        'ў' to "o'", 'қ' to "q", 'ғ' to "g'", 'ҳ' to "h",
    )

    /** Sentences ready for the engine; empty when there is nothing to read. */
    fun chunks(text: String): List<String> =
        text.split('\n', '\r', '\u2028', '\u2029').flatMap { line -> sentences(normalize(line)) }

    fun normalize(text: String): String {
        val src = TtsNumbers.expand(toLatin(Normalizer.normalize(text, Normalizer.Form.NFC)))
        val sb = StringBuilder(src.length)
        for (i in src.indices) sb.append(foreignLetter(src, i))
        return sb.replace(SPACES, " ").replace(SPACE_BEFORE_MARK, "").trim()
    }

    /** Apostrophes and alphabets; leaves only basic Latin letters, digits and symbols. */
    private fun toLatin(src: String): String {
        val sb = StringBuilder(src.length + 16)
        for (i in src.indices) sb.append(convert(src, i))
        return sb.toString()
    }

    private fun convert(s: String, i: Int): String {
        val c = s[i]
        val lower = c.lowercaseChar()
        if (c in APOSTROPHES) return "'"
        val latin = LATIN_2027[lower] ?: cyrillic(s, i, lower)
        if (latin != null) return if (c.isUpperCase()) latin.replaceFirstChar { it.uppercaseChar() } else latin
        return when {
            c in INVISIBLE -> "" // inside words
            c.code in 0x20..0x7E -> c.toString()
            c in TtsNumbers.SYMBOLS -> c.toString()
            c in DASHES -> "-"
            c in QUOTES -> "\""
            c == '…' -> "."
            c.isLetter() -> plainLetter(c)
            c.isDigit() -> Character.digit(c, 10).toString()
            else -> " "
        }
    }

    /** é -> e, İ -> I. A letter without a basic Latin form is dropped. */
    private fun plainLetter(c: Char): String =
        Normalizer.normalize(c.toString(), Normalizer.Form.NFKD).filter { it.code < 0x80 }.ifEmpty { " " }

    private fun foreignLetter(s: String, i: Int): String {
        val c = s[i]
        val next = if (i + 1 < s.length) s[i + 1].lowercaseChar() else ' '
        val sound = when (c.lowercaseChar()) {
            'w' -> "v"
            'c' -> if (next == 'h') "c" else if (next in "eiy") "s" else "k"
            in 'a'..'z', in '0'..'9' -> return c.toString()
            else -> return if (c in SPOKEN_PUNCTUATION) c.toString() else " "
        }
        return if (c.isUpperCase()) sound.uppercase() else sound
    }

    private fun cyrillic(s: String, i: Int, lower: Char): String? {
        val prev = if (i > 0) s[i - 1].lowercaseChar() else ' '
        val next = if (i + 1 < s.length) s[i + 1].lowercaseChar() else ' '
        return when (lower) {
            // "е" is "ye" at the start of a word and after a vowel, ъ or ь: елка, поезд, объект.
            'е' -> if (!prev.isLetter() || prev in CYRILLIC_VOWELS || prev in "ъь") "ye" else "e"
            // "ц" is "ts" after a vowel (милиция), otherwise "s" (цирк).
            'ц' -> if (prev in CYRILLIC_VOWELS) "ts" else "s"
            // "сҳ" is two sounds, not "sh": Исҳоқ -> Is'hoq.
            'с' -> if (next == 'ҳ') "s'" else "s"
            // The hard sign only separates; before a "y" sound the letter itself does that.
            'ъ' -> if (next in "еёюя") "" else "'"
            else -> CYRILLIC[lower]
        }
    }

    private fun sentences(line: String): List<String> {
        val out = ArrayList<String>()
        var start = 0
        var i = 0
        while (i < line.length) {
            if (line[i] in SENTENCE_ENDS) {
                var end = i + 1
                while (end < line.length && line[end] in SENTENCE_ENDS + "\"')") end++
                if (end >= line.length || (line[end] == ' ' && !isInitial(line, i))) {
                    addPieces(line.substring(start, end), out)
                    start = end
                }
                i = end
            } else {
                i++
            }
        }
        if (start < line.length) addPieces(line.substring(start), out)
        return out
    }

    /** "A. Navoiy": the dot after a single letter is not the end of a sentence. */
    private fun isInitial(line: String, dot: Int): Boolean =
        line[dot] == '.' && dot >= 1 && line[dot - 1].isLetter() && (dot == 1 || !(line[dot - 2].isLetterOrDigit() || line[dot - 2] == '\''))

    /** Cuts a very long sentence at a comma or space (or anywhere, if it has neither). */
    private fun addPieces(sentence: String, out: MutableList<String>) {
        var rest = sentence.trim()
        while (rest.length > MAX_CHUNK) {
            val window = rest.substring(0, MAX_CHUNK)
            val comma = window.lastIndexOfAny(charArrayOf(',', ';', ':'))
            val space = window.lastIndexOf(' ')
            val cut = when {
                comma >= MAX_CHUNK / 2 -> comma + 1
                space > 0 -> space
                else -> MAX_CHUNK
            }
            add(rest.substring(0, cut), out)
            rest = rest.substring(cut).trim()
        }
        add(rest, out)
    }

    private fun add(piece: String, out: MutableList<String>) {
        val p = piece.trim()
        if (p.none { it.isLetterOrDigit() }) return
        // A line without punctuation (a title) still needs a sentence ending, or its last word sounds cut off.
        out += if (p.last().isLetterOrDigit() || p.last() == '\'') "$p." else p
    }
}
