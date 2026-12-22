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
