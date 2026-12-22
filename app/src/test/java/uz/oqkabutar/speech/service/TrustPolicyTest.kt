// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrustPolicyTest {
    private val goodCert = "4F402135F85E14142ABAD41C4D4526D1BA7BBB53F35C18015FB2CBCF60E97795"
    private val allow = mapOf("good.app" to setOf(goodCert), "other.app" to setOf("AA11"))
    private val me = 10_000

    private fun decide(uid: Int, pkgs: Collection<String>?, signer: (String) -> SignerResult) =
        TrustPolicy.decide(uid, me, pkgs, signer, allow)

    private fun denied(d: Decision) = d is Decision.Deny

    @Test fun ownUidIsAllowedWithoutLookups() {
        assertEquals(Decision.Allow, decide(me, null) { error("must not be called") })
    }

    @Test fun nullPackagesDenied() = assertTrue(denied(decide(1, null) { SignerResult.Ok(goodCert) }))

    @Test fun emptyPackagesDenied() = assertTrue(denied(decide(1, emptyList()) { SignerResult.Ok(goodCert) }))

    @Test fun allowedPackageAndCertAllowed() =
        assertEquals(Decision.Allow, decide(1, listOf("good.app")) { SignerResult.Ok(goodCert) })

    @Test fun allowedPackageWrongCertDenied() =
        assertTrue(denied(decide(1, listOf("good.app")) { SignerResult.Ok("DEADBEEF") }))

    @Test fun unknownPackageWithAllowedCertDenied() =
        assertTrue(denied(decide(1, listOf("evil.app")) { SignerResult.Ok(goodCert) }))

    @Test fun certOfAnotherAllowedPackageDoesNotCrossOver() =
        assertTrue(denied(decide(1, listOf("other.app")) { SignerResult.Ok(goodCert) }))

    @Test fun twoPackagesOneBadDenied() {
        val d = decide(1, listOf("good.app", "evil.app")) { SignerResult.Ok(goodCert) }
        assertTrue(denied(d))
    }

    @Test fun twoPackagesBothGoodAllowed() {
        val d = decide(1, listOf("good.app", "other.app")) { if (it == "good.app") SignerResult.Ok(goodCert) else SignerResult.Ok("aa:11") }
        assertEquals(Decision.Allow, d)
    }

    @Test fun multiSignerDenied() =
        assertEquals(Decision.Deny("multi_signer:good.app"), decide(1, listOf("good.app")) { SignerResult.MultiSigner })

    @Test fun packageVanishedMidCheckDenied() =
        assertEquals(Decision.Deny("not_found:good.app"), decide(1, listOf("good.app")) { SignerResult.NotFound })

    @Test fun hexNormalizationAcceptsColonsAndLowercase() {
        val colons = goodCert.chunked(2).joinToString(":").lowercase()
        assertEquals(Decision.Allow, decide(1, listOf("good.app")) { SignerResult.Ok(colons) })
        val a = mapOf("good.app" to setOf(colons))
        assertEquals(Decision.Allow, TrustPolicy.decide(1, me, listOf("good.app"), { SignerResult.Ok(goodCert) }, a))
        assertEquals(goodCert, TrustPolicy.normalizeHex(" $colons "))
    }

    @Test fun sessionOwnerMismatchDenied() {
        assertTrue(TrustPolicy.sessionOwnerAllowed(1001, 1001))
        assertFalse(TrustPolicy.sessionOwnerAllowed(1002, 1001))
    }

    @Test fun uriAuthorityNotOwnedByCallerDenied() {
        assertTrue(TrustPolicy.uriAuthorityOwned("good.app", listOf("good.app")))
        assertFalse(TrustPolicy.uriAuthorityOwned("com.android.contacts", listOf("good.app")))
        assertFalse(TrustPolicy.uriAuthorityOwned(null, listOf("good.app")))
        assertFalse(TrustPolicy.uriAuthorityOwned("good.app", emptyList()))
    }

    // L-1: a failing signer lookup must be a plain denial, never an escaping exception.
    @Test fun signerLookupExceptionIsDenied() {
        val d = decide(1, listOf("good.app")) { throw IllegalStateException("Package manager has died") }
        assertEquals(Decision.Deny("lookup_failed:good.app"), d)
    }

    // L-2: isolated / app-zygote / SDK-sandbox uids never inherit the host app's trust, in any user.
    @Test fun isolatedAndSandboxUidsAreDeniedEvenWithTrustedPackages() {
        val ok = { _: String -> SignerResult.Ok(goodCert) }
        for (appId in listOf(99_000, 99_500, 99_999, 90_000, 98_999, 20_000, 29_999)) {
            for (user in listOf(0, 10)) {
                val uid = user * 100_000 + appId
                assertEquals("uid $uid", Decision.Deny("isolated_uid"), decide(uid, listOf("good.app"), ok))
                assertTrue(TrustPolicy.isIsolatedOrSandboxUid(uid))
            }
        }
        for (appId in listOf(10_000, 10_123, 19_999, 30_000, 89_999, 1_000)) {
            assertFalse("app $appId", TrustPolicy.isIsolatedOrSandboxUid(appId))
            assertFalse(TrustPolicy.isIsolatedOrSandboxUid(100_000 + appId))
        }
        assertEquals(Decision.Allow, decide(10_123, listOf("good.app"), ok))
    }

    // L-5: at most one denial log line per uid per interval; injected clock.
    @Test fun denialLogIsRateLimitedPerUid() {
        var now = 1_000L
        val lim = DenialLogLimiter(30_000L) { now }
        assertTrue(lim.shouldLog(10_001))
        assertFalse(lim.shouldLog(10_001))
        assertTrue(lim.shouldLog(10_002))
        now += 29_999
        assertFalse(lim.shouldLog(10_001))
        now += 1
        assertTrue(lim.shouldLog(10_001))
        assertFalse(lim.shouldLog(10_001))
    }

    @Test fun denialLogLimiterStaysBounded() {
        var now = 0L
        val lim = DenialLogLimiter(30_000L, maxEntries = 8) { now }
        for (u in 0 until 1_000) lim.shouldLog(u)
        assertTrue(lim.size() <= 8)
    }
}
