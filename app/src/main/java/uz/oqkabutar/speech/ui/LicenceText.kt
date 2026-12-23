// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.ui

/** Pure helpers of [LicencesActivity]. */
object LicenceText {
    private const val MAX_LINES = 40

    /** This app's own files first (notices, then its licence), the rest by name. */
    private val FIRST = listOf("NOTICE", "THIRD_PARTY_NOTICES", "LICENSE")

    fun sorted(files: Collection<String>): List<String> =
        files.sortedWith(compareBy({ f -> FIRST.indexOf(title(f)).let { if (it < 0) FIRST.size else it } }, { it }))

    fun title(file: String): String = file.removeSuffix(".txt").removeSuffix(".md")

    /**
     * Cuts a text into short pieces for a list: one 300 KB TextView would freeze the screen. Joining the pieces with
     * a line break gives the original text back.
     */
    fun blocks(text: String): List<String> =
        text.replace("\r\n", "\n").trimEnd().split('\n').chunked(MAX_LINES).map { it.joinToString("\n") }
}
