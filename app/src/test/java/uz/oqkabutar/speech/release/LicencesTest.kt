// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.release

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Attribution that the licences of the shipped parts require must be complete and reachable inside the app. */
class LicencesTest {
    private val app = if (File("src/main").isDirectory) File(".") else File("app")
    private val root = app.absoluteFile.normalize().parentFile
    private fun read(path: String) = File(root, path).readText()

    @Test fun `the voice dialog credits the authors of the voice in every language`() {
        for (dir in listOf("values", "values-uz", "values-ru")) {
            val text = read("app/src/main/res/$dir/strings_tts.xml")
            for (part in listOf(
                "Common Voice", "CC0", "Hi-Fi", "Bakhturina", "Lavrukhin", "Ginsburg", "Zhang", "CC BY 4.0",
                "https://commonvoice.mozilla.org", "https://www.openslr.org/109/", "https://creativecommons.org/licenses/by/4.0/",
            )) assertTrue("$dir: $part", text.contains(part))
        }
    }

    @Test fun `the licences screen opens from the settings and from the voice dialog`() {
        assertTrue(read("app/src/main/AndroidManifest.xml").contains(".ui.LicencesActivity"))
        for (screen in listOf("MainActivity.kt", "tts/TtsActivity.kt")) {
            assertTrue(screen, read("app/src/main/java/uz/oqkabutar/speech/$screen").contains("LicencesActivity::class.java"))
        }
    }

    @Test fun `the app's own licence files are packaged`() {
        val gradle = read("app/build.gradle.kts")
        for (f in listOf("\"LICENSE\"", "\"NOTICE\"", "\"THIRD_PARTY_NOTICES.md\"")) assertTrue(f, gradle.contains(f))
        val check = read("tools/check_contents.sh")
        for (f in listOf("LICENSE", "NOTICE", "THIRD_PARTY_NOTICES")) assertTrue(f, check.contains(f))
    }

    @Test fun `third-party notices are complete`() {
        val notices = read("THIRD_PARTY_NOTICES.md")
        assertFalse(notices.contains("TODO"))
        assertTrue(notices.contains("Copyright (c) 2013-2022 Niels Lohmann"))
        assertTrue(notices.contains("free and unencumbered software released into the public domain"))
        assertTrue("Silero, nlohmann/json, uni-algo", Regex("Permission is hereby granted, free of charge").findAll(notices).count() >= 3)
    }

    @Test fun `the dry run exercises source packing and content checks, and artifacts expire`() {
        val yml = read(".github/workflows/release.yml")
        val dryRun = yml.substringBefore("\n  sign:")
        assertTrue(dryRun.contains("tools/pack_tts_source.sh"))
        assertEquals(2, Regex("tools/check_contents\\.sh").findAll(dryRun).count())
        assertEquals(Regex("actions/upload-artifact@").findAll(yml).count(), Regex("retention-days: \\d+").findAll(yml).count())
    }
}
