package com.midinero.control.wear

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.AutoCenteringParams
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.ScalingLazyColumnDefaults
import androidx.wear.compose.foundation.lazy.itemsIndexed
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.Icon
import androidx.wear.compose.material.PositionIndicator
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TimeText
import androidx.wear.compose.material.TimeTextDefaults
import androidx.wear.compose.material.scrollAway
import com.midinero.control.link.WatchCategory
import com.midinero.control.link.WatchMovement
import com.midinero.control.link.WatchState
import com.midinero.control.ui.theme.Motif
import com.midinero.control.ui.theme.drawCoin
import com.midinero.control.ui.theme.motifFor
import com.midinero.control.ui.theme.tileMotif

@Composable
fun HomeScreen(
    state: WatchState,
    pending: List<PendingEntry>,
    now: Long,
    onAdd: () -> Unit,
    onSync: () -> Unit,
    onSettings: () -> Unit,
    onVoice: (() -> Unit)? = null,
) {
    val listState = rememberScalingLazyListState(initialCenterItemIndex = 0)
    val screen = LocalConfiguration.current.screenWidthDp.dp
    val waiting = remember(pending) { pending.sortedByDescending { it.time } }
    val movements = waiting.size + state.recent.size
    Scaffold(
        // La hora va sobre la tesela de hoy y se va con ella al bajar, para no tapar lo de debajo
        timeText = {
            TimeText(
                Modifier.scrollAway(listState, itemIndex = 0),
                timeTextStyle = TimeTextDefaults.timeTextStyle(color = if (state.todayOver) W.OnOverTile else W.Text),
            )
        },
        positionIndicator = { PositionIndicator(scalingLazyListState = listState) },
    ) {
        ScalingLazyColumn(
            modifier = Modifier.fillMaxSize().background(W.Black),
            state = listState,
            autoCentering = AutoCenteringParams(itemIndex = 0),
            contentPadding = PaddingValues(bottom = 34.dp),
            // La esfera ocupa la pantalla entera: sin encoger ni apagar mucho lo que toca los bordes
            scalingParams = ScalingLazyColumnDefaults.scalingParams(edgeScale = 0.9f, edgeAlpha = 0.7f),
            verticalArrangement = Arrangement.spacedBy(Grout),
        ) {
            item { Dial(state, Modifier.size(screen), onAdd, onSync, onVoice) }
            if (state.isEmpty) return@ScalingLazyColumn
            val curve = state.curve.size > 1 && state.spent.isNotBlank()
            if (state.versus.isNotBlank()) item { VersusTile(state, last = !curve) }
            if (curve) item { CurveTile(state, first = state.versus.isBlank()) }
            if (movements > 0) item { Header(tr("Últimos movimientos", "Latest activity")) }
            itemsIndexed(waiting) { i, p ->
                MovementRow(
                    WatchMovement(p.name, formatMoney(p.amountCents), p.emoji.ifBlank { "⌚" }, p.color, "", false),
                    i, movements, pendingLabel = tr("Enviando…", "Sending…"),
                )
            }
            itemsIndexed(state.recent) { i, m -> MovementRow(m, waiting.size + i, movements) }
            if (state.categories.isNotEmpty()) item { Header(tr("Por categorías", "By category")) }
            itemsIndexed(state.categories) { i, c -> CategoryTile(c, i, state.categories.size) }
            item { Footer(state, now, onSync, onSettings) }
        }
    }
}

/** Las filas de la lista dejan un poco de aire a los lados; la esfera, no. */
private fun Modifier.listRow() = fillMaxWidth().padding(horizontal = 8.dp)

/**
 * La pantalla, como una moneda partida en teselas: arriba lo que se puede gastar hoy, en medio el presupuesto del mes
 * llenándose y abajo los botones para apuntar.
 */
@Composable
private fun Dial(state: WatchState, modifier: Modifier, onAdd: () -> Unit, onSync: () -> Unit, onVoice: (() -> Unit)?) {
    if (state.isEmpty) {
        Box(modifier, contentAlignment = Alignment.Center) { EmptyDial(onSync) }
        return
    }
    Column(modifier.clip(screenShape()), verticalArrangement = Arrangement.spacedBy(Grout)) {
        TodayTile(state, Modifier.weight(109f))
        MonthTile(state, Modifier.weight(46f))
        Row(Modifier.fillMaxWidth().weight(64f), horizontalArrangement = Arrangement.spacedBy(Grout)) {
            if (onVoice != null) DialButton(WatchIcons.Mic, tr("Apuntar por voz", "Add by voice"), W.TileHigh, W.Text, side = 1, onVoice)
            DialButton(WatchIcons.Add, tr("Apuntar gasto", "Add expense"), W.Accent, W.OnAccent, side = if (onVoice != null) -1 else 0, onAdd)
        }
    }
}

/** Lo de hoy: cobalto mientras quede algo y coral al pasarse (y lo dice la nota). */
@Composable
private fun TodayTile(state: WatchState, modifier: Modifier) {
    val ink = if (state.todayOver) W.OnOverTile else W.OnAction
    val quiet = if (state.todayOver) W.OnOverTile else W.OnActionQuiet
    val longNote = state.todayNote.length > 36
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(bottomStart = TileInner, bottomEnd = TileInner))
            .background(if (state.todayOver) W.OverTile else W.Action)
            .tileMotif(Motif.RIPPLE, if (state.todayOver) W.OverWaves else W.ActionWaves, share = 0.86f)
            .clearAndSetSemantics { contentDescription = listOf(state.todayLabel, state.todayValue, state.todayNote).filter { it.isNotBlank() }.joinToString(". ") }
            // Arriba, el sitio de la hora
            .padding(top = 24.dp.s(), start = 20.dp.s(), end = 20.dp.s(), bottom = 7.dp.s()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        FitText(state.todayLabel, label(13.sp.s(), ink, FontWeight.SemiBold))
        FitText(styledMoney(state.todayValue), title(if (longNote) 30.sp.s() else 38.sp.s(), ink, FontWeight.ExtraBold), min = 18.sp)
        if (state.todayNote.isNotBlank()) FitText(state.todayNote, label(12.sp.s(), quiet), lines = if (longNote) 2 else 1)
    }
}

/** El presupuesto del mes, que se va llenando. Las muescas marcan por dónde va el mes: si el relleno las pasa, se va rápido. */
@Composable
private fun MonthTile(state: WatchState, modifier: Modifier) {
    val ratio = state.budgetRatio
    val shown = filling(ratio)
    val fill = budgetFill(ratio, state.pace)
    val percent = if (ratio >= 0) percent(ratio) else ""
    val description = "${state.monthLabel}: ${state.spent}" + when {
        state.budget.isNotBlank() -> tr(" de ${state.budget}, el $percent", " of ${state.budget}, $percent")
        else -> percent
    }
    val tile = RoundedCornerShape(TileInner)
    Row(modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = description }, horizontalArrangement = Arrangement.spacedBy(Grout)) {
        Column(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .clip(tile)
                .background(W.Tile)
                .drawBehind {
                    if (shown > 0f) drawRoundRect(fill, size = Size(size.width * shown, size.height), cornerRadius = CornerRadius(TileInner.toPx()))
                    if (ratio >= 0 && state.pace in 0.04f..0.96f) {
                        val x = size.width * state.pace
                        val notch = 5.dp.toPx()
                        drawLine(W.Text, Offset(x, 0f), Offset(x, notch), 2.dp.toPx(), StrokeCap.Round)
                        drawLine(W.Text, Offset(x, size.height), Offset(x, size.height - notch), 2.dp.toPx(), StrokeCap.Round)
                    }
                }
                .padding(start = 20.dp.s(), end = if (percent.isBlank()) 18.dp.s() else 6.dp.s()),
            verticalArrangement = Arrangement.Center,
        ) {
            FitText(state.spent.ifBlank { state.monthLabel }, title(18.sp.s()), align = TextAlign.Start)
            val detail = when {
                state.spent.isBlank() -> ""
                state.budget.isBlank() -> tr("en ${state.monthLabel.lowercase()}", "in ${state.monthLabel}")
                else -> tr("de ${state.budget} en ${state.monthLabel.lowercase()}", "of ${state.budget} in ${state.monthLabel}")
            }
            if (detail.isNotBlank()) FitText(detail, label(12.sp.s(), W.Text.copy(alpha = 0.85f)), align = TextAlign.Start)
        }
        // El tanto por ciento va en su propia tesela: así el relleno nunca lo corta
        if (percent.isNotBlank()) {
            Box(
                Modifier.fillMaxHeight().clip(tile).background(if (ratio > 1f) W.OverWash else W.Tile).padding(start = 9.dp.s(), end = 14.dp.s()),
                contentAlignment = Alignment.Center,
            ) { Text(percent, style = title(16.sp.s()), maxLines = 1) }
        }
    }
}

/** Relleno del presupuesto: cobalto aguado, ámbar desde el 80 % (o si se va más deprisa que el mes) y rojo al pasarse. */
fun budgetFill(ratio: Float, pace: Float): Color = when {
    ratio > 1f -> W.OverWash
    ratio >= 0.8f || ratio > pace + 0.1f -> W.WarningWash
    else -> W.Wash
}

fun percent(ratio: Float): String = "${(ratio * 100).toInt()}" + tr(" %", "%")

/** Un botón de abajo de la esfera. [side] dice hacia qué lado queda la parte que no corta el borde: 1 derecha, -1 izquierda. */
@Composable
private fun RowScope.DialButton(icon: ImageVector, description: String, color: Color, ink: Color, side: Int, onClick: () -> Unit) {
    Box(
        Modifier
            .weight(1f)
            .fillMaxHeight()
            .clip(RoundedCornerShape(topStart = TileInner, topEnd = TileInner, bottomStart = if (side < 0) TileInner else 0.dp, bottomEnd = if (side > 0) TileInner else 0.dp))
            .background(color)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description }
            .padding(start = if (side > 0) 30.dp.s() else 0.dp, end = if (side < 0) 30.dp.s() else 0.dp, bottom = 14.dp.s()),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(28.dp.s())) }
}

/** Parte llena de una tesela, que crece al aparecer. Sin presupuesto (negativo) no hay nada que llenar. */
@Composable
private fun filling(ratio: Float): Float {
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { started = true }
    return animateFloatAsState(if (started) ratio.coerceIn(0f, 1f) else 0f, tween(800, delayMillis = 100, easing = FastOutSlowInEasing), label = "filling").value
}

@Composable
private fun EmptyDial(onSync: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(start = 28.dp.s(), end = 28.dp.s(), top = 14.dp.s())) {
        Canvas(Modifier.size(50.dp.s())) { drawCoin(Offset.Zero, size.width) }
        Spacer(Modifier.height(8.dp))
        Text("MiDinero", style = title(19.sp.s(), weight = FontWeight.ExtraBold))
        Text(
            tr("Abre MiDinero en el móvil para ver aquí tus gastos", "Open MiDinero on your phone to see your spending here"),
            style = label(13.sp), textAlign = TextAlign.Center, modifier = Modifier.padding(top = 2.dp, bottom = 10.dp),
        )
        Row(
            Modifier.clip(RoundedCornerShape(18.dp)).background(W.Action).clickable(role = Role.Button, onClick = onSync).heightIn(min = 44.dp).padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(WatchIcons.Sync, contentDescription = null, tint = W.OnAction, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(tr("Sincronizar", "Sync"), style = title(15.sp, W.OnAction))
        }
    }
}

/** Frente al mes anterior a estas alturas: verde si se gasta menos y rojo si se gasta más (y lo dice el texto). */
@Composable
private fun VersusTile(state: WatchState, last: Boolean) {
    val ink = if (state.versusUp) W.Over else W.Ok
    Row(
        Modifier.listRow().padding(top = 5.dp).clip(rowShape(0, if (last) 1 else 2)).background(if (state.versusUp) W.OverWash.copy(alpha = 0.6f) else W.OkWash)
            .heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // «Igual que en septiembre» no va ni a más ni a menos
        if (state.versus.any { it.isDigit() }) {
            Icon(if (state.versusUp) WatchIcons.Up else WatchIcons.Down, contentDescription = null, tint = ink, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
        }
        Text(state.versus, style = label(13.5.sp, ink, FontWeight.SemiBold))
    }
}

/** Curva del gasto acumulado del mes, como en el móvil. */
@Composable
private fun CurveTile(state: WatchState, first: Boolean) {
    Column(
        Modifier.listRow().padding(top = if (first) 5.dp else 0.dp).clip(rowShape(if (first) 0 else 1, if (first) 1 else 2)).background(W.Tile).padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text(state.monthLabel, style = label(13.sp))
        Text(styledMoney(state.spent), style = title(24.sp, weight = FontWeight.ExtraBold), maxLines = 1)
        Spacer(Modifier.height(6.dp))
        Canvas(Modifier.fillMaxWidth().height(46.dp)) {
            val dot = 4.dp.toPx()
            val curve = state.curve
            val max = curve.max().coerceAtLeast(1)
            val steps = curve.size - 1
            val area = Size(size.width - dot, size.height - dot)
            fun point(i: Int) = Offset(area.width * i / steps, dot + area.height * (1f - curve[i].toFloat() / max))
            val line = Path().apply {
                moveTo(point(0).x, point(0).y)
                for (i in 1..steps) lineTo(point(i).x, point(i).y)
            }
            val fill = Path().apply {
                addPath(line)
                lineTo(area.width, size.height)
                lineTo(0f, size.height)
                close()
            }
            drawPath(fill, W.Accent.copy(alpha = 0.18f))
            drawPath(line, W.Accent, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawCircle(W.Tile, dot + 2.dp.toPx(), point(steps))
            drawCircle(W.Accent, dot, point(steps))
        }
    }
}

@Composable
private fun Header(text: String) {
    Text(
        text, style = title(16.sp), textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 5.dp).semantics { heading() },
    )
}

@Composable
private fun MovementRow(m: WatchMovement, index: Int, count: Int, pendingLabel: String? = null) {
    Row(
        Modifier.listRow().clip(rowShape(index, count)).background(W.Tile).heightIn(min = 52.dp).padding(start = 10.dp, end = 14.dp, top = 8.dp, bottom = 8.dp)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EmojiBadge(m.emoji, m.color)
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Text(m.title, style = label(14.sp, W.Text, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            val sub = pendingLabel ?: m.time
            if (sub.isNotBlank()) Text(sub, style = label(12.sp, if (pendingLabel != null) W.Warning else W.Soft), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(6.dp))
        Text(m.amount, style = title(15.sp, if (m.income) W.Ok else W.Text), maxLines = 1)
    }
}

/** Una categoría con su color y su dibujo; si tiene límite, la tesela se llena con lo gastado. */
@Composable
private fun CategoryTile(c: WatchCategory, index: Int, count: Int) {
    val tone = tone(c.color)
    val shown = filling(c.ratio)
    Row(
        Modifier
            .listRow()
            .clip(rowShape(index, count))
            .background(tone.container)
            .drawBehind {
                if (shown > 0f) drawRoundRect(tone.motif, size = Size(maxOf(size.width * shown, 10.dp.toPx()), size.height), cornerRadius = CornerRadius(TileInner.toPx()))
            }
            .tileMotif(motifFor(c.emoji), tone.content.copy(alpha = 0.09f), share = 1f)
            .heightIn(min = 58.dp)
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(c.emoji, fontSize = 22.sp)
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Text(c.name, style = label(14.sp, tone.content, FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                buildAnnotatedString {
                    append(c.spent)
                    if (c.limit.isNotBlank()) withStyle(SpanStyle(fontFamily = Figtree, fontWeight = FontWeight.SemiBold, fontSize = 0.8.em)) { append(tr(" de ${c.limit}", " of ${c.limit}")) }
                },
                style = title(16.sp, tone.content), maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (c.ratio > 1f) Icon(WatchIcons.Warning, contentDescription = tr("Límite superado", "Over the limit"), tint = tone.content, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun Footer(state: WatchState, now: Long, onSync: () -> Unit, onSettings: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().padding(top = 14.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(Grout)) {
            FooterButton(WatchIcons.Sync, tr("Sincronizar", "Sync"), RoundedCornerShape(TileOuter, TileInner, TileInner, TileOuter), onSync)
            FooterButton(WatchIcons.Settings, tr("Ajustes del reloj", "Watch settings"), RoundedCornerShape(TileInner, TileOuter, TileOuter, TileInner), onSettings)
        }
        Text(updatedLabel(state.updated, now), style = label(12.sp), textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun FooterButton(icon: ImageVector, description: String, shape: RoundedCornerShape, onClick: () -> Unit) {
    Box(
        Modifier.size(width = 62.dp, height = 48.dp).clip(shape).background(W.TileHigh).clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = null, tint = W.Text, modifier = Modifier.size(22.dp)) }
}

fun updatedLabel(updated: Long, now: Long): String {
    if (updated <= 0) return tr("Sin sincronizar", "Not synced yet")
    val minutes = ((now - updated) / 60_000).coerceAtLeast(0)
    return when {
        minutes < 1 -> tr("Actualizado ahora", "Updated just now")
        minutes < 60 -> tr("Actualizado hace $minutes min", "Updated $minutes min ago")
        minutes < 24 * 60 -> tr("Actualizado hace ${minutes / 60} h", "Updated ${minutes / 60} h ago")
        else -> tr("Actualizado hace ${minutes / (24 * 60)} d", "Updated ${minutes / (24 * 60)} d ago")
    }
}
