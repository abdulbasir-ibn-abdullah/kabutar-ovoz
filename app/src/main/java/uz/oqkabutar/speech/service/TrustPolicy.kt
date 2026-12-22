// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.service

/** Result of reading a package's CURRENT signing certificate. Mirrors the copy in the Kabutar client. */
sealed class SignerResult {
    data class Ok(val sha256Hex: String) : SignerResult()
    object MultiSigner : SignerResult()
    object NotFound : SignerResult()
}

sealed class Decision {
    object Allow : Decision()
    data class Deny(val reason: String) : Decision()
}

/**
 * Pure (JVM-testable) trust rules; no Android classes. See docs/PROTOCOL.md "Trust list v1".
 * Rule: the calling uid is allowed only if EVERY package sharing it is on the allowlist AND its current signer
 * SHA-256 is listed for that package. Anything else is denied.
 */
object TrustPolicy {
    const val DENY_CODE = "caller_not_allowed"

    /** Uppercase hex without colons or whitespace. */
    fun normalizeHex(s: String): String = s.filter { it != ':' && !it.isWhitespace() }.uppercase()

    fun decide(
        callingUid: Int,
        myUid: Int,
        packages: Collection<String>?,
        signer: (String) -> SignerResult,
        allow: Map<String, Set<String>>,
    ): Decision {
        if (callingUid == myUid) return Decision.Allow
        // Isolated / app-zygote / SDK-sandbox uids map to their host app's packages; they must never inherit its trust.
        if (isIsolatedOrSandboxUid(callingUid)) return Decision.Deny("isolated_uid")
        if (packages.isNullOrEmpty()) return Decision.Deny("no_packages")
        for (pkg in packages) {
            val certs = allow[pkg]?.map(::normalizeHex)?.toSet() ?: return Decision.Deny("package_not_allowed:$pkg")
            // Fail closed: any lookup failure is a plain denial, never an exception escaping to the binder.
            val result = try { signer(pkg) } catch (e: Exception) { return Decision.Deny("lookup_failed:$pkg") }
            when (val r = result) {
                is SignerResult.Ok -> if (normalizeHex(r.sha256Hex) !in certs) return Decision.Deny("cert_not_allowed:$pkg")
                SignerResult.MultiSigner -> return Decision.Deny("multi_signer:$pkg")
                SignerResult.NotFound -> return Decision.Deny("not_found:$pkg")
            }
        }
        return Decision.Allow
    }

    /** appId (uid % 100000): 20000-29999 SDK sandbox, 90000-98999 app-zygote isolated, 99000-99999 isolated. */
    fun isIsolatedOrSandboxUid(uid: Int): Boolean {
        val appId = uid % 100_000
        return appId in 20_000..29_999 || appId in 90_000..99_999
    }

    /** A live session may only be controlled by the uid that started it. */
    fun sessionOwnerAllowed(callingUid: Int, ownerUid: Int): Boolean = callingUid == ownerUid

    /** transcribe(uri): the content provider behind the URI must belong to the caller (confused-deputy guard). */
    fun uriAuthorityOwned(providerPackage: String?, callerPackages: Collection<String>): Boolean =
        providerPackage != null && providerPackage in callerPackages
}

/** Allows at most one denial log line per uid per [intervalMs]; bounded memory; clock injected for tests. */
class DenialLogLimiter(
    private val intervalMs: Long = 30_000L,
    private val maxEntries: Int = 256,
    private val clock: () -> Long,
) {
    private val last = HashMap<Int, Long>()

    @Synchronized fun shouldLog(uid: Int): Boolean {
        val now = clock()
        val prev = last[uid]
        if (prev != null && now - prev < intervalMs) return false
        if (last.size >= maxEntries) last.entries.removeAll { now - it.value >= intervalMs }
        if (last.size >= maxEntries) last.clear()
        last[uid] = now
        return true
    }

    @Synchronized fun size(): Int = last.size
}
