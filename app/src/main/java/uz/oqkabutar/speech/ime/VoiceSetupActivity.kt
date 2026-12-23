// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.ime

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.TextView
import uz.oqkabutar.speech.MainActivity
import uz.oqkabutar.speech.R
import uz.oqkabutar.speech.model.ModelManager
import uz.oqkabutar.speech.model.SpeechPrefs

/**
 * Ovozli klaviaturani yoqish yo'riqnomasi: tizimda yoqish, tanlash, mikrofon ruxsati (klaviatura ichida so'ralmaydi)
 * va til modeli. Tizim sozlamalari ham shu oynani ochadi (method.xml `settingsActivity`).
 */
class VoiceSetupActivity : Activity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(SpeechPrefs.localized(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_voice_setup)
        setTitle(R.string.ime_setup_title)
        findViewById<Button>(R.id.setup_enable).setOnClickListener {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        }
        findViewById<Button>(R.id.setup_select).setOnClickListener {
            getSystemService(InputMethodManager::class.java).showInputMethodPicker()
        }
        findViewById<Button>(R.id.setup_mic).setOnClickListener { requestMic() }
        findViewById<Button>(R.id.setup_model).setOnClickListener {
            startActivity(
                Intent(this, MainActivity::class.java)
                    .putExtra(MainActivity.EXTRA_OPEN_MODELS, true)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),
            )
        }
        if (savedInstanceState == null && intent.getBooleanExtra(EXTRA_REQUEST_MIC, false) && !hasMic()) requestMic()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    /** Klaviatura tanlash oynasi yopilganda onResume chaqirilmaydi. */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) refresh()
    }

    private fun refresh() {
        val imm = getSystemService(InputMethodManager::class.java)
        val enabled = imm.enabledInputMethodList.any { it.packageName == packageName }
        val selected = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
            ?.startsWith("$packageName/") == true
        step(R.id.setup_enable_state, enabled)
        step(R.id.setup_select_state, selected)
        step(R.id.setup_mic_state, hasMic())
        step(R.id.setup_model_state, ModelManager.installedPack(this) != null)
    }

    private fun step(id: Int, done: Boolean) {
        findViewById<TextView>(id).setText(if (done) R.string.ime_step_done else R.string.ime_step_todo)
    }

    private fun hasMic(): Boolean = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun requestMic() {
        if (!hasMic()) requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_MIC)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQ_MIC) return
        // Tizim endi so'ramaydigan bo'lsa (ikki marta rad etilgan) — ilova sozlamalari ochiladi.
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_DENIED &&
            !shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)
        ) {
            startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)),
            )
        }
        refresh()
    }

    companion object {
        const val EXTRA_REQUEST_MIC = "request_mic"
        private const val REQ_MIC = 1
    }
}
