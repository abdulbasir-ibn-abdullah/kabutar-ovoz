// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.service

import uz.oqkabutar.speech.tts.SpeechFloor
import java.util.UUID

/**
 * One reading session of a client app: collects what has to be undone and makes sure that the client hears about the
 * end exactly once, whichever of the engine, the client, the audio system or the recorder ends it first. Any thread.
 */
internal class SpeechPlayback(val ownerUid: Int, private val send: (String) -> Unit) {
    val id: String = UUID.randomUUID().toString()

    /** Its place on the floor; a successor frees it without waiting for the clean-up of this session. */
    @Volatile var turn: SpeechFloor.Turn? = null

    val hasEnded: Boolean get() = synchronized(this) { ended }

    private val cleanups = ArrayDeque<() -> Unit>()
    private var ended = false
    private var accepted = false
    private var heldEvent: String? = null // ended before the client was told that the session exists

    /** [action] runs when the session ends (last added first), or right now if it already has. */
    fun onEnd(action: () -> Unit) {
        val late = synchronized(this) {
            if (!ended) cleanups.addFirst(action)
            ended
        }
        if (late) action()
    }

    /** From here on the client gets events. False: the session has already ended. */
    fun accept(): Boolean {
        val (event, alive) = synchronized(this) {
            accepted = true
            heldEvent to !ended
        }
        event?.let(send)
        return alive
    }

    /** Sent under the lock, so it can never arrive after the end event (the call to the client is oneway). */
    fun started() = synchronized(this) { if (!ended) send(SpeechEventJson.started(id)) }

    fun done() = end(SpeechEventJson.done(id))
    fun fail(code: String) = end(SpeechEventJson.error(id, code))
    fun stop(reason: String) = end(SpeechEventJson.stopped(id, reason))

    /** Everything is freed before the event goes out: the client may start the next message at once. */
    private fun end(event: String) {
        val actions = synchronized(this) {
            if (ended) return
            ended = true
            cleanups.toList().also { cleanups.clear() }
        }
        actions.forEach { action -> runCatching(action) } // one that fails must not leave the others undone
        val tellNow = synchronized(this) {
            if (!accepted) heldEvent = event
            accepted
        }
        if (tellNow) send(event)
    }
}
