// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.tts

import org.junit.Assert.assertEquals
import org.junit.Test

class TtsNumbersTest {
    private fun say(expected: String, input: String) = assertEquals(input, expected, TtsText.normalize(input))

    @Test fun cardinals() {
        val expected = mapOf(
            "0" to "nol", "7" to "yetti", "10" to "o'n", "23" to "yigirma uch", "100" to "yuz", "101" to "yuz bir",
            "999" to "to'qqiz yuz to'qson to'qqiz", "1000" to "ming", "2026" to "ikki ming yigirma olti",
            "1001000" to "bir million ming", "2000000" to "ikki million",
            "007" to "nol nol yetti", "999999999999999" to TtsNumbers.cardinal("999999999999999"),
            "1234567890123456" to "bir ikki uch to'rt besh olti yetti sakkiz to'qqiz nol bir ikki uch to'rt besh olti",
        )
        for ((input, words) in expected) assertEquals(input, words, TtsNumbers.cardinal(input))
    }

    @Test fun `grouped digits are one number`() {
        for (s in listOf("15 000", "15,000", "15.000", "15\u00A0000")) say("o'n besh ming", s)
        say("bir million ikki yuz ming so'm", "1 200 000 so'm")
    }

    @Test fun `phone numbers are not one big number`() =
        say("plyus to'qqiz yuz to'qson sakkiz to'qson yuz yigirma uch qirq besh oltmish yetti", "+998 90 123 45 67")

    @Test fun decimals() {
        say("uch butun o'ndan besh foiz", "3,5%")
        say("nol butun yuzdan besh", "0.05")
        say("ikki.", "2.")
    }

    @Test fun ordinals() {
        say("yigirma uchinchi dekabr", "23-dekabr")
        say("ikki ming yigirma oltinchi yil", "2026-yil")
        say("ikkinchi sinf", "2-sinf")
    }

    @Test fun suffixes() {
        say("beshga, beshta, o'ndan", "5-ga, 5ta, 10-dan")
        say("besh -olti", "5-6")
        say("besh kg".replace(" ", ""), "5kg")
    }

    @Test fun `dates and times`() {
        say("yigirma uch o'n ikki ikki ming yigirma olti", "23.12.2026")
        say("o'n to'rt o'ttiz da", "14:30 da")
    }

    @Test fun symbols() {
        say("yuz dollar, besh yevro", "\$100, 5€")
        say("raqam besh", "№5")
        say("minus besh gradus", "-5°")
        say("nol va bir", "0 & 1")
        say("choy-qand", "choy-qand")
    }
}
