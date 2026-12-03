package com.copte.katameros.ui

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.text.HtmlCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.viewbinding.ViewBinding
import com.copte.calendar.CopticCalendar
import com.copte.calendar.CopticDate
import com.copte.calendar.CopticMonth
import com.copte.katameros.CopticText
import com.copte.katameros.Prefs
import com.copte.katameros.R
import com.copte.katameros.data.ContentStore
import com.copte.katameros.databinding.ActivityPlanningBinding
import com.copte.katameros.databinding.DialogPlanningPeriodBinding
import com.copte.katameros.databinding.ItemCalendarMonthBinding
import com.copte.katameros.databinding.ItemPlanningDayBinding
import com.copte.katameros.databinding.ItemPlanningEntryBinding
import com.copte.katameros.databinding.ItemPlanningHymnBinding
import com.copte.katameros.databinding.ItemPlanningHymnHeaderBinding
import com.copte.katameros.liturgy.Commemoration
import com.copte.katameros.liturgy.Difnar
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.time.LocalDate
import java.time.Month
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Planning jour après jour, dans le style des lectures du jour : la date au-dessus, puis les titres
 * centrés dans un encart, dépliés sur place au toucher.
 * - Synaxaire : chaque commémoration, puis son récit.
 * - Difnar : le titre du jour, puis ses tropaires (modes Adam et Watos), chacun repliable.
 * Période : une année ou un mois (toucher sur l'année pour choisir), en calendrier copte ou grégorien ;
 * le bouton Aujourd'hui y revient.
 */
class PlanningActivity : AppCompatActivity() {

    enum class Kind { SYNAXARIUM, DIFNAR }

    private class DayData(
        val date: LocalDate,
        val coptic: CopticDate,
        val commemorations: List<Commemoration>,
        val difnar: Difnar.Day?,
    )

    private sealed interface Row {
        /** Jour de la ligne, `null` pour un en-tête de mois. */
        val date: LocalDate?

        data class Month(val label: String) : Row { override val date: LocalDate? get() = null }
        data class Header(val day: DayData) : Row { override val date get() = day.date }
        data class Saint(val day: DayData, val commemoration: Commemoration, val key: String) : Row { override val date get() = day.date }
        data class DifnarTitle(val day: DayData, val title: String, val key: String) : Row { override val date get() = day.date }
        data class HymnHeader(val day: DayData, val hymn: Difnar.Hymn, val key: String) : Row { override val date get() = day.date }
        data class HymnText(val day: DayData, val hymn: Difnar.Hymn) : Row { override val date get() = day.date }
    }

    private lateinit var binding: ActivityPlanningBinding
    private lateinit var prefs: Prefs
    private lateinit var kind: Kind
    private val executor = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var generation = 0
    private var anchor: LocalDate = LocalDate.now()
    private var shownSettings: String? = null
    private val adapter = RowsAdapter()
    private val locale: Locale get() = resources.configuration.locales[0]
    private val language: String get() = if (kind == Kind.DIFNAR) prefs.difnarLanguage else prefs.synaxariumLanguage

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        kind = runCatching { Kind.valueOf(intent.getStringExtra(EXTRA_KIND).orEmpty()) }.getOrDefault(Kind.SYNAXARIUM)
        binding = ActivityPlanningBinding.inflate(layoutInflater)
        setContentView(binding.root)
        ViewCompat.setOnApplyWindowInsetsListener(binding.drawer) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            binding.content.updatePadding(left = bars.left, top = bars.top, right = bars.right)
            binding.list.updatePadding(bottom = bars.bottom + resources.getDimensionPixelSize(R.dimen.list_bottom_padding))
            insets
        }
        val title = if (kind == Kind.DIFNAR) R.string.nav_difnar else R.string.nav_synaxarium
        binding.toolbar.setTitle(title)
        setTitle(title)
        NavDrawer.setup(
            this, binding.drawer, binding.nav, binding.toolbar,
            if (kind == Kind.DIFNAR) R.id.nav_difnar else R.id.nav_synaxarium,
        ) { visibleDate() }

        binding.toolbar.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.action_today -> show(LocalDate.now())
                R.id.action_language -> if (kind == Kind.DIFNAR) {
                    PlanningLanguage.choose(this, binding.toolbar, Difnar.LANGUAGES, prefs.difnarLanguage) {
                        prefs.difnarLanguage = it
                        refreshIfChanged()
                    }
                } else {
                    PlanningLanguage.choose(this, binding.toolbar, Prefs.PRIMARY_LANGUAGES, prefs.synaxariumLanguage) {
                        prefs.synaxariumLanguage = it
                        refreshIfChanged()
                    }
                }
                R.id.action_settings -> startActivity(Intent(this, SettingsActivity::class.java))
                else -> return@setOnMenuItemClickListener false
            }
            true
        }

        binding.list.layoutManager = LinearLayoutManager(this)
        binding.list.adapter = adapter
        binding.previousYear.setOnClickListener { show(periodStart(anchor, -1)) }
        binding.nextYear.setOnClickListener { show(periodStart(anchor, +1)) }
        binding.year.setOnClickListener { choosePeriod() }

        binding.mode.check(if (prefs.planningCoptic) R.id.modeCoptic else R.id.modeGregorian)
        binding.mode.addOnButtonCheckedListener { _, id, checked ->
            val coptic = id == R.id.modeCoptic
            if (checked && coptic != prefs.planningCoptic) {
                // Garder le jour affiché en haut de la liste d'un mode à l'autre.
                anchor = visibleDate()
                prefs.planningCoptic = coptic
                refreshIfChanged()
            }
        }

        anchor = savedInstanceState?.getString(STATE_DATE)?.let(LocalDate::parse) ?: NavDrawer.dateFrom(intent) ?: LocalDate.now()
    }

    override fun onResume() {
        super.onResume()
        refreshIfChanged()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_DATE, visibleDate().toString())
    }

    override fun onDestroy() {
        super.onDestroy()
        executor.shutdownNow()
    }

    /** Recharge si le mode, la langue, la taille du texte ou le contenu ont changé (ou au premier affichage). */
    private fun refreshIfChanged() {
        val settings = "${prefs.planningCoptic}|$language|${prefs.fontSize}|${ContentStore.source}"
        if (settings != shownSettings) {
            val date = if (shownSettings == null) anchor else visibleDate()
            shownSettings = settings
            show(date)
        }
    }

    private fun copticMonth(number: Int): CopticMonth = CopticMonth.entries.first { it.number == number }

    /** Premier jour de la période (année ou mois, copte ou grégorien) de [date], décalée de [offset] périodes. */
    private fun periodStart(date: LocalDate, offset: Int): LocalDate {
        val month = prefs.planningMonth
        if (!prefs.planningCoptic) {
            return if (month) date.withDayOfMonth(1).plusMonths(offset.toLong()) else LocalDate.of(date.year + offset, 1, 1)
        }
        val c = CopticCalendar.fromGregorian(date)
        if (!month) return CopticCalendar.toGregorian(CopticDate(c.year + offset, CopticMonth.TOUT, 1))
        val index = c.month.number - 1 + offset
        val year = c.year + Math.floorDiv(index, MONTHS_COPTIC)
        return CopticCalendar.toGregorian(CopticDate(year, copticMonth(Math.floorMod(index, MONTHS_COPTIC) + 1), 1))
    }

    private fun periodLabel(date: LocalDate): String {
        val c = CopticCalendar.fromGregorian(date)
        return when {
            prefs.planningCoptic && prefs.planningMonth -> "${resources.getStringArray(R.array.coptic_months)[c.month.number - 1]} ${c.year}"
            prefs.planningCoptic -> getString(R.string.planning_coptic_year, c.year)
            prefs.planningMonth -> date.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale)).replaceFirstChar { it.titlecase(locale) }
            else -> date.year.toString()
        }
    }

    /** Affiche la période qui contient [date], la date de ce jour en haut de l'écran. */
    private fun show(date: LocalDate) {
        anchor = date
        val coptic = prefs.planningCoptic
        val monthOnly = prefs.planningMonth
        val start = periodStart(date, 0)
        val end = periodStart(date, 1).minusDays(1)
        binding.year.text = periodLabel(date)
        binding.progress.visibility = View.VISIBLE
        binding.empty.visibility = View.GONE
        val token = ++generation
        val lang = language
        executor.execute {
            val result = runCatching { loadDays(start, end, lang) }
            main.post {
                if (token != generation || isDestroyed) return@post
                binding.progress.visibility = View.GONE
                val days = result.getOrDefault(emptyList())
                adapter.submit(days, coptic, !monthOnly, lang)
                binding.empty.visibility = if (days.isEmpty()) View.VISIBLE else View.GONE
                adapter.positionOf(date)?.let {
                    (binding.list.layoutManager as LinearLayoutManager).scrollToPositionWithOffset(it, 0)
                }
            }
        }
    }

    /** Choix de la période : toute l'année ou un mois, puis le mois et l'année (copte ou grégorienne selon le mode). */
    private fun choosePeriod() {
        val d = DialogPlanningPeriodBinding.inflate(layoutInflater)
        val coptic = prefs.planningCoptic
        val date = visibleDate()
        val c = CopticCalendar.fromGregorian(date)
        val months = if (coptic) resources.getStringArray(R.array.coptic_months)
        else Array(12) { Month.of(it + 1).getDisplayName(TextStyle.FULL_STANDALONE, locale).replaceFirstChar { ch -> ch.titlecase(locale) } }
        d.month.minValue = 0
        d.month.maxValue = months.size - 1
        d.month.displayedValues = months
        d.month.value = if (coptic) c.month.number - 1 else date.monthValue - 1
        val today = LocalDate.now()
        val thisYear = if (coptic) CopticCalendar.fromGregorian(today).year else today.year
        d.year.minValue = thisYear - YEAR_RANGE
        d.year.maxValue = thisYear + YEAR_RANGE
        d.year.value = if (coptic) c.year else date.year
        d.year.wrapSelectorWheel = false
        d.scope.check(if (prefs.planningMonth) R.id.scopeMonth else R.id.scopeYear)
        fun sync() {
            d.month.visibility = if (d.scope.checkedButtonId == R.id.scopeMonth) View.VISIBLE else View.GONE
        }
        sync()
        d.scope.addOnButtonCheckedListener { _, _, _ -> sync() }

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.planning_period)
            .setView(d.root)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val monthScope = d.scope.checkedButtonId == R.id.scopeMonth
                val year = d.year.value
                val month = if (monthScope) d.month.value + 1 else 1
                prefs.planningMonth = monthScope
                val start = if (coptic) CopticCalendar.toGregorian(CopticDate(year, copticMonth(month), 1)) else LocalDate.of(year, month, 1)
                val end = periodStart(start, 1).minusDays(1)
                // Période qui contient aujourd'hui : s'ouvrir sur aujourd'hui, sinon sur son premier jour.
                show(if (!today.isBefore(start) && !today.isAfter(end)) today else start)
            }
            .show()
    }

    private fun loadDays(start: LocalDate, end: LocalDate, lang: String): List<DayData> {
        val synaxarium = if (kind == Kind.SYNAXARIUM) (ContentStore.pack(lang) ?: ContentStore.pack(Prefs.LANG_FR))?.synaxarium else null
        val difnar = if (kind == Kind.DIFNAR) ContentStore.difnar() else null
        val days = mutableListOf<DayData>()
        var date = start
        while (!date.isAfter(end)) {
            val c = CopticCalendar.fromGregorian(date)
            days += DayData(date, c, synaxarium?.day(c.key).orEmpty(), difnar?.day(c.month.number, c.day))
            date = date.plusDays(1)
        }
        return days
    }

    /** Premier jour visible en haut de la liste (ou le jour demandé tant que rien n'est affiché). */
    private fun visibleDate(): LocalDate {
        val first = (binding.list.layoutManager as LinearLayoutManager).findFirstVisibleItemPosition()
        return adapter.firstDateFrom(first) ?: anchor
    }

    private fun copticDate(c: CopticDate): String {
        val months = resources.getStringArray(R.array.coptic_months)
        return getString(R.string.coptic_date, c.day, months[c.month.number - 1], c.year)
    }

    private inner class RowsAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        private var days: List<DayData> = emptyList()
        private var coptic = true
        private var monthHeaders = true
        private var lang = Prefs.LANG_FR
        private var rows: List<Row> = emptyList()
        /** Commémorations et jours du Difnar dépliés. */
        private val open = mutableSetOf<String>()
        /** Tropaires repliés (dépliés par défaut quand on ouvre le jour). */
        private val closedHymns = mutableSetOf<String>()
        private val fullDate = DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)

        fun submit(newDays: List<DayData>, copticMode: Boolean, withMonthHeaders: Boolean, language: String) {
            days = newDays
            coptic = copticMode
            monthHeaders = withMonthHeaders
            lang = language
            rebuild()
        }

        private fun rebuild() {
            rows = buildRows()
            @Suppress("NotifyDataSetChanged")
            notifyDataSetChanged()
        }

        /** En-tête du jour [date] (ou celui du mois s'il le précède directement). */
        fun positionOf(date: LocalDate): Int? {
            val i = rows.indexOfFirst { it is Row.Header && it.day.date == date }
            if (i < 0) return null
            return if (i > 0 && rows[i - 1] is Row.Month) i - 1 else i
        }

        fun firstDateFrom(position: Int): LocalDate? =
            if (position < 0) null else rows.drop(position).firstNotNullOfOrNull { it.date }

        private fun buildRows(): List<Row> {
            val months = resources.getStringArray(R.array.coptic_months)
            val monthFormat = DateTimeFormatter.ofPattern("LLLL yyyy", locale)
            val result = mutableListOf<Row>()
            var month = -1
            for (day in days) {
                val m = if (coptic) day.coptic.month.number else day.date.monthValue
                if (monthHeaders && m != month) {
                    month = m
                    result += Row.Month(
                        if (coptic) "${months[day.coptic.month.number - 1]} ${day.coptic.year}"
                        else day.date.format(monthFormat).replaceFirstChar { it.titlecase(locale) }
                    )
                }
                result += Row.Header(day)
                when (kind) {
                    Kind.SYNAXARIUM -> day.commemorations.forEachIndexed { i, c -> result += Row.Saint(day, c, "s:${day.date}:$i") }
                    Kind.DIFNAR -> day.difnar?.let { d ->
                        val key = "d:${day.date}"
                        result += Row.DifnarTitle(day, d.title(lang).orEmpty(), key)
                        if (key in open) d.hymns.forEachIndexed { i, hymn ->
                            val hymnKey = "h:${day.date}:$i"
                            result += Row.HymnHeader(day, hymn, hymnKey)
                            if (hymnKey !in closedHymns) result += Row.HymnText(day, hymn)
                        }
                    }
                }
            }
            return result
        }

        override fun getItemCount() = rows.size

        override fun getItemViewType(position: Int) = when (rows[position]) {
            is Row.Month -> 0
            is Row.Header -> 1
            is Row.Saint, is Row.DifnarTitle -> 2
            is Row.HymnHeader -> 3
            is Row.HymnText -> 4
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            val b: ViewBinding = when (viewType) {
                0 -> ItemCalendarMonthBinding.inflate(inflater, parent, false)
                1 -> ItemPlanningDayBinding.inflate(inflater, parent, false)
                2 -> ItemPlanningEntryBinding.inflate(inflater, parent, false)
                3 -> ItemPlanningHymnHeaderBinding.inflate(inflater, parent, false)
                else -> ItemPlanningHymnBinding.inflate(inflater, parent, false)
            }
            return Holder(b)
        }

        private inner class Holder(val binding: ViewBinding) : RecyclerView.ViewHolder(binding.root)

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val b = (holder as Holder).binding
            when (val row = rows[position]) {
                is Row.Month -> (b as ItemCalendarMonthBinding).month.text = row.label
                is Row.Header -> bindHeader(b as ItemPlanningDayBinding, row.day)
                is Row.Saint -> bindSaint(b as ItemPlanningEntryBinding, row, holder)
                is Row.DifnarTitle -> bindDifnarTitle(b as ItemPlanningEntryBinding, row)
                is Row.HymnHeader -> bindHymnHeader(b as ItemPlanningHymnHeaderBinding, row)
                is Row.HymnText -> bindHymnText(b as ItemPlanningHymnBinding, row.hymn)
            }
        }

        private fun bindHeader(b: ItemPlanningDayBinding, day: DayData) {
            val gregorian = day.date.format(fullDate.withLocale(locale)).replaceFirstChar { it.titlecase(locale) }
            val copticText = copticDate(day.coptic)
            b.primary.text = if (coptic) copticText else gregorian
            b.secondary.text = if (coptic) gregorian else copticText
            b.box.setBackgroundResource(if (day.date == LocalDate.now()) R.drawable.bg_today else 0)
        }

        private fun bindSaint(b: ItemPlanningEntryBinding, row: Row.Saint, holder: RecyclerView.ViewHolder) {
            b.title.text = row.commemoration.title
            b.title.sized(-2f)
            direction(b.title, rtl)
            val isOpen = row.key in open
            b.chevron.rotation = if (isOpen) 180f else 0f
            b.body.visibility = if (isOpen) View.VISIBLE else View.GONE
            if (isOpen) {
                b.body.text = HtmlCompat.fromHtml(row.commemoration.html, HtmlCompat.FROM_HTML_MODE_COMPACT).trimEnd()
                b.body.sized(0f)
                direction(b.body, rtl)
            }
            b.header.setOnClickListener {
                if (!open.remove(row.key)) open += row.key
                holder.bindingAdapterPosition.takeIf { it >= 0 }?.let(::notifyItemChanged)
            }
        }

        private fun bindDifnarTitle(b: ItemPlanningEntryBinding, row: Row.DifnarTitle) {
            b.title.text = row.title
            b.title.sized(-2f)
            direction(b.title, rtl)
            b.chevron.rotation = if (row.key in open) 180f else 0f
            b.body.visibility = View.GONE
            b.header.setOnClickListener {
                if (!open.remove(row.key)) open += row.key
                rebuild()
            }
        }

        private fun bindHymnHeader(b: ItemPlanningHymnHeaderBinding, row: Row.HymnHeader) {
            b.title.text = row.hymn.label(lang)
            b.title.sized(-2f)
            direction(b.title, rtl)
            b.chevron.rotation = if (row.key in closedHymns) 0f else 180f
            b.root.setOnClickListener {
                if (!closedHymns.remove(row.key)) closedHymns += row.key
                rebuild()
            }
        }

        private fun bindHymnText(b: ItemPlanningHymnBinding, hymn: Difnar.Hymn) {
            val copticText = hymn.text("cop")
            b.coptic.visibility = if (copticText == null) View.GONE else View.VISIBLE
            if (copticText != null) {
                b.coptic.text = CopticText.style(this@PlanningActivity, html(copticText, paragraphGap = false), extraSizeSp = 0f)
                b.coptic.sized(0f)
            }
            b.text.text = html(hymn.text(lang).orEmpty(), paragraphGap = true)
            b.text.sized(0f)
            direction(b.text, rtl)
        }

        private val rtl: Boolean get() = lang == Prefs.LANG_AR

        /** Texte importé : HTML échappé, une ligne par paragraphe, italique en <i>. */
        private fun html(text: String, paragraphGap: Boolean): CharSequence =
            HtmlCompat.fromHtml(text.replace("\n", if (paragraphGap) "<br><br>" else "<br>"), HtmlCompat.FROM_HTML_MODE_COMPACT).trimEnd()

        private fun TextView.sized(delta: Float) = setTextSize(TypedValue.COMPLEX_UNIT_SP, prefs.fontSize + delta)

        private fun direction(view: View, rtl: Boolean) {
            view.textDirection = if (rtl) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
        }
    }

    companion object {
        const val EXTRA_KIND = "com.copte.katameros.extra.PLANNING"
        private const val STATE_DATE = "date"
        private const val MONTHS_COPTIC = 13
        private const val YEAR_RANGE = 100
    }
}
