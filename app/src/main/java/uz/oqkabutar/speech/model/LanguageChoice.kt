// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.model

/**
 * One language the user fixed in the language window: a pack and a language code of its model. No choice means the
 * automatic mode (Uzbek / Russian / English). Used by the app's screen and keyboard only, never by the service for
 * client apps.
 */
data class LanguageChoice(val packId: String, val code: String) {
    fun encode() = "$packId:$code"

    companion object {
        /** Null for anything the catalog does not offer. */
        fun parse(value: String?): LanguageChoice? {
            val pack = ModelCatalog.pack(value?.substringBefore(':')) ?: return null
            val code = value!!.substringAfter(':', "")
            return if (code in codesFor(pack)) LanguageChoice(pack.id, code) else null
        }

        /** What can be fixed. The Uzbek pack has none: the automatic mode uses it, with the script setting. */
        fun codesFor(pack: ModelPack): List<String> = if (pack == ModelCatalog.UZ) emptyList() else pack.langCodes

        /** What a download of this pack brings: language detection only matters for the built-in (automatic) packs. */
        fun filesFor(pack: ModelPack): List<ModelFile> =
            if (pack in ModelCatalog.PACKS) listOf(ModelCatalog.VAD, ModelCatalog.LID, pack.asr) else listOf(ModelCatalog.VAD, pack.asr)
    }
}

/** How the language window shows a pack. */
enum class PackState {
    /** One of its languages is the chosen one. */
    SELECTED,

    /** A built-in pack that the automatic mode uses. */
    AUTOMATIC,
    DOWNLOADED,
    AVAILABLE;

    companion object {
        fun of(pack: ModelPack, installed: Boolean, choice: LanguageChoice?): PackState = when {
            !installed -> AVAILABLE
            choice?.packId == pack.id -> SELECTED
            choice == null && pack in ModelCatalog.PACKS -> AUTOMATIC
            else -> DOWNLOADED
        }
    }
}
