// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.ime

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.ContextThemeWrapper
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.TextView
import uz.oqkabutar.speech.MainActivity
import uz.oqkabutar.speech.R
import uz.oqkabutar.speech.engine.EngineLease
import uz.oqkabutar.speech.engine.TinyAsrNative
import uz.oqkabutar.speech.live.LiveEvent
import uz.oqkabutar.speech.model.ModelManager
import uz.oqkabutar.speech.model.SpeechPrefs
import uz.oqkabutar.speech.ui.SystemInsets

/**
 * Tizim ovozli klaviaturasi: harf terish yo'q — gapirilgan matn ilovadagi kursor joyiga yoziladi, harf terish uchun
 * "Klaviatura" tugmasi foydalanuvchining oldingi klaviaturasiga qaytaradi.
 *
 * Maxfiylik: parol maydonida yozilmaydi; klaviatura yashirilsa, ekran o'chsa yoki maydon almashsa yozish darhol
 * to'xtaydi; tanilgan matn logga yozilmaydi va hech qayerda saqlanmaydi.
 */
class VoiceIme : InputMethodService(), VoiceSession.Listener {
    private val main = Handler(Looper.getMainLooper())
    private var root: View? = null
    private lateinit var status: TextView
    private lateinit var actionButton: Button
    private lateinit var langButton: Button
    private lateinit var scriptButton: Button
    private lateinit var micButton: Button
    private lateinit var enterButton: Button

    private var session: VoiceSession? = null
    private var editor: ConnectionEditor? = null
    private var composer: ImeComposer? = null
    private var stopping = false
    private var listeningLang = ""
    private var listeningAuto = false
    private var speech = SpeechActivity()
    private lateinit var ui: Context // tanlangan interfeys tilidagi resurslar
    private var viewLang = ""

    private val silence = Runnable {
        val s = session ?: return@Runnable
        if (stopping) return@Runnable
        beginStopping()
        s.stop(R.string.ime_status_silence)
    }

    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) = dropSession()
    }

    private val repeatDelete = object : Runnable {
        override fun run() {
            backspace()
            main.postDelayed(this, REPEAT_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        registerReceiver(screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF))
    }

    override fun onDestroy() {
        dropSession()
        unregisterReceiver(screenOff)
        super.onDestroy()
    }

    @SuppressLint("InflateParams", "ClickableViewAccessibility")
    override fun onCreateInputView(): View {
        ui = SpeechPrefs.localized(this)
        viewLang = SpeechPrefs.uiLang(this)
        val v = View.inflate(ContextThemeWrapper(ui, R.style.AppTheme), R.layout.ime_voice, null)
        SystemInsets.apply(v, includeIme = false) // the keyboard itself is the IME inset
        status = v.findViewById(R.id.ime_status)
        actionButton = v.findViewById(R.id.ime_action)
        langButton = v.findViewById(R.id.ime_lang)
        scriptButton = v.findViewById(R.id.ime_script)
        micButton = v.findViewById(R.id.ime_mic)
        enterButton = v.findViewById(R.id.ime_enter)
        micButton.setOnClickListener { onMic() }
        langButton.setOnClickListener { onLang() }
        scriptButton.setOnClickListener { onScript() }
        enterButton.setOnClickListener { onEnter() }
        v.findViewById<Button>(R.id.ime_keyboard).setOnClickListener { switchToKeyboard() }
        v.findViewById<Button>(R.id.ime_space).setOnClickListener { onSpace() }
        v.findViewById<Button>(R.id.ime_backspace).apply {
            setOnClickListener { backspace() } // maxsus imkoniyatlar (TalkBack) uchun
            setOnTouchListener { view, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        view.isPressed = true
                        backspace()
                        main.postDelayed(repeatDelete, REPEAT_START_MS)
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        view.isPressed = false
                        main.removeCallbacks(repeatDelete)
                    }
                }
                true
            }
        }
        root = v
        v.keepScreenOn = session != null
        showIdle()
        return v
    }

    /** To'liq ekranli tahrir rejimi kerak emas — matn ilovaning o'zida ko'rinib tursin. */
    override fun onEvaluateFullscreenMode(): Boolean = false

    // ---------------- Maydon va oyna hayoti ----------------

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        dropSession()
        super.onStartInput(attribute, restarting)
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        // Ilovada interfeys tili o'zgargan bo'lsa klaviatura qayta chiziladi.
        if (root != null && SpeechPrefs.uiLang(this) != viewLang) setInputView(onCreateInputView()) else showIdle()
    }

    override fun onFinishInput() {
        dropSession()
        super.onFinishInput()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        dropSession()
        super.onFinishInputView(finishingInput)
    }

    override fun onWindowHidden() {
        dropSession()
        super.onWindowHidden()
    }

    override fun onUpdateSelection(
        oldSelStart: Int,
        oldSelEnd: Int,
        newSelStart: Int,
        newSelEnd: Int,
        candidatesStart: Int,
        candidatesEnd: Int,
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        // Ilovaning o'z "Yuborish" tugmasi maydonni tozaladi: mikrofon yoqiq qolmasin.
        if (composer?.clearedByApp(newSelStart, newSelEnd) == true) {
            dropSession()
            return
        }
        composer?.onSelectionUpdate(newSelStart, newSelEnd, candidatesStart, candidatesEnd)
    }

    /** Yozishni darhol to'xtatadi; ko'ringan matn o'z maydonida qoladi, yangisi yozilmaydi. */
    private fun dropSession() {
        main.removeCallbacks(repeatDelete)
        if (session == null) return
        session?.cancel()
        composer?.end()
        clearSession()
        showIdle()
    }

    private fun clearSession() {
        main.removeCallbacks(silence)
        root?.keepScreenOn = false
        session = null
        composer = null
        editor = null
        stopping = false
    }

    // ---------------- Yozish ----------------

    private fun onMic() {
        session?.let {
            if (!stopping) {
                beginStopping()
                it.stop()
            }
            return
        }
        val info = currentInputEditorInfo ?: return
        if (InputFields.isPassword(info.inputType) || !modelReady()) {
            showIdle()
            return
        }
        if (!hasMicPermission()) {
            openSetup()
            return
        }
        val ic = currentInputConnection ?: return
        val lease = EngineLease.tryAcquire()
        if (lease == null) {
            status.setText(R.string.ime_status_busy)
            return
        }
        val s = VoiceSession(this, lease, this)
        val e = ConnectionEditor(ic)
        session = s
        editor = e
        // TYPE_NULL maydon composing'ni bilmaydi — faqat yakuniy matn yoziladi.
        composer = ImeComposer(e, partials = info.inputType != InputType.TYPE_NULL)
        listeningLang = ""
        speech = SpeechActivity()
        if (!s.start(lang())) {
            clearSession()
            showIdle()
            status.setText(R.string.ime_status_mic_error)
            return
        }
        micButton.setText(R.string.ime_mic_stop)
        status.setText(R.string.ime_status_preparing) // model yuklanguncha
        root?.keepScreenOn = true
    }

    private fun beginStopping() {
        stopping = true
        main.removeCallbacks(silence)
        micButton.isEnabled = false
        status.setText(R.string.ime_status_finishing)
    }

    private fun restartSilenceTimer() {
        main.removeCallbacks(silence)
        if (!stopping) main.postDelayed(silence, SILENCE_MS)
    }

    override fun onStarted(session: VoiceSession, lang: String, auto: Boolean) {
        if (session !== this.session) return
        listeningLang = lang
        listeningAuto = auto
        showListening()
        restartSilenceTimer()
    }

    override fun onEvent(session: VoiceSession, event: LiveEvent) {
        if (session !== this.session) return
        val c = composer ?: return
        if (speech.isSpeech(event)) restartSilenceTimer()
        when (event) {
            is LiveEvent.Partial -> editor?.batch { c.partial(event.segment, event.text) }
            is LiveEvent.Commit -> editor?.batch { c.commit(event.segment, event.text) }
            is LiveEvent.LanguageChanged -> {
                listeningLang = event.lang
                listeningAuto = lang() == VoiceChoices.AUTO
                showListening()
            }
            is LiveEvent.PackMissing -> status.text = ui.getString(R.string.ime_status_pack_missing, langLabel(event.lang))
        }
    }

    override fun onEnded(session: VoiceSession, message: Int) {
        if (session !== this.session) return
        composer?.end()
        clearSession()
        showIdle()
        if (message != 0) status.setText(message)
    }

    // ---------------- Tugmalar ----------------

    private fun onLang() {
        // A language fixed in the language window is changed there, not by cycling.
        if (ModelManager.choice(this) != null) {
            openModels()
            return
        }
        val next = VoiceChoices.nextLang(lang())
        prefs().edit().putString(KEY_LANG, next).apply()
        langButton.text = langLabel(next)
        session?.reconfigure(next, SpeechPrefs.uzScript(this))
    }

    private fun onScript() {
        val next = VoiceChoices.nextScript(SpeechPrefs.uzScript(this))
        SpeechPrefs.setUzScript(this, next)
        scriptButton.text = scriptLabel(next)
        session?.reconfigure(lang(), next)
    }

    private fun backspace() {
        val ic = currentInputConnection ?: return
        composer?.beforeDelete()
        if (ic.getSelectedText(0).isNullOrEmpty()) sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL) else ic.commitText("", 1)
    }

    private fun onSpace() {
        composer?.detach()
        currentInputConnection?.commitText(" ", 1)
    }

    private fun onEnter() {
        val info = currentInputEditorInfo ?: return
        val ic = currentInputConnection ?: return
        composer?.detach()
        when (val key = InputFields.enterKey(info.imeOptions, info.actionLabel, info.actionId)) {
            is EnterKey.Newline -> sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
            is EnterKey.Action -> {
                dropSession() // "Yuborish"dan keyin qolgan so'zlar keyingi xabarga tushmasin
                ic.performEditorAction(key.id)
            }
        }
    }

    /** Harf terish uchun oldingi klaviaturaga qaytish; bo'lmasa — tizim tanlov oynasi. */
    private fun switchToKeyboard() {
        dropSession() // composing matn avval yakunlanadi
        val imm = getSystemService(InputMethodManager::class.java)
        val switched = if (Build.VERSION.SDK_INT >= 28) {
            switchToPreviousInputMethod()
        } else {
            @Suppress("DEPRECATION")
            imm.switchToLastInputMethod(window?.window?.attributes?.token)
        }
        if (!switched) imm.showInputMethodPicker()
    }

    private fun openSetup() {
        startActivity(
            Intent(this, VoiceSetupActivity::class.java)
                .putExtra(VoiceSetupActivity.EXTRA_REQUEST_MIC, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        )
    }

    private fun openModels() {
        startActivity(
            Intent(this, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_OPEN_MODELS, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        )
    }

    // ---------------- Ko'rinish ----------------

    private fun showIdle() {
        if (root == null) return
        val info = currentInputEditorInfo
        val password = info != null && InputFields.isPassword(info.inputType)
        micButton.setText(R.string.ime_mic_start)
        micButton.isEnabled = !password
        actionButton.visibility = View.GONE
        langButton.text = ModelManager.choice(this)?.code?.uppercase() ?: langLabel(lang())
        scriptButton.text = scriptLabel(SpeechPrefs.uzScript(this))
        enterButton.text = enterLabel(info)
        when {
            password -> status.setText(R.string.ime_status_password)
            !TinyAsrNative.available -> status.setText(R.string.ime_status_no_engine)
            !modelReady() -> offer(R.string.ime_status_no_model, R.string.ime_open_models) { openModels() }
            !hasMicPermission() -> offer(R.string.ime_status_no_permission, R.string.ime_allow_mic) { openSetup() }
            else -> status.setText(R.string.ime_status_ready)
        }
    }

    private fun offer(message: Int, button: Int, onClick: () -> Unit) {
        status.setText(message)
        actionButton.setText(button)
        actionButton.visibility = View.VISIBLE
        actionButton.setOnClickListener { onClick() }
    }

    private fun showListening() {
        if (stopping || listeningLang.isEmpty()) return
        val res = if (listeningAuto) R.string.ime_status_listening_auto else R.string.ime_status_listening_lang
        status.text = ui.getString(res, langLabel(listeningLang))
    }

    private fun enterLabel(info: EditorInfo?): CharSequence {
        val key = info?.let { InputFields.enterKey(it.imeOptions, it.actionLabel, it.actionId) }
        if (key !is EnterKey.Action) return "⏎"
        info.actionLabel?.let { return it }
        return ui.getString(
            when (key.id) {
                EditorInfo.IME_ACTION_GO -> R.string.ime_enter_go
                EditorInfo.IME_ACTION_SEARCH -> R.string.ime_enter_search
                EditorInfo.IME_ACTION_SEND -> R.string.ime_enter_send
                EditorInfo.IME_ACTION_NEXT -> R.string.ime_enter_next
                EditorInfo.IME_ACTION_PREVIOUS -> R.string.ime_enter_previous
                else -> R.string.ime_enter_done
            },
        )
    }

    private fun langLabel(lang: String): String = when (lang) {
        VoiceChoices.AUTO -> ui.getString(R.string.ime_lang_auto)
        else -> lang.uppercase()
    }

    private fun scriptLabel(script: String): String = ui.getString(
        when (script) {
            SpeechPrefs.SCRIPT_CYRL -> R.string.ime_script_cyrl
            SpeechPrefs.SCRIPT_MIXED -> R.string.ime_script_mixed
            SpeechPrefs.SCRIPT_LATN2027 -> R.string.ime_script_latn2027
            else -> R.string.ime_script_latn
        },
    )

    private fun modelReady(): Boolean = TinyAsrNative.available && ModelManager.appReady(this)

    private fun hasMicPermission(): Boolean =
        checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun prefs() = getSharedPreferences("voice_ime", Context.MODE_PRIVATE)

    private fun lang(): String =
        prefs().getString(KEY_LANG, null)?.takeIf { it in VoiceChoices.LANGS } ?: VoiceChoices.AUTO

    private companion object {
        const val KEY_LANG = "lang"
        const val REPEAT_START_MS = 400L
        const val REPEAT_MS = 50L
        const val SILENCE_MS = 60_000L
    }
}
