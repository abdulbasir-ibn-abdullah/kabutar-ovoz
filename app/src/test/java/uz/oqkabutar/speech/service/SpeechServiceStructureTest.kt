// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Structural guard: every method of the AIDL interface must begin with a CallerCheck.enforce call in the Stub.
 *
 * LIMITS (this is a text check, not a compiler pass): it finds `override fun <name>(` inside SpeechService.kt, takes the
 * body up to the next `override fun` or the end of the Stub (a line `    }` at the Stub's indent is NOT parsed; we
 * simply cut at the next `override fun` / EOF) and requires the first statement to contain `CallerCheck.enforce`
 * (directly or as `val who = try { CallerCheck.enforce(...` ). It cannot see helper indirection, comments that
 * mimic the call, or methods implemented in another file; it catches the realistic mistake of adding an AIDL method
 * and forgetting the check. It also compares against the AIDL file so a new method cannot be missed.
 */
class SpeechServiceStructureTest {
    private fun read(rel: String) =
        listOf("app/$rel", rel).map(::File).first { it.isFile }.readText()

    private fun aidlMethods(): List<String> {
        val text = read("src/main/aidl/uz/oqkabutar/speech/ISpeechService.aidl")
            .lines().filterNot { it.trim().startsWith("//") }.joinToString("\n")
            .replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "")
        return Regex("""(\w+)\s*\([^)]*\)\s*;""").findAll(text).map { it.groupValues[1] }.toList()
    }

    @Test fun everyAidlMethodStartsWithEnforce() {
        val src = read("src/main/java/uz/oqkabutar/speech/service/SpeechService.kt")
        val stub = src.substringAfter("ISpeechService.Stub()")
        val methods = aidlMethods()
        assertTrue("no AIDL methods parsed", methods.size >= 6)
        for (m in methods) {
            val start = Regex("""override fun $m\(""").find(stub)
            assertTrue("Stub lacks $m", start != null)
            val body = stub.substring(start!!.range.last).let { b ->
                val next = Regex("""override fun \w+\(""").find(b)
                if (next == null) b else b.substring(0, next.range.first)
            }
            val firstStmt = body.substringAfter("{").trim().lineSequence()
                .map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("//") }
                .take(3).joinToString(" ")
            assertTrue("$m must start with CallerCheck.enforce, got: $firstStmt", "CallerCheck.enforce" in firstStmt)
        }
    }

    @Test fun enforceCallCountAtLeastMethodCount() {
        val src = read("src/main/java/uz/oqkabutar/speech/service/SpeechService.kt")
        assertEquals(aidlMethods().size, Regex("""CallerCheck\.enforce\(""").findAll(src).count())
    }
}
