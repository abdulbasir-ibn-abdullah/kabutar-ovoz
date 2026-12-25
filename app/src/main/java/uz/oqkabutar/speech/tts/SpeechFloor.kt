// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.tts

/**
 * Who is reading aloud: one voice at a time in the whole app. The app's own screen takes the turn over ([take]), a
 * client app only gets a free one ([tryTake]). Any thread. The callback of a [Turn] is called at most once, outside
 * the lock, when the turn is taken away; not after [release].
 */
open class SpeechFloor {
    class Turn internal constructor(internal val onTaken: (reason: String) -> Unit)

    private var holder: Turn? = null

    /** Null: somebody is already speaking. */
    @Synchronized
    fun tryTake(onTaken: (String) -> Unit): Turn? = if (holder == null) Turn(onTaken).also { holder = it } else null

    fun take(onTaken: (String) -> Unit): Turn {
        val next = Turn(onTaken)
        swap(next)?.onTaken?.invoke(REASON_APP)
        return next
    }

    /** Silences whoever is speaking. */
    fun interrupt(reason: String) {
        swap(null)?.onTaken?.invoke(reason)
    }

    /** An old or null [turn] does not free a newer one. */
    @Synchronized
    fun release(turn: Turn?) {
        if (turn != null && holder === turn) holder = null
    }

    @Synchronized
    private fun swap(next: Turn?): Turn? = holder.also { holder = next }

    private companion object {
        const val REASON_APP = "app"
    }
}

object TtsFloor : SpeechFloor()
