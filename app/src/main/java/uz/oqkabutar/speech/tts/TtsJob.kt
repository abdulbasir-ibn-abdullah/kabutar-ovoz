// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.tts

import android.content.Context
import android.util.Log
import uz.oqkabutar.speech.model.ModelManager

/** One reading on the engine thread; shared by the app's screen ([TtsSession]) and client apps. */
internal object TtsJob {
    private const val TAG = "KabutarSpeech"

    /** Engine thread; returns when everything was heard, [speaker] was stopped, or with an error code. */
    fun run(app: Context, speaker: TtsSpeaker, sentences: List<String>, onStart: () -> Unit): String? {
        val error = runCatching { speaker.speak(sentences, onStart) }.exceptionOrNull() ?: return null
        // Only the class: a message could, in theory, quote the text.
        Log.w(TAG, "tts_failed ${error.javaClass.simpleName}")
        return code(app, error)
    }

    /** A voice that does not load may be a damaged file: then it is deleted, so it can be reinstalled. */
    private fun code(app: Context, error: Throwable): String {
        val code = (error as? IllegalStateException)?.message ?: return "error"
        val damaged = code == "voice_not_loaded" && runCatching { ModelManager.deleteVoiceIfDamaged(app) }.getOrDefault(false)
        return if (damaged) "voice_damaged" else code
    }
}
