// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.tts

import android.app.Activity
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.text.InputFilter
import android.text.Spanned
import android.text.util.Linkify
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import uz.oqkabutar.speech.R
import uz.oqkabutar.speech.engine.EngineLease
import uz.oqkabutar.speech.model.AutoInstaller
import uz.oqkabutar.speech.model.ModelCatalog
import uz.oqkabutar.speech.model.ModelManager
import uz.oqkabutar.speech.model.SpeechPrefs
import uz.oqkabutar.speech.tts.TtsSession.Problem
import uz.oqkabutar.speech.tts.TtsSession.State
import uz.oqkabutar.speech.ui.LicencesActivity
import uz.oqkabutar.speech.ui.SystemInsets

/**
 * Type or paste Uzbek text and listen to it. Everything happens on the phone; the network is used only when the user
 * asks to download the voice. Reading stops when the screen is left.
 */
class TtsActivity : Activity() {
    companion object {
        /** Lets a client app open this screen to install the voice (docs/PROTOCOL.md). Nothing else in the intent is read. */
        const val ACTION_VOICE = "uz.oqkabutar.speech.action.VOICE"
        private const val REQ_IMPORT = 1
        private const val MAX_TEXT = 10_000 // keeps the saved screen state well under Android's 1 MB limit
        private val VOICE_MB = (ModelCatalog.VOICE_UZ.download / 1_000_000).toInt()
    }

    private lateinit var status: TextView
    private lateinit var editor: EditText
    private lateinit var playButton: Button
    private lateinit var voiceButton: Button

    private val focus by lazy { AudioFocus(this) { TtsSession.stop() } }
    private var hasFocus = false
    private var voiceDialog: AlertDialog? = null
    private var fresh = false // opened anew, not rotated or returned to
    private val onInstallChange: () -> Unit = { render() }
    private val onSessionChange: () -> Unit = { render() }

    /** Headphones pulled out or Bluetooth lost: do not continue aloud through the loudspeaker. */
    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = TtsSession.stop()
    }

    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(SpeechPrefs.localized(newBase))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_tts)
        SystemInsets.apply(findViewById(R.id.tts_root), includeIme = true)
        setTitle(R.string.tts_title) // the manifest label ignores the in-app language on old Android
        actionBar?.setDisplayHomeAsUpEnabled(true)
        volumeControlStream = AudioManager.STREAM_MUSIC
        status = findViewById(R.id.tts_status)
        editor = findViewById(R.id.tts_text)
        playButton = findViewById(R.id.tts_play)
        voiceButton = findViewById(R.id.tts_voice)
        editor.filters = arrayOf(lengthLimit())
        playButton.setOnClickListener { onPlayPressed() }
        voiceButton.setOnClickListener { if (voiceIsComing()) AutoInstaller.cancel() else showVoiceDialog() }
        findViewById<Button>(R.id.tts_paste).setOnClickListener { paste() }
        findViewById<Button>(R.id.tts_clear).setOnClickListener { editor.setText("") }
        fresh = savedInstanceState == null
    }

    /** The missing voice is being downloaded by itself ([AutoInstaller]); the Voice button cancels that. */
    private fun voiceIsComing() = AutoInstaller.bringsVoice && !ModelManager.hasVoice(this)

    override fun onStart() {
        super.onStart()
        AutoInstaller.screenStarted()
        TtsSession.attach(onSessionChange)
        val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(noisyReceiver, filter, RECEIVER_NOT_EXPORTED) else registerReceiver(noisyReceiver, filter)
        openedOrReturned()
    }

    /** singleTop: the client asked again while this screen was on top. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        fresh = true
        openedOrReturned()
    }

    private fun openedOrReturned() {
        val opened = fresh
        fresh = false
        val fromClient = intent?.action == ACTION_VOICE
        // Any app can send this action, so it does not count as a new session: a recent cancel stays, the dialog opens.
        AutoInstaller.opened(this, fresh = false, onInstallChange, mayStart = fromClient && TtsSession.state == State.Idle, voiceFirst = true)
        render()
        // The voice does not come by itself (deleted or cancelled earlier), but the client's user asks for it now.
        if (opened && fromClient && !ModelManager.hasVoice(this) && !voiceIsComing()) showVoiceDialog()
    }

    override fun onStop() {
        super.onStop()
        AutoInstaller.left(onInstallChange)
        AutoInstaller.screenStopped()
        unregisterReceiver(noisyReceiver)
        TtsSession.detach(onSessionChange)
        dropFocus()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        TtsSession.onTrimMemory(level)
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) TtsSession.closed()
    }

    override fun onNavigateUp(): Boolean {
        finish()
        return true
    }

    private fun onPlayPressed() {
        when (TtsSession.state) {
            State.Preparing, State.Speaking -> TtsSession.stop()
            State.Idle -> play()
            else -> Unit
        }
    }

    private fun play() {
        if (!ModelManager.hasVoice(this)) {
            showVoiceDialog()
            return
        }
        if (EngineLease.isHeld) { // the microphone (keyboard, client app) would hear the voice
            toast(getString(R.string.tts_recording))
            return
        }
        val sentences = TtsText.chunks(editor.text.toString())
        if (sentences.isEmpty()) {
            toast(getString(R.string.tts_nothing))
            return
        }
        TtsRules.playIfGranted(
            focus.request(),
            play = {
                hasFocus = true
                TtsSession.speak(this, sentences)
            },
            refused = { toast(getString(R.string.tts_audio_busy)) },
        )
    }

    private fun dropFocus() {
        if (!hasFocus) return
        hasFocus = false
        focus.drop()
    }

    private fun render() {
        val state = TtsSession.state
        val speaking = state == State.Preparing || state == State.Speaking
        if (!speaking) dropFocus()
        playButton.setText(if (speaking) R.string.tts_stop else R.string.tts_play)
        playButton.isEnabled = TtsNative.available && (speaking || state == State.Idle) && !voiceIsComing()
        voiceButton.setText(if (voiceIsComing()) R.string.cancel else R.string.tts_voice)
        voiceButton.isEnabled = TtsNative.available && state == State.Idle
        status.text = when (state) {
            is State.Downloading -> getString(R.string.tts_downloading, state.percent)
            State.Importing -> getString(R.string.tts_importing)
            State.Preparing -> getString(R.string.tts_preparing)
            State.Speaking -> getString(R.string.tts_speaking)
            State.Idle -> idleText()
        }
    }

    private fun idleText(): String {
        if (!TtsNative.available) return getString(R.string.tts_unavailable)
        if (voiceIsComing()) return AutoInstaller.progressText(this)
        return when (val problem = TtsSession.problem) {
            is Problem.Install -> getString(R.string.tts_install_failed, reason(problem.code))
            is Problem.Speech -> when (problem.code) {
                "voice_damaged" -> getString(R.string.tts_voice_damaged)
                "voice_not_loaded" -> getString(R.string.tts_voice_not_loaded)
                else -> getString(R.string.tts_failed, problem.code)
            }
            null -> when {
                ModelManager.hasVoice(this) -> getString(R.string.tts_ready)
                AutoInstaller.problem != null -> getString(R.string.tts_install_failed, reason(AutoInstaller.problem.orEmpty()))
                else -> getString(R.string.tts_no_voice, VOICE_MB)
            }
        }
    }

    private fun reason(code: String): String = when (code) {
        "network" -> getString(R.string.tts_no_network)
        "interrupted" -> getString(R.string.tts_interrupted)
        "no_space" -> getString(R.string.tts_no_space)
        "unknown_file", "too_big" -> getString(R.string.tts_unknown_file)
        else -> code
    }

    private fun showVoiceDialog() {
        if (!TtsNative.available || TtsSession.state != State.Idle) return
        val builder = AlertDialog.Builder(this).setTitle(R.string.tts_voice_title).setNegativeButton(R.string.cancel, null)
            .setNeutralButton(R.string.licences_title) { _, _ -> startActivity(Intent(this, LicencesActivity::class.java)) }
            .setView(creditView())
        if (ModelManager.hasVoice(this)) {
            builder.setPositiveButton(R.string.tts_delete) { _, _ -> TtsSession.deleteVoice(this) }
        } else {
            val items = arrayOf(getString(R.string.tts_download, VOICE_MB), getString(R.string.tts_from_file))
            builder.setItems(items) { _, which -> if (which == 0) TtsSession.download(this) else pickFile() }
        }
        voiceDialog?.dismiss() // asked again while it is open
        voiceDialog = builder.show()
    }

    /** Who made the voice, with working links (required by CC BY 4.0). */
    private fun creditView() = TextView(this).apply {
        val side = (24 * resources.displayMetrics.density).toInt()
        setPadding(side, side / 3, side, 0)
        setText(R.string.tts_credit)
        Linkify.addLinks(this, Linkify.WEB_URLS) // also makes the links tappable
    }

    private fun pickFile() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQ_IMPORT)
        } catch (e: android.content.ActivityNotFoundException) {
            toast(getString(R.string.model_failed_generic))
        }
    }

    @Deprecated("Activity API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        val uri = data?.data
        if (requestCode == REQ_IMPORT && resultCode == RESULT_OK && uri != null) TtsSession.importFrom(this, uri)
    }

    private fun paste() {
        val clip = (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip
        val text = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString() ?: return
        val from = minOf(editor.selectionStart, editor.selectionEnd).coerceAtLeast(0)
        val to = maxOf(editor.selectionStart, editor.selectionEnd).coerceAtLeast(0)
        editor.text.replace(from, to, text)
    }

    private fun lengthLimit() = object : InputFilter.LengthFilter(MAX_TEXT) {
        override fun filter(src: CharSequence, start: Int, end: Int, dest: Spanned, dstart: Int, dend: Int): CharSequence? {
            val kept = super.filter(src, start, end, dest, dstart, dend)
            if (kept != null) toast(getString(R.string.tts_too_long, MAX_TEXT))
            return kept
        }
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()
}
