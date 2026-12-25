package com.midinero.control.wear

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.itemsIndexed
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.Icon
import androidx.wear.compose.material.PositionIndicator
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Text
import com.midinero.control.link.WatchCategory
import com.midinero.control.ui.theme.drawCoin
import com.midinero.control.ui.theme.motifFor
import com.midinero.control.ui.theme.tileMotif
import kotlinx.coroutines.delay

/** Lo tecleado («12,5») a céntimos. */
fun typedToCents(typed: String): Long {
    if (typed.isEmpty()) return 0
    val parts = typed.split('.')
    val whole = parts[0].ifEmpty { "0" }.toLongOrNull() ?: return 0
    val decimals = parts.getOrNull(1).orEmpty().padEnd(2, '0').take(2).toLongOrNull() ?: 0
    return whole * 100 + decimals
}

/** Añade una tecla a lo tecleado respetando el formato: hasta 6 cifras enteras y 2 decimales. */
fun typeKey(typed: String, key: Char): String = when {
    key == '.' -> if ('.' in typed) typed else typed.ifEmpty { "0" } + "."
    '.' in typed -> if (typed.substringAfter('.').length >= 2) typed else typed + key
    typed == "0" -> key.toString()
    typed.length >= 6 -> typed
    else -> typed + key
}

/** Lo tecleado tal cual se ve, con separadores y moneda («1.234,5 €»). */
fun typedLabel(typed: String, english: Boolean = WatchStore.english): String {
    val s = WatchStore.state.value
    val symbol = s.currencySymbol.ifBlank { "€" }
    val first = s.symbolFirst || (english && symbol == "€")
    if (typed.isEmpty()) return if (first) "${symbol}0" else "0 $symbol"
    val whole = typed.substringBefore('.').ifEmpty { "0" }
    val grouped = whole.reversed().chunked(3).joinToString(if (english) "," else ".").reversed()
    val number = if ('.' in typed) grouped + (if (english) "." else ",") + typed.substringAfter('.') else grouped
    return if (first) "$symbol$number" else "$number $symbol"
}

/**
 * Teclado numérico que llena la pantalla: las teclas son teselas que corta el borde del reloj, y la de seguir, una
 * columna a la derecha, como el «=» de una calculadora.
 */
@Composable
fun AmountScreen(onNext: (Long) -> Unit) {
    var typed by rememberSaveable { mutableStateOf("") }
    val view = LocalView.current
    val cents = typedToCents(typed)
    fun type(next: String) {
        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        typed = next
    }
    val joined = Arrangement.spacedBy(Grout)
    Column(Modifier.fillMaxSize().background(W.Black).clip(screenShape()), verticalArrangement = joined) {
        Box(Modifier.fillMaxWidth().weight(50f).padding(start = 48.dp.s(), end = 48.dp.s(), bottom = 3.dp.s()), contentAlignment = Alignment.BottomCenter) {
            FitText(typedLabel(typed), title(29.sp.s(), if (cents > 0) W.Text else W.Soft, FontWeight.ExtraBold), min = 14.sp)
        }
        Row(Modifier.fillMaxWidth().weight(126f), horizontalArrangement = joined) {
            Column(Modifier.weight(174f), verticalArrangement = joined) {
                listOf("123", "456", "789").forEach { row ->
                    Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = joined) {
                        row.forEachIndexed { i, digit -> Key(digit.toString(), start = if (i == 0) 9.dp.s() else 0.dp) { type(typeKey(typed, digit)) } }
                    }
                }
            }
            val ready = cents > 0
            Box(
                Modifier.weight(51f).fillMaxHeight().clip(RoundedCornerShape(TileInner)).background(if (ready) W.Action else W.Tile)
                    .clickable(enabled = ready, role = Role.Button) { view.performHapticFeedback(HapticFeedbackConstants.CONFIRM); onNext(cents) }
                    .semantics { contentDescription = tr("Siguiente: elegir categoría", "Next: choose category") },
                contentAlignment = Alignment.Center,
            ) { Icon(WatchIcons.Check, contentDescription = null, tint = if (ready) W.OnAction else W.Soft, modifier = Modifier.padding(end = 4.dp.s()).size(26.dp.s())) }
        }
        // Abajo la pantalla se estrecha: tres teclas centradas en lo que queda a la vista
        Row(Modifier.fillMaxWidth().weight(41f), horizontalArrangement = joined) {
            val point = if (WatchStore.english) "." else ","
            Key(point, description = tr("Coma", "Decimal point"), color = W.TileHigh, weight = 84f, start = 42.dp.s(), bottom = 5.dp.s()) { type(typeKey(typed, '.')) }
            Key("0", weight = 57f, bottom = 5.dp.s()) { type(typeKey(typed, '0')) }
            Key("", description = tr("Borrar", "Delete"), color = W.TileHigh, weight = 84f, end = 40.dp.s(), bottom = 5.dp.s(), onLongClick = { type("") }) { type(typed.dropLast(1)) }
        }
    }
}

/** Una tecla. [start], [end] y [bottom] compensan lo que corta el borde redondo; sin [text] es la de borrar. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RowScope.Key(
    text: String,
    description: String = text,
    color: Color = W.Tile,
    weight: Float = 1f,
    start: Dp = 0.dp,
    end: Dp = 0.dp,
    bottom: Dp = 0.dp,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    Box(
        Modifier.weight(weight).fillMaxHeight().clip(RoundedCornerShape(TileInner)).background(color)
            .combinedClickable(role = Role.Button, onLongClick = onLongClick, onClick = onClick)
            .semantics { contentDescription = description }
            .padding(start = start, end = end, bottom = bottom),
        contentAlignment = Alignment.Center,
    ) {
        if (text.isEmpty()) Icon(WatchIcons.Backspace, contentDescription = null, tint = W.Text, modifier = Modifier.size(20.dp.s()))
        else Text(text, style = title(21.sp.s()), maxLines = 1)
    }
}

/** Elegir en qué ha sido el gasto: un mosaico con las categorías más usadas primero. */
@Composable
fun CategoryScreen(amountCents: Long, categories: List<WatchCategory>, note: String = "", onPick: (WatchCategory?) -> Unit) {
    val listState = rememberScalingLazyListState()
    val rows = categories.chunked(2)
    Scaffold(positionIndicator = { PositionIndicator(scalingLazyListState = listState) }) {
        ScalingLazyColumn(
            modifier = Modifier.fillMaxSize().background(W.Black),
            state = listState,
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 28.dp),
            verticalArrangement = Arrangement.spacedBy(Grout),
        ) {
            item {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().padding(bottom = 7.dp)) {
                    Text(styledMoney(formatMoney(amountCents)), style = title(28.sp, weight = FontWeight.ExtraBold), maxLines = 1)
                    if (note.isNotBlank()) Text("«$note»", style = label(13.sp, W.Text, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(tr("¿En qué ha sido?", "What was it for?"), style = label(13.sp))
                }
            }
            itemsIndexed(rows) { i, row ->
                Row(horizontalArrangement = Arrangement.spacedBy(Grout)) {
                    row.forEachIndexed { j, c ->
                        val top = if (i == 0) TileOuter else TileInner
                        PickTile(c, RoundedCornerShape(topStart = if (j == 0) top else TileInner, topEnd = if (j == row.lastIndex) top else TileInner, bottomStart = TileInner, bottomEnd = TileInner)) { onPick(c) }
                    }
                }
            }
            item {
                Box(
                    Modifier.fillMaxWidth().clip(rowShape(if (rows.isEmpty()) 0 else 1, if (rows.isEmpty()) 1 else 2)).background(W.TileHigh)
                        .clickable(role = Role.Button) { onPick(null) }.heightIn(min = 52.dp).padding(horizontal = 14.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (note.isNotBlank()) tr("Que la elija el móvil", "Let the phone choose") else tr("Sin categoría", "No category"),
                        style = label(14.sp, W.Text, FontWeight.SemiBold), textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
private fun RowScope.PickTile(category: WatchCategory, shape: Shape, onClick: () -> Unit) {
    val tone = tone(category.color)
    Column(
        Modifier.weight(1f).clip(shape).background(tone.container).tileMotif(motifFor(category.emoji), tone.motif, share = 0.8f)
            .clickable(role = Role.Button, onClick = onClick).padding(start = 11.dp, end = 8.dp, top = 9.dp, bottom = 8.dp),
    ) {
        Text(category.emoji, fontSize = 20.sp)
        Spacer(Modifier.height(5.dp))
        FitText(category.name, label(13.sp, tone.content, FontWeight.Bold), Modifier.fillMaxWidth(), align = TextAlign.Start)
    }
}

/** Confirmación: la pieza que faltaba gira hasta encajar, la moneda se completa y se vuelve a la esfera. */
@Composable
fun DoneScreen(amountCents: Long, category: String, onDone: () -> Unit) {
    val turn = remember { Animatable(180f) }
    LaunchedEffect(Unit) {
        turn.animateTo(0f, spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessLow))
        delay(800)
        onDone()
    }
    Column(
        Modifier.fillMaxSize().background(W.Black).padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Canvas(Modifier.size(66.dp.s()).graphicsLayer { val pop = 0.86f + 0.14f * (1f - turn.value / 180f); scaleX = pop; scaleY = pop }) {
            drawCoin(Offset.Zero, size.width, turn = turn.value)
        }
        Spacer(Modifier.height(10.dp))
        Text(tr("Apuntado", "Saved"), style = title(16.sp, W.Ok))
        Text(styledMoney(formatMoney(amountCents)), style = title(30.sp, weight = FontWeight.ExtraBold), maxLines = 1)
        Text(category, style = label(14.sp, W.Text, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(tr("Se guarda en el móvil", "It goes to your phone"), style = label(12.sp), textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
    }
}
