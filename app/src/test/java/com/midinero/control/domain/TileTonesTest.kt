package com.midinero.control.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.pow

/** Los tonos salen de cualquier color que elija la persona: se comprueba que siempre se lean. */
class TileTonesTest {

    private fun luminance(argb: Int): Double {
        fun channel(shift: Int): Double {
            val s = ((argb shr shift) and 0xFF) / 255.0
            return if (s <= 0.04045) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
    }

    private fun contrast(a: Int, b: Int): Double {
        val (x, y) = listOf(luminance(a), luminance(b)).sortedDescending()
        return (x + 0.05) / (y + 0.05)
    }

    /** Los de las categorías de serie (DefaultCategories). */
    private val defaults = listOf(
        0xFFE8590C, 0xFFD6336C, 0xFF2F9E44, 0xFF1971C2, 0xFF7048E8, 0xFF0C8599, 0xFFAE3EC9, 0xFF5F3DC4, 0xFF099268, 0xFFE67700, 0xFF495057,
    ).map { it.toInt() }

    /** Un color cada 15 grados de matiz, los de serie, blanco, negro y gris. */
    private val colors = (0 until 360 step 15).map { Oklch(0.6, 0.17, it.toDouble()).toArgb() } + defaults +
        listOf(0xFFFFFFFF, 0xFF000000, 0xFF808080).map { it.toInt() }

    @Test
    fun `el texto se lee sobre la tesela y su dibujo en claro y en oscuro`() {
        for (dark in listOf(false, true)) for (c in colors) {
            val t = TileTones.of(c, dark)
            assertTrue("texto sobre fondo ${Integer.toHexString(c)} oscuro=$dark", contrast(t.content, t.container) >= 7)
            assertTrue("texto sobre dibujo ${Integer.toHexString(c)} oscuro=$dark", contrast(t.content, t.motif) >= 4.5)
        }
    }

    @Test
    fun `barras y anillos destacan y el fondo tenue admite texto normal`() {
        // Superficie de las tarjetas, texto principal y texto secundario de cada tema (ver Theme.kt)
        val light = Triple(0xFFF0F2FB.toInt(), 0xFF11133A.toInt(), 0xFF5B5F82.toInt())
        val dark = Triple(0xFF161A31.toInt(), 0xFFF1F2FD.toInt(), 0xFFA6AACC.toInt())
        for ((isDark, theme) in listOf(false to light, true to dark)) for (c in colors) {
            val t = TileTones.of(c, isDark)
            val name = "${Integer.toHexString(c)} oscuro=$isDark"
            assertTrue("marca $name", contrast(t.vivid, theme.first) >= 3)
            assertTrue("texto sobre tenue $name", contrast(theme.second, t.soft) >= 7)
            assertTrue("secundario sobre tenue $name ${contrast(theme.third, t.soft)}", contrast(theme.third, t.soft) >= 4.4)
        }
    }

    @Test
    fun `las categorias de serie dan teselas distintas entre si`() {
        fun distance(a: Int, b: Int): Double {
            fun lab(c: Int) = Oklch.of(c).let { Triple(it.l, it.c * kotlin.math.cos(Math.toRadians(it.h)), it.c * kotlin.math.sin(Math.toRadians(it.h))) }
            val (l1, a1, b1) = lab(a)
            val (l2, a2, b2) = lab(b)
            return kotlin.math.sqrt((l1 - l2).pow(2) + (a1 - a2).pow(2) + (b1 - b2).pow(2))
        }
        for (dark in listOf(false, true)) for (i in defaults.indices) for (j in 0 until i) {
            val d = distance(TileTones.of(defaults[i], dark).container, TileTones.of(defaults[j], dark).container)
            assertTrue("${Integer.toHexString(defaults[i])} y ${Integer.toHexString(defaults[j])} oscuro=$dark: $d", d > 0.022)
        }
    }

    @Test
    fun `ida y vuelta conserva el color y los grises siguen grises`() {
        for (c in colors) {
            val back = Oklch.of(c).toArgb()
            for (shift in listOf(16, 8, 0)) assertTrue(abs(((c shr shift) and 0xFF) - ((back shr shift) and 0xFF)) <= 1)
        }
        val grey = TileTones.of(0xFF808080.toInt(), dark = false).container
        assertEquals((grey shr 16) and 0xFF, grey and 0xFF)
    }
}
