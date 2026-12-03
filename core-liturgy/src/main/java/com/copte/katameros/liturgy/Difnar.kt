package com.copte.katameros.liturgy

import org.json.JSONObject

/**
 * Difnar (antiphonaire) : tropaires chantés à la Tasbeha après le Synaxaire, un jour par jour copte
 * (fichiers `difnar/MM.json` produits par `scripts/import_difnar.py`). Textes en copte (début du tropaire),
 * arabe et français ; une ligne par paragraphe, italique en `<i>…</i>`.
 */
class Difnar(private val loadMonth: (Int) -> String?) {

    /** Un tropaire : mode Adam ou Watos, intitulé par langue, texte par langue (« cop », « ar », « fr »). */
    data class Hymn(val mode: String, val labels: Map<String, String>, val texts: Map<String, String>) {
        fun label(lang: String): String = labels[lang] ?: labels["fr"].orEmpty()
        fun text(lang: String): String? = texts[lang]
    }

    data class Day(val month: Int, val day: Int, val titles: Map<String, String>, val hymns: List<Hymn>) {
        fun title(lang: String): String = titles[lang] ?: titles["fr"].orEmpty()
    }

    private val months = HashMap<Int, Map<Int, Day>>()

    /** Difnar du jour copte [month]/[day], ou `null` s'il n'existe pas. */
    @Synchronized
    fun day(month: Int, day: Int): Day? =
        months.getOrPut(month) { loadMonth(month)?.let(::parse)?.associateBy { it.day } ?: emptyMap() }[day]

    companion object {
        /** Langues des textes traduits (le copte n'a que le début de chaque tropaire). */
        val LANGUAGES = listOf("fr", "ar")

        fun parse(json: String): List<Day> {
            val root = JSONObject(json)
            val month = root.getInt("month")
            val days = root.getJSONArray("days")
            return (0 until days.length()).map { i ->
                val d = days.getJSONObject(i)
                val hymns = d.getJSONArray("hymns")
                Day(
                    month = month,
                    day = d.getInt("day"),
                    titles = d.getJSONObject("title").toStringMap(),
                    hymns = (0 until hymns.length()).map { j ->
                        val h = hymns.getJSONObject(j)
                        Hymn(
                            mode = h.getString("mode"),
                            labels = h.getJSONObject("label").toStringMap(),
                            texts = listOf("cop", "ar", "fr").mapNotNull { k -> h.optStringOrNull(k)?.let { k to it } }.toMap(),
                        )
                    },
                )
            }
        }

        private fun JSONObject.toStringMap(): Map<String, String> =
            keys().asSequence().mapNotNull { k -> optStringOrNull(k)?.let { k to it } }.toMap()
    }
}
