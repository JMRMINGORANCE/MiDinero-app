package com.midinero.control.wear

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Colors
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.Typography
import com.midinero.control.domain.moneyParts
import com.midinero.control.ui.theme.Tone
import com.midinero.control.ui.theme.toneOf

// MiDinero en el reloj: el mismo mosaico de la app en oscuro, sobre negro puro (ahorra batería en OLED y se funde con
// el bisel). La pantalla redonda es una moneda partida en teselas: el borde las corta y la junta las separa.

/** Colores del reloj. Los de estado van siempre acompañados de texto o icono. */
object W {
    val Black = Color(0xFF000000)
    val Tile = Color(0xFF1B2040)
    val TileHigh = Color(0xFF2A3156)
    val Text = Color(0xFFF1F2FD)
    val Soft = Color(0xFFB0B4D4)

    /** Cobalto: la cifra de hoy y lo que se pulsa para seguir. */
    val Action = Color(0xFF4C5CFF)
    val ActionWaves = Color(0xFF6270FF)
    val OnAction = Color(0xFFFFFFFF)
    val OnActionQuiet = Color(0xFFE3E8FF)

    /** Cobalto claro: el «+», la curva y los distintivos. */
    val Accent = Color(0xFFBFC7FF)
    val OnAccent = Color(0xFF0D1036)

    /** Relleno del presupuesto: bien, deprisa y pasado. */
    val Wash = Color(0xFF3541A6)
    val WarningWash = Color(0xFF6B4A0E)
    val OverWash = Color(0xFF7A2438)

    val Ok = Color(0xFF63DCAE)
    val OkWash = Color(0xFF123E33)
    val Warning = Color(0xFFFFC25C)
    val Over = Color(0xFFFF8B98)

    /** Tesela de «te has pasado». */
    val OverTile = Color(0xFFFFB3A6)
    val OverWaves = Color(0xFFFF9C8C)
    val OnOverTile = Color(0xFF11133A)
}

/** Junta entre teselas y radio de sus esquinas: por dentro, donde se tocan, y por fuera del grupo. */
val Grout = 3.dp
val TileInner = 7.dp
val TileOuter = 24.dp

/** Gabarito (licencia OFL): titulares y cifras. */
val Gabarito = FontFamily(
    Font(R.font.gabarito_bold, FontWeight.Bold),
    Font(R.font.gabarito_extrabold, FontWeight.ExtraBold),
)

/** Figtree (licencia OFL): el resto de textos. */
val Figtree = FontFamily(
    Font(R.font.figtree_medium, FontWeight.Medium),
    Font(R.font.figtree_semibold, FontWeight.SemiBold),
    Font(R.font.figtree_bold, FontWeight.Bold),
)

/** Cifras y titulares. */
fun title(size: TextUnit, color: Color = W.Text, weight: FontWeight = FontWeight.Bold) =
    TextStyle(fontFamily = Gabarito, fontWeight = weight, fontSize = size, color = color, letterSpacing = (-0.01).em)

fun label(size: TextUnit = 12.sp, color: Color = W.Soft, weight: FontWeight = FontWeight.Medium) =
    TextStyle(fontFamily = Figtree, fontWeight = weight, fontSize = size, color = color)

@Composable
fun WatchTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colors = Colors(
            primary = W.Accent, onPrimary = W.OnAccent, secondary = W.Accent, onSecondary = W.OnAccent,
            background = W.Black, onBackground = W.Text, surface = W.Tile, onSurface = W.Text, error = W.Over,
        ),
        typography = Typography(defaultFontFamily = Figtree),
        content = content,
    )
}

/** Escala para que todo quepa igual en relojes pequeños y grandes (diseñado para 225 dp). */
@Composable
@ReadOnlyComposable
fun scale(): Float = (LocalConfiguration.current.screenWidthDp / 225f).coerceIn(0.85f, 1.25f)

@Composable
@ReadOnlyComposable
fun Dp.s(): Dp = this * scale()

@Composable
@ReadOnlyComposable
fun TextUnit.s(): TextUnit = this * scale()

/** La forma de la pantalla: lo que la llena entera se recorta con ella. */
@Composable
@ReadOnlyComposable
fun screenShape(): Shape = if (LocalConfiguration.current.isScreenRound) CircleShape else RoundedCornerShape(TileOuter)

/** Esquinas de la fila [index] de un grupo de [count] teselas apiladas. */
fun rowShape(index: Int, count: Int): Shape {
    val top = if (index == 0) TileOuter else TileInner
    val bottom = if (index == count - 1) TileOuter else TileInner
    return RoundedCornerShape(top, top, bottom, bottom)
}

/** Tonos de una categoría sobre el fondo oscuro del reloj. */
fun tone(argb: Int): Tone = toneOf(Color(argb), dark = true)

/** «24,60 €» con los decimales y la moneda más pequeños que los enteros. */
fun styledMoney(money: String): AnnotatedString {
    val parts = moneyParts(money)
    val small = SpanStyle(fontSize = 0.6.em)
    return buildAnnotatedString {
        withStyle(small) { append(parts.before) }
        append(parts.whole)
        withStyle(small) { append(parts.decimals + parts.after) }
    }
}

/** Texto que encoge si no cabe en [lines] líneas (importes largos, letra grande, relojes pequeños). */
@Composable
fun FitText(text: AnnotatedString, style: TextStyle, modifier: Modifier = Modifier, min: TextUnit = 10.sp, align: TextAlign = TextAlign.Center, lines: Int = 1) = BasicText(
    text,
    modifier = modifier.wrapContentHeight(unbounded = true),
    style = style.copy(textAlign = align),
    maxLines = lines,
    autoSize = TextAutoSize.StepBased(minFontSize = min, maxFontSize = style.fontSize),
)

@Composable
fun FitText(text: String, style: TextStyle, modifier: Modifier = Modifier, min: TextUnit = 10.sp, align: TextAlign = TextAlign.Center, lines: Int = 1) =
    FitText(AnnotatedString(text), style, modifier, min, align, lines)

/** Emoji de la categoría en una tesela de su color. */
@Composable
fun EmojiBadge(emoji: String, color: Int, size: Dp = 32.dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.34f)).background(tone(color).container), contentAlignment = Alignment.Center) {
        Text(emoji, fontSize = (size.value * 0.5f).sp)
    }
}
