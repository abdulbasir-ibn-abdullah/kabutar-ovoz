// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.model

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import uz.oqkabutar.speech.R
import uz.oqkabutar.speech.engine.EngineProvider
import uz.oqkabutar.speech.engine.TinyAsrNative
import uz.oqkabutar.speech.tts.TtsNative
import kotlin.concurrent.thread

/**
 * Gets Uzbek ready without the user having to look for a button: opening the app downloads the missing recognition
 * pack and voice, on any network and without a question (owner's decision, 2026-12-25). Progress and cancel are shown
 * on the screen. Finished files stay, so a retry continues with the rest. Main thread only.
 */
object AutoInstaller {
    private const val TAG = "KabutarSpeech"
    private val handler = Handler(Looper.getMainLooper())
    private val policy = AutoInstallPolicy { SystemClock.elapsedRealtime() }
    private val runner = AutoInstallRunner({ work -> thread(name = "speech-auto-install") { work() } }, { handler.post(it) }, policy)

    val percent: Int? get() = runner.percent
    val listeners: MutableSet<() -> Unit> get() = runner.listeners
    val problem: String? get() = runner.problem
    val isRunning: Boolean get() = percent != null

    private var megabytes = 0
    private var content: InstallContent? = null

    /** The running download includes recognition files, not only the voice. */
    val bringsSpeech: Boolean get() = isRunning && content?.speech == true

    /** The running download includes the voice, not only recognition files. */
    val bringsVoice: Boolean get() = isRunning && content?.voice == true

    /** "Downloading Uzbek: ... (98 MB)... 40%", naming only what this run contains. */
    fun progressText(ctx: Context): String {
        val text = when (content) {
            InstallContent.SPEECH -> R.string.auto_downloading_speech
            InstallContent.VOICE -> R.string.auto_downloading_voice
            else -> R.string.auto_downloading
        }
        return ctx.getString(text, megabytes, percent ?: 0)
    }

    /** From onStart and onStop of EVERY screen of the app, so that "away" means no screen at all. */
    fun screenStarted() = policy.screenStarted()
    fun screenStopped() = policy.screenStopped()

    /** From onStart, after [screenStarted]. [mayStart] false: only watch a running download. [voiceFirst]: the user came for the voice. */
    fun opened(ctx: Context, fresh: Boolean, onChange: () -> Unit, mayStart: Boolean = true, voiceFirst: Boolean = false) {
        policy.opened(fresh)
        val app = ctx.applicationContext
        if (!isRunning) {
            val missing = missing(app)
            if (missing.isEmpty()) runner.forgetProblem() else if (mayStart && policy.mayStart) start(app, missing, voiceFirst)
        }
        runner.listeners += onChange
    }

    /** From onStop. The download goes on for as long as Android lets the process live. */
    fun left(onChange: () -> Unit) {
        runner.listeners -= onChange
    }

    fun cancel() = runner.cancel()

    private fun missing(app: Context) = AutoInstallPlan.missing(
        { TinyAsrNative.available }, { TtsNative.available }, { ModelManager.isPresent(app, it) }, { ModelManager.isRemoved(app, it) },
    )

    private fun start(app: Context, missing: List<InstallPart>, voiceFirst: Boolean) {
        val parts = if (voiceFirst) missing.sortedByDescending { it.main == ModelCatalog.VOICE_UZ } else missing
        megabytes = AutoInstallPlan.megabytes(parts)
        content = AutoInstallPlan.content(parts)
        Log.i(TAG, "auto_install start mb=$megabytes")
        runner.start(parts.map { part -> AutoInstallRunner.Job(part.bytes) { progress, signal -> install(app, part, progress, signal) } })
    }

    private fun install(app: Context, part: InstallPart, progress: (Int) -> Unit, signal: CancelSignal) {
        if (part.main == ModelCatalog.VOICE_UZ) {
            ModelManager.downloadVoice(app, signal, progress)
        } else {
            try {
                ModelManager.download(app, ModelCatalog.UZ, signal, progress)
            } finally {
                EngineProvider.reset() // also after a failure or cancel: some of the files may be new
            }
        }
    }
}
