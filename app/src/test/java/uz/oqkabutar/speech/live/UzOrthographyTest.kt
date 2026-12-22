// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.live

import org.junit.Assert.assertEquals
import org.junit.Test
import uz.oqkabutar.speech.model.SpeechPrefs

class UzOrthographyTest {
    private fun cur(t: String) = UzOrthography.apply(t, SpeechPrefs.SCRIPT_LATN)
    private fun new(t: String) = UzOrthography.apply(t, SpeechPrefs.SCRIPT_LATN2027)

    @Test
    fun modelOutputToCurrentLatin() {
        // Telefondagi haqiqiy chiqishlar (2026-12-21 sinovi).
        assertEquals("Modelni sinash jarayoni. Testlar joyidaga oʻxshaydi.", cur("Modelni sinaş jarayoni. Testlar joyidaga öxşaydi."))
        assertEquals("Juda chiroylisan. Endi buni ishlar", cur("Juda çiroylisan. Endi buni işlar"))
        assertEquals("Che va h harflari?", cur("Çe va h harflari?"))
        assertEquals("togʻ, Oʻzbekiston, SHAHAR, Shahar", cur("tog', O'zbekiston, ŞAHAR, Şahar"))
        assertEquals("ming, Tong, maʼno", cur("miñ, Toñ, maʼno"))
        assertEquals("tilim, ISHI", cur("tılım, İŞI"))
        assertEquals("TOSH, maʼno", cur("TOŞ, maʼno")) // butunlay katta so'z; tutuq belgisi tegilmaydi
    }

    @Test
    fun alreadyCurrentIsUnchanged() {
        val t = "Toʻgʻri, shu choʻl Gʻ."
        assertEquals(t, cur(t))
        assertEquals("Toʻgʻri", cur("To'g'ri"))
        assertEquals("Toʻgʻri", cur("To‘g’ri"))
    }

    @Test
    fun newLatin2027() {
        assertEquals("Ömur ğoyat çiroyli, işlar", new("Oʻmur gʻoyat chiroyli, ishlar"))
        assertEquals("Şahar, ŞAHAR, Çiroq", new("Shahar, SHAHAR, Chiroq"))
        assertEquals("sinaş öxşaydi", new("sinaş öxşaydi")) // modeldagi yangi harflar saqlanadi
        assertEquals("toğ", new("tog'"))
    }

    @Test
    fun cyrillicAndMixedUntouched() {
        val t = "Салом, öxşaydi"
        assertEquals(t, UzOrthography.apply(t, SpeechPrefs.SCRIPT_CYRL))
        assertEquals(t, UzOrthography.apply(t, SpeechPrefs.SCRIPT_MIXED))
    }
}
