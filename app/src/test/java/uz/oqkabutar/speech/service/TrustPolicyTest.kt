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
}
