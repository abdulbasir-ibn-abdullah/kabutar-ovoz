// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.tts

import android.content.ComponentCallbacks2
import android.media.AudioManager

/** Small decisions of the text-to-speech screen, kept apart so they can be tested on the JVM. */
internal object TtsRules {
    /** Never talks over a call or another app that keeps the sound for itself. */
    fun playIfGranted(focusResult: Int, play: () -> Unit, refused: () -> Unit) =
        if (focusResult == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) play() else refused()

    /** Speech is useless when half-muted, so "you may duck" also stops it. */
    fun stopsOnFocus(change: Int): Boolean = change < 0 // all AUDIOFOCUS_LOSS* values

    /** Real memory pressure only; TRIM_MEMORY_UI_HIDDEN just means that the screen was left. */
    @Suppress("DEPRECATION")
    fun releasesOnTrim(level: Int): Boolean =
        level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
            level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
            level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND
}
