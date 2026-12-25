// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.model

import java.util.Locale

/** A readable name of a model's language code, in the interface language; the code itself if the phone knows none. */
object LanguageNames {
    fun of(code: String, ui: Locale): String {
        val locale = Locale.forLanguageTag(code.replace('_', '-'))
        val name = locale.getDisplayName(ui)
        if (locale.language.isEmpty() || name.isEmpty() || name == locale.language) return code
        val title = name.replaceFirstChar { it.titlecase(ui) }
        // Dialects and scripts ("ar-Levantine", "sr_latn") often have no name of their own: keep them apart by code.
        return if (code.any { it == '-' || it == '_' }) "$title · $code" else title
    }

    fun of(pack: ModelPack, ui: Locale): String = pack.langCodes.map { it.substringBefore('-').substringBefore('_') }.distinct().joinToString(", ") { of(it, ui) }
}
