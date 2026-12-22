// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.service

import org.junit.Assert.assertEquals
import org.junit.Test

class DevTrustTest {
    @Test fun parsesPackageShaPairs() {
        val m = DevTrust.parse("a.b:aa:bb, a.b:CC ,c.d:dd,junk,:x")
        assertEquals(mapOf("a.b" to setOf("AABB", "CC"), "c.d" to setOf("DD")), m)
    }

    @Test fun emptyByDefault() = assertEquals(emptyMap<String, Set<String>>(), DevTrust.callers())
}
