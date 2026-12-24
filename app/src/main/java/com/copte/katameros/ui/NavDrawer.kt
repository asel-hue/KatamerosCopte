package com.copte.katameros.ui

import android.content.Intent
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.GravityCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.drawerlayout.widget.DrawerLayout
import com.copte.katameros.MainActivity
import com.copte.katameros.R
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.navigation.NavigationView
import java.time.LocalDate

/**
 * Menu latéral commun (icône ☰ en haut à gauche) : Lectures du jour, Fêtes et jeûnes, Synaxaire, Difnar.
 * Les lectures restent la base de la pile : depuis les autres parties, on y revient ;
 * entre ces autres parties, l'écran courant est remplacé. Le jour affiché suit d'un écran à l'autre.
 */
object NavDrawer {

    const val EXTRA_DATE = "com.copte.katameros.extra.DATE"

    fun setup(
        activity: AppCompatActivity,
        drawer: DrawerLayout,
        nav: NavigationView,
        toolbar: MaterialToolbar,
        current: Int,
        currentDate: () -> LocalDate,
    ) {
        toolbar.setNavigationIcon(R.drawable.ic_menu)
        toolbar.setNavigationContentDescription(R.string.open_menu)
        toolbar.setNavigationOnClickListener { drawer.openDrawer(GravityCompat.START) }
        nav.setCheckedItem(current)
        // Bord à bord : l'en-tête du menu descend sous la barre d'état.
        nav.getHeaderView(0)?.let { header ->
            val top = header.paddingTop
            ViewCompat.setOnApplyWindowInsetsListener(nav) { _, insets ->
                header.updatePadding(top = top + insets.getInsets(WindowInsetsCompat.Type.statusBars()).top)
                insets
            }
        }

        val back = object : OnBackPressedCallback(false) {
            override fun handleOnBackPressed() = drawer.closeDrawer(GravityCompat.START)
        }
        activity.onBackPressedDispatcher.addCallback(activity, back)
        drawer.addDrawerListener(object : DrawerLayout.SimpleDrawerListener() {
            override fun onDrawerOpened(drawerView: android.view.View) { back.isEnabled = true }
            override fun onDrawerClosed(drawerView: android.view.View) {
                back.isEnabled = false
                nav.setCheckedItem(current)
            }
        })

        nav.setNavigationItemSelectedListener { item ->
            drawer.closeDrawer(GravityCompat.START)
            if (item.itemId == current) return@setNavigationItemSelectedListener true
            if (item.itemId == R.id.nav_sources) { // page d'information : le retour ramène à l'écran courant
                activity.startActivity(Intent(activity, SourcesActivity::class.java))
                return@setNavigationItemSelectedListener false
            }
            val date = currentDate()
            when (item.itemId) {
                R.id.nav_readings -> activity.startActivity(
                    Intent(activity, MainActivity::class.java)
                        .putExtra(EXTRA_DATE, date.toString())
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                )
                R.id.nav_calendar -> activity.startActivity(
                    Intent(activity, CalendarActivity::class.java).putExtra(CalendarActivity.EXTRA_YEAR, date.year)
                )
                R.id.nav_synaxarium, R.id.nav_difnar -> activity.startActivity(
                    Intent(activity, PlanningActivity::class.java)
                        .putExtra(EXTRA_DATE, date.toString())
                        .putExtra(
                            PlanningActivity.EXTRA_KIND,
                            (if (item.itemId == R.id.nav_difnar) PlanningActivity.Kind.DIFNAR else PlanningActivity.Kind.SYNAXARIUM).name,
                        )
                )
                else -> return@setNavigationItemSelectedListener false
            }
            // Pas d'empilement entre les autres parties : le retour ramène toujours aux lectures.
            if (current != R.id.nav_readings) {
                activity.finish()
                @Suppress("DEPRECATION")
                activity.overridePendingTransition(0, 0)
            }
            true
        }
    }

    fun dateFrom(intent: Intent?): LocalDate? =
        intent?.getStringExtra(EXTRA_DATE)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
}
