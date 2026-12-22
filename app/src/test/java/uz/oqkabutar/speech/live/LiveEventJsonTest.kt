// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.live

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

/** Kabutar'ga boradigan JSON — ISpeechService.aidl izohidagi format bilan bir xil bo'lishi shart. */
class LiveEventJsonTest {
    @Test
    fun formats() {
        val p = JSONObject(LiveEventJson.of(LiveEvent.Partial(3, "ru", "Привет")))
        assertEquals("partial", p.getString("t")); assertEquals(3, p.getInt("seg"))
        assertEquals("ru", p.getString("lang")); assertEquals("Привет", p.getString("text"))
        assertEquals("commit", JSONObject(LiveEventJson.of(LiveEvent.Commit(1, "uz", "Salom."))).getString("t"))
        val l = JSONObject(LiveEventJson.of(LiveEvent.LanguageChanged(2, "en")))
        assertEquals("lang", l.getString("t")); assertEquals("en", l.getString("lang"))
        assertEquals("pack_missing", JSONObject(LiveEventJson.of(LiveEvent.PackMissing("ru"))).getString("t"))
        assertEquals("too_long", JSONObject(LiveEventJson.error("too_long")).getString("error"))
        val m = JSONObject(LiveEventJson.mode(true, "uz"))
        assertEquals("mode", m.getString("t")); assertEquals(true, m.getBoolean("auto")); assertEquals("uz", m.getString("lang"))
        assertEquals("final", JSONObject(LiveEventJson.final()).getString("t"))
    }
}
