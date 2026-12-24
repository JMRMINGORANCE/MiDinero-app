package com.midinero.control.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.midinero.control.data.Category
import com.midinero.control.domain.TileTones
import java.util.concurrent.ConcurrentHashMap

/** Los tonos de una tesela como colores de Compose (ver [TileTones]). */
@Immutable
data class Tone(val container: Color, val motif: Color, val content: Color, val vivid: Color, val soft: Color)

private val cache = ConcurrentHashMap<Long, Tone>()

/** Tonos de [color] para el tema actual. Se calculan una vez por color. */
@Composable
@ReadOnlyComposable
fun toneOf(color: Color): Tone = toneOf(color, LocalDarkTheme.current)

fun toneOf(color: Color, dark: Boolean): Tone {
    val argb = color.toArgb()
    val key = (argb.toLong() shl 1) or (if (dark) 1L else 0L)
    return cache.getOrPut(key) {
        val t = TileTones.of(argb, dark)
        Tone(Color(t.container), Color(t.motif), Color(t.content), Color(t.vivid), Color(t.soft))
    }
}

/** Tonos de una categoría; sin categoría, los neutros de «por clasificar». */
@Composable
@ReadOnlyComposable
fun toneOf(category: Category?): Tone = toneOf(category?.let { parseHexColor(it.colorHex) } ?: NoCategory)

/** Color de lo que aún no tiene categoría. */
val NoCategory = Color(0xFF6A6F8F)
