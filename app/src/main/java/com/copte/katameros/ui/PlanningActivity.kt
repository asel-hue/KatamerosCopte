package com.copte.katameros.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.copte.calendar.CopticCalendar
import com.copte.calendar.CopticDate
import com.copte.calendar.CopticMonth
import com.copte.katameros.MainActivity
import com.copte.katameros.Prefs
import com.copte.katameros.R
import com.copte.katameros.data.ContentStore
import com.copte.katameros.databinding.ActivityPlanningBinding
import com.copte.katameros.databinding.ItemCalendarEventBinding
import com.copte.katameros.databinding.ItemCalendarMonthBinding
import com.google.android.material.color.MaterialColors
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Planning d'une année, un jour par ligne : saints du Synaxaire, ou titre du Difnar.
 * L'année est copte (1er Tout → Nasi, mois coptes) ou grégorienne (janvier → décembre), au choix ;
 * le bouton Aujourd'hui y revient. Un toucher ouvre les lectures du jour (Synaxaire) ou le Difnar du jour.
 */
class PlanningActivity : AppCompatActivity() {

    enum class Kind { SYNAXARIUM, DIFNAR }

    private data class Day(val date: LocalDate, val coptic: CopticDate, val lines: List<String>)

    private sealed interface Row {
        data class Month(val label: String) : Row
        data class Entry(val day: Day) : Row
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
    private val language: String get() = if (kind == Kind.DIFNAR) prefs.difnarLanguage else prefs.primaryLanguage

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

        binding.toolbar.menu.findItem(R.id.action_language).isVisible = kind == Kind.DIFNAR
        binding.toolbar.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.action_today -> show(LocalDate.now())
                R.id.action_language -> DifnarLanguage.choose(this, binding.toolbar, prefs) { refreshIfChanged() }
                R.id.action_settings -> startActivity(Intent(this, SettingsActivity::class.java))
                else -> return@setOnMenuItemClickListener false
            }
            true
        }

        binding.list.layoutManager = LinearLayoutManager(this)
        binding.list.adapter = adapter
        binding.previousYear.setOnClickListener { show(yearStart(anchor, -1)) }
        binding.nextYear.setOnClickListener { show(yearStart(anchor, +1)) }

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

    /** Recharge si le mode, la langue ou le contenu ont changé (ou au premier affichage), sur le jour affiché. */
    private fun refreshIfChanged() {
        val settings = "${prefs.planningCoptic}|$language|${ContentStore.source}"
        if (settings != shownSettings) {
            val date = if (shownSettings == null) anchor else visibleDate()
            shownSettings = settings
            show(date)
        }
    }

    /** Premier jour de l'année (copte ou grégorienne) qui suit ou précède celle de [date]. */
    private fun yearStart(date: LocalDate, offset: Int): LocalDate =
        if (prefs.planningCoptic) {
            val year = CopticCalendar.fromGregorian(date).year + offset
            CopticCalendar.toGregorian(CopticDate(year, CopticMonth.TOUT, 1))
        } else LocalDate.of(date.year + offset, 1, 1)

    /** Affiche l'année qui contient [date] et fait défiler jusqu'à ce jour. */
    private fun show(date: LocalDate) {
        anchor = date
        val coptic = prefs.planningCoptic
        val start = yearStart(date, 0)
        val end = yearStart(date, 1).minusDays(1)
        binding.year.text = if (coptic) {
            getString(R.string.planning_coptic_year, CopticCalendar.fromGregorian(date).year)
        } else date.year.toString()
        binding.progress.visibility = View.VISIBLE
        binding.empty.visibility = View.GONE
        val token = ++generation
        val lang = language
        executor.execute {
            val result = runCatching { buildRows(start, end, coptic, lang) }
            main.post {
                if (token != generation || isDestroyed) return@post
                binding.progress.visibility = View.GONE
                val rows = result.getOrDefault(emptyList())
                adapter.submit(rows, lang)
                binding.empty.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
                scrollTo(rows, date)
            }
        }
    }

    private fun buildRows(start: LocalDate, end: LocalDate, coptic: Boolean, lang: String): List<Row> {
        val months = resources.getStringArray(R.array.coptic_months)
        val lines: (CopticDate) -> List<String> = when (kind) {
            Kind.SYNAXARIUM -> {
                val synaxarium = (ContentStore.pack(lang) ?: ContentStore.pack(Prefs.LANG_FR))?.synaxarium
                ({ c -> synaxarium?.day(c.key).orEmpty().map { it.title.trim().trimEnd('.') } })
            }
            Kind.DIFNAR -> {
                val difnar = ContentStore.difnar()
                ({ c -> listOfNotNull(difnar.day(c.month.number, c.day)?.title(lang)) })
            }
        }
        val monthFormat = DateTimeFormatter.ofPattern("LLLL yyyy", locale)
        val rows = mutableListOf<Row>()
        var month = -1
        var date = start
        while (!date.isAfter(end)) {
            val c = CopticCalendar.fromGregorian(date)
            val m = if (coptic) c.month.number else date.monthValue
            if (m != month) {
                month = m
                rows += Row.Month(
                    if (coptic) "${months[c.month.number - 1]} ${c.year}"
                    else date.format(monthFormat).replaceFirstChar { it.titlecase(locale) }
                )
            }
            rows += Row.Entry(Day(date, c, lines(c)))
            date = date.plusDays(1)
        }
        return rows
    }

    private fun scrollTo(rows: List<Row>, date: LocalDate) {
        val i = rows.indexOfFirst { it is Row.Entry && it.day.date == date }
        // Montrer aussi l'en-tête du mois s'il précède directement le jour.
        val target = if (i > 0 && rows[i - 1] is Row.Month) i - 1 else i
        (binding.list.layoutManager as LinearLayoutManager).scrollToPositionWithOffset(target.coerceAtLeast(0), 0)
    }

    /** Premier jour visible en haut de la liste (ou le jour demandé tant que rien n'est affiché). */
    private fun visibleDate(): LocalDate {
        val first = (binding.list.layoutManager as LinearLayoutManager).findFirstVisibleItemPosition()
        return adapter.firstDayFrom(first) ?: anchor
    }

    private fun open(date: LocalDate) {
        when (kind) {
            // Le Synaxaire du jour est dans l'écran des lectures, base de la pile.
            Kind.SYNAXARIUM -> {
                startActivity(
                    Intent(this, MainActivity::class.java)
                        .setData(Uri.parse("copte://jour/$date"))
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                )
                finish()
            }
            Kind.DIFNAR -> startActivity(Intent(this, DifnarActivity::class.java).putExtra(NavDrawer.EXTRA_DATE, date.toString()))
        }
    }

    private inner class RowsAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        private var rows: List<Row> = emptyList()
        private var lang = Prefs.LANG_FR

        fun submit(newRows: List<Row>, language: String) {
            rows = newRows
            lang = language
            @Suppress("NotifyDataSetChanged")
            notifyDataSetChanged()
        }

        fun firstDayFrom(position: Int): LocalDate? =
            if (position < 0) null
            else rows.drop(position).firstNotNullOfOrNull { (it as? Row.Entry)?.day?.date }

        override fun getItemCount() = rows.size
        override fun getItemViewType(position: Int) = if (rows[position] is Row.Month) 0 else 1

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            return if (viewType == 0) MonthHolder(ItemCalendarMonthBinding.inflate(inflater, parent, false))
            else DayHolder(ItemCalendarEventBinding.inflate(inflater, parent, false))
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            when (val row = rows[position]) {
                is Row.Month -> (holder as MonthHolder).binding.month.text = row.label
                is Row.Entry -> (holder as DayHolder).bind(row.day, lang)
            }
        }
    }

    private class MonthHolder(val binding: ItemCalendarMonthBinding) : RecyclerView.ViewHolder(binding.root)

    private inner class DayHolder(val binding: ItemCalendarEventBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(day: Day, lang: String) {
            val coptic = prefs.planningCoptic
            val context: Context = binding.root.context
            binding.dayNumber.text = (if (coptic) day.coptic.day else day.date.dayOfMonth).toString()
            binding.weekday.text = day.date.dayOfWeek.getDisplayName(TextStyle.SHORT, locale)
            binding.title.text = when (day.lines.size) {
                0 -> "—"
                1 -> day.lines[0]
                else -> day.lines.joinToString("\n") { "• $it" }
            }
            binding.title.textDirection = if (lang == Prefs.LANG_AR) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_FIRST_STRONG
            binding.subtitle.text = if (coptic) {
                day.date.format(DateTimeFormatter.ofPattern("d MMMM yyyy", locale))
            } else {
                val months = context.resources.getStringArray(R.array.coptic_months)
                context.getString(R.string.coptic_date, day.coptic.day, months[day.coptic.month.number - 1], day.coptic.year)
            }
            val today = day.date == LocalDate.now()
            binding.dayNumber.setTextColor(
                MaterialColors.getColor(binding.root, if (today) androidx.appcompat.R.attr.colorPrimary else com.google.android.material.R.attr.colorOnSurface)
            )
            binding.title.setTextColor(MaterialColors.getColor(binding.root, com.google.android.material.R.attr.colorOnSurface))
            binding.dateBox.setBackgroundResource(if (today) R.drawable.bg_today else 0)
            binding.root.setOnClickListener { open(day.date) }
        }
    }

    companion object {
        const val EXTRA_KIND = "com.copte.katameros.extra.PLANNING"
        private const val STATE_DATE = "date"
    }
}
