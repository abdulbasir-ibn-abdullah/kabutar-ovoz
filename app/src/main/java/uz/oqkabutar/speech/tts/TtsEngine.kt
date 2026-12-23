// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.tts

import android.content.Context
import android.os.SystemClock
import android.util.Log
import uz.oqkabutar.speech.BuildConfig
import uz.oqkabutar.speech.model.ModelCatalog
import uz.oqkabutar.speech.model.ModelManager
import java.io.File
import java.io.InputStream
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/** Turns one prepared sentence into audio. [TtsSpeaker] depends only on this, so it is tested without a phone. */
interface TtsSynth {
    /** Calls [onAudio] for every piece (mono, -1..1) with its sample rate; stops early when [onAudio] returns false. */
    fun synthesize(sentence: String, onAudio: (FloatArray, Int) -> Boolean)
}

/**
 * The loaded Uzbek voice. espeak-ng and libpiper keep global state, so everything here runs on the one [worker]
 * thread. Text is never logged.
 */
class TtsEngine(private val ctx: Context) : TtsSynth {
    companion object {
        private const val TAG = "KabutarSpeech"
        private const val THREAD = "tts-engine"
        private const val ASSET_ROOT = "tts/espeak-ng-data"
        private const val VOICE_CONFIG = "tts/uz_UZ-cv30fd02-medium.onnx.json"

        val worker: ExecutorService = Executors.newSingleThreadExecutor { r -> Thread(r, THREAD) }

        private var handle = 0L // worker thread only
        private var dataDir: File? = null // checked once per process; worker thread only

        /** Frees the voice (about 100 MB of RAM); the next [synthesize] loads it again. Worker thread only. */
        fun release() {
            check(Thread.currentThread().name == THREAD)
            if (handle != 0L) TtsNative.free(handle)
            handle = 0L
        }
    }

    override fun synthesize(sentence: String, onAudio: (FloatArray, Int) -> Boolean) {
        val h = load()
        TtsNative.start(h, sentence.toByteArray(Charsets.UTF_8))
        while (true) {
            val samples = TtsNative.next(h) ?: return
            if (!onAudio(samples, TtsNative.sampleRate(h))) return
        }
    }

    private fun load(): Long {
        check(Thread.currentThread().name == THREAD)
        if (handle != 0L) return handle
        val t0 = SystemClock.elapsedRealtime()
        val dir = dataDir ?: unpackData()
        val model = ModelManager.file(ctx, ModelCatalog.VOICE_UZ)
        dataDir = null // a failed load checks the files again next time
        handle = TtsNative.load(model.absolutePath, File(dir, "voice.json").absolutePath, File(dir, "espeak-ng-data").absolutePath)
        dataDir = dir
        Log.i(TAG, "tts_load load_ms=${SystemClock.elapsedRealtime() - t0}")
        return handle
    }

    /** libpiper needs real files: copies the bundled pronunciation data out of the APK, or checks the earlier copy. */
    private fun unpackData(): File {
        // lastUpdateTime changes with every install, so an app update always brings its own matching data.
        val installed = ctx.packageManager.getPackageInfo(ctx.packageName, 0).lastUpdateTime
        val assets = ctx.assets
        val files = LinkedHashMap<String, () -> InputStream>()
        files["voice.json"] = { assets.open(VOICE_CONFIG) }
        fun add(path: String) {
            val children = assets.list("$ASSET_ROOT$path").orEmpty()
            if (children.isEmpty()) files["espeak-ng-data$path"] = { assets.open("$ASSET_ROOT$path") }
            for (name in children) add("$path/$name")
        }
        add("")
        return BundledData(File(ctx.noBackupFilesDir, "tts"), files).ensure("data-${BuildConfig.VERSION_CODE}-$installed")
    }
}
