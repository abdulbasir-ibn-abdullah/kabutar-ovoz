// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.model

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest

/** The model folder on disk: verified installs and clean-up. No Android classes, so it is tested on the JVM. */
class ModelStore(val dir: File, private val freeSpace: () -> Long = { dir.usableSpace }) {
    companion object {
        const val SPACE_RESERVE = 20L * 1024 * 1024
        private const val NEARLY_FULL = 1024L * 1024
        private const val PART = ".part"
        private const val BUFFER = 64 * 1024
        private const val REPORT_EVERY = 512 * 1024
    }

    private val installLock = Any()

    /** One download or import at a time, whichever screen or service started it. Background threads only. */
    fun <T> exclusive(work: () -> T): T = synchronized(installLock) { work() }

    fun requireSpace(bytes: Long) {
        if (freeSpace() < bytes + SPACE_RESERVE) throw ModelManager.ModelException("no_space")
    }

    /** Removes what a killed process left behind. Only before the first install of a process. */
    fun cleanStale() {
        dir.listFiles { f -> f.isFile && f.name.endsWith(PART) }?.forEach { it.delete() }
    }

    /**
     * Copies [input] to a temporary file of its own and puts it in place only if it is exactly one of [expected]
     * (size and sha256); otherwise throws [mismatchCode], or too_big. Returns the recognized file.
     */
    fun install(input: InputStream, expected: List<ModelFile>, mismatchCode: String, onBytes: (Long) -> Unit = {}): ModelFile {
        val part = disk { File.createTempFile("install", PART, dir) }
        try {
            val sha = copyHashed(input, part, expected.maxOf { it.size }, onBytes)
            val match = expected.firstOrNull { it.sha256 == sha && it.size == part.length() }
                ?: throw ModelManager.ModelException(mismatchCode)
            // rename() replaces an existing file in one step.
            if (!part.renameTo(File(dir, match.name))) throw ModelManager.ModelException("io")
            return match
        } finally {
            part.delete()
        }
    }

    /** Checks an installed file that could not be loaded. True: its content was wrong and it has been deleted. */
    fun deleteIfDamaged(f: ModelFile): Boolean {
        val file = File(dir, f.name)
        if (!file.isFile) return false
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(BUFFER)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.hex() != f.sha256 && file.delete()
    }

    private fun copyHashed(input: InputStream, out: File, maxBytes: Long, onBytes: (Long) -> Unit): String {
        val md = MessageDigest.getInstance("SHA-256")
        var written = 0L
        var lastReport = 0L
        disk { out.outputStream() }.use { os ->
            val buf = ByteArray(BUFFER)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                written += n
                if (written > maxBytes) throw ModelManager.ModelException("too_big")
                md.update(buf, 0, n)
                disk { os.write(buf, 0, n) }
                if (written - lastReport > REPORT_EVERY) {
                    lastReport = written
                    onBytes(written)
                }
            }
            disk { os.fd.sync() } // the data must be on disk before the rename makes it "installed"
        }
        return md.hex()
    }

    /** A disk problem gets its own code, so that it is not taken for a lost connection (reading errors stay as they are). */
    private inline fun <T> disk(work: () -> T): T = try {
        work()
    } catch (e: IOException) {
        throw ModelManager.ModelException(if (freeSpace() < NEARLY_FULL) "no_space" else "io")
    }

    private fun MessageDigest.hex() = digest().joinToString("") { "%02x".format(it) }
}
