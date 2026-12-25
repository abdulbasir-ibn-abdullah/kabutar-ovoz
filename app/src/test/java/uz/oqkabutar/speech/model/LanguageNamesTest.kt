// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.model

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class LanguageNamesTest {
    @Test fun `a plain code gets the language name`() {
        assertEquals("Turkish", LanguageNames.of("tr", Locale.ENGLISH))
    }

    @Test fun `dialects and scripts keep their code, so that no two entries look alike`() {
        assertEquals("Arabic · ar-Levantine", LanguageNames.of("ar-Levantine", Locale.ENGLISH))
        assertEquals(true, LanguageNames.of("sr_latn", Locale.ENGLISH).endsWith("· sr_latn"))
    }

    @Test fun `an unknown code stays as it is`() {
        assertEquals("zz", LanguageNames.of("zz", Locale.ENGLISH))
    }
}
