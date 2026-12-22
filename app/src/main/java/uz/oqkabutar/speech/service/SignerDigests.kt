// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.service

import android.content.pm.PackageManager
import android.os.Build
import java.security.MessageDigest

/**
 * Reads the CURRENT signing certificate of a package (SHA-256). Copy of the helper in the Kabutar client; keep identical.
 * API >= 28: only the current signer (signingCertificateHistory and hasSigningCertificate are NOT used: a leaked old
 * key in a lineage must not be accepted). API 24-27: exactly one GET_SIGNATURES entry.
 */
object SignerDigests {
    @Suppress("DEPRECATION")
    fun current(pm: PackageManager, pkg: String): SignerResult {
        return try {
            val sigs = if (Build.VERSION.SDK_INT >= 28) {
                val info = pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo
                    ?: return SignerResult.NotFound
                if (info.hasMultipleSigners()) return SignerResult.MultiSigner
                info.apkContentsSigners
            } else {
                pm.getPackageInfo(pkg, PackageManager.GET_SIGNATURES).signatures
            }
            when {
                sigs == null || sigs.isEmpty() -> SignerResult.NotFound
                sigs.size > 1 -> SignerResult.MultiSigner
                else -> SignerResult.Ok(hex(MessageDigest.getInstance("SHA-256").digest(sigs[0].toByteArray())))
            }
        } catch (e: PackageManager.NameNotFoundException) {
            SignerResult.NotFound
        } catch (e: Exception) {
            SignerResult.NotFound // fail closed: dead PackageManager, digest errors
        }
    }

    fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02X".format(it) }
}
