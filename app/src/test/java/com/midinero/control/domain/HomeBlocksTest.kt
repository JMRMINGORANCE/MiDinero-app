package com.midinero.control.domain

import com.midinero.control.domain.HomeBlock.CATEGORIES
import com.midinero.control.domain.HomeBlock.QUICK
import com.midinero.control.domain.HomeBlock.RECENT
import com.midinero.control.domain.HomeBlock.TIPS
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeBlocksTest {

    @Test
    fun sinTocarNadaEstaTodoYEnSuOrden() {
        assertEquals(HomeBlock.entries.toList(), HomeLayout.parse(null).visible)
        assertEquals(HomeLayout.DEFAULT, HomeLayout.parse(HomeLayout.DEFAULT.encode()))
    }

    @Test
    fun seMuevenYSeQuitan() {
        val mine = HomeLayout.DEFAULT.move(QUICK, -1).show(TIPS, false)
        assertEquals(listOf(QUICK, CATEGORIES), mine.visible.take(2))
        assertEquals(false, TIPS in mine.visible)
        assertEquals(mine, HomeLayout.parse(mine.encode()))
        // Al volver a ponerlo, sigue en su sitio
        assertEquals(HomeLayout.DEFAULT.move(QUICK, -1), mine.show(TIPS, true))
    }

    @Test
    fun enLosExtremosNoSeMueve() {
        assertEquals(HomeLayout.DEFAULT, HomeLayout.DEFAULT.move(CATEGORIES, -1))
        assertEquals(HomeLayout.DEFAULT, HomeLayout.DEFAULT.move(HomeBlock.PLAN, 1))
    }

    /** Lo guardado con otra versión: lo que ya no existe se salta y lo nuevo sale al final. */
    @Test
    fun entiendeLoGuardadoConOtraVersion() {
        val old = HomeLayout.parse("RECENT,LOTERIA,-CATEGORIES,RECENT")
        assertEquals(RECENT to true, old.blocks[0])
        assertEquals(CATEGORIES to false, old.blocks[1])
        assertEquals(HomeBlock.entries.size, old.blocks.size)
    }
}
