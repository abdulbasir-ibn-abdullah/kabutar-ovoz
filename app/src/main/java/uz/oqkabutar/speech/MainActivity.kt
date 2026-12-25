// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.util.Log
import android.view.View
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import kotlin.concurrent.thread
import uz.oqkabutar.speech.audio.MicStream
import uz.oqkabutar.speech.engine.EngineLease
import uz.oqkabutar.speech.engine.EngineProvider
import uz.oqkabutar.speech.engine.LeaseSlot
import uz.oqkabutar.speech.engine.ModelHub
import uz.oqkabutar.speech.engine.SessionHold
import uz.oqkabutar.speech.engine.TinyAsrNative
import uz.oqkabutar.speech.ime.VoiceSetupActivity
import uz.oqkabutar.speech.live.LiveEditText
import uz.oqkabutar.speech.live.LiveEvent
import uz.oqkabutar.speech.live.LiveRecognizer
import uz.oqkabutar.speech.live.LiveTextInserter
import uz.oqkabutar.speech.live.NativeLive
import uz.oqkabutar.speech.model.AutoInstaller
import uz.oqkabutar.speech.model.ModelCatalog
import uz.oqkabutar.speech.model.ModelManager
import uz.oqkabutar.speech.model.ModelPack
import uz.oqkabutar.speech.model.SpeechPrefs
import uz.oqkabutar.speech.tts.TtsActivity
import uz.oqkabutar.speech.ui.LicencesActivity
import uz.oqkabutar.speech.ui.SystemInsets

/**
 * Yagona ekran: tahrirlanadigan matn maydoni + mikrofon. Mikrofon bosilganda matn JONLI ravishda kursor joyiga
 * yozilib boradi; yozish faqat qayta bosilganda tugaydi; har pauzadan keyin til qayta aniqlanadi (tinylid).
 * Foydalanuvchi tizim klaviaturasi bilan tuzatadi, kursorni surib qayta gapiradi, keyin nusxalaydi.
 * Hammasi telefonda: ovoz ham, matn ham hech qayerga yuborilmaydi (tarmoq faqat model yuklash uchun).
 */
class MainActivity : Activity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(SpeechPrefs.localized(newBase))
    }

    companion object {
        const val TAG = "KabutarSpeech"

        /** Ovozli klaviaturadan: ochilganda model oynasi ko'rsatilsin. */
        const val EXTRA_OPEN_MODELS = "open_models"
        private const val REQ_MIC = 1
        private const val REQ_IMPORT = 2
    }

    /** Bitta jonli yozish. [rec] faqat ModelHub.worker oqimida o'qiladi/yoziladi. */
    private class LiveRun {
        var rec: LiveRecognizer? = null
        val hold = SessionHold() // yozish tugamaguncha model bo'shatilmaydi (avtomatik yuklash uni yangilashi mumkin)
        var auto = false
        var lease: LeaseSlot.Lease? = null
        var endNote = 0 // to'xtagandan keyin holat qatorida ko'rsatiladigan xabar (0 — yo'q)
    }

    private val main = Handler(Looper.getMainLooper())
    private lateinit var micButton: Button
    private lateinit var copyButton: Button
    private lateinit var clearButton: Button
    private lateinit var settingsButton: Button
    private lateinit var editor: LiveEditText
    private lateinit var statusView: TextView
    private lateinit var inserter: LiveTextInserter

    private lateinit var installRow: View
    private lateinit var installText: TextView
    private var fresh = false // ekran yangi ochildi (burilish yoki qaytish emas)
    private var installing = false // avtomatik yuklash ekranda ko'rsatilyapti
    private val onInstallChange: () -> Unit = { renderInstall() }

    private var busy = false // model yuklanmoqda/o'rnatilmoqda
    private var mic: MicStream? = null
    private var run: LiveRun? = null
    private var stopping = false

    private val listening: Boolean get() = run != null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        SystemInsets.apply(findViewById(R.id.main_root), includeIme = true)
        micButton = findViewById(R.id.mic_button)
        copyButton = findViewById(R.id.copy_button)
        clearButton = findViewById(R.id.clear_button)
        settingsButton = findViewById(R.id.settings_button)
        editor = findViewById(R.id.result_text)
        statusView = findViewById(R.id.status_text)

        inserter = LiveTextInserter(editor.target)
        editor.onSelection = { inserter.onSelectionChanged() }
        editor.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) =
                inserter.onTextChanged(start, before, count)
            override fun afterTextChanged(s: Editable?) = Unit
        })

        micButton.setOnClickListener { onMicPressed() }
        settingsButton.setOnClickListener { showSettings() }
        copyButton.setOnClickListener { copyText() }
        findViewById<Button>(R.id.tts_button).setOnClickListener { startActivity(Intent(this, TtsActivity::class.java)) }
        clearButton.setOnClickListener {
            inserter.end()
            editor.setText("")
        }
        installRow = findViewById(R.id.install_row)
        installText = findViewById(R.id.install_text)
        findViewById<Button>(R.id.install_cancel).setOnClickListener { AutoInstaller.cancel() }
        fresh = savedInstanceState == null
        showIdle()
        preload()
    }

    /** O'zbekcha model va ovoz yetishmasa so'ramasdan yuklanadi (egasi, 2026-12-25); boshqa tillar — sozlamalarda. */
    override fun onStart() {
        super.onStart()
        AutoInstaller.screenStarted()
        val opened = fresh
        fresh = false
        AutoInstaller.opened(this, opened, onInstallChange, mayStart = !busy)
        renderInstall()
        if (opened) openModelsIfAsked(intent)
    }

    private fun renderInstall() {
        val percent = AutoInstaller.percent
        installRow.visibility = if (percent != null) View.VISIBLE else View.GONE
        if (percent != null) installText.text = AutoInstaller.progressText(this)
        val ended = installing && percent == null
        val began = !installing && percent != null
        installing = percent != null
        if (busy || listening) return
        if (ended) preload()
        if (ended || began) showIdle()
        AutoInstaller.problem?.let { statusView.text = getString(R.string.model_failed, it) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openModelsIfAsked(intent)
    }

    private fun openModelsIfAsked(intent: Intent) {
        if (runCatching { intent.getBooleanExtra(EXTRA_OPEN_MODELS, false) }.getOrDefault(false) && !waitingForUzbek()) showModelDialog()
    }

    /** Hali birorta til yo'q, lekin o'zbekchasi yuklanyapti: til so'rash shart emas. */
    private fun waitingForUzbek() = AutoInstaller.isRunning && ModelManager.installedPack(this) == null

    /** Modellarni fonda oldindan yuklaydi — birinchi "Gapirish" kutib qolmasin. */
    private fun preload() {
        val app = applicationContext
        val packs = ModelManager.installedPacks(app)
        if (packs.isEmpty() || !TinyAsrNative.available) return
        ModelHub.worker.execute {
            for (p in packs) ModelHub.asrHandle(app, p)
            ModelHub.lidHandle(app)
        }
        // Til aniqlash modeli yo'q bo'lsa (paketlar uni qo'shishdan oldin o'rnatilgan) — fonda yuklanadi.
        if (!ModelManager.hasLid(app)) {
            thread(name = "speech-lid") {
                if (ModelManager.ensureLid(app)) ModelHub.worker.execute { ModelHub.lidHandle(app) }
            }
        }
    }

    // ---------------- Jonli yozish ----------------

    private fun onMicPressed() {
        if (busy || stopping) return
        if (listening) {
            stopLive()
            return
        }
        if (!TinyAsrNative.available || ModelManager.installedPack(this) == null) {
            statusView.setText(if (waitingForUzbek()) R.string.auto_wait else R.string.status_no_model)
            if (TinyAsrNative.available && !waitingForUzbek()) showModelDialog()
            return
        }
        if (!hasMicPermission()) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_MIC)
            return
        }
        startLive()
    }

    private fun startLive() {
        val app = applicationContext
        val lease = EngineLease.tryAcquire()
        if (lease == null) {
            statusView.setText(R.string.ime_busy_app)
            return
        }
        val r = LiveRun()
        r.lease = lease
        run = r
        val startLang = SpeechPrefs.lastLang(app) ?: currentLanguage()
        // 1) Recognizer worker oqimida yaratiladi (model kerak bo'lsa yuklanadi). Executor ketma-ket — mikrofon
        //    bo'laklari shu vazifadan KEYIN bajariladi, birinchi so'zlar yo'qolmaydi.
        ModelHub.worker.execute {
            try {
                r.hold.take()
                val native = NativeLive(app)
                r.auto = native.detector != null
                // Oxirgi til modeli o'chirilgan bo'lishi mumkin — o'rnatilganlaridan birinchisi.
                val lang = (listOf(startLang) + NativeLive.LIVE_LANGS).firstOrNull { native.resolver.resolve(it) != null }
                    ?: throw IllegalStateException("no_model")
                r.rec = LiveRecognizer(native.factory, native.resolver, native.detector, lang, emit = native.wrap { e -> onLiveEvent(r, e) })
                main.post { if (run === r) showListening(lang, r.auto) }
            } catch (e: Exception) {
                Log.w(TAG, "live_start failed: ${e.javaClass.simpleName}")
                main.post {
                    if (run === r) {
                        abortLive()
                        statusView.text = getString(R.string.status_engine_failed, e.javaClass.simpleName)
                    }
                }
            }
        }
        // 2) Mikrofon darhol ochiladi.
        val m = MicStream(
            source = SpeechPrefs.audioSource(app),
            onChunk = { chunk -> ModelHub.worker.execute { pushSafe(r, chunk) } },
            onEnd = { end ->
                if (end != MicStream.End.STOPPED) {
                    main.post {
                        if (run === r && !stopping) {
                            r.endNote = if (end == MicStream.End.LIMIT) R.string.status_limit else R.string.status_mic_error
                            stopLive()
                        }
                    }
                }
            },
        )
        if (!m.start()) {
            abortLive()
            statusView.setText(R.string.status_mic_error)
            return
        }
        mic = m
        micButton.setText(R.string.mic_stop)
        statusView.setText(R.string.status_listening)
        settingsButton.isEnabled = false
    }

    /** Worker oqimida: dvigatel xatosi ilovani yiqitmasin — yozish to'xtatiladi, matn joyida qoladi. */
    private fun pushSafe(r: LiveRun, chunk: FloatArray) {
        val rec = r.rec ?: return
        try {
            rec.push(chunk)
        } catch (e: Exception) {
            Log.w(TAG, "live_push failed: ${e.javaClass.simpleName}")
            rec.cancel()
            r.rec = null
            main.post {
                if (run === r) {
                    abortLive()
                    statusView.text = getString(R.string.status_engine_failed, e.javaClass.simpleName)
                }
            }
        }
    }

    /** Foydalanuvchi to'xtatdi: oxirgi so'zlar yakunlanadi, matn joyida qoladi. */
    private fun stopLive() {
        val r = run ?: return
        stopping = true
        micButton.isEnabled = false
        val m = mic
        thread(name = "speech-stop") {
            m?.stop() // hamma bo'lak worker navbatiga tushib bo'lguncha kutadi
            ModelHub.worker.execute {
                val rec = r.rec
                r.rec = null
                try {
                    rec?.finish()
                    rec?.language?.let { SpeechPrefs.setLastLang(applicationContext, it) }
                } catch (e: Exception) {
                    Log.w(TAG, "live_finish failed: ${e.javaClass.simpleName}")
                    rec?.cancel()
                } finally {
                    r.hold.release()
                }
                main.post { finishUi(r) }
            }
        }
    }

    /** Xato bilan to'xtatish (natijasiz). Mikrofon oqimini kutish asosiy oqimni to'smasin. */
    private fun abortLive() {
        val r = run ?: return
        val m = mic
        mic = null
        thread(name = "speech-abort") {
            m?.stop()
            ModelHub.worker.execute {
                try {
                    r.rec?.cancel()
                } finally {
                    r.rec = null
                    r.hold.release()
                }
            }
        }
        finishUi(r)
    }

    private fun finishUi(r: LiveRun) {
        if (run !== r) return
        EngineLease.release(r.lease)
        run = null
        mic = null
        stopping = false
        inserter.end()
        micButton.isEnabled = true
        settingsButton.isEnabled = true
        showIdle()
        if (r.endNote != 0) statusView.setText(r.endNote)
    }

    /** Worker oqimidan: hodisani ekranga. */
    private fun onLiveEvent(r: LiveRun, e: LiveEvent) {
        main.post {
            if (run !== r) return@post
            when (e) {
                is LiveEvent.Partial -> inserter.partial(e.text)
                is LiveEvent.Commit -> inserter.commit(e.text)
                is LiveEvent.LanguageChanged -> showListening(e.lang, r.auto)
                is LiveEvent.PackMissing ->
                    Toast.makeText(this, getString(R.string.pack_missing, langLabel(e.lang)), Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun showListening(lang: String, auto: Boolean) {
        statusView.text = if (auto) getString(R.string.status_live_auto, langLabel(lang))
        else getString(R.string.status_live, langLabel(lang)) + "\n" + getString(R.string.status_lid_missing)
    }

    override fun onStop() {
        super.onStop()
        AutoInstaller.left(onInstallChange)
        AutoInstaller.screenStopped()
        // Ekran yopilsa yozish to'xtaydi (fon yozuvi yo'q); yozilgan matn qoladi.
        if (listening && !stopping) stopLive()
    }

    // ---------------- Sozlamalar va modellar ----------------

    private fun showSettings() {
        if (busy || listening) return
        val script = SpeechPrefs.uzScript(this)
        val items = arrayOf(
            getString(R.string.settings_models),
            getString(R.string.settings_script, scriptLabel(script)),
            getString(R.string.settings_mic, micLabel(SpeechPrefs.micSource(this))),
            getString(R.string.settings_ui_lang, uiLangLabel(SpeechPrefs.uiLang(this))),
            getString(R.string.ime_settings_item),
            getString(R.string.licences_title),
        )
        AlertDialog.Builder(this)
            .setTitle(R.string.settings)
            .setItems(items) { _, which ->
                when (which) {
                    0 -> showModelDialog()
                    1 -> chooseScript()
                    2 -> chooseMic()
                    3 -> chooseUiLang()
                    4 -> startActivity(Intent(this, VoiceSetupActivity::class.java))
                    5 -> startActivity(Intent(this, LicencesActivity::class.java))
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun chooseScript() {
        val values = listOf(SpeechPrefs.SCRIPT_LATN, SpeechPrefs.SCRIPT_LATN2027, SpeechPrefs.SCRIPT_CYRL, SpeechPrefs.SCRIPT_MIXED)
        val cur = values.indexOf(SpeechPrefs.uzScript(this)).coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setSingleChoiceItems(values.map { scriptLabel(it) }.toTypedArray(), cur) { d, which ->
                SpeechPrefs.setUzScript(this, values[which])
                d.dismiss()
            }
            .show()
    }

    private fun chooseUiLang() {
        val values = SpeechPrefs.UI_LANGS
        val cur = values.indexOf(SpeechPrefs.uiLang(this)).coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setSingleChoiceItems(values.map { uiLangLabel(it) }.toTypedArray(), cur) { d, which ->
                d.dismiss()
                if (values[which] != SpeechPrefs.uiLang(this) && SpeechPrefs.setUiLang(this, values[which])) {
                    recreate() // eski Android: yangi til bilan qayta chiziladi (13+ da tizimning o'zi)
                }
            }
            .show()
    }

    private fun uiLangLabel(v: String): String = getString(
        when (v) {
            "uz" -> R.string.ui_lang_uz
            "ru" -> R.string.ui_lang_ru
            "en" -> R.string.ui_lang_en
            else -> R.string.ui_lang_system
        },
    )

    private fun chooseMic() {
        val values = listOf(SpeechPrefs.MIC_VOICE, SpeechPrefs.MIC_RAW)
        val cur = values.indexOf(SpeechPrefs.micSource(this)).coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setSingleChoiceItems(values.map { micLabel(it) }.toTypedArray(), cur) { d, which ->
                SpeechPrefs.setMicSource(this, values[which])
                d.dismiss()
            }
            .show()
    }

    private fun showModelDialog() {
        if (busy || listening) return
        val suggested = ModelCatalog.suggestFor(currentLanguage())
        val packs = listOf(suggested) + ModelCatalog.PACKS.filter { it != suggested }
        val labels = packs.map { p ->
            if (ModelManager.isInstalled(this, p)) getString(R.string.pack_installed, packLabel(p))
            else getString(R.string.pack_download, packLabel(p), p.downloadMb)
        } + getString(R.string.model_from_file)
        AlertDialog.Builder(this)
            .setTitle(R.string.model_title)
            .setItems(labels.toTypedArray()) { _, which ->
                when {
                    which >= packs.size -> pickModelFile()
                    // O'rnatilgan, lekin til aniqlash fayli yo'q (eski o'rnatish) — yetishmayotganini yuklaymiz.
                    ModelManager.isInstalled(this, packs[which]) && ModelManager.hasLid(this) -> confirmDelete(packs[which])
                    else -> downloadPack(packs[which])
                }
            }
            .setNegativeButton(R.string.model_later, null)
            .show()
    }

    private fun confirmDelete(pack: ModelPack) {
        AlertDialog.Builder(this)
            .setMessage(getString(R.string.delete_confirm, packLabel(pack)))
            .setPositiveButton(R.string.delete) { _, _ ->
                ModelManager.delete(this, pack)
                EngineProvider.reset()
                showIdle()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun packLabel(p: ModelPack): String =
        getString(if (p.id == ModelCatalog.UZ.id) R.string.model_uz else R.string.model_en_ru)

    private fun downloadPack(pack: ModelPack) {
        busy = true
        setButtons(false)
        statusView.text = getString(R.string.model_downloading, 0)
        thread(name = "speech-download") {
            val r = runCatching {
                ModelManager.download(applicationContext, pack) { pct ->
                    main.post { statusView.text = getString(R.string.model_downloading, pct) }
                }
            }
            onModelChanged(r.exceptionOrNull())
        }
    }

    private fun pickModelFile() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
        try {
            startActivityForResult(i, REQ_IMPORT)
        } catch (e: Exception) {
            statusView.setText(R.string.model_failed_generic)
        }
    }

    @Deprecated("Activity API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (requestCode != REQ_IMPORT || resultCode != RESULT_OK || uri == null) return
        busy = true
        setButtons(false)
        statusView.setText(R.string.model_importing)
        thread(name = "speech-import") {
            val r = runCatching { ModelManager.importFrom(applicationContext, uri, ModelCatalog.SPEECH_FILES) }
            onModelChanged(r.exceptionOrNull())
        }
    }

    /** Fon oqimidan: model o'zgardi (yoki xato) — dvigatel qayta yuklanadi. */
    private fun onModelChanged(error: Throwable?) {
        if (error == null) EngineProvider.reset()
        main.post {
            busy = false
            setButtons(true)
            if (error == null) {
                showIdle()
                preload()
            } else {
                val code = (error as? ModelManager.ModelException)?.code ?: "error"
                Log.w(TAG, "model_failed $code", error)
                statusView.text = getString(R.string.model_failed, code)
            }
        }
    }

    private fun setButtons(enabled: Boolean) {
        micButton.isEnabled = enabled
        settingsButton.isEnabled = enabled
    }

    // ---------------- Yordamchilar ----------------

    private fun copyText() {
        val text = editor.text?.toString().orEmpty()
        if (text.isBlank()) return
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(getString(R.string.app_name), text))
        // Android 13+ nusxalanganini o'zi ko'rsatadi — takroriy xabar chiqarmaymiz.
        if (Build.VERSION.SDK_INT < 33) Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show()
    }

    private fun showIdle() {
        micButton.setText(R.string.mic_start)
        val packs = ModelManager.installedPacks(this)
        statusView.text = when {
            !TinyAsrNative.available -> getString(R.string.status_idle, EngineProvider.describe(applicationContext))
            packs.isEmpty() -> getString(if (AutoInstaller.isRunning) R.string.auto_wait else R.string.status_no_model)
            else -> getString(R.string.status_ready, packs.joinToString(" + ") { packLabel(it) })
        }
    }

    private fun langLabel(lang: String): String = getString(
        when (lang) {
            "ru" -> R.string.lang_ru
            "en" -> R.string.lang_en
            else -> R.string.lang_uz
        },
    )

    private fun scriptLabel(v: String): String = getString(
        when (v) {
            SpeechPrefs.SCRIPT_CYRL -> R.string.script_cyrl
            SpeechPrefs.SCRIPT_MIXED -> R.string.script_mixed
            SpeechPrefs.SCRIPT_LATN2027 -> R.string.script_latn2027
            else -> R.string.script_latn
        },
    )

    private fun micLabel(v: String): String = getString(if (v == SpeechPrefs.MIC_RAW) R.string.mic_raw else R.string.mic_voice)

    private fun hasMicPermission(): Boolean =
        checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQ_MIC) return
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            onMicPressed()
        } else {
            statusView.setText(R.string.status_no_permission)
        }
    }

    /** Boshlang'ich til: telefon tili (uz/ru/en), qolganida "uz". Keyin oxirgi sessiya tili eslab qolinadi. */
    private fun currentLanguage(): String {
        val l = resources.configuration.locales[0].language
        return if (l in setOf("uz", "ru", "en")) l else "uz"
    }
}
