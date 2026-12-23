// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.tts

import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream

/**
 * Files bundled in the APK that native code needs as real files. [files] maps a relative path to its bundled content.
 * No Android classes, so it is tested on the JVM.
 */
class BundledData(private val root: File, private val files: Map<String, () -> InputStream>) {

    /** Folder [name] with exactly the bundled content: every byte is compared, and anything wrong is unpacked again. */
    fun ensure(name: String): File {
        val dir = File(root, name)
        if (files.all { (path, open) -> sameContent(File(dir, path), open) }) return dir
        root.deleteRecursively()
        val tmp = File(root, "tmp")
        for ((path, open) in files) {
            val target = File(tmp, path)
            target.parentFile?.mkdirs()
            open().use { input ->
                target.outputStream().use { out ->
                    input.copyTo(out)
                    out.fd.sync()
                }
            }
        }
        // Renamed only when complete and on disk: an interrupted copy is never mistaken for a good one.
        check(tmp.renameTo(dir)) { "espeak_data_missing" }
        return dir
    }

    private fun sameContent(file: File, open: () -> InputStream): Boolean {
        if (!file.isFile) return false
        return BufferedInputStream(open()).use { a ->
            file.inputStream().buffered().use { b ->
                var same: Boolean
                do {
                    val byte = a.read()
                    same = byte == b.read()
                } while (same && byte >= 0)
                same
            }
        }
    }
}
