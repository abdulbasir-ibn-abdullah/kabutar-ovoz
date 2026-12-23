// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.ime

import uz.oqkabutar.speech.live.LiveEvent

/** Sukunat taymeri uchun: hodisa haqiqiy yangi nutqmi (bo'sh yoki takror partial — yo'q). */
class SpeechActivity {
    private var lastPartial = ""

    fun isSpeech(event: LiveEvent): Boolean = when (event) {
        is LiveEvent.Partial -> (event.text.isNotBlank() && event.text != lastPartial).also { lastPartial = event.text }
        is LiveEvent.Commit -> event.text.isNotBlank()
        else -> false
    }
}
