package com.copte.katameros.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import androidx.activity.enableEdgeToEdge
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.copte.katameros.R
import com.copte.katameros.databinding.ActivitySourcesBinding
import com.copte.katameros.databinding.ItemSourceBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/** Sources des textes et licences (attributions obligatoires : CC-BY, MIT, OFL). Détail dans docs/SOURCES.md. */
class SourcesActivity : AppCompatActivity() {

    /** @param license fichier de `assets/licenses`, affiché dans une boîte de dialogue. */
    private class Source(@param:StringRes val title: Int, @param:StringRes val text: Int, val url: String?, val license: String?)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val binding = ActivitySourcesBinding.inflate(layoutInflater)
        setContentView(binding.root)
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.updatePadding(left = bars.left, top = bars.top, right = bars.right, bottom = bars.bottom)
            insets
        }
        binding.toolbar.setNavigationOnClickListener { finish() }

        SOURCES.forEach { source ->
            val item = ItemSourceBinding.inflate(layoutInflater, binding.list, true)
            item.title.setText(source.title)
            item.text.setText(source.text)
            item.link.visibility = if (source.url == null) View.GONE else View.VISIBLE
            item.link.setOnClickListener { source.url?.let(::open) }
            item.license.visibility = if (source.license == null) View.GONE else View.VISIBLE
            item.license.setOnClickListener { source.license?.let { showLicense(source.title, it) } }
        }
    }

    private fun open(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: ActivityNotFoundException) {
            // Aucun navigateur : l'adresse reste lisible.
            MaterialAlertDialogBuilder(this).setMessage(url).setPositiveButton(android.R.string.ok, null).show()
        }
    }

    private fun showLicense(@StringRes title: Int, file: String) {
        val text = assets.open("licenses/$file").bufferedReader().use { it.readText() }
        MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setMessage(text)
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private companion object {
        val SOURCES = listOf(
            Source(R.string.source_readings_title, R.string.source_readings, "https://github.com/pierresaid/katameros-api", "MIT-katameros-api.txt"),
            Source(R.string.source_bibles_title, R.string.source_bibles, null, null),
            Source(R.string.source_coptic_title, R.string.source_coptic, "https://github.com/CopticScriptorium/corpora", "CC-BY-CopticScriptorium.txt"),
            Source(R.string.source_difnar_title, R.string.source_difnar, null, null),
            Source(R.string.source_font_title, R.string.source_font, "https://github.com/notofonts/coptic", "OFL-NotoSansCoptic.txt"),
            Source(R.string.source_app_title, R.string.source_app, null, "PolyForm-Noncommercial.txt"),
        )
    }
}
