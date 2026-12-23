// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LicenceTextTest {
    @Test fun `own files come first`() = assertEquals(
        listOf("NOTICE.txt", "THIRD_PARTY_NOTICES.md", "LICENSE.txt", "a.txt", "espeak-ng-COPYING.UCD.txt"),
        LicenceText.sorted(listOf("espeak-ng-COPYING.UCD.txt", "LICENSE.txt", "a.txt", "THIRD_PARTY_NOTICES.md", "NOTICE.txt")),
    )

    @Test fun `titles have no file extension`() {
        assertEquals("THIRD_PARTY_NOTICES", LicenceText.title("THIRD_PARTY_NOTICES.md"))
        assertEquals("espeak-ng-COPYING.UCD", LicenceText.title("espeak-ng-COPYING.UCD.txt"))
    }

    @Test fun `long texts are cut into small pieces and nothing is lost`() {
        val text = (1..6156).joinToString("\r\n") { if (it % 7 == 0) "" else "  line $it" }
        val blocks = LicenceText.blocks(text)
        assertTrue(blocks.all { b -> b.count { it == '\n' } < 60 })
        assertEquals(text.replace("\r\n", "\n"), blocks.joinToString("\n"))
    }
}
