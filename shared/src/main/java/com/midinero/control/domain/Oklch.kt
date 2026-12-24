package com.midinero.control.domain

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Color en OKLCH: luminosidad [l] (0..1), croma [c] y matiz [h] en grados.
 * Con la misma luminosidad, dos matices se ven igual de claros: así cualquier color que elija la persona
 * (o el de una categoría) da teselas que combinan entre sí y siempre se leen.
 */
data class Oklch(val l: Double, val c: Double, val h: Double) {

    /** Color sRGB (0xAARRGGBB, opaco). Si no cabe en sRGB se baja el croma, sin cambiar de matiz ni de luminosidad. */
    fun toArgb(): Int {
        if (fits(c)) return pack(linear(c))
        var low = 0.0
        var high = c
        repeat(16) {
            val mid = (low + high) / 2
            if (fits(mid)) low = mid else high = mid
        }
        return pack(linear(low))
    }

    private fun fits(chroma: Double) = linear(chroma).all { it in -0.0005..1.0005 }

    private fun linear(chroma: Double): DoubleArray {
        val rad = Math.toRadians(h)
        val a = chroma * cos(rad)
        val b = chroma * sin(rad)
        val lp = (l + 0.3963377774 * a + 0.2158037573 * b).pow(3)
        val mp = (l - 0.1055613458 * a - 0.0638541728 * b).pow(3)
        val sp = (l - 0.0894841775 * a - 1.2914855480 * b).pow(3)
        return doubleArrayOf(
            4.0767416621 * lp - 3.3077115913 * mp + 0.2309699292 * sp,
            -1.2684380046 * lp + 2.6097574011 * mp - 0.3413193965 * sp,
            -0.0041960863 * lp - 0.7034186147 * mp + 1.7076147010 * sp,
        )
    }

    private fun pack(rgb: DoubleArray): Int {
        fun channel(v: Double): Int {
            val x = v.coerceIn(0.0, 1.0)
            val s = if (x <= 0.0031308) 12.92 * x else 1.055 * x.pow(1 / 2.4) - 0.055
            return (s * 255).roundToInt()
        }
        return (0xFF shl 24) or (channel(rgb[0]) shl 16) or (channel(rgb[1]) shl 8) or channel(rgb[2])
    }

    companion object {
        fun of(argb: Int): Oklch {
            fun channel(shift: Int): Double {
                val s = ((argb shr shift) and 0xFF) / 255.0
                return if (s <= 0.04045) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
            }
            val r = channel(16)
            val g = channel(8)
            val b = channel(0)
            val l = cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
            val m = cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
            val s = cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
            val lab = 0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s
            val a = 1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s
            val bb = 0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s
            return Oklch(lab, hypot(a, bb), (Math.toDegrees(atan2(bb, a)) + 360) % 360)
        }
    }
}

/**
 * Los tonos de una tesela a partir de un color cualquiera, para fondo claro u oscuro.
 * [container] fondo de la tesela, [motif] su dibujo, [content] texto encima, [vivid] barras y anillos sobre las
 * superficies de la app y [soft] fondo tenue bajo texto normal.
 */
data class TileTones(val container: Int, val motif: Int, val content: Int, val vivid: Int, val soft: Int) {
    companion object {
        fun of(argb: Int, dark: Boolean): TileTones {
            val (light, chroma, original) = Oklch.of(argb)
            // Al igualar la luminosidad, dos colores que solo se distinguían en ella (un morado y otro más oscuro)
            // quedarían iguales: los claros giran un poco hacia el amarillo, los oscuros hacia el azul y además bajan
            val lift = light - 0.58
            val towards = if (lift > 0) 100.0 else 265.0
            val hue = (original + (150 * abs(lift) * sin(Math.toRadians(towards - original))).coerceIn(-14.0, 14.0) + 360) % 360
            val shade = (lift * 0.5).coerceIn(-0.045, 0.0)
            // Los grises se quedan grises; el resto lleva todo el croma
            val k = min(1.0, chroma / 0.09)
            // El amarillo necesita más luz y más croma para no parecer barro
            val distance = abs((hue - 92 + 540) % 360 - 180)
            val yellow = if (distance < 48) 1 - (distance / 48).pow(2) else 0.0
            /** [l] y [c] del tono, lo que gana el amarillo ([up], [extra]) y cuánto le afecta que el color sea oscuro. */
            fun tone(l: Double, c: Double, up: Double = 0.0, extra: Double = 0.0, dim: Double = 0.0) =
                Oklch(l + up * yellow + shade * dim, (c + extra * yellow) * k, hue).toArgb()
            return if (dark) TileTones(
                container = tone(0.755, 0.115, 0.05, 0.02, dim = 1.0),
                motif = tone(0.685, 0.14, 0.05, 0.02, dim = 1.0),
                content = tone(0.18, 0.055),
                vivid = tone(0.745, 0.14, 0.03, dim = 0.5),
                soft = tone(0.363, 0.08, 0.005, dim = 0.5),
            ) else TileTones(
                container = tone(0.862, 0.092, 0.035, 0.045, dim = 1.0),
                motif = tone(0.785, 0.13, 0.045, 0.03, dim = 1.0),
                content = tone(0.27, 0.085),
                vivid = tone(0.585, 0.18, 0.02, dim = 0.5),
                soft = tone(0.907, 0.06, 0.02, 0.025, dim = 0.15),
            )
        }
    }
}
