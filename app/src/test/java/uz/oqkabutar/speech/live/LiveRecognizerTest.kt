// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Soxta dvigatel: ovoz qiymati so'z "belgisi" — har 0.32 s bo'lak bitta so'z; bo'lakdagi qiymat 0 bo'lsa sukunat
 * (pauza: oldingi so'zlar commit + eou). Qiymat > 0: so'z indeksi (tilga qarab matni "<til>:<n>").
 */
private class FakeDecoder(val lang: String, val log: MutableList<String>) : StreamDecoder {
    private var t = 0.0
    private val open = ArrayList<Word>()
    override fun push(pcm: FloatArray, n: Int): List<AsrEvent> {
        val v = pcm[0]
        val start = t
        t += n / 16000.0
        return if (v == 0f) {
            if (open.isEmpty()) emptyList()
            else {
                val c = AsrEvent.Commit(open.toList())
                open.clear()
                listOf(c, AsrEvent.Partial(emptyList()), AsrEvent.Eou(start, 0.9))
            }
        } else {
            open += Word("$lang:${v.toInt()}", start, t)
            listOf(AsrEvent.Partial(open.toList()))
        }
    }
    override fun finish(): List<AsrEvent> {
        val c = if (open.isEmpty()) emptyList() else listOf(AsrEvent.Commit(open.toList()))
        open.clear()
        return c
    }
    override fun close() { log += "close:$lang" }
}

private class Harness(installed: Set<String>, detect: (FloatArray) -> String?) {
    val log = ArrayList<String>()
    val events = ArrayList<LiveEvent>()
    val factory = object : DecoderFactory {
        override fun open(target: LangTarget): StreamDecoder { log += "open:${target.lang}"; return FakeDecoder(target.lang, log) }
    }
    val resolver = TargetResolver { l -> if (l in installed) LangTarget(l, "p-$l", l) else null }
    val detector = LanguageDetector { pcm, n ->
        // Bo'lakdagi so'z qiymatlari: 100+ — ruscha, 200+ — inglizcha, qolgani o'zbekcha.
        val lang = detect(pcm.copyOf(n)) ?: return@LanguageDetector null
        Detection(mapOf(lang to 0.9f), speechSec = n / 16000f)
    }
    val rec = LiveRecognizer(factory, resolver, detector, "uz") { events += it }

    fun say(vararg words: Int) { for (w in words) rec.push(FloatArray(5120) { w.toFloat() }) }
    fun pause() = rec.push(FloatArray(5120))
    fun text(): String {
        val sb = ArrayList<String>()
        for (e in events) if (e is LiveEvent.Commit) sb += e.text
        return sb.joinToString(" | ")
    }
}

private fun langOf(pcm: FloatArray): String? {
    val voiced = pcm.filter { it != 0f }
    if (voiced.isEmpty()) return null
    val v = voiced.groupingBy { it }.eachCount().maxByOrNull { it.value }!!.key
    return when {
        v >= 200 -> "en"
        v >= 100 -> "ru"
        else -> "uz"
    }
}

class LiveRecognizerTest {
    @Test
    fun sameLanguageKeepsOneSession() {
        val h = Harness(setOf("uz", "ru", "en"), ::langOf)
        h.say(1, 2, 3, 4, 5, 6); h.pause()
        h.say(7, 8, 9, 10, 11, 12); h.rec.finish()
        assertEquals("uz:1 uz:2 uz:3 uz:4 uz:5 uz:6 | uz:7 uz:8 uz:9 uz:10 uz:11 uz:12", h.text())
        assertEquals(listOf("open:uz", "close:uz"), h.log)
    }

    @Test
    fun switchesToRussianAfterPauseAndReplaysSegment() {
        val h = Harness(setOf("uz", "ru", "en"), ::langOf)
        h.say(1, 2, 3, 4, 5, 6); h.pause()
        h.say(101, 102, 103, 104, 105, 106); h.pause()
        h.say(7, 8, 9, 10, 11, 12); h.rec.finish()
        // Ruscha gap o'zbek modeli bilan yozilmaydi: qayta berilib "ru:" bilan chiqadi, keyin yana o'zbekcha.
        assertEquals(
            "uz:1 uz:2 uz:3 uz:4 uz:5 uz:6 | ru:101 ru:102 ru:103 ru:104 ru:105 ru:106 | uz:7 uz:8 uz:9 uz:10 uz:11 uz:12",
            h.text(),
        )
        assertTrue(h.events.any { it is LiveEvent.LanguageChanged && it.lang == "ru" })
        assertTrue(h.events.any { it is LiveEvent.LanguageChanged && it.lang == "uz" })
    }

    @Test
    fun firstSegmentDetectedToo() {
        val h = Harness(setOf("uz", "ru"), ::langOf)
        h.say(101, 102, 103, 104, 105, 106); h.rec.finish()
        assertEquals("ru:101 ru:102 ru:103 ru:104 ru:105 ru:106", h.text())
    }

    @Test
    fun missingPackReportedOnceAndStaysOnCurrent() {
        val h = Harness(setOf("uz"), ::langOf)
        h.say(1, 2, 3, 4, 5, 6); h.pause()
        h.say(101, 102, 103, 104, 105, 106); h.pause()
        h.say(107, 108, 109, 110, 111, 112); h.rec.finish()
        assertEquals(1, h.events.count { it is LiveEvent.PackMissing && it.lang == "ru" })
        assertTrue(h.text().contains("uz:101"))
    }

    @Test
    fun shortPhraseBeforePauseIsNotDuplicatedAfterSwitch() {
        val h = Harness(setOf("uz", "ru", "en"), ::langOf)
        h.say(1, 2, 3, 4, 5, 6); h.pause()
        h.say(101, 102); h.pause() // qisqa ruscha ibora (commit pauzada keladi), til hali aniqlanmagan
        h.say(103, 104, 105, 106); h.rec.finish()
        val t = h.text()
        assertEquals("uz:1 uz:2 uz:3 uz:4 uz:5 uz:6 | ru:101 ru:102 | ru:103 ru:104 ru:105 ru:106", t)
        assertTrue("o'zbekcha 101 chiqmasin: $t", !t.contains("uz:101"))
    }

    @Test
    fun heldWordsVisibleAsPartialUntilDecided() {
        val h = Harness(setOf("uz", "ru"), ::langOf)
        h.say(1, 2); h.pause() // 0.96 s — til hali aniqlanmagan
        val lastPartial = h.events.filterIsInstance<LiveEvent.Partial>().last().text
        assertEquals("uz:1 uz:2", lastPartial) // yakuniy so'zlar ekranda qoladi
        assertTrue(h.events.none { it is LiveEvent.Commit })
        h.say(3, 4, 5); h.rec.finish()
        assertEquals("uz:1 uz:2 | uz:3 uz:4 uz:5", h.text())
    }

    @Test
    fun ellipsisAtStopBecomesPeriod() {
        val h = Harness(setOf("uz"), ::langOf)
        val rec = LiveRecognizer(h.factory, h.resolver, null, "uz") { h.events += it }
        val dec = object : StreamDecoder {
            override fun push(pcm: FloatArray, n: Int) = emptyList<AsrEvent>()
            override fun finish() = listOf(AsrEvent.Commit(listOf(Word("Rahmat", 0.0, 0.5), Word("katta...", 0.5, 1.0))))
            override fun close() = Unit
        }
        val rec2 = LiveRecognizer(object : DecoderFactory { override fun open(target: LangTarget) = dec }, h.resolver, null, "uz") { h.events += it }
        rec2.finish()
        assertEquals("Rahmat katta.", h.events.filterIsInstance<LiveEvent.Commit>().last().text)
        rec.cancel()
    }

    @Test
    fun lowConfidenceKeepsLanguage() {
        val h = Harness(setOf("uz", "ru"), ::langOf)
        val rec = LiveRecognizer(h.factory, h.resolver, { _, n -> Detection(mapOf("ru" to 0.4f, "uz" to 0.35f), n / 16000f) }, "uz") { h.events += it }
        repeat(6) { rec.push(FloatArray(5120) { 101f }) }
        rec.finish()
        assertTrue(h.events.none { it is LiveEvent.LanguageChanged })
    }

    @Test
    fun manualLanguageChoiceSwitchesAndDisablesAuto() {
        val h = Harness(setOf("uz", "ru", "en"), ::langOf)
        h.say(1, 2)
        h.rec.reconfigure("ru") // foydalanuvchi RU ni tanladi
        assertFalse(h.rec.isAuto)
        assertEquals("ru", h.rec.language)
        // Gacha aytilganlar o'zbekcha yakunlandi, keyingisi ruscha sessiyada.
        assertEquals("uz:1 uz:2", h.text())
        h.say(3, 4)
        h.pause()
        h.say(201, 202, 203, 204, 205, 206) // inglizcha — lekin avtomatik o'chiq, til almashmaydi
        h.rec.finish()
        assertEquals("ru", h.rec.language)
        assertTrue(h.text().contains("ru:201"))
        assertEquals(1, h.events.count { it is LiveEvent.LanguageChanged })
    }

    @Test
    fun manualChoiceBackToAuto() {
        val h = Harness(setOf("uz", "ru", "en"), ::langOf)
        h.rec.reconfigure("uz")
        assertFalse(h.rec.isAuto)
        h.rec.reconfigure(null)
        assertTrue(h.rec.isAuto)
        h.say(1)
        h.pause()
        h.say(101, 102, 103, 104, 105, 106)
        h.rec.finish()
        assertEquals("ru", h.rec.language)
    }

    @Test
    fun manualChoiceOfMissingPackReportsIt() {
        val h = Harness(setOf("uz"), ::langOf)
        h.rec.reconfigure("ru")
        assertTrue(h.events.any { it is LiveEvent.PackMissing && it.lang == "ru" })
        assertEquals("uz", h.rec.language)
        assertFalse(h.rec.isAuto)
    }
}
