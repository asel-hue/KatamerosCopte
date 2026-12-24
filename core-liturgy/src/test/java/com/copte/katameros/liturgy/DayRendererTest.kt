package com.copte.katameros.liturgy

import java.io.File
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DayRendererTest {

    private val assets = File("../app/src/main/assets/katameros")
    private fun pack(code: String) = LanguagePack(
        code = code,
        rtl = code == "ar",
        texts = File(assets, "$code/texts.json").takeIf { it.exists() }?.let { Texts.parse(it.readText()) } ?: Texts.EMPTY,
        bible = Bible { book -> File(assets, "$code/bible/$book.json").takeIf { it.exists() }?.readText() },
        synaxarium = File(assets, "$code/synaxarium").takeIf { it.isDirectory }?.let { dir ->
            Synaxarium { month -> File(dir, "%02d.json".format(month)).takeIf { it.exists() }?.readText() }
        },
    )

    private val fr = pack("fr")
    private val selector = DaySelector(Lectionary.parse(File(assets, "lectionary.json").readText()))
    private val labels = object : DayRenderer.Labels {
        override fun eveHour(hourTitle: String) = "$hourTitle de la veille"
        override fun copticMonth(month: Int) = "Hatour"
        override fun ordinal(day: Int) = if (day == 1) "1er" else "${day}e"
    }

    private fun render(date: LocalDate, secondary: LanguagePack? = null) =
        DayRenderer(fr, secondary, labels).render(selector.select(date))

    @Test
    fun `jour ordinaire 16 Hatour en francais`() {
        val blocks = render(LocalDate.of(2026, 11, 25))
        val offices = blocks.filterIsInstance<Block.OfficeHeader>().map { it.title }
        assertEquals(listOf("Office de la Veille", "Office du Matin", "Messe"), offices)
        val readings = blocks.filterIsInstance<Block.ReadingBlock>()
        assertTrue(readings.all { it.primary.verses.isNotEmpty() })
        readings.mapNotNull { it.primary.introduction }.forEach {
            assertFalse("gabarit non rempli : $it", '$' in it || '[' in it)
        }
        // Hébreux 11:32-40 puis 12:1-2 : « Épître de Saint Paul aux Hébreux »
        val pauline = readings.first { it.type == Reading.PAULINE }
        assertTrue(pauline.primary.introduction!!, pauline.primary.introduction!!.contains("aux Hébreux"))
        assertEquals(11, pauline.primary.verses.size)
        assertEquals(5, blocks.filterIsInstance<Block.CommemorationBlock>().size)
        val synaxariumIntro = blocks.filterIsInstance<Block.SubHeader>().first { it.introduction?.contains("Hatour") == true }
        assertTrue(synaxariumIntro.introduction!!.contains("16e"))
        assertTrue(synaxariumIntro.introduction!!.contains("le quitter"))
    }

    @Test
    fun `epitre numerotee et au singulier`() {
        // 1re épître à Timothée : « Première Épître de Saint Paul à Timothée »
        val blocks = (1..366).asSequence().map { LocalDate.of(2026, 9, 11).plusDays(it.toLong()) }
            .flatMap { render(it).filterIsInstance<Block.ReadingBlock>() }
            .filter { it.type == Reading.PAULINE }
        val timothy = blocks.firstOrNull { it.primary.reference.startsWith(fr.texts.books[54]!!) }
        assertNotNull("aucune lecture de 1 Timothée sur l'année", timothy)
        val intro = timothy!!.primary.introduction!!
        assertTrue(intro, intro.startsWith("Première Épître de Saint Paul à Timothée"))
    }

    @Test
    fun `semaine sainte et bilingue francais arabe`() {
        val ar = pack("ar")
        val blocks = render(LocalDate.of(2026, 4, 10), ar) // Vendredi saint
        val readings = blocks.filterIsInstance<Block.ReadingBlock>()
        assertTrue(readings.size > 20)
        assertTrue(readings.all { it.secondary != null && it.secondary!!.verses.isNotEmpty() })
        assertTrue(blocks.filterIsInstance<Block.OfficeHeader>().size == 6)
    }

    @Test
    fun `copte en seconde langue sans textes ni synaxaire`() {
        val cop = pack("cop")
        val blocks = render(LocalDate.of(2026, 11, 25), cop)
        val gospel = blocks.filterIsInstance<Block.ReadingBlock>().last { it.type == Reading.GOSPEL }
        assertTrue(gospel.secondary!!.verses.isNotEmpty())
        // Pas de noms de livres en copte : on reprend celui de la langue principale.
        assertTrue(gospel.secondary!!.reference, gospel.secondary!!.reference.startsWith("Luc "))
    }

    @Test
    fun `psaumes coptes dans la numerotation du lectionnaire`() {
        val cop = pack("cop").bible
        // « Le Seigneur est mon berger » : Psaume 23 du lectionnaire, 22 dans la Bible copte.
        assertTrue(cop.verse(19, 23, 1)!!.contains("ⲡⲉⲑⲛⲁⲁⲙⲟⲛⲓ"))
        // Nativité : les rois de Tarsis (72:10). Psaume 110 : Melchisédek.
        assertTrue(cop.verse(19, 72, 10)!!.contains("ⲑⲁⲣⲥⲟⲥ"))
        assertTrue(cop.verse(19, 110, 4)!!.contains("ⲙⲉⲗⲭⲓⲥⲉⲇⲉⲕ"))
        // Les repères de l'autre numérotation, « (8) », ne font pas partie du texte.
        assertFalse(cop.verse(19, 72, 10)!!.contains("("))
    }

    @Test
    fun `chaque psaume de l'annee existe en copte`() {
        val cop = pack("cop")
        val missing = sortedSetOf<String>()
        var date = LocalDate.of(2026, 9, 11)
        repeat(365) {
            render(date, cop).filterIsInstance<Block.ReadingBlock>()
                .filter { it.type == Reading.PSALM && it.secondary!!.verses.isEmpty() }
                .mapTo(missing) { it.primary.reference.filter { c -> c.code < 0x2000 } }
            date = date.plusDays(1)
        }
        assertTrue(missing.toString(), missing.isEmpty())
    }

    @Test
    fun `passages coptes completes par Coptic Scriptorium`() {
        val cop = pack("cop").bible
        // Psaume 116:16 : « Ô Seigneur, je suis ton serviteur ».
        assertTrue(cop.verse(19, 116, 16)!!.contains("ⲡⲉⲕⲃⲱⲕ"))
        // Daniel 6 (la fosse), Daniel 14 (le dragon), 2 Jean, 3 Jean et Jude en entier.
        assertEquals(27, (1..27).count { cop.verse(27, 6, it) != null })
        assertTrue(cop.verse(27, 14, 23)!!.contains("ⲇ̀ⲣⲁⲕⲱⲛ"))
        assertEquals(42, (1..42).count { cop.verse(27, 14, it) != null })
        assertEquals(listOf(13, 14, 25), listOf(63, 64, 65).map { cop.lastVerse(it, 1) })
    }

    @Test
    fun `Jonas et Job dans la numerotation du lectionnaire`() {
        val cop = pack("cop").bible
        // Jonas 1:17, le grand poisson : début du chapitre 2 dans la Bible copte.
        assertTrue(cop.verse(32, 1, 17)!!.contains("ⲕⲩⲧⲟⲥ"))
        // Job 41:1, le Léviathan : 40:20 dans la Bible copte ; 41:34, « roi » : 41:25.
        assertTrue(cop.verse(18, 41, 1)!!.contains("ⲇⲣⲁⲕⲱⲛ"))
        assertTrue(cop.verse(18, 41, 34)!!.contains("ⲟⲩⲣⲟ"))
    }
}
