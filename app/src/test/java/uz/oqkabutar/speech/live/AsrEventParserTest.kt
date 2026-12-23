// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.live

import org.junit.Assert.assertEquals
import org.junit.Test

class AsrEventParserTest {
    @Test
    fun parsesAllTypes() {
        val json = """[{"type":"commit","words":[{"text":"Salom,","start":0.5,"end":0.9},{"text":"dunyo","start":1.0,"end":1.4}]},
            {"type":"partial","open":[{"text":"qa","start":1.6,"end":1.8}],"tail":[{"text":"laysan","start":1.8,"end":2.1,"join":true}]},
            {"type":"eou","at":3.1,"p":0.93},{"type":"language","lang":"ru"},{"type":"replace","words":[]}]"""
        val e = AsrEventParser.parse(json)
        assertEquals(4, e.size)
        assertEquals("Salom, dunyo", joinWords((e[0] as AsrEvent.Commit).words))
        assertEquals("qalaysan", joinWords((e[1] as AsrEvent.Partial).words))
        assertEquals(AsrEvent.Eou(3.1, 0.93), e[2])
        assertEquals(AsrEvent.Language("ru"), e[3])
        assertEquals(emptyList<AsrEvent>(), AsrEventParser.parse(""))
    }

    @org.junit.Test fun brokenJsonNeverCarriesItsContent() {
        val e = org.junit.Assert.assertThrows(IllegalStateException::class.java) {
            AsrEventParser.parse("[{\"type\":\"commit\",\"text\":\"maxfiy")
        }
        org.junit.Assert.assertEquals("bad_asr_json", e.message)
        org.junit.Assert.assertNull(e.cause)
    }
}
