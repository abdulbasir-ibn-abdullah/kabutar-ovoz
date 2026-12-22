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
    /** Kabutar Play App Signing key (verified in Play Console > App integrity, 2026-12-22). */
    const val KABUTAR_PLAY_SHA256 = "AFBCAFCD221D35B8779EBF240AA8CC7924AB5C5C0079AA9DE9EF7D5658D0A6BE"

    val RELEASE: Map<String, Set<String>> = mapOf(
        "uz.oqkabutar.kabutar" to setOf(KABUTAR_SITE_SHA256, KABUTAR_PLAY_SHA256),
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
