// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.tts

import android.annotation.TargetApi
import android.content.Context
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper

/** Transient audio focus for speech. [onLost] is called on the main thread; any loss counts, see [TtsRules]. */
class AudioFocus(ctx: Context, private val onLost: () -> Unit) {
    private val audio = ctx.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val listener = AudioManager.OnAudioFocusChangeListener { change -> if (TtsRules.stopsOnFocus(change)) onLost() }

    /** One of AudioManager.AUDIOFOCUS_REQUEST_*. */
    fun request(): Int {
        if (Build.VERSION.SDK_INT >= 26) return audio.requestAudioFocus(focusRequest())
        @Suppress("DEPRECATION")
        return audio.requestAudioFocus(listener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
    }

    fun drop() {
        if (Build.VERSION.SDK_INT >= 26) {
            audio.abandonAudioFocusRequest(focusRequest())
        } else {
            @Suppress("DEPRECATION")
            audio.abandonAudioFocus(listener)
        }
    }

    /** Requests with the same listener are the same request for the system, so none has to be kept. */
    @TargetApi(26)
    private fun focusRequest() = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(AudioTrackSink.ATTRIBUTES)
        .setWillPauseWhenDucked(true) // otherwise Android lowers the volume itself and does not tell us
        .setOnAudioFocusChangeListener(listener, Handler(Looper.getMainLooper()))
        .build()
}
