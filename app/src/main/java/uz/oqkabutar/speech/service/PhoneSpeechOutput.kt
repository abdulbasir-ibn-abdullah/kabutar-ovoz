// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.RemoteException
import uz.oqkabutar.speech.ISpeechCallback
import uz.oqkabutar.speech.model.ModelManager
import uz.oqkabutar.speech.tts.AudioFocus
import uz.oqkabutar.speech.tts.AudioTrackSink
import uz.oqkabutar.speech.tts.TtsEngine
import uz.oqkabutar.speech.tts.TtsJob
import uz.oqkabutar.speech.tts.TtsNative
import uz.oqkabutar.speech.tts.TtsRules
import uz.oqkabutar.speech.tts.TtsSession
import uz.oqkabutar.speech.tts.TtsSpeaker

/** Reads aloud on the phone for [SpeechDesk]. */
class PhoneSpeechOutput(context: Context) : SpeechOutput {
    companion object {
        /** Internal engine codes may change; clients only see the documented ones. */
        fun publicCode(code: String): String = if (code == "voice_damaged" || code == "audio_output") code else "engine_failed"
    }

    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())

    override fun problem(): String? = when {
        !TtsNative.available -> "tts_unavailable"
        !ModelManager.hasVoice(app) -> "no_voice"
        else -> null
    }

    override fun acquireAudio(requestFocus: Boolean, onLost: (String) -> Unit): (() -> Unit)? {
        val focus = if (requestFocus) AudioFocus(app) { onLost("audio_focus") } else null
        if (focus != null) {
            var granted = false
            TtsRules.playIfGranted(focus.request(), play = { granted = true }, refused = {})
            if (!granted) return null
        }
        // Headphones pulled out or Bluetooth lost: a private message must not continue through the loudspeaker.
        val noisy = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = onLost("headphones")
        }
        val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        try {
            if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(noisy, filter, Context.RECEIVER_NOT_EXPORTED) else app.registerReceiver(noisy, filter)
        } catch (e: RuntimeException) {
            focus?.drop()
            throw e
        }
        return {
            focus?.drop()
            app.unregisterReceiver(noisy)
        }
    }

    override fun speak(sentences: List<String>, onStart: () -> Unit, onEnd: (String?) -> Unit): () -> Unit {
        val speaker = TtsSpeaker(TtsEngine(app), ::AudioTrackSink)
        TtsEngine.worker.execute {
            main.post { TtsSession.keepEngine() }
            val code = TtsJob.run(app, speaker, sentences, onStart)
            onEnd(code?.let(::publicCode))
            main.post { TtsSession.releaseEngineLater() } // the next message often follows soon
        }
        return speaker::stop
    }
}

/** The client's ISpeechCallback. */
class BinderSpeechClient(private val binder: IBinder) : SpeechClient {
    private val callback = ISpeechCallback.Stub.asInterface(binder)

    override fun send(json: String) {
        try {
            callback.onEvent(json)
        } catch (e: RemoteException) {
            // The client is gone; its death ends the session.
        }
    }

    override fun linkToDeath(onDeath: () -> Unit): (() -> Unit)? {
        val recipient = IBinder.DeathRecipient { onDeath() }
        try {
            binder.linkToDeath(recipient, 0)
        } catch (e: RemoteException) {
            return null
        }
        return { runCatching { binder.unlinkToDeath(recipient, 0) } }
    }
}
