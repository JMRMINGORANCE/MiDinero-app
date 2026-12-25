package com.midinero.control.domain

/** Rectángulo de una pieza del mosaico, en las mismas unidades que el lienzo. */
data class TileRect(val x: Float, val y: Float, val width: Float, val height: Float) {
    val right get() = x + width
    val bottom get() = y + height
}

/** Una pieza del mosaico de un mes: el índice de su categoría en la lista original, o null para «el resto». */
data class MosaicPiece(val index: Int?, val value: Long, val rect: TileRect)

/**
 * Reparte un rectángulo entre cantidades con áreas proporcionales y piezas lo más cuadradas posible
 * (algoritmo «squarified treemap» de Bruls, Huizing y Van Wijk).
 */
object Treemap {

    /** Áreas para [values] (ya ordenados de mayor a menor), en el mismo orden. */
    fun squarify(values: List<Double>, width: Float, height: Float): List<TileRect> {
        val total = values.sum()
        if (total <= 0 || width <= 0 || height <= 0) return values.map { TileRect(0f, 0f, 0f, 0f) }
        val scale = width.toDouble() * height / total
        val areas = values.map { it * scale }
        val out = ArrayList<TileRect>(values.size)
        var x = 0.0
        var y = 0.0
        var w = width.toDouble()
        var h = height.toDouble()
        var i = 0
        while (i < areas.size) {
            val side = minOf(w, h)
            var end = i + 1
            // Se añaden piezas a la fila mientras la peor proporción no empeore
            while (end < areas.size && worst(areas, i, end + 1, side) <= worst(areas, i, end, side)) end++
            val row = areas.subList(i, end)
            val thickness = if (side > 0) row.sum() / side else 0.0
            var offset = 0.0
            row.forEach { a ->
                val length = if (thickness > 0) a / thickness else 0.0
                out += if (w >= h) TileRect(x.toFloat(), (y + offset).toFloat(), thickness.toFloat(), length.toFloat())
                else TileRect((x + offset).toFloat(), y.toFloat(), length.toFloat(), thickness.toFloat())
                offset += length
            }
            if (w >= h) { x += thickness; w -= thickness } else { y += thickness; h -= thickness }
            i = end
        }
        return out
    }

    private fun worst(areas: List<Double>, from: Int, to: Int, side: Double): Double {
        var sum = 0.0
        var max = 0.0
        var min = Double.MAX_VALUE
        for (k in from until to) { sum += areas[k]; max = maxOf(max, areas[k]); min = minOf(min, areas[k]) }
        if (sum <= 0 || min <= 0) return Double.MAX_VALUE
        return maxOf(side * side * max / (sum * sum), sum * sum / (side * side * min))
    }

    /**
     * Mosaico de un mes: [values] sin ordenar. Todas las piezas se pueden tocar (al menos [minSide] de lado): las muy
     * pequeñas se dibujan un poco más grandes de lo que les toca, aunque su cifra es la real, y las que ni así caben
     * se juntan en «el resto», que va siempre al final. Las juntas que casi coinciden se alinean (ver [align]).
     */
    fun mosaic(values: List<Long>, width: Float, height: Float, minSide: Float, maxPieces: Int = 9): List<MosaicPiece> {
        val sorted = values.withIndex().filter { it.value > 0 }.sortedByDescending { it.value }
        val total = sorted.sumOf { it.value }
        var pieces = emptyList<MosaicPiece>()
        for (keep in minOf(sorted.size, maxPieces) downTo 1) for (floor in FLOORS) {
            pieces = align(layOut(sorted, keep, total * floor, width, height), within = minSide / 8)
            if (pieces.none { it.rect.width < minSide || it.rect.height < minSide }) return pieces
        }
        return pieces
    }

    /** Las [keep] mayores, cada una en su pieza y ninguna con menos área de la que daría [floor], y el resto en otra. */
    private fun layOut(sorted: List<IndexedValue<Long>>, keep: Int, floor: Double, width: Float, height: Float): List<MosaicPiece> {
        val rest = sorted.drop(keep)
        val restValue = rest.sumOf { it.value }
        val shown = sorted.take(keep).map { it.value } + listOfNotNull(restValue.takeIf { it > 0 })
        return squarify(shown.map { maxOf(it.toDouble(), floor) }, width, height).mapIndexed { i, r ->
            when {
                i < keep -> MosaicPiece(sorted[i].index, sorted[i].value, r)
                // Una sola categoría suelta no necesita llamarse «resto»
                rest.size == 1 -> MosaicPiece(rest[0].index, restValue, r)
                else -> MosaicPiece(null, restValue, r)
            }
        }
    }

    /**
     * Lleva al mismo sitio las juntas que casi coinciden (a [within] o menos): dos piezas vecinas de tamaño parecido quedan
     * alineadas en vez de parecer un descuadre, y sus áreas apenas cambian.
     */
    private fun align(pieces: List<MosaicPiece>, within: Float): List<MosaicPiece> {
        if (pieces.size < 3) return pieces
        val x = joints(pieces.flatMap { listOf(it.rect.x, it.rect.right) }, within)
        val y = joints(pieces.flatMap { listOf(it.rect.y, it.rect.bottom) }, within)
        return pieces.map { p ->
            val (left, top) = x(p.rect.x) to y(p.rect.y)
            p.copy(rect = TileRect(left, top, x(p.rect.right) - left, y(p.rect.bottom) - top))
        }
    }

    /** Dónde va cada junta de [edges] tras unir las vecinas, de la pareja más próxima a la más lejana. Los bordes no se mueven. */
    private fun joints(edges: List<Float>, within: Float): (Float) -> Float {
        val (first, last) = edges.min() to edges.max()
        class Joint(val from: Float, val to: Float) {
            val at = if (from == first) first else if (to == last) last else (from + to) / 2
        }
        val joints = edges.distinct().sorted().map { Joint(it, it) }.toMutableList()
        while (joints.size > 2) {
            val i = (1 until joints.size).minBy { joints[it].at - joints[it - 1].at }
            if (joints[i].at - joints[i - 1].at > within) break
            joints[i - 1] = Joint(joints[i - 1].from, joints.removeAt(i).to)
        }
        return { edge -> joints.first { edge <= it.to }.at }
    }

    /** Parte del dibujo que ocupa, como poco, una pieza: primero se prueba con la menor. */
    private val FLOORS = doubleArrayOf(0.035, 0.05, 0.065, 0.08)
}

/** Escala de los gráficos de teselas: cuánto vale cada una ([unit], en céntimos) y cuántas caben ([tiles]). */
data class TileScale(val unit: Long, val tiles: Int) {
    companion object {
        /** La cifra redonda (1, 2, 2,5 o 5 por una potencia de diez) con la que [max] sale en 5 a 9 teselas. */
        fun of(max: Long, limit: Int = 9): TileScale {
            var power = 1L
            while (true) {
                for (step in longArrayOf(10, 20, 25, 50)) {
                    val unit = step * power / 10
                    if (unit < 1 || step * power % 10 != 0L) continue
                    val tiles = ((max + unit - 1) / unit).coerceAtLeast(1)
                    if (tiles <= limit) return TileScale(unit, tiles.toInt())
                }
                power *= 10
            }
        }
    }
}
