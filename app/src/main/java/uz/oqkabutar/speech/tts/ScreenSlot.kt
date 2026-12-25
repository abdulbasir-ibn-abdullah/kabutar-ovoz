// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.tts

/**
 * The one screen that hears about changes. Two copies of a screen can overlap (split screen, or opened from two
 * apps): the newest one owns the slot, and an older one that stops later must not take it away. Main thread only.
 */
internal class ScreenSlot {
    private var owner: (() -> Unit)? = null

    /** True: it belonged to another screen until now. */
    fun attach(onChange: () -> Unit): Boolean {
        val replaced = owner != null && owner !== onChange
        owner = onChange
        return replaced
    }

    /** False: another screen has taken over, so there is nothing to stop. */
    fun detach(onChange: () -> Unit): Boolean {
        if (owner !== onChange) return false
        owner = null
        return true
    }

    val isEmpty: Boolean get() = owner == null

    fun notifyOwner() {
        owner?.invoke()
    }
}
