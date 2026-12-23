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
        assertTrue(TrustedCallers.RELEASE.getValue("uz.oqkabutar.kabutar").containsAll(TrustedCallers.KABUTAR_PLAY_SHA256S))
    }

    // Play Console > App signing (2026-12-23) lists three certificates of OUR app. The original key signs what Play
    // installs today (read from a Play-installed APK on a phone); the upgraded classic and post-quantum keys are next.
    // Dropping the original one locks every Play user out of the speech service.
    @Test fun everyPlaySigningCertIsTrustedForKabutarOnly() {
        val play = listOf(
            "11C8069749FC8B6B9E5BE5662DB2E772B9DBDD77AB1128C61E69D8E65E368523",
            "AFBCAFCD221D35B8779EBF240AA8CC7924AB5C5C0079AA9DE9EF7D5658D0A6BE",
            "60B4C839D2D64F9134F7388743B43DCD7F73BF97056F3E891A68B6877103C242",
        )
        val norm = { m: Set<String> -> m.map(TrustPolicy::normalizeHex).toSet() }
        val kabutar = norm(TrustedCallers.RELEASE.getValue("uz.oqkabutar.kabutar"))
        val pentest = norm(TrustedCallers.RELEASE.getValue("uz.oqkabutar.kabutar.pentest"))
        play.forEach {
            assertTrue(it, it in kabutar)
            assertTrue(it, it !in pentest)
        }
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
