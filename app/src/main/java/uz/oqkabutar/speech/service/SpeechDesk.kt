// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.service

import org.json.JSONObject
import uz.oqkabutar.speech.tts.SpeechFloor
import uz.oqkabutar.speech.tts.TtsText
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/** The phone's side of reading aloud ([PhoneSpeechOutput]; a fake in tests). */
interface SpeechOutput {
    /** Why nothing can be read at all (`tts_unavailable`, `no_voice`), or null. */
    fun problem(): String?

    /** Audio focus (unless the client holds it) and unplugged headphones. Returns how to give it back; null: refused. */
    fun acquireAudio(requestFocus: Boolean, onLost: (reason: String) -> Unit): (() -> Unit)?

    /** Starts reading in the background. [onEnd] gets an error code or null. Returns how to silence it. */
    fun speak(sentences: List<String>, onStart: () -> Unit, onEnd: (String?) -> Unit): () -> Unit
}

/** The calling app ([BinderSpeechClient]; a fake in tests). */
interface SpeechClient {
    fun send(json: String)

    /** Returns how to unlink; null: the caller is already dead. */
    fun linkToDeath(onDeath: () -> Unit): (() -> Unit)?
}

/**
 * Reads messages aloud for client apps (ISpeechService.startSpeech / stopSpeech). One session at a time; the same uid
 * may replace its own. Callers have already passed [CallerCheck]. Any thread.
 */
class SpeechDesk(private val output: SpeechOutput, private val floor: SpeechFloor, private val isRecording: () -> Boolean) {
    companion object {
        /** 20 kB in the transaction; Android allows 1 MB for all running calls of a process together. */
        const val MAX_TEXT = 10_000
    }

    private val current = AtomicReference<SpeechPlayback?>()
    private val stops = AtomicInteger() // how often stopAll was called
    @Volatile private var closed = false

    /** The reply of startSpeech. A refused request (`ok:false`) sends no events and leaves nothing behind. */
    @Synchronized
    fun start(uid: Int, text: String?, options: String?, client: SpeechClient?): String {
        val stopsBefore = stops.get()
        if (text == null || client == null) return refused("bad_args")
        if (text.length > MAX_TEXT) return refused("too_long")
        output.problem()?.let { return refused(it) }
        val sentences = TtsText.chunks(text)
        if (sentences.isEmpty()) return refused("nothing_to_read")
        current.get()?.let { old ->
            if (!old.hasEnded && !TrustPolicy.sessionOwnerAllowed(uid, old.ownerUid)) return refused("busy")
            old.stop("replaced")
            floor.release(old.turn) // it may be ending on another thread right now, with the turn still taken
        }
        val playback = SpeechPlayback(uid, client::send)
        val code = try {
            prepare(playback, client, clientHoldsFocus(options))
        } catch (e: RuntimeException) {
            "audio_busy" // the phone's audio system refused in an unexpected way
        }
        if (code != null) {
            playback.stop(code) // not accepted: only frees what was taken
            return refused(code)
        }
        // The last client may have unbound while this call was running; stopAll could not see the session yet.
        if (closed || stops.get() != stopsBefore) playback.stop("service")
        if (playback.accept()) {
            playback.onEnd(output.speak(sentences, playback::started) { error -> if (error == null) playback.done() else playback.fail(error) })
        }
        return JSONObject().put("ok", true).put("session", playback.id).toString()
    }

    private fun prepare(playback: SpeechPlayback, client: SpeechClient, clientHoldsFocus: Boolean): String? {
        // Added first, so it runs last: until then the next request finds this session and frees its turn itself.
        playback.onEnd { current.compareAndSet(playback, null) }
        val turn = floor.tryTake(playback::stop) ?: return "busy"
        playback.turn = turn
        playback.onEnd { floor.release(turn) }
        // After taking the turn: a recording that starts now interrupts it, an earlier one is seen here.
        if (isRecording()) return "recording"
        playback.onEnd(client.linkToDeath { playback.stop("client") } ?: return "bad_args")
        playback.onEnd(output.acquireAudio(!clientHoldsFocus, playback::stop) ?: return "audio_busy")
        current.set(playback)
        if (playback.hasEnded) current.compareAndSet(playback, null) // its clean-up came before the line above
        return null
    }

    /** Unknown or finished sessions are ignored; somebody else's session is a SecurityException. */
    fun stop(uid: Int, session: String?) {
        val playback = current.get()?.takeIf { it.id == session } ?: return
        if (!TrustPolicy.sessionOwnerAllowed(uid, playback.ownerUid)) throw SecurityException(TrustPolicy.DENY_CODE)
        playback.stop("client")
    }

    fun stopAll(reason: String) {
        stops.incrementAndGet()
        current.get()?.stop(reason)
    }

    /** The service is gone: a client that kept the binder can no longer make it speak. */
    fun close() {
        closed = true
        stopAll("service")
    }

    private fun clientHoldsFocus(options: String?): Boolean =
        runCatching { JSONObject(options.orEmpty()).optString("focus") }.getOrNull() == "client"

    private fun refused(code: String): String = JSONObject().put("ok", false).put("error", code).toString()
}
