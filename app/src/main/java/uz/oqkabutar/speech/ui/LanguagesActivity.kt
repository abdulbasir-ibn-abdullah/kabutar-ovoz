// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import uz.oqkabutar.speech.R
import uz.oqkabutar.speech.engine.EngineProvider
import uz.oqkabutar.speech.model.AutoInstaller
import uz.oqkabutar.speech.model.LanguageChoice
import uz.oqkabutar.speech.model.LanguageDownloader
import uz.oqkabutar.speech.model.LanguageNames
import uz.oqkabutar.speech.model.ModelCatalog
import uz.oqkabutar.speech.model.ModelManager
import uz.oqkabutar.speech.model.ModelPack
import uz.oqkabutar.speech.model.PackState
import uz.oqkabutar.speech.model.SpeechPrefs
import java.util.Locale
import kotlin.concurrent.thread

/**
 * The language window: every recognition model of the upstream repository with its state and size. The user
 * downloads, selects and removes them; nothing here is downloaded without a tap.
 */
class LanguagesActivity : Activity() {
    private companion object {
        const val TAG = "KabutarSpeech"
        const val REQ_IMPORT = 2
    }

    /** [pack] is null for the automatic mode. */
    private class Row(val pack: ModelPack?, val title: String, val subtitle: String)

    private lateinit var adapter: ArrayAdapter<Row>
    private lateinit var status: TextView
    private val onChange: () -> Unit = { render() }

    private val locale: Locale get() = resources.configuration.locales[0]

    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(SpeechPrefs.localized(newBase))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_languages)
        SystemInsets.apply(findViewById(R.id.languages_root), includeIme = false)
        actionBar?.setDisplayHomeAsUpEnabled(true)
        setTitle(R.string.settings_models)
        status = findViewById(R.id.languages_status)
        adapter = object : ArrayAdapter<Row>(this, android.R.layout.simple_list_item_2, android.R.id.text1) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val view = convertView ?: layoutInflater.inflate(android.R.layout.simple_list_item_2, parent, false)
                val row = getItem(position)!!
                view.findViewById<TextView>(android.R.id.text1).text = row.title
                view.findViewById<TextView>(android.R.id.text2).text = row.subtitle
                return view
            }
        }
        val list = findViewById<ListView>(R.id.languages_list)
        list.adapter = adapter
        list.setOnItemClickListener { _, _, position, _ -> adapter.getItem(position)?.let { onPack(it.pack) } }
        findViewById<Button>(R.id.languages_cancel).setOnClickListener { LanguageDownloader.cancel() }
        findViewById<Button>(R.id.languages_import).setOnClickListener { pickModelFile() }
    }

    override fun onStart() {
        super.onStart()
        AutoInstaller.screenStarted()
        LanguageDownloader.listeners += onChange
        AutoInstaller.listeners += onChange
        render()
    }

    override fun onStop() {
        super.onStop()
        LanguageDownloader.listeners -= onChange
        AutoInstaller.listeners -= onChange
        AutoInstaller.screenStopped()
    }

    override fun onNavigateUp(): Boolean {
        finish()
        return true
    }

    private fun render() {
        val percent = LanguageDownloader.percent
        val downloading = LanguageDownloader.pack
        findViewById<View>(R.id.languages_progress).visibility = if (percent != null) View.VISIBLE else View.GONE
        if (percent != null && downloading != null) {
            findViewById<TextView>(R.id.languages_progress_text).text =
                if (LanguageDownloader.isWaiting) getString(R.string.languages_waiting, name(downloading))
                else getString(R.string.languages_downloading, name(downloading), percent)
        }
        status.text = LanguageDownloader.problem?.let { getString(R.string.model_failed, it) }
            ?: if (AutoInstaller.isRunning) AutoInstaller.progressText(this) else ""

        val choice = ModelManager.choice(this)
        val rows = ModelCatalog.ALL_PACKS.map { pack ->
            val installed = ModelManager.isInstalled(this, pack)
            val state = PackState.of(pack, installed, choice)
            val mb = pack.downloadMb
            val subtitle = when (state) {
                PackState.SELECTED -> getString(R.string.languages_selected, LanguageNames.of(choice!!.code, locale), mb)
                PackState.AUTOMATIC -> getString(R.string.languages_in_use, mb)
                PackState.DOWNLOADED -> getString(R.string.languages_downloaded, mb)
                PackState.AVAILABLE -> getString(R.string.languages_available, mb)
            }
            state to Row(pack, name(pack), subtitle)
        }.sortedWith(compareBy({ it.first.ordinal }, { it.second.title })).map { it.second }
        adapter.setNotifyOnChange(false)
        adapter.clear()
        adapter.add(Row(null, getString(R.string.languages_auto), getString(R.string.languages_auto_sub)))
        adapter.addAll(rows)
        adapter.notifyDataSetChanged()
    }

    private fun name(pack: ModelPack): String =
        if (pack == ModelCatalog.UZ) getString(R.string.model_uz) else LanguageNames.of(pack, locale)

    private fun onPack(pack: ModelPack?) {
        when {
            pack == null -> {
                select(null)
                Toast.makeText(this, R.string.languages_using_auto, Toast.LENGTH_SHORT).show()
            }
            ModelManager.isInstalled(this, pack) -> showActions(pack)
            else -> confirmDownload(pack)
        }
    }

    private fun showActions(pack: ModelPack) {
        val actions = ArrayList<Pair<String, () -> Unit>>()
        for (code in LanguageChoice.codesFor(pack)) {
            actions += getString(R.string.languages_use, LanguageNames.of(code, locale)) to { select(LanguageChoice(pack.id, code)) }
        }
        // An older installation without the language detection files.
        if (pack in ModelCatalog.PACKS && !ModelManager.hasLid(this)) {
            actions += getString(R.string.languages_missing) to { download(pack) }
        }
        actions += getString(R.string.delete) to { confirmDelete(pack) }
        AlertDialog.Builder(this)
            .setTitle(name(pack))
            .setItems(actions.map { it.first }.toTypedArray()) { _, which -> actions[which].second() }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun select(choice: LanguageChoice?) {
        ModelManager.setChoice(this, choice)
        resetEngine() // frees the models that are no longer needed
        render()
    }

    /** Not on the main thread: it waits while a model is being loaded. */
    private fun resetEngine() {
        thread(name = "speech-reset") { EngineProvider.reset() }
    }

    private fun confirmDownload(pack: ModelPack) {
        if (LanguageDownloader.isRunning) {
            Toast.makeText(this, R.string.languages_busy, Toast.LENGTH_SHORT).show()
            return
        }
        AlertDialog.Builder(this)
            .setMessage(getString(R.string.languages_download_confirm, name(pack), pack.downloadMb))
            .setPositiveButton(R.string.languages_download) { _, _ -> download(pack) }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun download(pack: ModelPack) = LanguageDownloader.start(this, pack)

    private fun confirmDelete(pack: ModelPack) {
        AlertDialog.Builder(this)
            .setMessage(getString(R.string.delete_confirm, name(pack)))
            .setPositiveButton(R.string.delete) { _, _ ->
                ModelManager.delete(this, pack)
                resetEngine()
                render()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun pickModelFile() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
        try {
            startActivityForResult(i, REQ_IMPORT)
        } catch (e: Exception) {
            status.setText(R.string.model_failed_generic)
        }
    }

    @Deprecated("Activity API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (requestCode != REQ_IMPORT || resultCode != RESULT_OK || uri == null) return
        status.setText(R.string.model_importing)
        val app = applicationContext
        thread(name = "speech-import") {
            val r = runCatching { ModelManager.importFrom(app, uri, ModelCatalog.SPEECH_FILES) }
            if (r.isSuccess) EngineProvider.reset()
            runOnUiThread {
                render()
                r.exceptionOrNull()?.let { error ->
                    val code = (error as? ModelManager.ModelException)?.code ?: "error"
                    Log.w(TAG, "model_failed $code", error)
                    status.text = getString(R.string.model_failed, code)
                }
            }
        }
    }
}
