// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** A language chosen on the phone is for the app's own screen and keyboard. What a client app gets must not change. */
class LanguageIsolationTest {
    private val app = if (File("src/main").isDirectory) File(".") else File("app")
    private fun read(path: String) = File(app, "src/main/java/uz/oqkabutar/speech/$path").readText()

    @Test fun `the service and its engine never look at the chosen language`() {
        for (f in listOf("service/SpeechService.kt", "service/LiveStream.kt", "engine/EngineProvider.kt")) {
            for (word in listOf("choice(", "LanguageChoice", "appReady", "ALL_PACKS")) assertFalse("$f $word", read(f).contains(word))
        }
    }

    @Test fun `only the built-in packs serve a client app`() {
        val manager = read("model/ModelManager.kt")
        assertTrue(manager.contains("ModelCatalog.PACKS.filter { isInstalled(ctx, it) }"))
        assertTrue(manager.substringAfter("fun installedPack(ctx").substringBefore("\n    /**").contains("installedPacks(ctx)"))
    }

    @Test fun `the screen and the keyboard do use it`() {
        for (f in listOf("MainActivity.kt", "ime/VoiceSession.kt")) assertTrue(f, read(f).contains("ModelManager.choice("))
    }

    @Test fun `the window frees the models off the main thread`() {
        // get() holds the same lock while it loads a model, which takes seconds.
        val screen = read("ui/LanguagesActivity.kt")
        assertTrue(screen.contains("thread(name = \"speech-reset\") { EngineProvider.reset() }"))
        assertTrue(Regex("""EngineProvider\.reset\(\)""").findAll(screen).count() == 2) // that one and the import thread
    }

    @Test fun `the missing language detection file is fetched once, not at every return to the screen`() {
        assertTrue(read("MainActivity.kt").contains("!ModelManager.hasLid(app) && ModelManager.claimLidDownload()"))
    }

    @Test fun `a download that waits for another one says so`() {
        assertTrue(read("ui/LanguagesActivity.kt").contains("R.string.languages_waiting"))
        assertTrue(read("model/LanguageDownloader.kt").contains("isWaiting"))
    }

    @Test fun `the window never downloads anything by itself`() {
        val screen = read("ui/LanguagesActivity.kt")
        assertFalse(screen.substringBefore("private fun onPack").contains("LanguageDownloader.start("))
    }
}
