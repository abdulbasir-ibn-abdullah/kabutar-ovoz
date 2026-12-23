// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.live

import org.json.JSONArray
import org.json.JSONObject

/** TinyASR so'zi: vaqtlar sessiya boshidan soniyalarda; [join] — oldingi so'zga bo'shliqsiz yoziladi. */
data class Word(val text: String, val start: Double, val end: Double, val join: Boolean = false)

/** TinyASR jonli sessiyasi hodisalari (include/tinyasr.h). */
sealed class AsrEvent {
    /** Yakuniy so'zlar — qo'shiladi. */
    data class Commit(val words: List<Word>) : AsrEvent()

    /** Hali yakuniy emas so'zlar (`open` + `tail`) — oldingi partial'ni ALMASHTIRADI. */
    data class Partial(val words: List<Word>) : AsrEvent()

    /** Pauzada gap tugadimi: `p` > 0.5 — tugadi. [at] — sessiya boshidan soniya. */
    data class Eou(val at: Double, val p: Double) : AsrEvent()

    data class Language(val lang: String) : AsrEvent()
}

object AsrEventParser {
    /** `[{"type":"commit","words":[...]}, ...]` -> hodisalar. Noma'lum turlar (masalan `replace`) tashlanadi. */
    /**
     * Buzuq JSON — `IllegalStateException("bad_asr_json")`, sababsiz: `JSONException` xabari kirish matnini (tanilgan
     * so'zlarni) o'z ichiga oladi va logga tushib qolishi mumkin.
     */
    fun parse(json: String): List<AsrEvent> = try {
        parseArray(json)
    } catch (e: org.json.JSONException) {
        throw IllegalStateException("bad_asr_json")
    }

    private fun parseArray(json: String): List<AsrEvent> {
        if (json.isBlank()) return emptyList()
        val arr = JSONArray(json)
        val out = ArrayList<AsrEvent>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            when (o.optString("type")) {
                "commit" -> out += AsrEvent.Commit(words(o.optJSONArray("words")))
                "partial" -> out += AsrEvent.Partial(words(o.optJSONArray("open")) + words(o.optJSONArray("tail")))
                "eou" -> out += AsrEvent.Eou(o.optDouble("at", 0.0), o.optDouble("p", 0.0))
                "language" -> out += AsrEvent.Language(o.optString("lang"))
            }
        }
        return out
    }

    private fun words(a: JSONArray?): List<Word> {
        if (a == null) return emptyList()
        val out = ArrayList<Word>(a.length())
        for (i in 0 until a.length()) {
            val w: JSONObject = a.optJSONObject(i) ?: continue
            out += Word(w.optString("text"), w.optDouble("start", 0.0), w.optDouble("end", 0.0), w.optBoolean("join", false))
        }
        return out
    }
}

/** So'zlarni matnga: `join` bo'lsa bo'shliqsiz, aks holda bitta bo'shliq. */
fun joinWords(words: List<Word>): String {
    val sb = StringBuilder()
    for (w in words) {
        val t = w.text.trim()
        if (t.isEmpty()) continue
        if (sb.isNotEmpty() && !w.join) sb.append(' ')
        sb.append(t)
    }
    return sb.toString()
}
