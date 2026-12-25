package com.midinero.control.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TreemapTest {

    @Test
    fun `las areas son proporcionales y cubren todo el lienzo`() {
        val values = listOf(60.0, 30.0, 20.0, 10.0)
        val rects = Treemap.squarify(values, 300f, 240f)
        val area = 300f * 240f
        values.forEachIndexed { i, v -> assertEquals(area * v / 120, (rects[i].width * rects[i].height).toDouble(), 1.0) }
        assertTrue(rects.all { it.x >= -0.01f && it.y >= -0.01f && it.right <= 300.1f && it.bottom <= 240.1f })
    }

    @Test
    fun `las piezas no se pisan`() {
        val rects = Treemap.squarify(listOf(41.0, 24.0, 19.0, 14.0, 12.0, 7.0, 5.0, 4.0, 2.0), 361f, 296f)
        for (i in rects.indices) for (j in i + 1 until rects.size) {
            val a = rects[i]
            val b = rects[j]
            val overlapX = minOf(a.right, b.right) - maxOf(a.x, b.x)
            val overlapY = minOf(a.bottom, b.bottom) - maxOf(a.y, b.y)
            assertTrue("$i y $j se pisan", overlapX <= 0.01f || overlapY <= 0.01f)
        }
    }

    @Test
    fun `lo que no cabe se junta en el resto y se puede tocar todo`() {
        val values = listOf(100_00L, 50_00L, 0L) + List(10) { 2_00L - it }
        val pieces = Treemap.mosaic(values, 360f, 280f, minSide = 48f)
        assertTrue(pieces.all { it.rect.width >= 48f && it.rect.height >= 48f })
        assertEquals("Solo hay un resto y va el último", 1, pieces.count { it.index == null })
        assertEquals(null, pieces.last().index)
        assertEquals("No se pierde ni un céntimo", values.sum(), pieces.sumOf { it.value })
    }

    @Test
    fun `una categoria diminuta se dibuja mas grande pero dice su cifra`() {
        val pieces = Treemap.mosaic(listOf(300_00L, 200_00L, 100_00L, 1_00L), 360f, 280f, minSide = 48f)
        val tiny = pieces.single { it.index == 3 }
        assertEquals(1_00L, tiny.value)
        assertTrue(tiny.rect.width >= 48f && tiny.rect.height >= 48f)
    }

    @Test
    fun `sin gastos no hay piezas y con uno ocupa todo`() {
        assertTrue(Treemap.mosaic(listOf(0L, 0L), 360f, 280f, 48f).isEmpty())
        val one = Treemap.mosaic(listOf(0L, 12_34L), 360f, 280f, 48f).single()
        assertEquals(1, one.index)
        assertEquals(360f, one.rect.width, 0.1f)
        assertEquals(280f, one.rect.height, 0.1f)
    }

    @Test
    fun `las juntas que casi coinciden se alinean sin dejar huecos`() {
        val random = java.util.Random(7)
        repeat(300) { round ->
            val pieces = Treemap.mosaic(List(3 + round % 12) { 5_00L + random.nextInt(400_00) }, 364f, 306f, minSide = 52f)
            val rects = pieces.map { it.rect }
            for (edges in listOf(rects.flatMap { listOf(it.x, it.right) }, rects.flatMap { listOf(it.y, it.bottom) })) {
                // En centésimas: la misma junta, vista desde dos piezas, difiere en el redondeo
                val gaps = edges.map { Math.round(it * 100) }.distinct().sorted().zipWithNext { a, b -> b - a }
                assertTrue("Juntas casi iguales: $gaps", gaps.all { it > 6_00 })
            }
            assertEquals("Cubren todo el lienzo", 364f * 306f, rects.sumOf { (it.width * it.height).toDouble() }.toFloat(), 40f)
            assertTrue(rects.all { it.width >= 52f && it.height >= 52f })
        }
    }

    @Test
    fun `una sola categoria suelta conserva su nombre`() {
        val pieces = Treemap.mosaic(listOf(500_00L, 300_00L, 100_00L), 360f, 280f, minSide = 48f, maxPieces = 2)
        assertEquals(setOf(0, 1, 2), pieces.map { it.index }.toSet())
    }
}

class TileScaleTest {

    @Test
    fun `la escala es redonda y el maximo cabe siempre`() {
        for (max in listOf(1L, 9L, 95L, 1_234L, 45_678L, 99_999L, 146_000L, 3_000_000L, 99_999_999L)) {
            val s = TileScale.of(max)
            assertTrue("$max cabe", s.unit * s.tiles >= max)
            assertTrue("$max sin fila vacía arriba", s.unit * (s.tiles - 1) < max)
            assertTrue("$max con ${s.tiles}", s.tiles in 1..9)
        }
        assertEquals(TileScale(200_00, 8), TileScale.of(1_460_00))
        assertEquals(TileScale(100_00, 8), TileScale.of(760_23))
    }
}
