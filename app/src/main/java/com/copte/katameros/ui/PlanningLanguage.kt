package com.copte.katameros.ui

import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.PopupMenu
import com.copte.katameros.Prefs
import com.copte.katameros.R
import com.google.android.material.appbar.MaterialToolbar

/** Choix de la langue d'un planning (Synaxaire ou Difnar), sous le bouton globe de la barre d'outils. */
object PlanningLanguage {

    fun choose(
        activity: AppCompatActivity,
        toolbar: MaterialToolbar,
        codes: List<String>,
        current: String,
        onChosen: (String) -> Unit,
    ) {
        val anchor = toolbar.findViewById<View>(R.id.action_language) ?: toolbar
        PopupMenu(activity, anchor).apply {
            codes.forEachIndexed { i, code ->
                menu.add(0, i, i, activity.getString(label(code))).apply {
                    isCheckable = true
                    isChecked = code == current
                }
            }
            menu.setGroupCheckable(0, true, true)
            setOnMenuItemClickListener { item ->
                val chosen = codes[item.itemId]
                if (chosen != current) onChosen(chosen)
                true
            }
            show()
        }
    }

    private fun label(code: String) = when (code) {
        Prefs.LANG_AR -> R.string.lang_ar
        Prefs.LANG_EN -> R.string.lang_en
        else -> R.string.lang_fr
    }
}
