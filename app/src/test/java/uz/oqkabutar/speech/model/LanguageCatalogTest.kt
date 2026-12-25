// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Every model of the pinned TinyASR commit, downloaded from the upstream repository and checked by SHA-256. */
class LanguageCatalogTest {
    private val app = if (File("src/main").isDirectory) File(".") else File("app")
    private val root = app.absoluteFile.normalize().parentFile
    private fun read(path: String) = File(root, path).readText()

    private val packs = ModelCatalog.ALL_PACKS
    private val speech = packs.map { it.asr } + ModelCatalog.VAD + ModelCatalog.LID

    @Test fun `all 38 upstream recognition models are listed once`() {
        assertEquals(38, packs.size)
        assertEquals(38, packs.map { it.id }.toSet().size)
        assertEquals(38, packs.map { it.asr.sha256 }.toSet().size)
        packs.forEach {
            assertEquals("${it.id}.tzf", it.asr.name)
            assertEquals("${it.asr.name}.gz", it.asr.remote)
            assertTrue(it.id, it.langCodes.isNotEmpty())
        }
    }

    @Test fun `the built-in packs keep their place`() {
        assertEquals(listOf(ModelCatalog.UZ, ModelCatalog.EN_RU), ModelCatalog.PACKS)
        assertEquals(ModelCatalog.PACKS, packs.take(2))
        assertTrue(ModelCatalog.UZ.langCodes.contains("uz-Latn"))
    }

    @Test fun `speech files come over HTTPS from the pinned upstream commit, never from our server`() {
        val commit = ModelCatalog.UPSTREAM_COMMIT
        assertTrue(Regex("[0-9a-f]{40}").matches(commit))
        for (script in listOf("native/build_tinyasr.sh", "tools/fetch_models.sh")) assertTrue(script, read(script).contains(commit))
        speech.forEach {
            assertEquals(it.name, "https://raw.githubusercontent.com/dkaraush/tinyasr/$commit/models/", it.baseUrl)
        }
    }

    @Test fun `sizes and checksums are filled in`() {
        speech.forEach {
            assertTrue(it.name, Regex("[0-9a-f]{64}").matches(it.sha256))
            assertTrue(it.name, it.download in 1 until it.size)
        }
        packs.forEach { assertEquals(it.id, Math.round(it.asr.download / 1_000_000.0).toInt(), it.downloadMb) }
    }

    @Test fun `checksums agree with the ones the hosting script verifies`() {
        val script = read("tools/fetch_models.sh")
        for (f in listOf(ModelCatalog.UZ.asr, ModelCatalog.EN_RU.asr, ModelCatalog.VAD, ModelCatalog.LID)) {
            assertTrue(f.name, Regex("\"${Regex.escape(f.remote)} [0-9a-f]{64} ${f.sha256}\"").containsMatchIn(script))
        }
    }

    @Test fun `a chosen language is stored as pack and code, unknown ones are ignored`() {
        val choice = LanguageChoice(ModelCatalog.EN_RU.id, "uk")
        assertEquals(choice, LanguageChoice.parse(choice.encode()))
        for (bad in listOf(null, "", "uk", "nope:uk", "${ModelCatalog.EN_RU.id}:tr", "uz:uz-Latn")) assertNull(bad, LanguageChoice.parse(bad))
    }

    @Test fun `Uzbek is used by the automatic mode only, every other pack can be chosen`() {
        assertTrue(LanguageChoice.codesFor(ModelCatalog.UZ).isEmpty())
        packs.drop(1).forEach { assertEquals(it.id, it.langCodes, LanguageChoice.codesFor(it)) }
    }

    @Test fun `the built-in packs bring language detection, the others only what they need`() {
        assertEquals(listOf(ModelCatalog.VAD, ModelCatalog.LID, ModelCatalog.UZ.asr), LanguageChoice.filesFor(ModelCatalog.UZ))
        val other = packs.last()
        assertEquals(listOf(ModelCatalog.VAD, other.asr), LanguageChoice.filesFor(other))
    }

    @Test fun `what the window shows for a pack`() {
        val other = packs.last()
        val chosen = LanguageChoice(other.id, other.langCodes.first())
        assertEquals(PackState.AVAILABLE, PackState.of(other, installed = false, choice = null))
        assertEquals(PackState.DOWNLOADED, PackState.of(other, installed = true, choice = null))
        assertEquals(PackState.SELECTED, PackState.of(other, installed = true, choice = chosen))
        assertEquals(PackState.AUTOMATIC, PackState.of(ModelCatalog.UZ, installed = true, choice = null))
        assertEquals(PackState.DOWNLOADED, PackState.of(ModelCatalog.UZ, installed = true, choice = chosen))
    }
}
