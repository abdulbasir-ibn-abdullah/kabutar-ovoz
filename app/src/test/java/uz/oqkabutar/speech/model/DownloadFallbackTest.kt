// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

/** GitHub first; our own host only for the files it already served, only when GitHub fails. Same checksum for both. */
class DownloadFallbackTest {
    private val ours = "https://oq-kabutar.uz/speech-models/tinyasr-27a9038/"
    private val builtIn = listOf(ModelCatalog.UZ.asr, ModelCatalog.EN_RU.asr, ModelCatalog.VAD, ModelCatalog.LID)

    @Test fun `only the files our host already served have a fallback`() {
        builtIn.forEach { assertEquals(it.name, ours, it.fallbackUrl) }
        ModelCatalog.ALL_PACKS.drop(ModelCatalog.PACKS.size).forEach { assertNull(it.id, it.asr.fallbackUrl) }
    }

    @Test fun `the addresses are GitHub first, then ours`() {
        val uz = ModelCatalog.UZ.asr
        assertEquals(listOf(uz.baseUrl + uz.remote, ours + uz.remote), uz.urls)
        val other = ModelCatalog.ALL_PACKS.last().asr
        assertEquals(listOf(other.baseUrl + other.remote), other.urls)
    }

    private fun run(cancelled: Boolean = false, failures: Map<String, String>): List<String> {
        val tried = ArrayList<String>()
        firstWorking(listOf("a", "b"), { cancelled }) { url ->
            tried += url
            failures[url]?.let { throw ModelManager.ModelException(it) }
        }
        return tried
    }

    @Test fun `the fallback is not touched while GitHub works`() {
        assertEquals(listOf("a"), run(failures = emptyMap()))
    }

    @Test fun `a failed transfer goes on to the next address`() {
        for (code in listOf("network", "http_404", "http_500", "interrupted", "bad_checksum", "too_big")) {
            assertEquals(code, listOf("a", "b"), run(failures = mapOf("a" to code)))
        }
    }

    @Test fun `a problem of the phone or a cancel does not`() {
        for (code in listOf("no_space", "io", "cancelled")) {
            assertThrows(code, ModelManager.ModelException::class.java) { run(failures = mapOf("a" to code)) }
        }
        // A cancel closes the connection, which looks like a broken transfer.
        assertThrows(ModelManager.ModelException::class.java) { run(cancelled = true, failures = mapOf("a" to "interrupted")) }
    }

    @Test fun `if every address fails the last error is reported`() {
        val e = assertThrows(ModelManager.ModelException::class.java) { run(failures = mapOf("a" to "network", "b" to "http_503")) }
        assertEquals("http_503", e.code)
    }
}
