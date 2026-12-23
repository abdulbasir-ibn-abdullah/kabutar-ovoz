// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.tts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class TtsTextTest {
    private fun norm(expected: String, input: String) = assertEquals(expected, TtsText.normalize(input))

    @Test fun `every apostrophe becomes the ASCII one`() {
        for (a in "'’‘ʻʼ`´") norm("o'zbek tog'", "o${a}zbek tog$a")
    }

    @Test fun `2027 Latin becomes current Latin`() {
        norm("Choy, tosh, o'g'il, singil", "Çoy, toş, öğil, siñil")
        norm("tosh", "tos\u0327h".replace("s\u0327h", "s\u0327")) // decomposed ş
    }

    @Test fun `ch survives in every script`() {
        for (s in listOf("choy", "çoy", "чой")) norm("choy", s)
        norm("Uchta choynak", "Учта чойнак")
    }

    @Test fun `Uzbek Cyrillic becomes Latin`() {
        norm("O'zbekiston Respublikasi", "Ўзбекистон Республикаси")
        norm("yer, kel, poyezd, Yevropa", "ер, кел, поезд, Европа")
        norm("obyekt, ma'no, san'at", "объект, маъно, санъат")
        norm("militsiya, sirk", "милиция, цирк")
        norm("Is'hoq, G'afur, qishloq, yulduz, ayol", "Исҳоқ, Ғафур, қишлоқ, юлдуз, аёл")
    }

    @Test fun `foreign Latin letters get Uzbek sounds`() {
        norm("Vindovs, kafe, Kola, sirk, chek", "Windows, café, Cola, cirk, chek")
        norm("Istanbul", "İstanbul")
    }

    @Test fun `unsupported characters are dropped`() {
        norm("salom dunyo", "salom 😀 مرحبا dunyo\u0000")
        norm("salom", "sa\u00ADl\u200Bom")
        norm("a b", "a\u00A0\t  b")
    }

    /** The engine crashes on scripts whose dictionary is not shipped, so nothing else may ever get through. */
    @Test fun `output uses only characters the engine can read`() {
        val allowed = ('a'..'z').toSet() + ('A'..'Z') + " .,!?:;-'\"()".toSet()
        val random = Random(7)
        repeat(3000) {
            val text = String(CharArray(40) { random.nextInt(1, if (it % 2 == 0) 0x600 else 0xFFFF).toChar() })
            for (chunk in TtsText.chunks(text)) {
                assertTrue("U+" + chunk.filter { it !in allowed }.map { it.code.toString(16) }, chunk.all { it in allowed })
            }
        }
    }

    @Test fun `text is cut into sentences`() {
        assertEquals(
            listOf("Salom!", "Qalaysiz?", "Yaxshi... Rahmat."),
            TtsText.chunks("Salom! Qalaysiz?\nYaxshi... Rahmat.").let { it.take(2) + (it[2] + " " + it[3]) },
        )
        assertEquals(listOf("A. Navoiy tug'ilgan."), TtsText.chunks("A. Navoiy tug'ilgan."))
        assertEquals(listOf("\"Kel!\"", "dedi u."), TtsText.chunks("«Kel!» dedi u."))
    }

    @Test fun `a line without punctuation gets a full stop`() {
        assertEquals(listOf("Sarlavha.", "Matn."), TtsText.chunks("Sarlavha\nMatn"))
    }

    @Test fun `nothing to read gives no chunks`() {
        for (s in listOf("", "  \n ", "...", "?!", "😀", "—")) assertEquals(s, emptyList<String>(), TtsText.chunks(s))
    }

    @Test fun `long sentences are cut without losing words`() {
        val words = List(200) { "soz${"abdefghijk"[it % 10]}" }
        val chunks = TtsText.chunks(words.joinToString(" "))
        assertTrue(chunks.size > 1)
        assertTrue(chunks.all { it.length <= TtsText.MAX_CHUNK + 1 })
        assertEquals(words, chunks.flatMap { it.removeSuffix(".").split(" ") })
        val solid = TtsText.chunks("a".repeat(1000))
        assertEquals(1000, solid.sumOf { c -> c.count { it == 'a' } })
        assertTrue(solid.all { it.length <= TtsText.MAX_CHUNK + 1 })
    }

    @Test fun `long sentences are cut at a comma when possible`() {
        val first = "a".repeat(200) + ","
        assertEquals(first, TtsText.chunks(first + " " + "b ".repeat(100)).first())
    }
}
