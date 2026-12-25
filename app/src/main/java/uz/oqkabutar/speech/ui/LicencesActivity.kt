// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 kabutar-ovoz contributors
package uz.oqkabutar.speech.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.ListView
import uz.oqkabutar.speech.R
import uz.oqkabutar.speech.model.AutoInstaller
import uz.oqkabutar.speech.model.SpeechPrefs

/** Lists the licence and attribution texts in `assets/licenses/`; the same screen then shows the chosen one. */
class LicencesActivity : Activity() {
    private companion object {
        const val DIR = "licenses"
        const val EXTRA_FILE = "file"
    }

    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(SpeechPrefs.localized(newBase))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_licences)
        SystemInsets.apply(findViewById(R.id.licences_root), includeIme = false)
        actionBar?.setDisplayHomeAsUpEnabled(true)
        val list = findViewById<ListView>(R.id.licences_list)
        val files = LicenceText.sorted(assets.list(DIR).orEmpty().toList())
        val file = intent.getStringExtra(EXTRA_FILE)?.takeIf { it in files }
        if (file == null) showFiles(list, files) else showText(list, file)
    }

    private fun showFiles(list: ListView, files: List<String>) {
        setTitle(R.string.licences_title)
        list.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, files.map(LicenceText::title))
        list.setOnItemClickListener { _, _, position, _ ->
            startActivity(Intent(this, LicencesActivity::class.java).putExtra(EXTRA_FILE, files[position]))
        }
    }

    private fun showText(list: ListView, file: String) {
        title = LicenceText.title(file)
        val text = assets.open("$DIR/$file").bufferedReader().use { it.readText() }
        list.divider = null
        list.adapter = object : ArrayAdapter<String>(this, R.layout.item_licence_text, LicenceText.blocks(text)) {
            override fun areAllItemsEnabled() = false
            override fun isEnabled(position: Int) = false // text, not buttons
        }
    }

    override fun onStart() {
        super.onStart()
        AutoInstaller.screenStarted()
    }

    override fun onStop() {
        super.onStop()
        AutoInstaller.screenStopped()
    }

    override fun onNavigateUp(): Boolean {
        finish()
        return true
    }
}
