package com.midinero.control.ui.theme

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Los dibujos de las teselas: geometría de azulejo, en un cuadrado de 2×2 celdas. Cada categoría lleva siempre el
 * mismo (sale de su emoji), así que se la reconoce por el dibujo además de por el color, el emoji y el nombre.
 * El orden importa: de él depende qué dibujo toca a cada emoji.
 */
enum class Motif { RING, STAR, DIAMOND, FLOWER, SAIL, PINWHEEL, SCALES, RIPPLE }

/** Dibujo que le toca a un emoji: siempre el mismo, y distinto entre las categorías de serie que más suelen pesar. */
fun motifFor(emoji: String): Motif {
    val h = emoji.hashCode()
    return Motif.entries[((h xor (h ushr 10)) * 11 ushr 2) and 7]
}

/** Trazado de [motif] dentro de un cuadrado de lado [side] con origen en (0, 0). */
fun motifPath(motif: Motif, side: Float): Path {
    val c = side / 2
    val path = Path()
    /** Cuarto de disco en la celda ([col], [row]) con el vértice en la esquina [corner]: 0 ↖, 1 ↗, 2 ↘, 3 ↙. */
    fun quarter(col: Int, row: Int, corner: Int) {
        val x = col * c
        val y = row * c
        val (cx, cy) = when (corner) { 0 -> x to y; 1 -> x + c to y; 2 -> x + c to y + c; else -> x to y + c }
        path.moveTo(cx, cy)
        path.arcTo(Rect(Offset(cx, cy), c), corner * 90f, 90f, forceMoveTo = false)
        path.close()
    }
    /** Hoja (dos arcos) en la celda, de una esquina a la opuesta. */
    fun leaf(col: Int, row: Int, falling: Boolean) {
        val x = col * c
        val y = row * c
        if (falling) {
            path.moveTo(x, y)
            path.arcTo(Rect(Offset(x, y + c), c), -90f, 90f, forceMoveTo = false)
            path.arcTo(Rect(Offset(x + c, y), c), 90f, 90f, forceMoveTo = false)
        } else {
            path.moveTo(x + c, y)
            path.arcTo(Rect(Offset(x, y), c), 0f, 90f, forceMoveTo = false)
            path.arcTo(Rect(Offset(x + c, y + c), c), 180f, 90f, forceMoveTo = false)
        }
        path.close()
    }
    fun triangle(vararg p: Float) {
        path.moveTo(p[0], p[1]); path.lineTo(p[2], p[3]); path.lineTo(p[4], p[5]); path.close()
    }
    when (motif) {
        Motif.SAIL -> { quarter(0, 0, 0); quarter(1, 0, 3); quarter(0, 1, 1); quarter(1, 1, 0) }
        Motif.FLOWER -> { leaf(0, 0, true); leaf(1, 0, false); leaf(0, 1, false); leaf(1, 1, true) }
        Motif.PINWHEEL -> {
            triangle(0f, 0f, c, 0f, c, c)
            triangle(side, 0f, side, c, c, c)
            triangle(side, side, c, side, c, c)
            triangle(0f, side, 0f, c, c, c)
        }
        Motif.RING -> {
            path.fillType = androidx.compose.ui.graphics.PathFillType.EvenOdd
            path.addOval(Rect(Offset(c, c), c * 0.86f))
            path.addOval(Rect(Offset(c, c), c * 0.40f))
        }
        Motif.SCALES -> for (row in 0..1) for (col in 0..1) {
            val center = Offset(col * c + c / 2, row * c + c / 2)
            path.moveTo(center.x - c / 2, center.y)
            path.arcTo(Rect(center, c / 2), 180f, 180f, forceMoveTo = false)
            path.close()
        }
        Motif.DIAMOND -> {
            path.fillType = androidx.compose.ui.graphics.PathFillType.EvenOdd
            for (k in floatArrayOf(0.96f, 0.42f)) {
                path.moveTo(c, c - c * k); path.lineTo(c + c * k, c); path.lineTo(c, c + c * k); path.lineTo(c - c * k, c); path.close()
            }
        }
        Motif.RIPPLE -> {
            path.fillType = androidx.compose.ui.graphics.PathFillType.EvenOdd
            for (k in intArrayOf(4, 3, 2, 1)) path.addOval(Rect(Offset(side, 0f), side * k / 4f))
        }
        Motif.STAR -> {
            path.fillType = androidx.compose.ui.graphics.PathFillType.EvenOdd
            path.moveTo(c, 0f)
            path.arcTo(Rect(Offset(side, 0f), c), 180f, -90f, forceMoveTo = false)
            path.arcTo(Rect(Offset(side, side), c), -90f, -90f, forceMoveTo = false)
            path.arcTo(Rect(Offset(0f, side), c), 0f, -90f, forceMoveTo = false)
            path.arcTo(Rect(Offset(0f, 0f), c), 90f, -90f, forceMoveTo = false)
            path.close()
        }
    }
    return path
}

/** Pinta [motif] en el cuadrado de lado [side] con la esquina superior izquierda en [origin], sin salirse de él. */
fun DrawScope.drawMotif(motif: Motif, origin: Offset, side: Float, color: Color) {
    val path = motifPath(motif, side)
    translate(origin.x, origin.y) { clipRect(0f, 0f, side, side) { drawPath(path, color) } }
}

/**
 * Dibujo de fondo de una tesela: pegado a la esquina superior derecha (o a la inferior si la tesela es alta), del
 * tamaño que pide el hueco. El texto va siempre a la izquierda y abajo, sobre la parte lisa.
 */
fun Modifier.tileMotif(motif: Motif, color: Color, share: Float = 0.74f, min: Dp = 44.dp, max: Dp = 220.dp): Modifier =
    drawWithCache {
        val side = (size.minDimension * share).coerceIn(min.toPx(), max.toPx())
        val path = motifPath(motif, side)
        onDrawBehind {
            translate(size.width - side, 0f) { clipRect(0f, 0f, side, side) { drawPath(path, color) } }
        }
    }

/** Una pieza del mural de la marca: su fondo y su dibujo. */
data class WallTile(val motif: Motif, val container: Color, val figure: Color)

/** Piezas del mural (bienvenida, bloqueo, estados vacíos e imágenes): los colores de la marca, no los de los datos. */
object BrandWall {
    private val cobalt = Color(0xFF2B3BF0)
    private val sky = Color(0xFFBFD3FF)
    private val navy = Color(0xFF11133A)
    private val coral = Color(0xFFFF7A66)
    private val blush = Color(0xFFFFC9BF)
    private val mint = Color(0xFF9FE8C6)
    private val pine = Color(0xFF0E7C5A)
    private val sun = Color(0xFFFFC94A)
    private val cream = Color(0xFFFFE9B8)
    private val lilac = Color(0xFFD3CCFF)
    private val violet = Color(0xFF7C67F5)

    val tiles = listOf(
        WallTile(Motif.FLOWER, cobalt, sky),
        WallTile(Motif.RIPPLE, blush, coral),
        WallTile(Motif.SAIL, mint, pine),
        WallTile(Motif.RING, sun, navy),
        WallTile(Motif.STAR, sky, cobalt),
        WallTile(Motif.PINWHEEL, lilac, violet),
        WallTile(Motif.SCALES, navy, coral),
        WallTile(Motif.DIAMOND, cream, sun),
        WallTile(Motif.SAIL, coral, cream),
        WallTile(Motif.FLOWER, lilac, cobalt),
        WallTile(Motif.RING, mint, cobalt),
        WallTile(Motif.RIPPLE, cobalt, violet),
    )

    /** Pieza de la fila [row] y la columna [col]; el salto evita que se repitan juntas. */
    fun at(row: Int, col: Int): WallTile = tiles[Math.floorMod(row * 5 + col * 7 + (row / 2) * 3, tiles.size)]
}

/** Pinta una pieza del mural con esquinas redondeadas. */
fun DrawScope.drawWallTile(tile: WallTile, topLeft: Offset, side: Float, radius: Float) {
    val clip = Path().apply {
        addRoundRect(androidx.compose.ui.geometry.RoundRect(Rect(topLeft, Size(side, side)), androidx.compose.ui.geometry.CornerRadius(radius)))
    }
    drawPath(clip, tile.container)
    val figure = motifPath(tile.motif, side).apply { translate(topLeft) }
    val inside = Path().apply { fillType = figure.fillType; op(figure, clip, androidx.compose.ui.graphics.PathOperation.Intersect) }
    drawPath(inside, tile.figure)
}

/** Colores de la marca: el fondo cobalto y las cuatro piezas de la moneda. */
data class BrandColors(val background: Color, val pieces: List<Color>)

val AppBrand = BrandColors(Color(0xFF2B3BF0), listOf(Color.White, Color(0xFFFFC94A), Color(0xFF9FE8C6), Color(0xFFBFD3FF)))

/**
 * La marca de MiDinero en un cuadrado de lado [side]: una moneda hecha de cuatro teselas, con la de abajo a la derecha
 * girada, como recién colocada. Es la misma del icono (tools/brand).
 */
fun DrawScope.drawBrandMark(topLeft: Offset, side: Float, brand: BrandColors = AppBrand, radius: Float = side * 0.3f, inset: Float = 0.21f) {
    drawRoundRect(brand.background, topLeft, Size(side, side), androidx.compose.ui.geometry.CornerRadius(radius))
    drawCoin(topLeft + Offset(side * inset, side * inset), side * (1f - 2 * inset), brand.pieces, side * 0.035f)
}

/**
 * Las cuatro piezas de la moneda en un cuadrado de lado [side], separadas [gap]. La de abajo a la derecha está girada
 * [turn] grados: 180 como en la marca, 0 cuando encaja y la moneda se completa.
 */
fun DrawScope.drawCoin(topLeft: Offset, side: Float, pieces: List<Color> = AppBrand.pieces, gap: Float = side * 0.06f, turn: Float = 180f) {
    val cell = (side - gap) / 2
    for (row in 0..1) for (col in 0..1) {
        val x = topLeft.x + col * (cell + gap)
        val y = topLeft.y + row * (cell + gap)
        // El vértice de cada cuarto mira al centro de la moneda
        val vertex = Offset(if (col == 0) x + cell else x, if (row == 0) y + cell else y)
        val start = if (row == 0) (if (col == 0) 180f else 270f) else (if (col == 0) 90f else 0f)
        val piece = Path().apply {
            moveTo(vertex.x, vertex.y)
            arcTo(Rect(vertex, cell), start, 90f, forceMoveTo = false)
            close()
        }
        rotate(if (row == 1 && col == 1) turn else 0f, Offset(x + cell / 2, y + cell / 2)) { drawPath(piece, pieces[row * 2 + col]) }
    }
}
