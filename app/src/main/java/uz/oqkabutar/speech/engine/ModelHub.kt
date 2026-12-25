// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.engine

import android.content.Context
import android.os.SystemClock
import android.util.Log
import uz.oqkabutar.speech.model.ModelManager
import uz.oqkabutar.speech.model.ModelPack
import java.util.concurrent.Callable
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/** Bitta sessiyaning [ModelHub]dagi hisobi: necha marta chaqirilmasin, bir marta olinadi va bir marta qaytariladi. */
class SessionHold {
    private var held = false // faqat worker'da

    fun take() = ModelHub.run {
        if (!held) {
            held = true
            ModelHub.sessionStarted()
        }
    }

    fun release() = ModelHub.run {
        if (held) {
            held = false
            ModelHub.sessionEnded()
        }
    }
}

/**
 * Yuklangan native modellar (TinyASR har til paketi uchun bitta, tinylid bitta) — fayl tanish (Kabutar servisi) ham,
 * jonli rejim ham SHU yerdagi bir xil nusxani ishlatadi (ikki marta RAM sarflanmaydi).
 *
 * Hamma native chaqiruv BITTA [worker] oqimida: JNI shu oqimni katta yadrolarga qotiradi, sessiyalar bir oqimli,
 * `free` ham shu oqimda — "bo'shatilgandan keyin ishlatish" bo'lmaydi.
 */
object ModelHub {
    private const val TAG = "KabutarSpeech"
    private const val THREAD = "speech-engine"

    val worker: ExecutorService = Executors.newSingleThreadExecutor { r -> Thread(r, THREAD) }

    // Faqat worker oqimida o'qiladi/o'zgaradi.
    private val asr = HashMap<String, Long>()
    private val asrLangs = HashMap<Long, List<String>>()
    private val failed = HashSet<String>()
    private var lid = 0L
    private var lidLangs: List<String> = emptyList()
    private var lidFailed = false

    private fun onWorker() = Thread.currentThread().name == THREAD

    /** [block]ni worker oqimida bajaradi (allaqachon shu oqimda bo'lsa — darhol). */
    fun <T> run(block: () -> T): T {
        if (onWorker()) return block()
        try {
            return worker.submit(Callable { block() }).get()
        } catch (e: java.util.concurrent.ExecutionException) {
            throw e.cause ?: e // asl xato (masalan "engine_not_ready") chaqiruvchiga yetsin
        }
    }

    /** Paket modeli (kerak bo'lsa yuklaydi). 0 — yuklanmadi (fayl yo'q/buzilgan, native yo'q). Faqat worker'da. */
    fun asrHandle(ctx: Context, pack: ModelPack): Long {
        check(onWorker())
        asr[pack.id]?.let { return it }
        if (!TinyAsrNative.available || pack.id in failed || !ModelManager.isInstalled(ctx, pack)) return 0
        return try {
            val t0 = SystemClock.elapsedRealtime()
            val h = TinyAsrNative.load(ModelManager.asrFile(ctx, pack).absolutePath, ModelManager.vadFile(ctx).absolutePath)
            val langs = TinyAsrNative.langs(h).toList()
            asr[pack.id] = h
            asrLangs[h] = langs
            Log.i(TAG, "engine_load pack=${pack.id} langs=$langs load_ms=${SystemClock.elapsedRealtime() - t0}")
            h
        } catch (e: Exception) {
            failed += pack.id
            Log.w(TAG, "engine_load failed pack=${pack.id}: ${e.message}")
            0
        }
    }

    /** Model ichidagi til kodlari (masalan `uz-Latn`, `ru`). Faqat worker'da. */
    fun langsOf(handle: Long): List<String> = asrLangs[handle].orEmpty()

    /** tinylid (til aniqlash). 0 — yo'q. Faqat worker'da. */
    fun lidHandle(ctx: Context): Long {
        check(onWorker())
        if (lid != 0L) return lid
        if (!TinyAsrNative.available || lidFailed || !ModelManager.hasLid(ctx)) return 0
        return try {
            lid = TinyAsrNative.lidLoad(ModelManager.lidFile(ctx).absolutePath, ModelManager.vadFile(ctx).absolutePath)
            lidLangs = TinyAsrNative.lidLanguages(lid).toList()
            lid
        } catch (e: Exception) {
            lidFailed = true
            Log.w(TAG, "lid_load failed: ${e.message}")
            0
        }
    }

    fun lidLanguages(): List<String> = lidLangs

    // Faol jonli sessiyalar soni (worker oqimida o'zgaradi) va kechiktirilgan reset belgisi.
    private var activeSessions = 0
    private var resetPending = false

    // Test uchun almashtiriladi; standart — haqiqiy native chaqiruv.
    internal var nativeFree: (Long) -> Unit = { TinyAsrNative.free(it) }
    internal var nativeLidFree: (Long) -> Unit = { TinyAsrNative.lidFree(it) }

    /** Jonli sessiya modelni ushlab turadi: tugamaguncha [reset] native tutqichlarni bo'shatmaydi. */
    fun sessionStarted() = run { activeSessions++ }

    /** Sessiya tugadi; kechiktirilgan reset bo'lsa endi bajariladi. */
    fun sessionEnded() = run {
        if (activeSessions > 0) activeSessions--
        if (activeSessions == 0 && resetPending) resetNow()
    }

    internal fun isResetPending(): Boolean = run { resetPending }

    /**
     * Model fayllari o'zgardi: hammasi bo'shatiladi, keyingi chaqiruv qayta yuklaydi. Jonli sessiya ketayotgan bo'lsa
     * tutqichlar bo'shatilmaydi (ishlatilayotgan xotirani `free` qilish butun jarayonni yiqitardi) — reset sessiya
     * tugagach bajariladi.
     */
    fun reset() {
        worker.execute {
            if (activeSessions > 0) resetPending = true else resetNow()
        }
    }

    private fun resetNow() {
        resetPending = false
        for (h in asr.values) nativeFree(h)
        asr.clear()
        asrLangs.clear()
        failed.clear()
        if (lid != 0L) nativeLidFree(lid)
        lid = 0
        lidLangs = emptyList()
        lidFailed = false
    }

    /** Faqat test: tutqichni qo'lda ro'yxatga qo'shadi (worker'da chaqiring). */
    internal fun putAsrForTest(id: String, handle: Long) {
        asr[id] = handle
    }

    internal fun asrCountForTest(): Int = asr.size
}
