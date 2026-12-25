// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.model

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

class ModelStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private val good = ByteArray(300_000) { (it * 31).toByte() }
    private val other = ByteArray(1000) { 7 }
    private fun entry(name: String, data: ByteArray) = ModelFile(
        name, "$name.gz", MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }, data.size.toLong(),
    )
    private val a = entry("a.bin", good)
    private val b = entry("b.bin", other)

    private fun store(free: Long = Long.MAX_VALUE) = ModelStore(tmp.root) { free }
    private fun files() = tmp.root.list()!!.sorted()
    private fun code(block: () -> Unit) = assertThrows(ModelManager.ModelException::class.java, block).code

    @Test fun `a good file replaces the old one`() {
        File(tmp.root, "a.bin").writeText("old")
        assertEquals(a, store().install(ByteArrayInputStream(good), listOf(b, a), "unknown_file"))
        assertArrayEquals(good, File(tmp.root, "a.bin").readBytes())
        assertEquals(listOf("a.bin"), files())
    }

    @Test fun `a wrong, too long or broken file changes nothing`() {
        File(tmp.root, "a.bin").writeText("old")
        assertEquals("unknown_file", code { store().install(ByteArrayInputStream(other), listOf(a), "unknown_file") })
        assertEquals("bad_checksum", code { store().install(ByteArrayInputStream(ByteArray(good.size)), listOf(a), "bad_checksum") })
        assertEquals("too_big", code { store().install(ByteArrayInputStream(good + 1), listOf(a, b), "x") })
        val broken = object : InputStream() {
            var left = 100_000
            override fun read(): Int = if (left-- > 0) 1 else throw IOException("cut")
        }
        assertThrows(IOException::class.java) { store().install(broken, listOf(a), "x") }
        assertEquals("old", File(tmp.root, "a.bin").readText())
        assertEquals(listOf("a.bin"), files())
    }

    @Test fun `a disk problem has its own code`() {
        val gone = File(tmp.root, "gone")
        assertEquals("io", code { ModelStore(gone) { Long.MAX_VALUE }.install(ByteArrayInputStream(good), listOf(a), "x") })
        assertEquals("no_space", code { ModelStore(gone) { 0 }.install(ByteArrayInputStream(good), listOf(a), "x") })
    }

    @Test fun `free space is checked before anything is written`() {
        assertEquals("no_space", code { store(free = a.size).requireSpace(a.size) })
        store(free = a.size + ModelStore.SPACE_RESERVE).requireSpace(a.size)
    }

    @Test fun `leftovers of a killed process are removed, models are kept`() {
        for (n in listOf("a.bin", "import.part", "a.bin.part", "install123.part")) File(tmp.root, n).writeText("x")
        store().cleanStale()
        assertEquals(listOf("a.bin"), files())
    }

    @Test(timeout = 20_000) fun `two installs never use the same temporary file and run one after the other`() {
        val store = store()
        val running = AtomicInteger()
        val worst = AtomicInteger()
        val firstReads = CountDownLatch(1)
        val temporary = java.util.Collections.synchronizedSet(HashSet<String>())
        fun input(data: ByteArray) = object : ByteArrayInputStream(data) {
            override fun read(buf: ByteArray, off: Int, len: Int): Int {
                firstReads.countDown()
                worst.accumulateAndGet(running.get(), ::maxOf)
                temporary += files().filter { it.endsWith(".part") }
                Thread.sleep(20)
                return super.read(buf, off, len)
            }
        }
        val workers = List(2) { i ->
            thread {
                store.exclusive {
                    running.incrementAndGet()
                    try {
                        store.install(input(if (i == 0) good else other), listOf(a, b), "unknown_file")
                    } finally {
                        running.decrementAndGet()
                    }
                }
            }
        }
        assertTrue(firstReads.await(10, TimeUnit.SECONDS))
        workers.forEach { it.join() }
        assertEquals(1, worst.get())
        assertEquals(2, temporary.size)
        assertEquals(listOf("a.bin", "b.bin"), files())
    }

    @Test fun `only a really damaged file is deleted`() {
        val file = File(tmp.root, "a.bin").apply { writeBytes(good) }
        assertFalse(store().deleteIfDamaged(a))
        assertTrue(file.exists())
        file.writeBytes(good.copyOf().also { it[5] = 99 })
        assertTrue(store().deleteIfDamaged(a))
        assertFalse(file.exists())
    }
}
