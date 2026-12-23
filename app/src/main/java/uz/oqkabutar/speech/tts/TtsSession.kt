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
    private const val RELEASE_DELAY_MS = 60_000L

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
            ModelManager.importFrom(app, uri, listOf(ModelCatalog.VOICE_UZ))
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
        keepEngine()
        val app = ctx.applicationContext
        val run = TtsSpeaker(TtsEngine(app), ::AudioTrackSink)
        speaker = run
        set(State.Preparing)
        TtsEngine.worker.execute {
            val error = runCatching {
                run.speak(sentences) { main.post { if (speaker === run) set(State.Speaking) } }
            }.exceptionOrNull()
            // Only the class: a message could, in theory, quote the text.
            if (error != null) Log.w(TAG, "tts_failed ${error.javaClass.simpleName}")
            val code = error?.let { speechCode(app, it) }
            main.post {
                if (speaker === run) {
                    speaker = null
                    set(State.Idle, code?.let { Problem.Speech(it) })
                }
            }
        }
    }

    /** Engine thread. A voice that does not load may be a damaged file: then it is deleted, so it can be reinstalled. */
    private fun speechCode(app: Context, error: Throwable): String {
        val code = (error as? IllegalStateException)?.message ?: return "error"
        val damaged = code == "voice_not_loaded" && runCatching { ModelManager.deleteVoiceIfDamaged(app) }.getOrDefault(false)
        return if (damaged) "voice_damaged" else code
    }

    /** Silence at once; the engine thread finishes its current sentence in the background. */
    fun stop() {
        val run = speaker ?: return
        speaker = null
        run.stop()
        set(State.Idle)
    }

    /** Gives the voice's memory back once the engine is no longer in use. */
    fun releaseEngine() {
        keepEngine()
        TtsEngine.worker.execute { TtsEngine.release() }
    }

    private val release = Runnable { releaseEngine() }

    /** The screen was left: keep the voice loaded for a minute, in case the user comes right back. */
    fun releaseEngineLater() {
        keepEngine()
        main.postDelayed(release, RELEASE_DELAY_MS)
    }

    /** Cancels [releaseEngineLater]. */
    fun keepEngine() = main.removeCallbacks(release)

    fun onTrimMemory(level: Int) {
        if (speaker == null && TtsRules.releasesOnTrim(level)) releaseEngine()
    }
}
