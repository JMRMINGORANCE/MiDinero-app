package com.midinero.control.widget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color.WHITE
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.TypedValue
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
import androidx.core.graphics.createBitmap
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.action.Action
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.midinero.control.service.AppNotifications
import com.midinero.control.ui.MainActivity
import com.midinero.control.ui.theme.Cobalt
import com.midinero.control.ui.theme.DarkAppColors
import com.midinero.control.ui.theme.LightAppColors
import com.midinero.control.ui.theme.Navy
import com.midinero.control.ui.theme.TypeCanvas

// Piezas comunes de los widgets: las mismas teselas de la app, sobre el fondo de pantalla.

/** Colores que los widgets añaden a los del tema (WidgetColors); de día y de noche los cambia el lanzador. */
internal object WidgetInk {
    val action = ColorProvider(Cobalt, DarkAppColors.action)
    val onAction = ColorProvider(Color.White, Color.White)
    /** Texto secundario y dibujo sobre el cobalto. */
    val onActionQuiet = ColorProvider(Color(0xFFD5DEFF), Color(0xFFE3E8FF))
    val waves = ColorProvider(Color(0xFF4655F7), Color(0xFF6270FF))
    /** Tesela de «te has pasado», su dibujo y su texto. */
    val over = ColorProvider(Color(0xFFFFC9BF), Color(0xFFFFB3A6))
    val overWaves = ColorProvider(Color(0xFFFFB3A6), Color(0xFFFF9C8C))
    val onOver = ColorProvider(Navy, Navy)
    val wash = ColorProvider(LightAppColors.wash, DarkAppColors.wash)
    val warningWash = ColorProvider(LightAppColors.warningWash, DarkAppColors.warningWash)
    val overWash = ColorProvider(LightAppColors.overWash, DarkAppColors.overWash)
}

/** Abre la app en [route]. */
internal fun openApp(context: Context, route: String): Action = actionStartActivity(
    Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        putExtra(AppNotifications.EXTRA_OPEN, route)
    },
)

/**
 * Tesela de un widget. Las esquinas van en el dibujo [shape] (R.drawable.widget_tile…) y no en `cornerRadius`, que no
 * hace nada antes de Android 12 ni permite que cada esquina sea distinta.
 */
@Composable
internal fun WidgetTile(
    @DrawableRes shape: Int,
    color: ColorProvider,
    modifier: GlanceModifier = GlanceModifier,
    alignment: Alignment = Alignment.TopStart,
    content: @Composable () -> Unit,
) = Box(modifier.background(ImageProvider(shape), colorFilter = ColorFilter.tint(color)), alignment, content)

@Composable
internal fun WidgetText(text: String, size: TextUnit, color: ColorProvider, modifier: GlanceModifier = GlanceModifier, weight: FontWeight = FontWeight.Medium, maxLines: Int = 1) =
    Text(text, modifier, TextStyle(color = color, fontSize = size, fontWeight = weight), maxLines)

/** Cifra con la letra de la app: los widgets solo admiten las del sistema, así que se dibuja aparte y se tiñe. */
@Composable
internal fun WidgetMoney(text: String, size: Int, color: ColorProvider, modifier: GlanceModifier = GlanceModifier) {
    Image(ImageProvider(moneyBitmap(LocalContext.current, text, size)), contentDescription = text, modifier = modifier, colorFilter = ColorFilter.tint(color))
}

private fun moneyBitmap(context: Context, text: String, size: Int): Bitmap =
    TypeCanvas(context).moneyBitmap(text, TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, size.toFloat(), context.resources.displayMetrics))

/** Relleno de una tesela de [size] con las esquinas [corners] (dp: ↖, ↗, ↘, ↙) hasta [ratio], en blanco para teñirlo. */
internal fun fillBitmap(context: Context, size: DpSize, corners: List<Int>, ratio: Float): Bitmap {
    val density = context.resources.displayMetrics.density
    val w = size.width.value * density
    val h = size.height.value * density
    val bitmap = createBitmap(w.toInt().coerceAtLeast(1), h.toInt().coerceAtLeast(1))
    val tile = Path().apply { addRoundRect(RectF(0f, 0f, w, h), corners.flatMap { r -> listOf(r * density, r * density) }.toFloatArray(), Path.Direction.CW) }
    if (ratio < 1f) {
        val end = 9 * density
        tile.op(Path().apply { addRoundRect(RectF(-end, 0f, maxOf(w * ratio, end), h), end, end, Path.Direction.CW) }, Path.Op.INTERSECT)
    }
    Canvas(bitmap).drawPath(tile, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = WHITE })
    return bitmap
}
