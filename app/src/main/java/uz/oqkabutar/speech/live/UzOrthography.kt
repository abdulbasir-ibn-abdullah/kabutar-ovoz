// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.live

import uz.oqkabutar.speech.model.SpeechPrefs

/**
 * O'zbek lotin yozuvini bir xil ko'rinishga keltiradi. `uz.tzf` modeli ikki imloni aralash chiqaradi: hozirgi
 * (oʻ, gʻ, sh, ch) va yangi (ö, ğ, ş, ç — 2027-yildan reja qilingan alifbo), ba'zan ı/ñ ham. Foydalanuvchi tanlagan
 * yozuvga o'giriladi:
 *  - [SpeechPrefs.SCRIPT_LATN] (standart): ş→sh, ç→ch, ö→oʻ, ğ→gʻ, ı→i, ñ→ng; o/g dan keyingi ' ’ ‘ ` ʼ → ʻ (U+02BB);
 *  - [SpeechPrefs.SCRIPT_LATN2027]: avval standartga, keyin sh→ş, ch→ç, oʻ→ö, gʻ→ğ;
 *  - kirill va aralash yozuvga tegilmaydi.
 */
object UzOrthography {
    private const val TURNED = 'ʻ' // oʻ / gʻ dagi belgi (U+02BB)
    // ʼ (U+02BC, tutuq belgisi) bu yerda yo'q — ataylab qo'yilgan bo'ladi.
    private val APOS = setOf('\'', '’', '‘', '`', 'ʻ')

    fun apply(text: String, script: String): String = when (script) {
        SpeechPrefs.SCRIPT_LATN -> toCurrent(text)
        SpeechPrefs.SCRIPT_LATN2027 -> to2027(toCurrent(text))
        else -> text
    }

    /** Harf katta bo'lsa: keyingi harf ham katta bo'lsa (SHAHAR) ikkala harf katta, aks holda faqat birinchisi (Shahar). */
    private fun pair(upper: Boolean, nextUpper: Boolean, a: Char, b: Char): String = when {
        !upper -> "$a$b"
        nextUpper -> "${a.uppercaseChar()}${b.uppercaseChar()}"
        else -> "${a.uppercaseChar()}$b"
    }

    fun toCurrent(text: String): String {
        val sb = StringBuilder(text.length + 8)
        for (i in text.indices) {
            val c = text[i]
            // So'z butunlay katta harfda bo'lsa (TOŞ, ŞAHAR) ikkinchi harf ham katta.
            val nextUpper = (i + 1 < text.length && text[i + 1].isUpperCase()) || (i > 0 && text[i - 1].isUpperCase())
            when (c) {
                'ş' -> sb.append("sh")
                'Ş' -> sb.append(pair(true, nextUpper, 's', 'h'))
                'ç' -> sb.append("ch")
                'Ç' -> sb.append(pair(true, nextUpper, 'c', 'h'))
                'ö' -> sb.append('o').append(TURNED)
                'Ö' -> sb.append('O').append(TURNED)
                'ğ' -> sb.append('g').append(TURNED)
                'Ğ' -> sb.append('G').append(TURNED)
                'ı' -> sb.append('i')
                'İ' -> sb.append('I')
                'ñ' -> sb.append("ng")
                'Ñ' -> sb.append(pair(true, nextUpper, 'n', 'g'))
                in APOS -> {
                    // So'z oxirida ham ("tog'", "bog'") — model qo'shtirnoq chiqarmaydi, shuning uchun o/g dan keyin har doim.
                    val prev = sb.lastOrNull()
                    sb.append(if (prev == 'o' || prev == 'O' || prev == 'g' || prev == 'G') TURNED else c)
                }
                else -> sb.append(c)
            }
        }
        return sb.toString()
    }

    fun to2027(text: String): String {
        val sb = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val c = text[i]
            val n = if (i + 1 < text.length) text[i + 1] else '\u0000'
            val lower = c.lowercaseChar()
            val nl = n.lowercaseChar()
            val single: Char? = when {
                lower == 's' && nl == 'h' -> 'ş'
                lower == 'c' && nl == 'h' -> 'ç'
                lower == 'o' && n == TURNED -> 'ö'
                lower == 'g' && n == TURNED -> 'ğ'
                else -> null
            }
            if (single != null) {
                sb.append(if (c.isUpperCase()) single.uppercaseChar() else single)
                i += 2
            } else {
                sb.append(c)
                i++
            }
        }
        return sb.toString()
    }
}
