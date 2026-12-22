// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.service

import android.content.Context
import android.os.Binder
import android.os.Process

/**
 * Per-transaction caller check (docs/PROTOCOL.md "Trust list v1"). EVERY AIDL method calls [enforce] first: bind-time
 * checks are impossible (onBind runs on the main thread, not on the client's transaction). The decision itself is the
 * pure [TrustPolicy.decide]; this object only gathers uid, packages and signers.
 */
object CallerCheck {
    /** Caller that passed [enforce]. */
    class Caller(val uid: Int, val packages: List<String>)

    /** Binder thread only. Throws SecurityException("caller_not_allowed") unless every package of the caller is trusted. */
    fun enforce(context: Context): Caller {
        val uid = Binder.getCallingUid()
        val pm = context.packageManager
        val pkgs = pm.getPackagesForUid(uid)?.toList().orEmpty()
        when (val d = TrustPolicy.decide(uid, Process.myUid(), pkgs, { SignerDigests.current(pm, it) }, TrustedCallers.effective())) {
            Decision.Allow -> Unit
            is Decision.Deny -> {
                android.util.Log.w("KabutarSpeech", "caller_not_allowed uid=$uid reason=${d.reason}")
                throw SecurityException(TrustPolicy.DENY_CODE)
            }
        }
        return Caller(uid, pkgs)
    }

    /** transcribe(uri): the provider behind the URI authority must belong to the caller. */
    fun uriProviderOwnedBy(context: Context, authority: String?, caller: Caller): Boolean {
        if (authority.isNullOrEmpty()) return false
        val provider = context.packageManager.resolveContentProvider(authority, 0)?.packageName
        return TrustPolicy.uriAuthorityOwned(provider, caller.packages)
    }
}
