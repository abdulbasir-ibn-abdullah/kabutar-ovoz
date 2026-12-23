// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.service

import android.content.Context
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import uz.oqkabutar.speech.ISpeechCallback
import uz.oqkabutar.speech.audio.AutoGain
import uz.oqkabutar.speech.engine.ModelHub
import uz.oqkabutar.speech.live.LiveEvent
import uz.oqkabutar.speech.live.LiveEventJson
import uz.oqkabutar.speech.live.LiveRecognizer
import uz.oqkabutar.speech.live.NativeLive
import java.io.IOException
import java.util.UUID
import kotlin.concurrent.thread

/**
 * Kabutar bilan bitta jonli sessiya (ISpeechService.startStream). Ovoz pipe orqali keladi (16 kHz mono PCM16 LE),
 * hodisalar [ISpeechCallback] orqali qaytadi. Chaqiruvchi pipe'ning yozish uchini yopsa yoki stopStream chaqirsa —
 * oxirgi so'zlar yakunlanadi; cancelStream yoki chaqiruvchi jarayoni o'lsa — natijasiz to'xtaydi. Oxirida doim
 * `{"t":"final"}`.
 *
 * Recognizer faqat ModelHub.worker oqimida; pipe'ni alohida "speech-pipe" oqimi o'qiydi.
 */
class LiveStream(
    private val ctx: Context,
    private val pfd: ParcelFileDescriptor,
    private val callbackBinder: IBinder,
    val ownerUid: Int,
    private val onStalled: (LiveStream) -> Unit,
    private val onDone: (LiveStream) -> Unit,
) {
    companion object {
        private const val TAG = "KabutarSpeech"
        private const val CHUNK = 5120 // 0.32 s
        private const val MAX_SAMPLES = 16_000L * 15 * 60 // 15 daqiqa
        private const val STUCK_MS = 3_000L
        private const val WATCH_STEP_MS = 500L
        private const val MAX_PENDING = 50 // ~16 s orqada qolsa (sekin telefon) — sessiya to'xtatiladi
    }

    val id: String = UUID.randomUUID().toString()
    var lang: String = "uz"
        private set
    var auto: Boolean = false
        private set

    private val callback = ISpeechCallback.Stub.asInterface(callbackBinder)
    private var rec: LiveRecognizer? = null // faqat worker'da
    private var native: NativeLive? = null // faqat worker'da
    private var pendingNotice: String? = null // start javobidan keyin yuboriladigan hodisa

    private val pending = java.util.concurrent.atomic.AtomicInteger()

    @Volatile private var cancelled = false
    @Volatile private var ended = false
    @Volatile private var readDone = false // pipe o'qish tugadi (bloklanib qolmagan)
    @Volatile private var total = 0L // o'qilgan namunalar
    @Volatile private var watchdog: StreamWatchdog? = null
    private var held = false // ModelHub sessiya hisobi; faqat worker'da
    private val death = IBinder.DeathRecipient {
        Log.i(TAG, "live_stream caller_died id=$id")
        cancel()
    }

    /** Recognizer'ni yaratadi (model kerak bo'lsa yuklanadi) va pipe o'qishni boshlaydi. Xato kodi yoki null. */
    fun start(startLang: String, script: String? = null, autoDetect: Boolean = true): String? {
        val app = ctx.applicationContext
        val err = ModelHub.run {
            try {
                val native = NativeLive(app, script)
                this.native = native
                val first = (listOf(startLang) + NativeLive.LIVE_LANGS).firstOrNull { native.resolver.resolve(it) != null }
                    ?: return@run "no_model"
                rec = LiveRecognizer(
                    native.factory,
                    native.resolver,
                    native.detector,
                    first,
                    autoDetect = autoDetect,
                    emit = native.wrap { e -> if (!cancelled) send(LiveEventJson.of(e)) }, // bekor qilingandan keyin matn yo'q
                )
                auto = rec?.isAuto == true
                ModelHub.sessionStarted() // sessiya tugamaguncha model reset kechiktiriladi
                held = true
                lang = first
                // Qo'lda tanlangan tilning modeli yo'q — boshqa tilda boshlandi; Kabutar buni ko'rsatsin.
                if (!autoDetect && first != startLang) pendingNotice = LiveEventJson.of(LiveEvent.PackMissing(startLang))
                null
            } catch (e: Exception) {
                Log.w(TAG, "live_stream start failed: ${e.javaClass.simpleName}")
                "engine_not_ready"
            }
        }
        if (err != null) return err
        try {
            callbackBinder.linkToDeath(death, 0)
        } catch (e: Exception) {
            ModelHub.worker.execute { rec?.cancel(); rec = null; releaseHub() }
            return "bad_args" // chaqiruvchi allaqachon o'lgan
        }
        pendingNotice?.let { n -> ModelHub.worker.execute { if (!cancelled) send(n) } }
        pendingNotice = null
        watchdog = StreamWatchdog(SystemClock.elapsedRealtime())
        thread(name = "speech-pipe") { readLoop() }
        thread(name = "speech-watchdog") { watch() }
        Log.i(TAG, "live_stream start id=$id lang=$lang auto=$auto")
        return null
    }

    /**
     * Yozish davomida foydalanuvchi tanlovi (Kabutar oynasidagi til belgisi): {"lang":"auto|uz|ru|en","script":"..."}.
     * Keyingi ovozdan boshlab qo'llanadi; hozirgacha aytilgan so'zlar yakunlanadi.
     */
    fun setOptions(options: org.json.JSONObject) {
        ModelHub.worker.execute {
            val r = rec ?: return@execute
            val n = native ?: return@execute
            options.optString("script").takeIf { it.isNotEmpty() }?.let { n.uzScript = it }
            // "auto" — avtomatik; uz/ru/en — shu til; berilmagan (faqat yozuv o'zgardi) — joriy rejim qoladi.
            val l = options.optString("lang")
            val lang: String? = when {
                l == "auto" -> null
                l in NativeLive.LIVE_LANGS -> l
                r.isAuto -> null
                else -> r.language
            }
            try {
                r.reconfigure(lang)
            } catch (e: Exception) {
                Log.w(TAG, "live_stream options failed: ${e.javaClass.simpleName}")
            }
            // Haqiqiy holat Kabutar'ga: avtomatik aniqlash ishlayaptimi (til aniqlash modeli yo'q bo'lsa — yo'q).
            if (!cancelled) {
                send(LiveEventJson.mode(r.isAuto, r.language))
            }
            Log.i(TAG, "live_stream options id=$id lang=${r.language} auto=${r.isAuto} script=${n.uzScript}")
        }
    }

    /** Chaqiruvchi to'xtatdi: pipe EOF bo'lgach oxirgi so'zlar yakunlanadi. EOF kelmasa — majburan yopiladi. */
    fun stop() {
        watchdog?.onStop(SystemClock.elapsedRealtime())
        closeIfStuck()
    }

    fun cancel() {
        cancelled = true
        watchdog?.onStop(SystemClock.elapsedRealtime())
        closeIfStuck(0)
    }

    private fun closeIfStuck(delayMs: Long = STUCK_MS) {
        thread(name = "speech-pipe-close") {
            if (delayMs > 0) Thread.sleep(delayMs)
            if (!ended) runCatching { pfd.close() }
        }
    }

    /** Ovoz kelmay qolsa sessiyani bekor qiladi; bloklangan `read` uyg'onmasa sessiyani o'zi yakunlaydi. */
    private fun watch() {
        val w = watchdog ?: return
        while (!ended && !readDone) {
            Thread.sleep(WATCH_STEP_MS)
            if (ended || readDone) return
            when (w.check(SystemClock.elapsedRealtime())) {
                StreamWatchdog.Action.CANCEL -> {
                    Log.i(TAG, "live_stream stalled id=$id")
                    onStalled(this)
                }
                StreamWatchdog.Action.FORCE_END -> {
                    Log.i(TAG, "live_stream force_end id=$id")
                    ModelHub.worker.execute { complete(null) }
                    return
                }
                StreamWatchdog.Action.NONE -> Unit
            }
        }
    }

    private fun readLoop() {
        val gain = AutoGain()
        val bytes = ByteArray(CHUNK * 2)
        var error: String? = null
        try {
            ParcelFileDescriptor.AutoCloseInputStream(pfd).use { input ->
                while (!cancelled) {
                    var got = 0
                    while (got < bytes.size) {
                        val n = input.read(bytes, got, bytes.size - got)
                        if (n < 0) break
                        if (n > 0) watchdog?.onBytes(SystemClock.elapsedRealtime())
                        got += n
                    }
                    val samples = got / 2
                    if (samples > 0) {
                        val f = FloatArray(samples) { i ->
                            ((bytes[2 * i].toInt() and 0xff) or (bytes[2 * i + 1].toInt() shl 8)).toShort() / 32768f
                        }
                        gain.apply(f)
                        if (pending.incrementAndGet() > MAX_PENDING) {
                            error = "too_slow"
                            break
                        }
                        ModelHub.worker.execute {
                            pending.decrementAndGet()
                            pushSafe(f)
                        }
                        total += samples
                        if (total >= MAX_SAMPLES) {
                            error = "too_long"
                            break
                        }
                    }
                    if (got < bytes.size) break // EOF
                }
            }
        } catch (e: IOException) {
            if (!cancelled) Log.i(TAG, "live_stream pipe closed: ${e.message}")
        }
        readDone = true
        val err = error
        ModelHub.worker.execute { complete(err) }
    }

    /** Faqat worker'da; bir marta (o'qish oqimi yoki qo'riqchi — qaysi biri oldin). */
    private fun complete(err: String?) {
        if (ended) return
        ended = true
        val r = rec
        rec = null
        try {
            if (err != null) send(LiveEventJson.error(err))
            if (cancelled) r?.cancel() else r?.finish()
        } catch (e: Exception) {
            Log.w(TAG, "live_stream finish failed: ${e.javaClass.simpleName}")
            r?.cancel()
        }
        releaseHub()
        runCatching { callbackBinder.unlinkToDeath(death, 0) }
        Log.i(TAG, "live_stream end id=$id cancelled=$cancelled samples=$total")
        cancelled = true // kech uyg'ongan o'qish oqimi chiqib ketsin
        onDone(this) // "final"dan OLDIN: chaqiruvchi darhol yangisini boshlasa "busy" olmasin
        send(LiveEventJson.final())
    }

    private fun releaseHub() {
        if (held) {
            held = false
            ModelHub.sessionEnded()
        }
    }

    /** Worker oqimida: dvigatel xatosi servisni yiqitmasin. */
    private fun pushSafe(f: FloatArray) {
        if (cancelled) return // bekor qilingan — navbatdagi ovoz tanilmaydi
        val r = rec ?: return
        try {
            r.push(f)
        } catch (e: Exception) {
            Log.w(TAG, "live_stream push failed: ${e.javaClass.simpleName}")
            r.cancel()
            rec = null
            send(LiveEventJson.error("engine_failed"))
            cancelled = true
            runCatching { pfd.close() }
        }
    }

    private fun send(json: String) {
        try {
            callback.onEvent(json)
        } catch (e: Exception) {
            // Chaqiruvchi o'lgan (DeadObjectException) — death recipient sessiyani to'xtatadi.
        }
    }
}
