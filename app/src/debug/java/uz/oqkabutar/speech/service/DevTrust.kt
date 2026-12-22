// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.service

import uz.oqkabutar.speech.BuildConfig

/**
 * Debug variant only: extra callers from `-PspeechDevCallers=pkg:SHA256,pkg:SHA256` (compiled into the debug
 * BuildConfig; the release source set never sees it). Never commit real debug fingerprints.
 */
object DevTrust {
    fun callers(): Map<String, Set<String>> = parse(BuildConfig.DEV_CALLERS)

    fun parse(raw: String): Map<String, Set<String>> =
        raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }.mapNotNull {
            val i = it.indexOf(':')
            if (i <= 0) null else it.substring(0, i) to TrustPolicy.normalizeHex(it.substring(i + 1))
        }.groupBy({ it.first }, { it.second }).mapValues { it.value.toSet() }
}
