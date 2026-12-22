// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Runs only in the release variant (`./gradlew :app:testReleaseUnitTest`). */
class ReleaseAllowlistTest {
    @Test fun devTrustIsEmptyInRelease() {
        assertTrue(DevTrust.callers().isEmpty())
        assertEquals(TrustedCallers.RELEASE, TrustedCallers.effective())
    }

    // L-6: .pentest never ships on Play, so the Play App Signing cert must not be trusted for it.
    @Test fun pentestDoesNotTrustPlayKey() {
        assertEquals(setOf(TrustedCallers.KABUTAR_SITE_SHA256), TrustedCallers.RELEASE["uz.oqkabutar.kabutar.pentest"])
        assertTrue(TrustedCallers.KABUTAR_PLAY_SHA256 in TrustedCallers.RELEASE.getValue("uz.oqkabutar.kabutar"))
    }

    // Play App Signing cert verified in Play Console (2026-12-22); the earlier guessed cert must be gone.
    @Test fun realPlaySigningCertTrustedAndGuessRemoved() {
        val play = "AFBCAFCD221D35B8779EBF240AA8CC7924AB5C5C0079AA9DE9EF7D5658D0A6BE"
        val guess = "11C8069749FC8B6B9E5BE5662DB2E772B9DBDD77AB1128C61E69D8E65E368523"
        val norm = { m: Set<String> -> m.map(TrustPolicy::normalizeHex).toSet() }
        val kabutar = norm(TrustedCallers.RELEASE.getValue("uz.oqkabutar.kabutar"))
        assertTrue(play in kabutar)
        assertTrue(guess !in kabutar)
        assertTrue(play !in norm(TrustedCallers.RELEASE.getValue("uz.oqkabutar.kabutar.pentest")))
        assertTrue(TrustedCallers.RELEASE.values.none { v -> guess in norm(v) })
    }

    @Test fun allowlistEqualsProtocolTable() {
        val doc = listOf("docs/PROTOCOL.md", "../docs/PROTOCOL.md").map(::File).first { it.isFile }.readText()
        val section = doc.substringAfter("## Trust list v1").substringBefore("\n## ")
        val rows = section.lines().filter { it.startsWith("|") && it.contains("`uz.") }
        val parsed = rows.map { line ->
            val c = line.split('|').map { it.trim().trim('`') }
            c[1] to TrustPolicy.normalizeHex(c[2])
        }
        val table = parsed.groupBy({ it.first }, { it.second }).mapValues { it.value.toSet() }
        val code = TrustedCallers.RELEASE.mapValues { e -> e.value.map(TrustPolicy::normalizeHex).toSet() }
        assertTrue(table.isNotEmpty())
        assertEquals(code, table)
    }
}
