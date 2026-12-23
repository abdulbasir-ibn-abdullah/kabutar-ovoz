// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.tts

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import uz.oqkabutar.speech.model.ModelCatalog
import uz.oqkabutar.speech.model.ModelManager
import kotlin.concurrent.thread

/**
 * What the text-to-speech screen is doing. It outlives the activity, so a download continues when the screen is
 * rotated or reopened. Main thread only, except where noted.
 */
object TtsSession {
    private const val TAG = "KabutarSpeech"

    sealed interface State {
        data object Idle : State
        data class Downloading(val percent: Int) : State
        data object Importing : State
        data object Preparing : State
        data object Speaking : State
    }

    sealed interface Problem {
        val code: String

        data class Install(override val code: String) : Problem
        data class Speech(override val code: String) : Problem
    }

    var state: State = State.Idle
        private set

    /** Why the last action failed; cleared by the next one. */
    var problem: Problem? = null
        private set

    var onChange: (() -> Unit)? = null

    private val main = Handler(Looper.getMainLooper())
    private var speaker: TtsSpeaker? = null

    private fun set(next: State, failure: Problem? = null) {
        state = next
        problem = failure
        onChange?.invoke()
    }

    // --- Voice file ---

    fun download(ctx: Context) {
        val app = ctx.applicationContext
        install(State.Downloading(0)) {
            ModelManager.downloadVoice(app) { percent -> main.post { if (state is State.Downloading) set(State.Downloading(percent)) } }
        }
    }

    fun importFrom(ctx: Context, uri: Uri) {
        val app = ctx.applicationContext
        install(State.Importing) {
            if (ModelManager.importFrom(app, uri) != ModelCatalog.VOICE_UZ) throw ModelManager.ModelException("unknown_file")
        }
    }

    private fun install(running: State, work: () -> Unit) {
        if (state != State.Idle) return
        set(running)
        thread(name = "tts-install") {
            val error = runCatching(work).exceptionOrNull()
            val failure = error?.let { Problem.Install((it as? ModelManager.ModelException)?.code ?: "error") }
            if (failure != null) Log.w(TAG, "tts_voice_failed ${failure.code}")
            main.post { set(State.Idle, failure) }
        }
    }

    fun deleteVoice(ctx: Context) {
        if (state != State.Idle) return
        ModelManager.deleteVoice(ctx)
        releaseEngine()
        set(State.Idle)
    }

    // --- Speaking ---

    fun speak(ctx: Context, sentences: List<String>) {
        if (state != State.Idle) return
        val run = TtsSpeaker(TtsEngine(ctx.applicationContext), ::AudioTrackSink)
        speaker = run
        set(State.Preparing)
        TtsEngine.worker.execute {
            val error = runCatching {
                run.speak(sentences) { main.post { if (speaker === run) set(State.Speaking) } }
            }.exceptionOrNull()
            // Only the class: a message could, in theory, quote the text.
            if (error != null) Log.w(TAG, "tts_failed ${error.javaClass.simpleName}")
            main.post {
                if (speaker === run) {
                    speaker = null
                    set(State.Idle, error?.let { Problem.Speech(if (it is IllegalStateException) it.message ?: "error" else "error") })
                }
            }
        }
    }

    /** Silence at once; the engine thread finishes its current sentence in the background. */
    fun stop() {
        val run = speaker ?: return
        speaker = null
        run.stop()
        set(State.Idle)
    }

    /** Gives the voice's memory back once the engine is no longer in use. */
    fun releaseEngine() = TtsEngine.worker.execute { TtsEngine.release() }
}
