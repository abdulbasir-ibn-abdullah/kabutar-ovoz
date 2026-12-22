// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.live

/** Mantiqiy til (`uz`, `ru`, `en`) qaysi paket modeli va model ichidagi qaysi til kodi bilan tanilishi. */
data class LangTarget(val lang: String, val packId: String, val modelLang: String)

/** Bitta jonli TinyASR sessiyasi (bir oqimli). */
interface StreamDecoder {
    fun push(pcm: FloatArray, n: Int): List<AsrEvent>
    fun finish(): List<AsrEvent>
    fun close()
}

interface DecoderFactory {
    /** Null — model yuklanmadi. */
    fun open(target: LangTarget): StreamDecoder?
}

fun interface TargetResolver {
    /** Null — bu til uchun model o'rnatilmagan. */
    fun resolve(lang: String): LangTarget?
}

/** Til aniqlash natijasi: mantiqiy tillar ehtimoli va audiodagi nutq uzunligi (s). */
data class Detection(val probs: Map<String, Float>, val speechSec: Float)

fun interface LanguageDetector {
    fun detect(pcm: FloatArray, n: Int): Detection?
}

/** Ekranga (yoki Kabutar'ga) boradigan soddalashtirilgan hodisalar. */
sealed class LiveEvent {
    /** Joriy hali-yakuniy-emas matn — oldingisini almashtiradi (bo'sh bo'lishi mumkin). */
    data class Partial(val segment: Int, val lang: String, val text: String) : LiveEvent()

    /** Yakuniy matn — partial o'rnini egallaydi. */
    data class Commit(val segment: Int, val lang: String, val text: String) : LiveEvent()

    data class LanguageChanged(val segment: Int, val lang: String) : LiveEvent()

    /** Shu til aniqlandi, lekin uning modeli o'rnatilmagan (bir sessiyada bir marta). */
    data class PackMissing(val lang: String) : LiveEvent()
}

/**
 * Jonli tanish: ovoz bo'lak-bo'lak keladi, matn darhol chiqadi; yozish faqat [finish] chaqirilganda tugaydi.
 *
 * Til: har pauzadan (TinyASR `eou` hodisasi) keyin yangi segment boshlanadi. Segment avvalgi til bilan davom etadi
 * (partial'lar kutmasdan chiqadi); uning birinchi ~[LID_MIN_SEC] s ovozi [detector]ga beriladi. Til hal bo'lguncha
 * segmentning yakuniy so'zlari ushlab turiladi (ekranda partial bilan birga ko'rinadi), shuning uchun almashtirishda
 * hech narsa ikki marta yozilmaydi. Boshqa til ishonchli aniqlansa: eski sessiya yakunlanadi, uning pauzadan keyingi
 * so'zlari tashlanadi, yangi til modeli bilan sessiya ochilib segment ovozi qaytadan beriladi (TinyASR real vaqtdan
 * ~50 marta tez). Til hal bo'lmagan qisqa segmentdan keyingi pauza segmentni bo'lmaydi — qisqa ibora keyingisi bilan
 * birga tekshiriladi.
 *
 * Bir oqimli: hamma metod bitta oqimda (ModelHub.worker) chaqiriladi.
 */
class LiveRecognizer(
    private val factory: DecoderFactory,
    private val resolver: TargetResolver,
    private val detector: LanguageDetector?,
    startLang: String,
    autoDetect: Boolean = true,
    private val emit: (LiveEvent) -> Unit,
) {
    companion object {
        const val SR = 16_000
        const val LID_MIN_SEC = 1.6f
        const val LID_MAX_SEC = 4.0f
        const val LID_MIN_SPEECH_SEC = 0.9f

        /** Til almashadi: eng ehtimolli til >= shu qiymat VA ikkinchisidan [LID_MARGIN] marta ko'p. */
        const val LID_CONFIDENCE = 0.5f
        const val LID_MARGIN = 2f // 2026-12-21: 3x telefon mikrofonida juda qattiq edi (aksentli ruscha)
        private const val LID_RETRY = 7680 // nutq kam bo'lsa qayta urinish oralig'i (0.48 s)
        private const val HISTORY_SEC = 20
        private const val REPLAY_CHUNK = 5120 // 0.32 s

        /** "much..." -> "much."; faqat "..." bo'lsa o'zgarmaydi. */
        fun closeEllipsis(word: String): String {
            val t = word.trimEnd()
            val cut = when {
                t.endsWith("...") -> t.dropLast(3)
                t.endsWith("…") -> t.dropLast(1)
                else -> return word
            }
            return if (cut.isNotEmpty() && cut.last().isLetterOrDigit()) "$cut." else word
        }

        private fun closeLast(words: List<Word>): List<Word> =
            if (words.isEmpty()) words else words.dropLast(1) + words.last().let { it.copy(text = closeEllipsis(it.text)) }
    }

    private var target: LangTarget
    private var decoder: StreamDecoder
    private var decOffset = 0L // decoder'ning 0-soniyasi — umumiy namunalar hisobida
    private var total = 0L // jami qabul qilingan namunalar

    // So'nggi HISTORY_SEC ovoz (aylanma emas: yetsa boshidan qisqartiriladi).
    private var hist = FloatArray(SR * 4)
    private var histLen = 0
    private var histStart = 0L // hist[0] ning umumiy indeksi

    private var segment = 0
    private var segStart = 0L // joriy segment boshi (umumiy indeks)
    /** Har pauzada til aniqlanadimi (foydalanuvchi tilni qo'lda tanlasa — yo'q). */
    private var auto = autoDetect && detector != null
    val isAuto: Boolean get() = auto
    private var lidPending = auto
    private var lidTriedAt = -1L

    // Til hal bo'lguncha ushlab turilgan yakuniy so'zlar (decoder vaqtida) va oxirgi partial matni.
    private val held = ArrayList<Word>()
    private var lastPartial = ""

    private val missing = HashSet<String>()
    private var closed = false

    init {
        val t = resolver.resolve(startLang) ?: throw IllegalStateException("no_model")
        target = t
        decoder = factory.open(t) ?: throw IllegalStateException("engine_not_ready")
    }

    val language: String get() = target.lang

    fun push(pcm: FloatArray, n: Int = pcm.size) {
        if (closed || n <= 0) return
        remember(pcm, n)
        total += n
        handle(decoder.push(pcm, n))
        maybeDetect()
    }

    /**
     * Oxirgi so'zlarni yakunlaydi va sessiyani yopadi. TinyASR foydalanuvchi gap o'rtasida to'xtatgan oxirgi gapni
     * "..." bilan tugatadi (fikr uzildi) — xabar uchun buni oddiy nuqtaga almashtiramiz.
     */
    fun finish() {
        if (closed) return
        closed = true
        lidPending = false
        val tail = decoder.finish().filterIsInstance<AsrEvent.Commit>().flatMap { it.words }
        decoder.close()
        val words = closeLast(held + tail)
        held.clear()
        val text = joinWords(words)
        if (text.isNotEmpty()) emit(LiveEvent.Commit(segment, target.lang, text))
        emit(LiveEvent.Partial(segment, target.lang, ""))
    }

    /**
     * Foydalanuvchi tanlovi yozish davomida o'zgardi: [lang] null — avtomatik (har pauzada tinylid), aks holda shu
     * til (aniqlash o'chadi). Model yoki model tili (masalan o'zbek yozuvi kirillga) o'zgarsa: hozirgacha aytilgan
     * so'zlar yakunlanadi, keyingi ovoz yangi sessiyada — matn takrorlanmaydi va yo'qolmaydi.
     */
    fun reconfigure(lang: String?) {
        if (closed) return
        auto = lang == null && detector != null
        val want = lang ?: target.lang
        val next = resolver.resolve(want)
        if (next == null) {
            if (lang != null && missing.add(lang)) emit(LiveEvent.PackMissing(lang))
            if (!auto && lidPending) decided()
            return
        }
        if (next == target) {
            if (!auto && lidPending) decided()
            return
        }
        val newDecoder = factory.open(next) ?: return
        val tail = decoder.finish().filterIsInstance<AsrEvent.Commit>().flatMap { it.words }
        decoder.close()
        val words = closeLast(held + tail)
        held.clear()
        lastPartial = ""
        val text = joinWords(words)
        if (text.isNotEmpty()) emit(LiveEvent.Commit(segment, target.lang, text))
        segment++
        target = next
        decoder = newDecoder
        decOffset = total
        segStart = total
        lidPending = false
        emit(LiveEvent.Partial(segment, next.lang, ""))
        emit(LiveEvent.LanguageChanged(segment, next.lang))
    }

    /** Natijasiz yopish (bekor qilish). */
    fun cancel() {
        if (closed) return
        closed = true
        decoder.close()
    }

    private fun handle(events: List<AsrEvent>) {
        for (e in events) {
            when (e) {
                is AsrEvent.Partial -> {
                    lastPartial = joinWords(e.words)
                    emitPartial()
                }
                is AsrEvent.Commit -> {
                    if (lidPending) {
                        held += e.words
                        emitPartial()
                    } else {
                        val text = joinWords(e.words)
                        if (text.isNotEmpty()) emit(LiveEvent.Commit(segment, target.lang, text))
                    }
                }
                is AsrEvent.Eou -> onPause(e.at)
                is AsrEvent.Language -> Unit // biz har sessiyaga bitta til beramiz
            }
        }
    }

    /** Ekrandagi hali-yakuniy-emas matn: ushlab turilgan so'zlar + partial. */
    private fun emitPartial() {
        val h = joinWords(held)
        val text = when {
            h.isEmpty() -> lastPartial
            lastPartial.isEmpty() -> h
            else -> "$h $lastPartial"
        }
        emit(LiveEvent.Partial(segment, target.lang, text))
    }

    /** Til hal bo'ldi (o'zgarmadi): ushlab turilganlar yakuniy bo'ladi. */
    private fun releaseHeld() {
        if (held.isEmpty()) return
        val text = joinWords(held)
        held.clear()
        if (text.isNotEmpty()) emit(LiveEvent.Commit(segment, target.lang, text))
        emitPartial()
    }

    private fun onPause(at: Double) {
        if (detector == null || !auto) return
        val abs = decOffset + (at * SR).toLong()
        // Pauza joriy segment boshidan oldin bo'lishi mumkin emas (qayta berilgan ovozdagi eski pauza) — e'tiborsiz.
        if (abs <= segStart) return
        // Til hali hal bo'lmagan qisqa segment keyingisi bilan birga tekshiriladi (segment bo'linmaydi).
        if (lidPending) return
        segment++
        segStart = abs.coerceAtMost(total)
        lidPending = true
        lidTriedAt = -1
    }

    private fun decided() {
        lidPending = false
        releaseHeld()
    }

    private fun maybeDetect() {
        val det = detector ?: return
        if (!auto || !lidPending) return
        val have = total - segStart
        if (have < LID_MIN_SEC * SR) return
        if (lidTriedAt >= 0 && have - lidTriedAt < LID_RETRY && have < LID_MAX_SEC * SR) return
        lidTriedAt = have
        val from = (segStart - histStart).toInt().coerceAtLeast(0)
        val len = (minOf(have, (LID_MAX_SEC * SR).toLong())).toInt().coerceAtMost(histLen - from)
        if (len <= 0) {
            decided()
            return
        }
        val slice = hist.copyOfRange(from, from + len)
        val r = det.detect(slice, len)
        val enough = r != null && r.speechSec >= LID_MIN_SPEECH_SEC
        if (!enough && have < LID_MAX_SEC * SR) return // nutq kam — biroz ko'proq kutamiz
        if (r == null || !enough) {
            decided()
            return
        }
        val sorted = r.probs.entries.sortedByDescending { it.value }
        val best = sorted.firstOrNull()
        val second = sorted.getOrNull(1)?.value ?: 0f
        if (best != null && best.value >= LID_CONFIDENCE && best.value >= second * LID_MARGIN && best.key != target.lang &&
            switchTo(best.key)
        ) {
            return
        }
        decided()
    }

    /** true — til almashdi (segment yangi til bilan qayta berildi). */
    private fun switchTo(lang: String): Boolean {
        val next = resolver.resolve(lang)
        if (next == null) {
            if (missing.add(lang)) emit(LiveEvent.PackMissing(lang))
            return false
        }
        if (next == target) return false
        val newDecoder = factory.open(next) ?: return false
        // Eski sessiya: segment boshigacha bo'lgan so'zlar yakunlanadi, keyingilari (noto'g'ri tilda) tashlanadi.
        val cut = (segStart - decOffset).toDouble() / SR
        val tail = decoder.finish().filterIsInstance<AsrEvent.Commit>().flatMap { it.words }
        decoder.close()
        val keep = closeLast((held + tail).filter { it.start < cut })
        held.clear()
        lastPartial = ""
        val keepText = joinWords(keep)
        if (keepText.isNotEmpty()) emit(LiveEvent.Commit(segment, target.lang, keepText))
        emit(LiveEvent.Partial(segment, next.lang, ""))
        target = next
        decoder = newDecoder
        decOffset = segStart
        lidPending = false // shu segment uchun til hal bo'ldi
        emit(LiveEvent.LanguageChanged(segment, next.lang))
        // Segment ovozini yangi sessiyaga qaytadan beramiz.
        var i = (segStart - histStart).toInt().coerceAtLeast(0)
        while (i < histLen) {
            val n = minOf(REPLAY_CHUNK, histLen - i)
            handle(decoder.push(hist.copyOfRange(i, i + n), n))
            i += n
        }
        return true
    }

    private fun remember(pcm: FloatArray, n: Int) {
        val max = SR * HISTORY_SEC
        if (histLen + n > hist.size) {
            if (histLen + n > max) {
                // Eski qismini tashlaymiz (kamida yarmini qoldirib).
                val drop = (histLen + n - max / 2).coerceAtMost(histLen)
                System.arraycopy(hist, drop, hist, 0, histLen - drop)
                histLen -= drop
                histStart += drop
            }
            if (histLen + n > hist.size) hist = hist.copyOf(maxOf(hist.size * 2, histLen + n).coerceAtMost(max + n))
        }
        System.arraycopy(pcm, 0, hist, histLen, n)
        histLen += n
    }
}
