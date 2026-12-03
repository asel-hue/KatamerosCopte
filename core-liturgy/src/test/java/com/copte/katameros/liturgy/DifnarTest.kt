package com.copte.katameros.liturgy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class DifnarTest {

    private fun asset(month: Int): String? =
        File("../app/src/main/assets/katameros/difnar/%02d.json".format(month)).takeIf { it.isFile }?.readText()

    private val difnar = Difnar(::asset)

    @Test
    fun nayrouzHasAdamAndWatos() {
        val day = difnar.day(1, 1)!!
        assertEquals("Fête du Nayrouz, c'est-à-dire le nouvel an", day.title("fr"))
        assertEquals(listOf("adam", "watos"), day.hymns.map { it.mode })
        assertEquals("الطرح الآدام", day.hymns[0].label("ar"))
        assert(day.hymns[0].text("cop")!!.startsWith("Ⲯⲁⲗⲓ"))
    }

    @Test
    fun everyCopticDayExists() {
        for (month in 1..13) {
            for (d in 1..(if (month == 13) 6 else 30)) {
                val day = difnar.day(month, d)!!
                assert(day.hymns.isNotEmpty()) { "$month/$d" }
                day.hymns.forEach { h -> assert(h.text("fr") != null && h.text("ar") != null) { "$month/$d" } }
            }
        }
        assertNull(difnar.day(13, 7))
    }
}
