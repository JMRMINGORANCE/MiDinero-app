package com.midinero.control.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.midinero.control.domain.formatCents
import kotlin.math.roundToLong

// Movimiento: las teselas se colocan una a una al entrar, se hunden al tocarlas y las cifras cuentan.

/** Encoge un poco el elemento mientras se pulsa y rebota al soltar. */
fun Modifier.pressScale(source: InteractionSource, pressedScale: Float = 0.965f): Modifier = composed {
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) pressedScale else 1f,
        spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium),
        label = "press",
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Progreso de 0 a 1 de la entrada de una pantalla; se reinicia cada vez que la pantalla aparece y no empieza hasta que
 * tiene qué enseñar ([ready]).
 */
@Composable
fun rememberEntrance(ready: Boolean = true): State<Float> {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(ready) { if (ready) progress.animateTo(1f, tween(durationMillis = 620, easing = FastOutSlowInEasing)) }
    return progress.asState()
}

/**
 * Aparece un instante después que el resto. Para los avisos de «aún no hay nada»: si la lista solo está terminando de
 * leerse, no da tiempo a verlos. Solo toca el dibujo.
 */
fun Modifier.appearLate(): Modifier = composed {
    val shown = remember { Animatable(0f) }
    LaunchedEffect(Unit) { shown.animateTo(1f, tween(durationMillis = 220, delayMillis = 160)) }
    graphicsLayer { alpha = shown.value }
}

/**
 * Entrada escalonada: el elemento [index] se coloca un poco después que el anterior, como quien pone una tesela.
 * Solo toca el dibujo (no la composición) y no cambia la semántica.
 */
fun Modifier.entrance(progress: State<Float>, index: Int): Modifier = composed {
    val distance = with(LocalDensity.current) { 18.dp.toPx() }
    graphicsLayer {
        val t = (progress.value * 1.8f - index.coerceAtMost(8) * 0.1f).coerceIn(0f, 1f)
        alpha = t
        translationY = (1f - t) * distance
        val scale = 0.97f + 0.03f * t
        scaleX = scale
        scaleY = scale
    }
}

/** Importe que cuenta hasta su valor al aparecer o cambiar. Para los lectores de pantalla y los tests es el valor final. */
@Composable
fun AnimatedMoney(
    cents: Long,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    prefix: String = "",
) {
    val animated = remember { Animatable(0f) }
    LaunchedEffect(cents) { animated.animateTo(cents.toFloat(), tween(durationMillis = 750, easing = FastOutSlowInEasing)) }
    val final = prefix + formatCents(cents)
    FitText(prefix + formatCents(animated.value.roundToLong()), style = style, color = color, modifier = modifier.clearAndSetSemantics { text = AnnotatedString(final) })
}

/** Proporción animada (barras, anillos) desde 0 hasta [target]. */
@Composable
fun animatedRatio(target: Float, delayMillis: Int = 0): Float {
    val value = remember { Animatable(0f) }
    LaunchedEffect(target) { value.animateTo(target, tween(durationMillis = 800, delayMillis = delayMillis, easing = FastOutSlowInEasing)) }
    return value.value
}

/**
 * Texto de una línea que encoge la letra lo justo para caber a lo ancho, en vez de cortarse (cifras largas, letra
 * grande). El alto no se limita: la línea mide siempre lo mismo y, si faltara un píxel, se encogería al mínimo.
 */
@Composable
fun FitText(text: String, style: TextStyle, modifier: Modifier = Modifier, color: Color = Color.Unspecified) {
    val resolved = if (color != Color.Unspecified) color
    else if (style.color != Color.Unspecified) style.color
    else LocalContentColor.current
    val max = if (style.fontSize.isSp) style.fontSize else MaterialTheme.typography.bodyLarge.fontSize
    BasicText(
        text,
        modifier = modifier.wrapContentHeight(unbounded = true),
        style = style.copy(color = resolved),
        maxLines = 1,
        autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = max),
    )
}
