// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.model

/** Something to install as a whole: [main] is what the user knows (and may delete), [files] is what is missing for it. */
data class InstallPart(val main: ModelFile, val files: List<ModelFile>) {
    val bytes: Long get() = files.sumOf { it.download }
}

/** What Uzbek still needs on this phone. */
object AutoInstallPlan {
    fun missing(
        hasRecognizer: Boolean,
        hasSpeaker: Boolean,
        isPresent: (ModelFile) -> Boolean,
        isRemoved: (ModelFile) -> Boolean,
    ): List<InstallPart> {
        val asr = ModelCatalog.UZ.asr
        val voice = ModelCatalog.VOICE_UZ
        val parts = ArrayList<InstallPart>()
        if (hasRecognizer && !isRemoved(asr) && !(isPresent(asr) && isPresent(ModelCatalog.VAD))) {
            parts += InstallPart(asr, listOf(ModelCatalog.VAD, ModelCatalog.LID, asr).filterNot(isPresent))
        }
        if (hasSpeaker && !isRemoved(voice) && !isPresent(voice)) parts += InstallPart(voice, listOf(voice))
        return parts
    }

    fun megabytes(parts: List<InstallPart>): Int = Math.round(parts.sumOf { it.bytes } / 1_000_000.0).toInt()
}

/**
 * May the download start by itself? Not again in a session in which the user cancelled it. A session begins when a
 * screen is opened anew or after [LATER_MS] away from the app. Main thread only.
 */
class AutoInstallPolicy(private val clock: () -> Long) {
    companion object {
        const val LATER_MS = 30 * 60_000L
    }

    var mayStart = true
        private set
    private var leftAt: Long? = null

    /** [fresh]: a new screen, not a return to it or a rotation. */
    fun opened(fresh: Boolean) {
        if (fresh || leftAt?.let { clock() - it >= LATER_MS } == true) mayStart = true
        leftAt = null
    }

    fun left() {
        leftAt = clock()
    }

    fun cancelled() {
        mayStart = false
    }

    /** Without a network nothing was used up, so the next return to the app may try again. */
    fun failed(code: String) {
        if (code != "network") mayStart = false
    }
}

/** One background run over several jobs, with a common progress. Main thread only, except for the jobs themselves. */
class AutoInstallRunner(
    private val background: (() -> Unit) -> Unit,
    private val main: (() -> Unit) -> Unit,
    private val policy: AutoInstallPolicy,
) {
    /** [work] gets its own progress callback (0..100), which throws once the run is cancelled. */
    class Job(val bytes: Long, val work: (progress: (Int) -> Unit) -> Unit)

    private class Run { @Volatile var cancelled = false }

    private var run: Run? = null

    /** 0..100 while running, otherwise null. */
    var percent: Int? = null
        private set

    /** Error code of the last run; a cancelled run is no error. */
    var problem: String? = null
        private set

    val listeners = LinkedHashSet<() -> Unit>()

    fun start(jobs: List<Job>) {
        if (run != null || jobs.isEmpty()) return
        val own = Run()
        run = own
        set(0, null)
        background {
            val error = runCatching { work(own, jobs) }.exceptionOrNull()
            val code = error?.let { (it as? ModelManager.ModelException)?.code ?: "error" }
            main {
                if (run === own) {
                    run = null
                    if (code != null) policy.failed(code)
                    set(null, code)
                }
            }
        }
    }

    /** Everything is installed after all (by hand, for example). */
    fun forgetProblem() {
        problem = null
    }

    /** The screen changes at once; the download stops at its next block of data. */
    fun cancel() {
        val own = run ?: return
        own.cancelled = true
        run = null
        policy.cancelled()
        set(null, null)
    }

    private fun work(own: Run, jobs: List<Job>) {
        val total = jobs.sumOf { it.bytes }.coerceAtLeast(1)
        var done = 0L
        for (job in jobs) {
            val report = { part: Int ->
                if (own.cancelled) throw ModelManager.ModelException("cancelled")
                val all = ((done + job.bytes * part / 100) * 100 / total).toInt()
                main { if (run === own) set(all, null) }
            }
            report(0)
            job.work(report)
            done += job.bytes
        }
    }

    private fun set(percent: Int?, problem: String?) {
        this.percent = percent
        this.problem = problem
        listeners.toList().forEach { it() }
    }
}
