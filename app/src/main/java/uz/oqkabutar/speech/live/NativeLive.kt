// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.live

import android.content.Context
import android.util.Log
import uz.oqkabutar.speech.engine.ModelHub
import uz.oqkabutar.speech.engine.TinyAsrNative
import uz.oqkabutar.speech.model.LanguageChoice
import uz.oqkabutar.speech.model.ModelCatalog
import uz.oqkabutar.speech.model.ModelManager
import uz.oqkabutar.speech.model.SpeechPrefs

/** TinyASR jonli sessiyasi (native). Faqat ModelHub.worker oqimida. */
private class NativeDecoder(private var session: Long) : StreamDecoder {
    override fun push(pcm: FloatArray, n: Int): List<AsrEvent> =
        if (session == 0L) emptyList() else AsrEventParser.parse(String(TinyAsrNative.sessionPush(session, pcm, n), Charsets.UTF_8))

    override fun finish(): List<AsrEvent> =
        if (session == 0L) emptyList() else AsrEventParser.parse(String(TinyAsrNative.sessionFinish(session), Charsets.UTF_8))

    override fun close() {
        if (session != 0L) TinyAsrNative.sessionFree(session)
        session = 0
    }
}

/**
 * Native qismlarni [LiveRecognizer]ga ulaydi: qaysi til qaysi modelda (o'rnatilgan paketlar + o'zbek yozuvi
 * sozlamasi), sessiya ochish va tinylid. Hammasi ModelHub.worker oqimida chaqiriladi.
 */
class NativeLive(private val ctx: Context, scriptOverride: String? = null, private val fixed: LanguageChoice? = null) {
    private val app = ctx.applicationContext

    /** O'zbek yozuvi: Kabutar so'rovida berilgan bo'lsa shu, aks holda ilova sozlamasi. */
    @Volatile var uzScript: String = scriptOverride?.takeIf { it in SCRIPTS } ?: SpeechPrefs.uzScript(app)
        set(v) {
            if (v in SCRIPTS) field = v
        }

    /** Hodisa matnini tanlangan o'zbek yozuviga keltiradi ([UzOrthography]); boshqa tillarga tegmaydi. */
    fun wrap(sink: (LiveEvent) -> Unit): (LiveEvent) -> Unit = { e ->
        sink(
            when {
                e is LiveEvent.Partial && e.lang == "uz" -> e.copy(text = UzOrthography.apply(e.text, uzScript))
                e is LiveEvent.Commit && e.lang == "uz" -> e.copy(text = UzOrthography.apply(e.text, uzScript))
                else -> e
            },
        )
    }

    val resolver = TargetResolver { lang -> resolve(lang) }

    val factory = object : DecoderFactory {
        override fun open(target: LangTarget): StreamDecoder? {
            val pack = ModelCatalog.pack(target.packId) ?: return null
            val h = ModelHub.asrHandle(app, pack)
            if (h == 0L) return null
            return try {
                NativeDecoder(TinyAsrNative.sessionNew(h, target.modelLang, target.modelLang, 0))
            } catch (e: Exception) {
                Log.w(TAG, "session_new failed: ${e.message}")
                null
            }
        }
    }

    /** tinylid o'rnatilmagan bo'lsa null — til avtomatik aniqlanmaydi (bitta til). */
    val detector: LanguageDetector? = run {
        if (fixed != null || ModelHub.lidHandle(app) == 0L) return@run null
        val codes = ModelHub.lidLanguages()
        LanguageDetector { pcm, n ->
            val h = ModelHub.lidHandle(app)
            if (h == 0L) return@LanguageDetector null
            val out = try {
                TinyAsrNative.lidPredict(h, pcm, n, LIVE_LANGS.joinToString(","))
            } catch (e: Exception) {
                Log.w(TAG, "lid failed: ${e.message}")
                return@LanguageDetector null // til aniqlanmadi — joriy til qoladi
            }
            val probs = HashMap<String, Float>()
            for (i in codes.indices) {
                val lang = logical(codes[i]) ?: continue
                probs[lang] = (probs[lang] ?: 0f) + out[i]
            }
            Detection(probs, out[codes.size]).also {
                Log.i(TAG, "lid speech_s=${"%.2f".format(it.speechSec)} probs=${it.probs.mapValues { v -> "%.2f".format(v.value) }}")
            }
        }
    }

    /** Model ichidagi til kodi (katta-kichik harf farqsiz) — masalan "uz-Latn". */
    private fun modelLang(handle: Long, wanted: String): String? =
        ModelHub.langsOf(handle).firstOrNull { it.equals(wanted, ignoreCase = true) }

    private fun resolve(lang: String): LangTarget? {
        // A language fixed by the user: only that one, with its own pack.
        if (fixed != null) {
            val pack = ModelCatalog.pack(fixed.packId)?.takeIf { lang == fixed.code && ModelManager.isInstalled(app, it) } ?: return null
            val h = ModelHub.asrHandle(app, pack)
            val code = if (h == 0L) null else modelLang(h, fixed.code)
            return code?.let { LangTarget(lang, pack.id, it) }
        }
        // Til -> afzal ko'rilgan paketlar tartibi.
        val order = when (lang) {
            "uz" -> listOf(ModelCatalog.UZ)
            "ru" -> listOf(ModelCatalog.EN_RU)
            "en" -> listOf(ModelCatalog.EN_RU, ModelCatalog.UZ)
            else -> emptyList()
        }
        for (pack in order) {
            if (!ModelManager.isInstalled(app, pack)) continue
            val h = ModelHub.asrHandle(app, pack)
            if (h == 0L) continue
            val wanted = if (lang == "uz") ModelCatalog.uzModelLang(uzScript) else lang
            val code = modelLang(h, wanted) ?: continue
            return LangTarget(lang, pack.id, code)
        }
        return null
    }

    companion object {
        private const val TAG = "KabutarSpeech"

        /** Jonli rejim tanlaydigan tillar (tinylid shular orasida qaror qiladi). */
        val LIVE_LANGS = listOf("uz", "ru", "en")

        val SCRIPTS = setOf(SpeechPrefs.SCRIPT_LATN, SpeechPrefs.SCRIPT_LATN2027, SpeechPrefs.SCRIPT_CYRL, SpeechPrefs.SCRIPT_MIXED)

        /** tinylid kodi -> mantiqiy til ("uz-Cyrl" -> "uz"); boshqa tillar e'tiborsiz. */
        fun logical(code: String): String? {
            val base = code.substringBefore('-').substringBefore('_').lowercase()
            return base.takeIf { it in LIVE_LANGS }
        }
    }
}
