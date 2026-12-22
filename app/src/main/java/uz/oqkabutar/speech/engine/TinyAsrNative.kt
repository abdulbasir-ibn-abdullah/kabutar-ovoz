// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.engine

import android.util.Log

/**
 * libkabutar_speech.so (app/src/main/cpp/tinyasr_jni.c) — TinyASR va tinylid C API ustidagi JNI.
 * Kutubxona faqat `native/build_tinyasr.sh` ishga tushirilgan build'da bor; bo'lmasa [available] = false.
 * Hamma chaqiruv [ModelHub.worker] oqimida.
 */
object TinyAsrNative {
    val available: Boolean = try {
        System.loadLibrary("kabutar_speech")
        true
    } catch (e: UnsatisfiedLinkError) {
        Log.i("KabutarSpeech", "native kutubxona yo'q — stub dvigatel (${e.message})")
        false
    }

    @JvmStatic external fun version(): Int

    /** Xato bo'lsa IllegalStateException (sababi bilan). */
    @JvmStatic external fun load(asrPath: String, vadPath: String): Long

    @JvmStatic external fun free(handle: Long)

    @JvmStatic external fun langs(handle: Long): Array<String>

    /** UTF-8 JSON: bo'laklar massivi, har biri `[{"text","start","end"}, ...]`. */
    @JvmStatic external fun transcribe(handle: Long, pcm: FloatArray, langs: String?, beam: Int): ByteArray

    // --- Jonli sessiya: hodisalar UTF-8 JSON massivi (commit / partial / eou / language), tinyasr.h ---

    @JvmStatic external fun sessionNew(handle: Long, langs: String?, startLang: String?, beam: Int): Long

    /** [pcm]ning birinchi [n] namunasi (16 kHz mono float). */
    @JvmStatic external fun sessionPush(session: Long, pcm: FloatArray, n: Int): ByteArray

    @JvmStatic external fun sessionFinish(session: Long): ByteArray

    @JvmStatic external fun sessionFree(session: Long)

    // --- Til aniqlash (tinylid) ---

    @JvmStatic external fun lidLoad(lidPath: String, vadPath: String): Long

    @JvmStatic external fun lidFree(handle: Long)

    @JvmStatic external fun lidLanguages(handle: Long): Array<String>

    /**
     * Faqat nutq qismi bo'yicha ehtimollar, [langs] ("uz,ru,en") bilan cheklangan. Natija: tillar soni + 1;
     * oxirgi element — topilgan nutq uzunligi (s). Nutq < 0.3 s bo'lsa ehtimollar 0.
     */
    @JvmStatic external fun lidPredict(handle: Long, pcm: FloatArray, n: Int, langs: String?): FloatArray
}
