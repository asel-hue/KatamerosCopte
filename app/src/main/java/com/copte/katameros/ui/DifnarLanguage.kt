package com.copte.katameros.ui

import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.PopupMenu
import com.copte.katameros.Prefs
import com.copte.katameros.R
import com.copte.katameros.liturgy.Difnar
import com.google.android.material.appbar.MaterialToolbar

/** Choix de la langue du Difnar (français ou arabe), sous le bouton globe de la barre d'outils. */
object DifnarLanguage {

    fun choose(activity: AppCompatActivity, toolbar: MaterialToolbar, prefs: Prefs, onChanged: () -> Unit) {
        val anchor = toolbar.findViewById<View>(R.id.action_language) ?: toolbar
        val current = prefs.difnarLanguage
        val codes = Difnar.LANGUAGES
        PopupMenu(activity, anchor).apply {
            codes.forEachIndexed { i, code ->
                menu.add(0, i, i, activity.getString(if (code == Prefs.LANG_AR) R.string.lang_ar else R.string.lang_fr)).apply {
                    isCheckable = true
                    isChecked = code == current
                }
            }
            menu.setGroupCheckable(0, true, true)
            setOnMenuItemClickListener { item ->
                val chosen = codes[item.itemId]
                if (chosen != current) {
                    prefs.difnarLanguage = chosen
                    onChanged()
                }
                true
            }
            show()
        }
    }
}
