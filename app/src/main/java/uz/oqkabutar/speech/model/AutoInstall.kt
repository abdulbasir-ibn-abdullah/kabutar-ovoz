// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.model

/** Something to install as a whole: [main] is what the user knows (and may delete), [files] is what is missing for it. */
data class InstallPart(val main: ModelFile, val files: List<ModelFile>) {
    val bytes: Long get() = files.sumOf { it.download }
}

enum class InstallContent(val speech: Boolean, val voice: Boolean) { SPEECH(true, false), VOICE(false, true), BOTH(true, true) }

/** What Uzbek still needs on this phone. */
object AutoInstallPlan {
    /** The engines are asked last and only if a file is missing: the answer loads a native library. */
    fun missing(
        hasRecognizer: () -> Boolean,
        hasSpeaker: () -> Boolean,
        isPresent: (ModelFile) -> Boolean,
        isRemoved: (ModelFile) -> Boolean,
    ): List<InstallPart> {
        val asr = ModelCatalog.UZ.asr
        val voice = ModelCatalog.VOICE_UZ
        val parts = ArrayList<InstallPart>()
        if (!isRemoved(asr) && !(isPresent(asr) && isPresent(ModelCatalog.VAD)) && hasRecognizer()) {
            parts += InstallPart(asr, listOf(ModelCatalog.VAD, ModelCatalog.LID, asr).filterNot(isPresent))
        }
        if (!isRemoved(voice) && !isPresent(voice) && hasSpeaker()) parts += InstallPart(voice, listOf(voice))
        return parts
    }

    fun content(parts: List<InstallPart>): InstallContent? {
        val voice = parts.any { it.main == ModelCatalog.VOICE_UZ }
        val speech = parts.any { it.main == ModelCatalog.UZ.asr }
        return when {
            voice && speech -> InstallContent.BOTH
            voice -> InstallContent.VOICE
            speech -> InstallContent.SPEECH
            else -> null
        }
    }

    fun megabytes(parts: List<InstallPart>): Int = Math.round(parts.sumOf { it.bytes } / 1_000_000.0).toInt()
}

/**
 * May the download start by itself? Not again in a session in which the user cancelled it. A session begins when a
 * screen is opened anew or after [LATER_MS] without any screen of this app. Main thread only.
 */
class AutoInstallPolicy(private val clock: () -> Long) {
    companion object {
        const val LATER_MS = 30 * 60_000L
        private const val FIRST_PAUSE_MS = 2 * 60_000L
    }

    private var blocked = false
    private var interruptions = 0
    private var retryAt = Long.MIN_VALUE

    val mayStart: Boolean get() = !blocked && clock() >= retryAt
    private var screens = 0
    private var leftAt: Long? = null

    /** [fresh]: a new screen, not a return to it or a rotation. */
    fun opened(fresh: Boolean) {
        if (fresh) blocked = false
    }

    fun screenStarted() {
        if (screens++ == 0 && leftAt?.let { clock() - it >= LATER_MS } == true) blocked = false
        leftAt = null
    }

    fun screenStopped() {
        if (screens > 0) screens--
        if (screens == 0) leftAt = clock()
    }

    fun cancelled() {
        blocked = true
    }

    fun succeeded() {
        interruptions = 0
    }

    /**
     * No connection (`network`) used nothing up, so the next return to the app may try again. A transfer that broke
     * off (`interrupted`) starts its file from zero, so there is a growing pause first, also for a new session.
     * Anything else (checksum, disk, server) waits for a new session.
     */
    fun failed(code: String) {
        when (code) {
            "network" -> Unit
            "interrupted" -> {
                retryAt = clock() + (FIRST_PAUSE_MS shl minOf(interruptions, 4)).coerceAtMost(LATER_MS)
                interruptions++
            }
            else -> blocked = true
        }
    }
}

/** Tells a download to stop, also when it is waiting for data: [onCancel] closes the connection. Any thread. */
class CancelSignal {
    private var action: (() -> Unit)? = null

    @Volatile var isCancelled = false
        private set

    /** Replaces the earlier [action] (null: nothing to close). Runs it right now if already cancelled. */
    fun onCancel(action: (() -> Unit)?) {
        val late = synchronized(this) {
            this.action = action
            isCancelled
        }
        if (late) action?.invoke()
    }

    fun cancel() = synchronized(this) { isCancelled = true }

    /** After [cancel]: closes the connection; may block, so not on the main thread. */
    fun close() {
        synchronized(this) { action }?.invoke()
    }
}

/** One background run over several jobs, with a common progress. Main thread only, except for the jobs themselves. */
class AutoInstallRunner(
    private val background: (() -> Unit) -> Unit,
    private val main: (() -> Unit) -> Unit,
    private val policy: AutoInstallPolicy,
) {
    /** [work] gets its own progress callback (0..100), which throws once the run is cancelled, and the signal. */
    class Job(val bytes: Long, val work: (progress: (Int) -> Unit, signal: CancelSignal) -> Unit)

    private var run: CancelSignal? = null

    /** 0..100 while running, otherwise null. */
    var percent: Int? = null
        private set

    /** Error code of the last run; a cancelled run is no error. */
    var problem: String? = null
        private set

    val listeners = LinkedHashSet<() -> Unit>()

    fun start(jobs: List<Job>) {
        if (run != null || jobs.isEmpty()) return
        val own = CancelSignal()
        run = own
        set(0, null)
        background {
            val error = runCatching { work(own, jobs) }.exceptionOrNull()
            val code = error?.let { (it as? ModelManager.ModelException)?.code ?: "error" }
            main {
                if (run === own) {
                    run = null
                    if (code != null) policy.failed(code) else policy.succeeded()
                    set(null, code)
                }
            }
        }
    }

    /** Everything is installed after all (by hand, for example). */
    fun forgetProblem() {
        problem = null
    }

    /** The screen changes at once; closing the connection may take a moment and is not allowed on the main thread. */
    fun cancel() {
        val own = run ?: return
        own.cancel()
        background { own.close() }
        run = null
        policy.cancelled()
        set(null, null)
    }

    private fun work(own: CancelSignal, jobs: List<Job>) {
        val total = jobs.sumOf { it.bytes }.coerceAtLeast(1)
        var done = 0L
        for (job in jobs) {
            val report = { part: Int ->
                if (own.isCancelled) throw ModelManager.ModelException("cancelled")
                val all = ((done + job.bytes * part / 100) * 100 / total).toInt()
                main { if (run === own) set(all, null) }
            }
            report(0)
            job.work(report, own)
            done += job.bytes
        }
    }

    private fun set(percent: Int?, problem: String?) {
        this.percent = percent
        this.problem = problem
        listeners.toList().forEach { it() }
    }
}
