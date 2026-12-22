// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.live

import org.json.JSONObject

/** Kabutar'ga boradigan hodisa JSON'i (ISpeechService.aidl izohidagi format). */
object LiveEventJson {
    fun of(e: LiveEvent): String = when (e) {
        is LiveEvent.Partial -> JSONObject().put("t", "partial").put("seg", e.segment).put("lang", e.lang).put("text", e.text)
        is LiveEvent.Commit -> JSONObject().put("t", "commit").put("seg", e.segment).put("lang", e.lang).put("text", e.text)
        is LiveEvent.LanguageChanged -> JSONObject().put("t", "lang").put("seg", e.segment).put("lang", e.lang)
        is LiveEvent.PackMissing -> JSONObject().put("t", "pack_missing").put("lang", e.lang)
    }.toString()

    /** (v3) setStreamOptions'dan keyingi haqiqiy holat. */
    fun mode(auto: Boolean, lang: String): String = JSONObject().put("t", "mode").put("auto", auto).put("lang", lang).toString()

    fun error(code: String): String = JSONObject().put("t", "error").put("error", code).toString()

    fun final(): String = JSONObject().put("t", "final").toString()
}
