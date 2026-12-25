// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.model

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import uz.oqkabutar.speech.engine.EngineProvider
import kotlin.concurrent.thread

/**
 * A download the user started in the language window: one at a time, goes on when the window is closed, can be
 * cancelled. Finished files stay; an unfinished file starts again from zero, as for Uzbek. Main thread only.
 */
object LanguageDownloader {
    private val handler = Handler(Looper.getMainLooper())
    private val runner = AutoInstallRunner(
        { work -> thread(name = "speech-language") { work() } },
        { handler.post(it) },
        AutoInstallPolicy { SystemClock.elapsedRealtime() }, // only needed by the automatic download
    )

    /** The pack that is being downloaded, or that the last [problem] belongs to. */
    var pack: ModelPack? = null
        private set

    @Volatile private var started = false

    /** Queued behind another download or import (one at a time): no byte of it has moved yet. */
    val isWaiting: Boolean get() = isRunning && !started

    val percent: Int? get() = runner.percent
    val problem: String? get() = runner.problem
    val isRunning: Boolean get() = percent != null
    val listeners: MutableSet<() -> Unit> get() = runner.listeners

    fun start(ctx: Context, wanted: ModelPack) {
        if (isRunning) return
        val app = ctx.applicationContext
        pack = wanted
        started = false
        val bytes = LanguageChoice.filesFor(wanted).sumOf { it.download }
        runner.start(
            listOf(
                AutoInstallRunner.Job(bytes) { progress, signal ->
                    // The first progress report comes once it is this download's turn.
                    ModelManager.download(app, wanted, signal) { pct ->
                        started = true
                        progress(pct)
                    }
                    EngineProvider.reset()
                },
            ),
        )
    }

    fun cancel() = runner.cancel()
}
