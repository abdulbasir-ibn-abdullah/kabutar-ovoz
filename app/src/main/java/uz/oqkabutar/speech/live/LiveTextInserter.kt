// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.live

/** Matn maydoni abstraksiyasi (Android'da EditText, testda oddiy satr). */
interface TextTarget {
    val text: CharSequence
    val selStart: Int
    val selEnd: Int
    fun replace(start: Int, end: Int, with: String)
    fun select(pos: Int)

    /** Hali yakuniy emas oraliqni belgilash (tagiga chizish); start == end — belgini olib tashlash. */
    fun markLive(start: Int, end: Int)
}

/**
 * Jonli matnni KURSOR joyiga yozadi.
 *
 * - Hali-yakuniy-emas matn (partial) `[anchor, anchor + liveLen)` oralig'ida turadi va har yangi partial uni almashtiradi;
 *   commit uni yakuniy matn bilan almashtiradi, keyingi matn shu joydan davom etadi.
 * - Foydalanuvchi kursorni surgan yoki o'zi yozgan bo'lsa, KEYINGI matn yangi kursor joyidan boshlanadi (joriy
 *   partial o'z joyida yakunlanadi). Belgilangan (select qilingan) so'z bo'lsa — aytilgan matn uni almashtiradi.
 * - Bo'shliq va bosh harf: oldingi belgiga qarab probel qo'yiladi; gap o'rtasiga qo'yilganda birinchi harf
 *   kichraytiriladi, gap boshida kattalashtiriladi.
 */
class LiveTextInserter(private val target: TextTarget) {
    private var anchor = -1
    private var liveLen = 0
    private var userMoved = true
    private var ownEdit = false
    private var liveWords = 0 // joriy partial'dagi so'zlar soni
    private var skipWords = 0 // foydalanuvchi qo'lda tahrirlab "o'ziniki" qilgan so'zlar — dvigatel ularni qayta yuboradi

    /** UI: kursor/belgilash o'zgardi. */
    fun onSelectionChanged() {
        if (!ownEdit) userMoved = true
    }

    /** UI: matn o'zgardi (TextWatcher.onTextChanged: [start], [before] belgi o'chdi, [count] qo'shildi). */
    fun onTextChanged(start: Int, before: Int, count: Int) {
        if (ownEdit) return
        userMoved = true
        if (anchor < 0) return
        val regionEnd = anchor + liveLen
        when {
            start + before <= anchor -> anchor += count - before // oldinroqda tahrir — siljiymiz
            start >= regionEnd -> Unit
            else -> { // jonli oraliq ichida qo'lda tahrir: uni foydalanuvchiniki deb qoldiramiz
                // Dvigatel shu gapni keyingi partial/commit'da yana boshidan yuboradi — o'sha so'zlarni tashlaymiz.
                skipWords = liveWords
                liveLen = 0
                liveWords = 0
                anchor = -1
                target.markLive(0, 0)
            }
        }
    }

    fun partial(text: String) = apply(text, final = false)

    fun commit(text: String) = apply(text, final = true)

    /** Sessiya tugadi: tugallanmagan partial bo'lsa ham shunday qoladi, belgisi olinadi. */
    fun end() {
        liveLen = 0
        liveWords = 0
        skipWords = 0
        anchor = -1
        userMoved = true
        target.markLive(0, 0)
    }

    private fun apply(raw: String, final: Boolean) {
        var text = raw.trim()
        if (skipWords > 0) {
            val words = text.split(TextJoin.WS).filter { it.isNotEmpty() }
            text = words.drop(skipWords).joinToString(" ")
            if (final) skipWords = 0
        }
        val len = target.text.length
        var start: Int
        var end: Int
        if (liveLen == 0 && (anchor < 0 || userMoved || anchor > len)) {
            start = minOf(target.selStart, target.selEnd).coerceIn(0, len)
            end = maxOf(target.selStart, target.selEnd).coerceIn(0, len)
        } else {
            start = anchor.coerceIn(0, len)
            end = (anchor + liveLen).coerceIn(start, len)
        }
        if (liveLen == 0 && text.isEmpty()) {
            anchor = start
            userMoved = false
            return
        }
        val keepCursor = userMoved && liveLen > 0 // foydalanuvchi boshqa joyga o'tgan — kursorini tortmaymiz
        val cur = target.text
        val (prefix, body, suffix) = TextJoin.shape(text, TextJoin.around(cur.subSequence(0, start), cur.subSequence(end, cur.length)))
        val insert = prefix + body + suffix

        ownEdit = true
        try {
            target.replace(start, end, insert)
            if (final) {
                anchor = start + prefix.length + body.length // keyingi matn shu yerdan (qo'shilgan probeldan oldin)
                liveLen = 0
                liveWords = 0
                target.markLive(0, 0)
                if (!keepCursor) target.select(start + insert.length - suffix.length)
            } else {
                anchor = start
                liveLen = insert.length
                liveWords = body.split(TextJoin.WS).count { it.isNotEmpty() }
                if (body.isEmpty()) liveLen = 0
                target.markLive(start + prefix.length, start + prefix.length + body.length)
                if (!keepCursor) target.select(start + insert.length - suffix.length)
            }
            if (!keepCursor) userMoved = false
        } finally {
            ownEdit = false
        }
    }
}
