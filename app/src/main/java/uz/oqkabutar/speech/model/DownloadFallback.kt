// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.model

/** Errors of the phone itself: another address would not help. */
private val LOCAL_ERRORS = setOf("no_space", "io", "cancelled")

/**
 * Runs [attempt] for the first of [urls] and goes on to the next one only if the transfer failed; a cancel (which
 * closes the connection and so looks like a failed transfer) or a disk problem ends it. Throws the last error.
 */
internal fun firstWorking(urls: List<String>, isCancelled: () -> Boolean, attempt: (String) -> Unit) {
    for ((index, url) in urls.withIndex()) {
        try {
            attempt(url)
            return
        } catch (e: ModelManager.ModelException) {
            if (index == urls.lastIndex || isCancelled() || e.code in LOCAL_ERRORS) throw e
        }
    }
}
