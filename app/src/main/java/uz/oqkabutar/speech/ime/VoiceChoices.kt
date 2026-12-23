// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.ime

import uz.oqkabutar.speech.model.SpeechPrefs

/** Klaviaturadagi til va yozuv tugmalarining aylanish tartibi. */
object VoiceChoices {
    const val AUTO = "auto"
    val LANGS = listOf(AUTO, "uz", "ru", "en")
    private val SCRIPTS = listOf(SpeechPrefs.SCRIPT_LATN, SpeechPrefs.SCRIPT_LATN2027, SpeechPrefs.SCRIPT_CYRL)

    fun nextLang(current: String): String = LANGS[(LANGS.indexOf(current) + 1) % LANGS.size]

    fun nextScript(current: String): String = SCRIPTS[(SCRIPTS.indexOf(current) + 1) % SCRIPTS.size]
}
