// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.engine

import android.content.Context
import android.os.SystemClock
import android.util.Log
import org.json.JSONArray
import uz.oqkabutar.speech.live.UzOrthography
import uz.oqkabutar.speech.model.ModelCatalog
import uz.oqkabutar.speech.model.ModelPack
import uz.oqkabutar.speech.model.SpeechPrefs

/**
 * Fayl tanish (Kabutar servisi): TinyASR (Zipformer2, int4; GPL-3.0) to'liq-kontekst o'tishi. Model [ModelHub]da —
 * jonli rejim bilan umumiy. Native chaqiruvlar [ModelHub.worker] oqimida.
 */
class TinyAsrEngine private constructor(
    private val ctx: Context,
    private val pack: ModelPack,
) : SpeechEngine {
    companion object {
        private const val TAG = "KabutarSpeech"

        /** Modelni yuklaydi (sekin: ~0.3–3 s). Xato bo'lsa null. */
        fun load(ctx: Context, pack: ModelPack): TinyAsrEngine? {
            if (!TinyAsrNative.available) return null
            val app = ctx.applicationContext
            return if (ModelHub.run { ModelHub.asrHandle(app, pack) } != 0L) TinyAsrEngine(app, pack) else null
        }
    }

    override val id: String = "tinyasr-${pack.id}"

    override fun isReady(): Boolean = TinyAsrNative.available

    override fun transcribe(samples: FloatArray, sampleRate: Int, language: String): Transcript {
        require(sampleRate == 16_000) { "16 kHz kerak" }
        val audioMs = samples.size * 1000L / sampleRate
        val level = AudioLevel.of(samples)
        // Past ovozni (ba'zi telefonlarda mikrofon juda sust yozadi) VAD sezadigan darajaga ko'taramiz.
        val input = AudioLevel.normalized(samples, level)
        return ModelHub.run {
            val handle = ModelHub.asrHandle(ctx, pack)
            check(handle != 0L) { "engine_not_ready" }
            val langs = pack.langsFor(language).filter { it in ModelHub.langsOf(handle) }.joinToString(",").ifEmpty { null }
            val t0 = SystemClock.elapsedRealtime()
            val json = String(TinyAsrNative.transcribe(handle, input, langs, 0), Charsets.UTF_8)
            val ms = SystemClock.elapsedRealtime() - t0
            val raw = joinPieces(json)
            // O'zbek modeli ikki lotin imlosini aralash chiqaradi — tanlangan yozuvga keltiriladi.
            val text = if (pack.id == ModelCatalog.UZ.id) UzOrthography.apply(raw, SpeechPrefs.uzScript(ctx)) else raw
            Log.i(
                TAG,
                "engine_recognize engine=$id langs=$langs audio_ms=$audioMs recognize_ms=$ms chars=${text.length} " +
                    "rate=$sampleRate samples=${samples.size} peak_db=${level.peakDb()} rms_db=${level.rmsDb()} " +
                    "gain=${"%.1f".format(AudioLevel.gainFor(level))}",
            )
            Transcript(text, id, audioMs, ms, level.peakDb())
        }
    }

    /** `[[{"text":"Salom,"},...],[...]]` -> "Salom, ..." */
    private fun joinPieces(json: String): String {
        val sb = StringBuilder()
        val outer = JSONArray(json)
        for (i in 0 until outer.length()) {
            val piece = outer.optJSONArray(i) ?: continue
            for (j in 0 until piece.length()) {
                val w = piece.optJSONObject(j) ?: continue
                val t = w.optString("text").trim()
                if (t.isEmpty()) continue
                // "join": true — so'z oldingisiga bo'shliqsiz yoziladi (tinyasr.h).
                if (sb.isNotEmpty() && !w.optBoolean("join", false)) sb.append(' ')
                sb.append(t)
            }
        }
        return sb.toString()
    }
}
