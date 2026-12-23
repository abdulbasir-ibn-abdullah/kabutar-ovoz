// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.tts

import android.util.Log

/**
 * libkabutar_tts.so (native/tts/tts_jni.cpp): JNI over libpiper. The library exists only in builds made after
 * `bash native/build_piper.sh`; otherwise [available] is false. Only [TtsEngine] calls it, on its single thread.
 */
object TtsNative {
    val available: Boolean by lazy {
        try {
            System.loadLibrary("onnxruntime")
            System.loadLibrary("kabutar_tts")
            true
        } catch (e: UnsatisfiedLinkError) {
            Log.i("KabutarSpeech", "tts native library is not in this build")
            false
        }
    }

    @JvmStatic external fun version(): String

    /** Throws IllegalStateException(code) when the voice cannot be loaded. */
    @JvmStatic external fun load(modelPath: String, configPath: String, espeakDataDir: String): Long

    @JvmStatic external fun free(handle: Long)

    @JvmStatic external fun start(handle: Long, utf8Text: ByteArray)

    /** Next piece of mono audio, or null when the text passed to [start] is finished. */
    @JvmStatic external fun next(handle: Long): FloatArray?

    @JvmStatic external fun sampleRate(handle: Long): Int
}
