// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.tts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class BundledDataTest {
    @get:Rule val tmp = TemporaryFolder()

    private val content = mapOf("voice.json" to "{}", "espeak-ng-data/phontab" to "abc", "espeak-ng-data/lang/trk/uz" to "name")
    private val root by lazy { File(tmp.root, "tts") }
    private fun data(files: Map<String, String> = content) =
        BundledData(root, files.mapValues { (_, text) -> { text.byteInputStream() } })

    private fun check(dir: File) = content.forEach { (path, text) -> assertEquals(text, File(dir, path).readText()) }

    @Test fun `unpacks everything and removes the data of older versions`() {
        File(root, "data-1").mkdirs()
        File(root, "tmp/old").mkdirs()
        check(data().ensure("data-2"))
        assertEquals(listOf("data-2"), root.list()!!.toList())
    }

    @Test fun `good data is kept`() {
        val dir = data().ensure("d")
        File(dir, "marker").writeText("kept")
        data().ensure("d")
        assertTrue(File(dir, "marker").exists())
    }

    @Test fun `damaged, empty, longer or missing files are unpacked again`() {
        val file = "espeak-ng-data/phontab"
        for (damage in listOf<(File) -> Unit>({ it.writeText("abX") }, { it.writeText("") }, { it.writeText("abcd") }, { it.delete() })) {
            damage(File(data().ensure("d"), file))
            check(data().ensure("d"))
        }
    }

    @Test fun `an interrupted copy is never used`() {
        val broken = BundledData(root, mapOf("a" to { "1".byteInputStream() }, "b" to { throw IOException("full") }))
        assertThrows(IOException::class.java) { broken.ensure("d") }
        assertTrue(!File(root, "d").exists())
        check(data().ensure("d"))
    }
}
