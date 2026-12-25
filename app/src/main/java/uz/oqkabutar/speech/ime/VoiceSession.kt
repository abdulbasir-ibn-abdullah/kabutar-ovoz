// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.ime

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import uz.oqkabutar.speech.R
import uz.oqkabutar.speech.audio.MicStream
import uz.oqkabutar.speech.audio.PendingLimit
import uz.oqkabutar.speech.engine.EngineLease
import uz.oqkabutar.speech.engine.LeaseSlot
import uz.oqkabutar.speech.engine.ModelHub
import uz.oqkabutar.speech.live.LiveEvent
import uz.oqkabutar.speech.live.LiveRecognizer
import uz.oqkabutar.speech.live.NativeLive
import uz.oqkabutar.speech.model.ModelManager
import uz.oqkabutar.speech.model.SpeechPrefs
import kotlin.concurrent.thread

/**
 * Klaviaturaning bitta yozish sessiyasi: mikrofon -> [LiveRecognizer] (ModelHub.worker) -> [Listener] (asosiy oqim).
 * Ommaviy metodlar asosiy oqimdan chaqiriladi. [cancel]dan keyin hech qanday hodisa yetib bormaydi.
 * Tanilgan matn logga yozilmaydi (xatolarda faqat istisno turi: xabarida matn bo'lishi mumkin).
 */
class VoiceSession(
    context: Context,
    private val lease: LeaseSlot.Lease,
    private val listener: Listener,
) {
    interface Listener {
        fun onStarted(session: VoiceSession, lang: String, auto: Boolean)
        fun onEvent(session: VoiceSession, event: LiveEvent)

        /** O'zi tugadi (to'xtatildi yoki xato). [message] — 0 yoki ko'rsatiladigan xabar. [cancel]da chaqirilmaydi. */
        fun onEnded(session: VoiceSession, message: Int)
    }

    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private var mic: MicStream? = null
    @Volatile private var cancelled = false // asosiy oqimda yoziladi, mikrofon/worker oqimida o'qiladi
    private val pending = PendingLimit(MAX_PENDING)
    private var stopping = false
    private var endNote = 0

    // Faqat worker oqimida.
    private var rec: LiveRecognizer? = null
    private var native: NativeLive? = null
    private var held = false

    /** [lang] — [VoiceChoices.LANGS] dan. false — mikrofon ochilmadi. */
    fun start(lang: String): Boolean {
        val fixed = ModelManager.choice(app) // chosen in the language window: overrides the keyboard's language button
        val auto = fixed == null && lang == VoiceChoices.AUTO
        val preferred = if (auto) SpeechPrefs.lastLang(app) else lang
        ModelHub.worker.execute {
            try {
                val n = NativeLive(app, fixed = fixed)
                native = n
                val candidates = when {
                    fixed != null -> listOf(fixed.code)
                    auto -> listOfNotNull(preferred) + NativeLive.LIVE_LANGS
                    else -> listOf(lang)
                }
                val first = candidates.firstOrNull { n.resolver.resolve(it) != null }
                if (first == null) {
                    fail(R.string.ime_status_lang_missing)
                    return@execute
                }
                val r = LiveRecognizer(n.factory, n.resolver, n.detector, first, autoDetect = auto, emit = n.wrap { e -> post(e) })
                rec = r
                ModelHub.sessionStarted() // sessiya tugamaguncha model reset kechiktiriladi
                held = true
                val isAuto = r.isAuto
                main.post { if (!cancelled) listener.onStarted(this, first, isAuto) }
            } catch (e: Exception) {
                Log.w(TAG, "ime_start failed: ${e.javaClass.simpleName}")
                fail(R.string.ime_status_engine_failed)
            }
        }
        val m = MicStream(
            source = SpeechPrefs.audioSource(app),
            onChunk = { chunk -> enqueue(chunk) },
            onEnd = { end ->
                if (end != MicStream.End.STOPPED) {
                    main.post {
                        stop(if (end == MicStream.End.LIMIT) R.string.ime_status_limit else R.string.ime_status_mic_error)
                    }
                }
            },
        )
        if (!m.start()) {
            cancel()
            return false
        }
        mic = m
        return true
    }

    /** Foydalanuvchi to'xtatdi: oxirgi so'zlar yakunlanadi, so'ng [Listener.onEnded]. */
    fun stop(note: Int = 0) {
        if (cancelled || stopping) return
        stopping = true
        endNote = note
        val m = mic
        thread(name = "speech-ime-stop") {
            m?.stop() // hamma bo'lak worker navbatiga tushib bo'lguncha kutadi
            ModelHub.worker.execute {
                val r = rec
                rec = null
                try {
                    r?.finish()
                    r?.language?.takeIf { it in NativeLive.LIVE_LANGS }?.let { SpeechPrefs.setLastLang(app, it) }
                } catch (e: Exception) {
                    Log.w(TAG, "ime_finish failed: ${e.javaClass.simpleName}")
                    r?.cancel()
                }
                releaseHub()
                main.post {
                    if (!cancelled) {
                        EngineLease.release(lease)
                        listener.onEnded(this, endNote)
                    }
                }
            }
        }
    }

    /** Natijasiz va darhol (maydon almashdi, klaviatura yashirildi, ekran o'chdi). */
    fun cancel() {
        if (cancelled) return
        cancelled = true
        EngineLease.release(lease)
        val m = mic
        mic = null
        thread(name = "speech-ime-cancel") {
            m?.stop()
            ModelHub.worker.execute {
                rec?.cancel()
                rec = null
                releaseHub()
            }
        }
    }

    /** Yozish davomida til yoki o'zbek yozuvi o'zgardi. */
    fun reconfigure(lang: String, script: String) {
        ModelHub.worker.execute {
            native?.uzScript = script
            if (ModelManager.choice(app) != null) return@execute // a fixed language cannot be switched here
            try {
                rec?.reconfigure(lang.takeIf { it != VoiceChoices.AUTO })
            } catch (e: Exception) {
                Log.w(TAG, "ime_reconfigure failed: ${e.javaClass.simpleName}")
            }
        }
    }

    /** Mikrofon oqimida. Navbat to'lsa sessiya tugaydi. */
    private fun enqueue(chunk: FloatArray) {
        if (cancelled) return
        if (!pending.tryEnter()) {
            fail(R.string.ime_status_too_slow)
            return
        }
        ModelHub.worker.execute {
            pending.leave()
            push(chunk)
        }
    }

    private fun push(chunk: FloatArray) {
        if (cancelled) return // bekor qilingan — navbatdagi ovoz tanilmaydi
        val r = rec ?: return
        try {
            r.push(chunk)
        } catch (e: Exception) {
            Log.w(TAG, "ime_push failed: ${e.javaClass.simpleName}")
            r.cancel()
            rec = null
            fail(R.string.ime_status_engine_failed)
        }
    }

    private fun post(e: LiveEvent) {
        main.post { if (!cancelled) listener.onEvent(this, e) }
    }

    private fun fail(message: Int) {
        main.post {
            if (!cancelled) {
                cancel()
                listener.onEnded(this, message)
            }
        }
    }

    private fun releaseHub() {
        if (held) {
            held = false
            ModelHub.sessionEnded()
        }
    }

    private companion object {
        const val TAG = "KabutarSpeech"
        const val MAX_PENDING = 50 // ~16 s orqada qolsa
    }
}
