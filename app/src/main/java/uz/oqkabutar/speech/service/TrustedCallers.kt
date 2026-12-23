// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.service

/**
 * Release allowlist: "Trust list v1" in docs/PROTOCOL.md (a release test compares this constant to that table).
 * Changing it requires a new row/version in the table. Debug-only extras come from [DevTrust] (empty in release).
 */
object TrustedCallers {
    /** Kabutar upload/site key (the .pentest APKs are signed with it too). */
    const val KABUTAR_SITE_SHA256 = "4F402135F85E14142ABAD41C4D4526D1BA7BBB53F35C18015FB2CBCF60E97795"
    /**
     * Kabutar Play App Signing certificates (Play Console > App signing, 2026-12-23). Play lists three: the ORIGINAL
     * key is what installs carry today (checked on a phone), the upgraded classic and post-quantum keys come with
     * Play's key upgrade. Trust all of them, or Play users lose the speech service.
     */
    val KABUTAR_PLAY_SHA256S: Set<String> = setOf(
        "11C8069749FC8B6B9E5BE5662DB2E772B9DBDD77AB1128C61E69D8E65E368523", // original, in use
        "AFBCAFCD221D35B8779EBF240AA8CC7924AB5C5C0079AA9DE9EF7D5658D0A6BE", // upgraded classic
        "60B4C839D2D64F9134F7388743B43DCD7F73BF97056F3E891A68B6877103C242", // upgraded post-quantum
    )

    val RELEASE: Map<String, Set<String>> = mapOf(
        "uz.oqkabutar.kabutar" to KABUTAR_PLAY_SHA256S + KABUTAR_SITE_SHA256,
        // .pentest never ships on Play: upload/site key only (least privilege).
        "uz.oqkabutar.kabutar.pentest" to setOf(KABUTAR_SITE_SHA256),
    )

    /** Release table plus (debug builds only) DevTrust extras. */
    fun effective(): Map<String, Set<String>> {
        val extra = DevTrust.callers()
        if (extra.isEmpty()) return RELEASE
        return (RELEASE.keys + extra.keys).associateWith { (RELEASE[it].orEmpty() + extra[it].orEmpty()) }
    }
}
