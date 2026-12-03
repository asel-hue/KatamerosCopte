package com.copte.katameros.ui

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.text.HtmlCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.drawerlayout.widget.DrawerLayout
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.copte.calendar.CopticCalendar
import com.copte.katameros.CopticText
import com.copte.katameros.Prefs
import com.copte.katameros.R
import com.copte.katameros.data.ContentStore
import com.copte.katameros.databinding.ActivityDifnarBinding
import com.copte.katameros.databinding.ItemDifnarTextBinding
import com.copte.katameros.databinding.ItemSubheaderBinding
import com.copte.katameros.liturgy.Difnar
import com.google.android.material.datepicker.MaterialDatePicker
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.concurrent.Executors

/**
 * Difnar d'un jour copte, ouvert depuis le planning du Difnar (PlanningActivity) :
 * tropaires (modes Adam et Watos) chantés à la Tasbeha après le Synaxaire.
 * Même en-tête que les lectures (flèches, toucher sur la date pour le calendrier) ; le bouton globe
 * choisit la langue de la traduction (français ou arabe), le début copte reste affiché.
 */
class DifnarActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDifnarBinding
    private lateinit var prefs: Prefs
    private var date: LocalDate = LocalDate.now()
    private var shownSettings: String? = null
    private val executor = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var generation = 0
    private val headerAdapter = DayHeaderAdapter(
        onPrevious = { show(date.minusDays(1)) },
        onNext = { show(date.plusDays(1)) },
        onPickDate = { pickDate() },
    )
    private val hymnAdapter = HymnAdapter()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        binding = ActivityDifnarBinding.inflate(layoutInflater)
        setContentView(binding.root)
        ViewCompat.setOnApplyWindowInsetsListener(binding.drawer) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            binding.content.updatePadding(left = bars.left, top = bars.top, right = bars.right)
            binding.list.updatePadding(bottom = bars.bottom + resources.getDimensionPixelSize(R.dimen.list_bottom_padding))
            insets
        }
        // Écran de détail : flèche de retour vers le planning, pas de menu latéral.
        binding.drawer.setDrawerLockMode(DrawerLayout.LOCK_MODE_LOCKED_CLOSED)
        binding.toolbar.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material)
        binding.toolbar.setNavigationContentDescription(androidx.appcompat.R.string.abc_action_bar_up_description)
        binding.toolbar.setNavigationOnClickListener { finish() }
        binding.list.layoutManager = LinearLayoutManager(this)
        binding.list.adapter = ConcatAdapter(headerAdapter, hymnAdapter)
        binding.toolbar.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.action_language -> DifnarLanguage.choose(this, binding.toolbar, prefs) { refreshIfChanged() }
                R.id.action_today -> show(LocalDate.now())
                R.id.action_expand_all -> hymnAdapter.setAllExpanded(true)
                R.id.action_collapse_all -> hymnAdapter.setAllExpanded(false)
                R.id.action_settings -> startActivity(Intent(this, SettingsActivity::class.java))
                else -> return@setOnMenuItemClickListener false
            }
            true
        }
        date = savedInstanceState?.getString(STATE_DATE)?.let(LocalDate::parse) ?: NavDrawer.dateFrom(intent) ?: LocalDate.now()
    }

    override fun onResume() {
        super.onResume()
        refreshIfChanged()
    }

    /** Réaffiche si la langue du Difnar, la taille du texte ou le contenu ont changé (ou au premier affichage). */
    private fun refreshIfChanged() {
        val settings = "${prefs.difnarLanguage}|${prefs.fontSize}|${ContentStore.source}"
        if (settings != shownSettings) {
            shownSettings = settings
            show(date, keepFold = true)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_DATE, date.toString())
    }

    override fun onDestroy() {
        super.onDestroy()
        executor.shutdownNow()
    }

    private fun pickDate() {
        val millis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val picker = MaterialDatePicker.Builder.datePicker()
            .setTitleText(R.string.choose_date)
            .setSelection(millis)
            .build()
        picker.addOnPositiveButtonClickListener { selection ->
            show(Instant.ofEpochMilli(selection).atZone(ZoneOffset.UTC).toLocalDate())
        }
        picker.show(supportFragmentManager, "date")
    }

    /** Affiche le Difnar de [newDate]. [keepFold] : même jour (changement de langue), replis conservés. */
    private fun show(newDate: LocalDate, keepFold: Boolean = false) {
        if (!keepFold || newDate != date) hymnAdapter.open.clear()
        date = newDate
        val token = ++generation
        val lang = prefs.difnarLanguage
        val coptic = CopticCalendar.fromGregorian(newDate)
        updateHeader(newDate, null)
        binding.progress.visibility = View.VISIBLE
        binding.error.visibility = View.GONE
        executor.execute {
            val result = runCatching { ContentStore.difnar().day(coptic.month.number, coptic.day) }
            main.post {
                if (token != generation || isDestroyed) return@post
                binding.progress.visibility = View.GONE
                val day = result.onFailure { Log.e(TAG, "Difnar du $newDate", it) }.getOrNull()
                updateHeader(newDate, day?.title(lang))
                hymnAdapter.submit(day?.hymns.orEmpty(), lang)
                binding.error.visibility = if (day == null) View.VISIBLE else View.GONE
                if (!keepFold) binding.list.scrollToPosition(0)
            }
        }
    }

    private fun updateHeader(day: LocalDate, title: String?) {
        val coptic = CopticCalendar.fromGregorian(day)
        val months = resources.getStringArray(R.array.coptic_months)
        headerAdapter.update(
            DayHeaderAdapter.Header(
                copticDate = getString(R.string.coptic_date, coptic.day, months[coptic.month.number - 1], coptic.year),
                gregorianDate = day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(resources.configuration.locales[0])),
                feast = title,
                season = null,
            )
        )
    }

    /** Tropaires : titre centré repliable (replié par défaut), puis le début copte et la traduction. */
    private inner class HymnAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        val open = mutableSetOf<Int>()
        private var hymns: List<Difnar.Hymn> = emptyList()
        private var lang = Prefs.LANG_FR
        /** Lignes visibles : (rang du tropaire, vrai pour le texte, faux pour le titre). */
        private var rows: List<Pair<Int, Boolean>> = emptyList()

        fun submit(list: List<Difnar.Hymn>, language: String) {
            hymns = list
            lang = language
            refresh()
        }

        fun setAllExpanded(expanded: Boolean) {
            open.clear()
            if (expanded) open.addAll(hymns.indices)
            refresh()
        }

        private fun refresh() {
            rows = hymns.indices.flatMap { i -> if (i in open) listOf(i to false, i to true) else listOf(i to false) }
            @Suppress("NotifyDataSetChanged")
            notifyDataSetChanged()
        }

        override fun getItemCount() = rows.size
        override fun getItemViewType(position: Int) = if (rows[position].second) 1 else 0

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            val b = if (viewType == 0) ItemSubheaderBinding.inflate(inflater, parent, false)
            else ItemDifnarTextBinding.inflate(inflater, parent, false)
            return object : RecyclerView.ViewHolder(b.root) {}.also { it.itemView.tag = b }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val (index, isText) = rows[position]
            val hymn = hymns[index]
            val rtl = lang == Prefs.LANG_AR
            val size = prefs.fontSize
            if (!isText) {
                val b = holder.itemView.tag as ItemSubheaderBinding
                b.title.text = hymn.label(lang)
                b.title.textDirection = if (rtl) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
                b.chevron.rotation = if (index in open) 180f else 0f
                b.introduction.visibility = View.GONE
                b.header.setOnClickListener {
                    if (!open.remove(index)) open += index
                    refresh()
                }
                return
            }
            val b = holder.itemView.tag as ItemDifnarTextBinding
            val coptic = hymn.text("cop")
            b.coptic.visibility = if (coptic == null) View.GONE else View.VISIBLE
            if (coptic != null) {
                b.coptic.text = CopticText.style(this@DifnarActivity, html(coptic, paragraphGap = false), extraSizeSp = 0f)
                b.coptic.setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
            }
            b.text.text = html(hymn.text(lang).orEmpty(), paragraphGap = true)
            b.text.setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
            b.text.layoutDirection = if (rtl) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            b.text.textDirection = if (rtl) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
        }

        /** Texte importé : HTML échappé, une ligne par paragraphe, italique en <i>. */
        private fun html(text: String, paragraphGap: Boolean): CharSequence =
            HtmlCompat.fromHtml(text.replace("\n", if (paragraphGap) "<br><br>" else "<br>"), HtmlCompat.FROM_HTML_MODE_COMPACT).trimEnd()
    }

    private companion object {
        const val TAG = "DifnarActivity"
        const val STATE_DATE = "date"
    }
}
