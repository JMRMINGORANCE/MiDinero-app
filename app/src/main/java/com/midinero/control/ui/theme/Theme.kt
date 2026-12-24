package com.midinero.control.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.graphics.toColorInt
import com.midinero.control.R

// Identidad de MiDinero: «mosaico». El dinero del mes es un azulejo hecho de piezas: cada categoría, una tesela.
// Lienzo casi blanco (o azul noche), teselas de tinta aguada separadas por una junta fina, azul cobalto para
// actuar y los colores de las categorías, armonizados (Tones.kt), para todo lo demás. Nada de degradados ni sombras
// salvo en lo que flota. No se usa el color dinámico del sistema.
val Navy = Color(0xFF11133A)
val Cobalt = Color(0xFF2B3BF0)

internal val LightColors = lightColorScheme(
    primary = Cobalt,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCDD3FF),
    onPrimaryContainer = Navy,
    secondary = Color(0xFF5B5F82),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE4E8F7),
    onSecondaryContainer = Navy,
    tertiary = Color(0xFF0B7A55),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFCDF3E2),
    onTertiaryContainer = Color(0xFF00301F),
    background = Color(0xFFFCFCFF),
    onBackground = Navy,
    surface = Color(0xFFFCFCFF),
    onSurface = Navy,
    surfaceVariant = Color(0xFFE4E8F7),
    onSurfaceVariant = Color(0xFF5B5F82),
    surfaceTint = Color.Transparent,
    surfaceBright = Color(0xFFFFFFFF),
    surfaceDim = Color(0xFFE4E8F7),
    surfaceContainerLowest = Color(0xFFF0F2FB),
    surfaceContainerLow = Color(0xFFF0F2FB),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFE4E8F7),
    surfaceContainerHighest = Color(0xFFD9DEF2),
    outline = Color(0xFF8D92B4),
    outlineVariant = Color(0xFFDADFF2),
    inverseSurface = Navy,
    inverseOnSurface = Color(0xFFF1F2FD),
    inversePrimary = Color(0xFF9BA6FF),
    error = Color(0xFFC9233F),
    onError = Color.White,
    errorContainer = Color(0xFFFFE1E4),
    onErrorContainer = Color(0xFF5E0A1A),
    scrim = Color(0xFF0A0C1C),
)

internal val DarkColors = darkColorScheme(
    primary = Color(0xFF9BA6FF),
    onPrimary = Color(0xFF0D1036),
    primaryContainer = Color(0xFF2E3790),
    onPrimaryContainer = Color(0xFFF1F2FD),
    secondary = Color(0xFFA6AACC),
    onSecondary = Color(0xFF0D1036),
    secondaryContainer = Color(0xFF232947),
    onSecondaryContainer = Color(0xFFF1F2FD),
    tertiary = Color(0xFF63DCAE),
    onTertiary = Color(0xFF00301F),
    tertiaryContainer = Color(0xFF123E33),
    onTertiaryContainer = Color(0xFFCDF3E2),
    background = Color(0xFF0A0C1C),
    onBackground = Color(0xFFF1F2FD),
    surface = Color(0xFF0A0C1C),
    onSurface = Color(0xFFF1F2FD),
    surfaceVariant = Color(0xFF232947),
    onSurfaceVariant = Color(0xFFA6AACC),
    surfaceTint = Color.Transparent,
    surfaceBright = Color(0xFF232947),
    surfaceDim = Color(0xFF0A0C1C),
    surfaceContainerLowest = Color(0xFF161A31),
    surfaceContainerLow = Color(0xFF161A31),
    surfaceContainer = Color(0xFF1C2140),
    surfaceContainerHigh = Color(0xFF232947),
    surfaceContainerHighest = Color(0xFF2E3558),
    outline = Color(0xFF6D7299),
    outlineVariant = Color(0xFF2A3052),
    inverseSurface = Color(0xFFF1F2FD),
    inverseOnSurface = Navy,
    inversePrimary = Cobalt,
    error = Color(0xFFFF8B98),
    onError = Color(0xFF4A0713),
    errorContainer = Color(0xFF541524),
    onErrorContainer = Color(0xFFFFDADF),
    scrim = Color(0xFF000000),
)

/** Colores de la app que Material no nombra. Los de estado van siempre acompañados de texto o icono. */
@Immutable
data class AppColors(
    /** Azul cobalto macizo: el «+», los botones principales y lo que se puede tocar para avanzar. */
    val action: Color,
    val onAction: Color,
    /** Lo elegido en un selector: tinta sobre claro y claro sobre noche. */
    val selected: Color,
    val onSelected: Color,
    /** Cobalto aguado: pestaña activa y relleno del presupuesto. */
    val wash: Color,
    val ok: Color,
    val okWash: Color,
    val warning: Color,
    val warningWash: Color,
    val over: Color,
    val overWash: Color,
    /** Calendario: de un día sin gastos al que más, en cinco pasos de cobalto, y la tinta que se lee sobre cada uno. */
    val heat: List<Color>,
    val onHeat: List<Color>,
    /** Barra de navegación flotante. */
    val dock: Color,
    /** Fondo de las hojas inferiores. */
    val sheet: Color,
)

internal val LightAppColors = AppColors(
    action = Cobalt,
    onAction = Color.White,
    selected = Navy,
    onSelected = Color(0xFFFCFCFF),
    wash = Color(0xFFCDD3FF),
    ok = Color(0xFF0B7A55),
    okWash = Color(0xFFCDF3E2),
    warning = Color(0xFF9A5B00),
    warningWash = Color(0xFFFFE6B8),
    over = Color(0xFFC9233F),
    overWash = Color(0xFFFFD9DE),
    heat = listOf(Color(0xFFF0F2FB), Color(0xFFD5DAFF), Color(0xFFA9B3FF), Color(0xFF7886FA), Cobalt),
    onHeat = listOf(Navy, Navy, Navy, Navy, Color.White),
    dock = Color(0xFFFFFFFF),
    sheet = Color(0xFFFFFFFF),
)

internal val DarkAppColors = AppColors(
    action = Color(0xFF4C5CFF),
    onAction = Color.White,
    selected = Color(0xFFF1F2FD),
    onSelected = Navy,
    wash = Color(0xFF2E3790),
    ok = Color(0xFF63DCAE),
    okWash = Color(0xFF123E33),
    warning = Color(0xFFFFC25C),
    warningWash = Color(0xFF4A3410),
    over = Color(0xFFFF8B98),
    overWash = Color(0xFF571A29),
    heat = listOf(Color(0xFF161A31), Color(0xFF29317A), Color(0xFF3F4CC4), Color(0xFF7C89FF), Color(0xFFC3CAFF)),
    onHeat = listOf(Color(0xFFF1F2FD), Color(0xFFF1F2FD), Color(0xFFF1F2FD), Navy, Navy),
    dock = Color(0xFF1C2140),
    sheet = Color(0xFF0F1227),
)

val LocalAppColors = staticCompositionLocalOf { LightAppColors }

/** Colores propios de la app en el tema actual: `MaterialTheme.app.action`. */
@Suppress("UnusedReceiverParameter")
val MaterialTheme.app: AppColors
    @Composable @ReadOnlyComposable
    get() = LocalAppColors.current

/** Separación entre teselas de un mismo grupo: la junta del mosaico. */
val Grout = 3.dp

/** Radio de las esquinas de un grupo de teselas por fuera y por dentro (donde se tocan). */
val TileOuter = 24.dp
val TileInner = 7.dp

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(13.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(TileOuter),
    extraLarge = RoundedCornerShape(32.dp),
)

/** Gabarito (licencia OFL): titulares y cifras. Geométrica, compacta y con carácter. */
val Gabarito = FontFamily(
    Font(R.font.gabarito_semibold, FontWeight.SemiBold),
    Font(R.font.gabarito_bold, FontWeight.Bold),
    Font(R.font.gabarito_extrabold, FontWeight.ExtraBold),
    Font(R.font.gabarito_extrabold, FontWeight.Black),
)

/** Figtree (licencia OFL): el resto de textos. Limpia y muy legible en pequeño. */
val Figtree = FontFamily(
    Font(R.font.figtree_regular, FontWeight.Normal),
    Font(R.font.figtree_medium, FontWeight.Medium),
    Font(R.font.figtree_semibold, FontWeight.SemiBold),
    Font(R.font.figtree_bold, FontWeight.Bold),
)

private val base = Typography()

private fun TextStyle.display(size: Float, line: Float, weight: FontWeight = FontWeight.ExtraBold, spacing: TextUnit = (-0.02).em) =
    copy(fontFamily = Gabarito, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp, letterSpacing = spacing)

private fun TextStyle.text(size: Float, line: Float, weight: FontWeight) =
    copy(fontFamily = Figtree, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp, letterSpacing = 0.sp)

private val AppTypography = Typography(
    displayLarge = base.displayLarge.display(68f, 70f, spacing = (-0.03).em),
    displayMedium = base.displayMedium.display(54f, 58f, spacing = (-0.03).em),
    displaySmall = base.displaySmall.display(42f, 46f),
    headlineLarge = base.headlineLarge.display(36f, 40f),
    headlineMedium = base.headlineMedium.display(32f, 36f),
    headlineSmall = base.headlineSmall.display(25f, 30f, spacing = (-0.015).em),
    titleLarge = base.titleLarge.display(21f, 26f, FontWeight.Bold, (-0.01).em),
    titleMedium = base.titleMedium.display(17f, 22f, FontWeight.Bold, (-0.005).em),
    titleSmall = base.titleSmall.display(15f, 20f, FontWeight.Bold, 0.em),
    bodyLarge = base.bodyLarge.text(16f, 22f, FontWeight.Medium),
    bodyMedium = base.bodyMedium.text(14.5f, 20.5f, FontWeight.Normal),
    bodySmall = base.bodySmall.text(13f, 18f, FontWeight.Medium),
    labelLarge = base.labelLarge.text(14.5f, 20f, FontWeight.Bold),
    labelMedium = base.labelMedium.text(13f, 17f, FontWeight.SemiBold),
    labelSmall = base.labelSmall.text(12f, 16f, FontWeight.SemiBold),
)

/** Colores de estado para límites y presupuestos en el tema actual (siempre acompañados de texto). */
object BudgetColors {
    val ok: Color @Composable @ReadOnlyComposable get() = LocalAppColors.current.ok
    val warning: Color @Composable @ReadOnlyComposable get() = LocalAppColors.current.warning
    val over: Color @Composable @ReadOnlyComposable get() = LocalAppColors.current.over
}

/** true si la app se está pintando en modo oscuro (por el ajuste de la app o el del sistema). */
val LocalDarkTheme = staticCompositionLocalOf { false }

/** Estilo de las cifras en listas y columnas: dígitos del mismo ancho, para que se alineen y no bailen al animarse. */
val MoneyStyle = TextStyle(fontFamily = Gabarito, fontWeight = FontWeight.Bold, letterSpacing = (-0.01).em, fontFeatureSettings = "tnum")

/** Estilo de las cifras grandes y sueltas (el total del mes): con el ancho natural de cada dígito. */
val HeroMoneyStyle = TextStyle(fontFamily = Gabarito, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.03).em)

/** [mode]: "system", "light" o "dark". */
@Composable
fun MiDineroTheme(mode: String = "system", content: @Composable () -> Unit) {
    val dark = when (mode) {
        "light" -> false
        "dark" -> true
        else -> isSystemInDarkTheme()
    }
    CompositionLocalProvider(
        LocalDarkTheme provides dark,
        LocalAppColors provides if (dark) DarkAppColors else LightAppColors,
    ) {
        MaterialTheme(
            colorScheme = if (dark) DarkColors else LightColors,
            typography = AppTypography,
            shapes = AppShapes,
            content = content,
        )
    }
}

fun parseHexColor(hex: String, fallback: Color = Color(0xFF495057)): Color =
    runCatching { Color(hex.toColorInt()) }.getOrDefault(fallback)

/** Colores de los widgets: los de la app, con el lienzo blanco en claro y azul noche en oscuro. */
val WidgetColors = androidx.glance.material3.ColorProviders(
    light = LightColors.copy(surface = Color.White, onSurface = Navy),
    dark = DarkColors.copy(surface = Color(0xFF12152B)),
)
