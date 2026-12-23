// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.model

import android.content.Context
import android.media.MediaRecorder

/** Foydalanuvchi sozlamalari (faqat shu telefonda). */
object SpeechPrefs {
    private const val PREFS = "speech_settings"
    private const val KEY_SCRIPT = "uz_script"
    private const val KEY_MIC = "mic_source"
    private const val KEY_LAST_LANG = "last_lang"
    private const val KEY_UI_LANG = "ui_lang"

    /** Ilova interfeysi tili: "" — telefon tili, yoki uz/ru/en. */
    val UI_LANGS = listOf("", "uz", "ru", "en")

    const val SCRIPT_LATN = "latn" // hozirgi lotin: oʻ, gʻ, sh, ch
    const val SCRIPT_LATN2027 = "latn2027" // yangi lotin (2027-yildan reja): ö, ğ, ş, ç
    const val SCRIPT_CYRL = "cyrl"
    const val SCRIPT_MIXED = "mixed"

    const val MIC_VOICE = "voice" // VOICE_RECOGNITION (standart)
    const val MIC_RAW = "mic" // MIC — ba'zi telefonlarda balandroq

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun uzScript(ctx: Context): String = prefs(ctx).getString(KEY_SCRIPT, SCRIPT_LATN) ?: SCRIPT_LATN
    fun setUzScript(ctx: Context, v: String) = prefs(ctx).edit().putString(KEY_SCRIPT, v).apply()

    fun micSource(ctx: Context): String = prefs(ctx).getString(KEY_MIC, MIC_VOICE) ?: MIC_VOICE
    fun setMicSource(ctx: Context, v: String) = prefs(ctx).edit().putString(KEY_MIC, v).apply()

    fun audioSource(ctx: Context): Int =
        if (micSource(ctx) == MIC_RAW) MediaRecorder.AudioSource.MIC else MediaRecorder.AudioSource.VOICE_RECOGNITION

    /**
     * Android 13+ da tizimning "Ilova tili" sozlamasi bilan bitta manba (LocaleManager) — ikkalasi hech qachon
     * farq qilmaydi; eski Android'da o'z sozlamamiz.
     */
    fun uiLang(ctx: Context): String {
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            val lm = ctx.getSystemService(android.app.LocaleManager::class.java)
            val tag = lm?.applicationLocales?.takeIf { !it.isEmpty }?.get(0)?.language ?: ""
            return tag.takeIf { it in UI_LANGS } ?: ""
        }
        return prefs(ctx).getString(KEY_UI_LANG, "")?.takeIf { it in UI_LANGS } ?: ""
    }

    /** true — faoliyatni o'zimiz qayta chizishimiz kerak (Android 13+ da tizim o'zi qayta chizadi). */
    fun setUiLang(ctx: Context, v: String): Boolean {
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            val lm = ctx.getSystemService(android.app.LocaleManager::class.java) ?: return false
            lm.applicationLocales = if (v.isEmpty()) android.os.LocaleList.getEmptyLocaleList() else android.os.LocaleList.forLanguageTags(v)
            return false
        }
        prefs(ctx).edit().putString(KEY_UI_LANG, v).apply()
        return true
    }

    /** Interfeys tilini qo'llaydi (Android 12 va pastda; "" bo'lsa o'zgarmaydi). Faoliyatning attachBaseContext'ida. */
    fun localized(base: Context): Context {
        if (android.os.Build.VERSION.SDK_INT >= 33) return base
        val lang = uiLang(base)
        if (lang.isEmpty()) return base
        // Faqat til almashtiriladi: to'liq nusxa tungi rejim, yo'nalish va h.k.ni ham qotirib qo'yardi.
        val conf = android.content.res.Configuration()
        conf.fontScale = 0f // 0 — "belgilanmagan"; standart 1.0 foydalanuvchi shrift o'lchamini bosib ketardi
        conf.setLocale(java.util.Locale(lang))
        return base.createConfigurationContext(conf)
    }

    /** Oxirgi jonli sessiya qaysi tilda tugagan — keyingisi shundan boshlanadi. */
    fun lastLang(ctx: Context): String? = prefs(ctx).getString(KEY_LAST_LANG, null)
    fun setLastLang(ctx: Context, v: String) = prefs(ctx).edit().putString(KEY_LAST_LANG, v).apply()
}
