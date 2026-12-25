package com.midinero.control.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.midinero.control.data.Category
import com.midinero.control.data.Expense
import com.midinero.control.domain.BudgetPace
import com.midinero.control.domain.DailyBudget
import com.midinero.control.domain.Lang
import com.midinero.control.domain.MonthStats
import com.midinero.control.domain.PrivateShare
import com.midinero.control.domain.currentPeriod
import com.midinero.control.domain.dateOf
import com.midinero.control.domain.dayIndex
import com.midinero.control.domain.endDateExclusive
import com.midinero.control.domain.formatCents
import com.midinero.control.domain.lengthInDays
import com.midinero.control.domain.moneyParts
import com.midinero.control.domain.percentLabel
import com.midinero.control.domain.shortMoney
import com.midinero.control.domain.startDate
import com.midinero.control.domain.tr
import com.midinero.control.ui.PrivacyState
import com.midinero.control.ui.theme.AppIcons
import com.midinero.control.ui.theme.Figtree
import com.midinero.control.ui.theme.Grout
import com.midinero.control.ui.theme.HeroMoneyStyle
import com.midinero.control.ui.theme.MoneyStyle
import com.midinero.control.ui.theme.TileInner
import com.midinero.control.ui.theme.app
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs
import kotlin.math.roundToLong

// Cabecera de Inicio: el total del mes en grande, la tira del presupuesto y el ritmo del gasto día a día.

/** Resumen de una categoría en el mes: lo gastado y su límite si lo tiene. */
data class CategorySpend(val category: Category?, val spentCents: Long, val limitCents: Long?) {
    val ratio: Float get() = if (limitCents == null || limitCents <= 0) 0f else spentCents.toFloat() / limitCents
    val hasLimit: Boolean get() = limitCents != null && limitCents > 0
}

/** Mes, total gastado (con los céntimos en pequeño) y cómo va frente al mes anterior. Va directo sobre el lienzo. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HomeHero(
    month: YearMonth,
    total: Long,
    stats: MonthStats?,
    count: Int,
    budget: Long,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onShare: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MonthSwitcher(month, onPrevious, onNext)
            Spacer(Modifier.weight(1f))
            ActionCluster { RoundAction(AppIcons.Share, tr("Compartir resumen del mes", "Share month summary"), onShare) }
        }
        // Con los importes ocultos se enseña solo la parte del presupuesto gastada, que no dice cuánto dinero es
        val share = if (PrivacyState.hidden) PrivateShare.label(total, budget) else null
        Text(
            when {
                share != null -> tr("Del presupuesto llevas", "Of your budget you've used")
                month == currentPeriod() -> tr("Llevas gastado", "Spent so far")
                else -> tr("Gastaste", "You spent")
            },
            style = MaterialTheme.typography.labelLarge,
            color = quiet,
            modifier = Modifier.padding(start = 2.dp, top = 18.dp),
        )
        if (share != null) Text(share, style = MaterialTheme.typography.displayLarge)
        else TotalMoney(total, MaterialTheme.typography.displayLarge)
        FlowRow(
            Modifier.padding(top = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            val previous = stats?.previousTotalCents ?: 0L
            if (previous > 0) TrendChip(total, previous, month.minusMonths(1))
            val daily = stats?.dailyAverageCents ?: 0L
            Text(
                (if (count == 1) tr("1 gasto", "1 expense") else tr("$count gastos", "$count expenses")) +
                    tr(" · ${formatCents(daily)}/día", " · ${formatCents(daily)}/day"),
                style = MaterialTheme.typography.bodyMedium,
                color = quiet,
            )
        }
    }
}

/** Cuánto más o menos que el mes anterior: verde si se gasta menos, rojo si se gasta más; siempre con su flecha. */
@Composable
internal fun TrendChip(total: Long, previous: Long, previousMonth: YearMonth) {
    val pct = (abs(total - previous) * 100 / previous).toInt()
    val up = total > previous
    val name = previousMonth.format(Lang.dateFormat("LLLL"))
    val colors = MaterialTheme.app
    val spoken = if (up) tr("$pct % más que en $name", "$pct% more than in $name") else tr("$pct % menos que en $name", "$pct% less than in $name")
    Row(
        Modifier
            .background(if (up) colors.overWash else colors.okWash, MaterialTheme.shapes.small)
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .clearAndSetSemantics { contentDescription = spoken },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val ink = if (up) colors.over else colors.ok
        Icon(if (up) AppIcons.ArrowUp else AppIcons.ArrowDown, contentDescription = null, tint = ink, modifier = Modifier.size(15.dp))
        Text(tr("$pct % vs $name", "$pct% vs $name"), style = MaterialTheme.typography.labelLarge, color = ink)
    }
}

/**
 * Cifra protagonista: los enteros enormes, los céntimos y la moneda más pequeños, y la moneda en cobalto.
 * Cuenta hasta su valor al aparecer; para los lectores de pantalla y los tests es siempre el valor final.
 */
@Composable
fun TotalMoney(cents: Long, style: TextStyle, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurface, accent: Color = MaterialTheme.colorScheme.primary) {
    val animated = remember { Animatable(0f) }
    LaunchedEffect(cents) { animated.animateTo(cents.toFloat(), tween(durationMillis = 800, easing = FastOutSlowInEasing)) }
    val final = formatCents(cents)
    BasicText(
        styledMoney(formatCents(animated.value.roundToLong()), accent),
        modifier = modifier.clearAndSetSemantics { text = AnnotatedString(final) },
        style = style.merge(HeroMoneyStyle).copy(color = color),
        maxLines = 1,
        autoSize = TextAutoSize.StepBased(minFontSize = 24.sp, maxFontSize = style.fontSize),
    )
}

/** «1.284,50 €» con los decimales y la moneda al 58 % del tamaño, y la moneda en [accent]. */
internal fun styledMoney(money: String, accent: Color): AnnotatedString {
    val parts = moneyParts(money)
    val small = SpanStyle(fontSize = 0.58.em, letterSpacing = (-0.01).em)
    return buildAnnotatedString {
        withStyle(small.copy(color = accent)) { append(parts.before) }
        append(parts.whole)
        withStyle(small) { append(parts.decimals) }
        withStyle(small.copy(color = accent)) { append(parts.after) }
    }
}

/** Color del relleno de un presupuesto: cobalto aguado, ámbar desde el 80 % (o si se va rápido) y rojo al pasarse. */
@Composable
@ReadOnlyComposable
internal fun budgetWash(pace: BudgetPace): Color = when {
    pace.ratio > 1f -> MaterialTheme.app.overWash
    pace.ratio >= 0.8f || (pace.dailyAllowanceCents != null && pace.aheadOfPace) -> MaterialTheme.app.warningWash
    else -> MaterialTheme.app.wash
}

/** Fondo de un presupuesto: se llena según lo gastado ([ratio]) y las muescas de los bordes marcan por dónde va el mes. */
internal fun Modifier.budgetFill(ratio: Float, fill: Color, monthFraction: Float, ink: Color): Modifier = drawBehind {
    if (ratio > 0f) drawRoundRect(fill, size = Size(maxOf(size.width * ratio, 14.dp.toPx()), size.height), cornerRadius = CornerRadius(9.dp.toPx()))
    if (monthFraction in 0.01f..0.99f) {
        val x = size.width * monthFraction
        val notch = 9.dp.toPx()
        val stroke = 2.5.dp.toPx()
        drawLine(ink, Offset(x, 0f), Offset(x, notch), stroke, StrokeCap.Round)
        drawLine(ink, Offset(x, size.height), Offset(x, size.height - notch), stroke, StrokeCap.Round)
    }
}

/**
 * El presupuesto del mes en una tira que se va llenando: lo que queda, lo que se puede gastar al día y el tanto por
 * ciento. Las muescas de arriba y abajo marcan por dónde va el mes: si el relleno las pasa, se va rápido.
 */
@Composable
internal fun BudgetStrip(pace: BudgetPace, daily: DailyBudget?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val source = remember { MutableInteractionSource() }
    val fast = pace.dailyAllowanceCents != null && pace.aheadOfPace
    val ink = MaterialTheme.colorScheme.onSurface
    val shown = animatedRatio(pace.ratio.coerceIn(0f, 1f), delayMillis = 150)
    val left = pace.remainingCents
    val title = when {
        left < 0 -> tr("Te has pasado ${formatCents(-left)}", "${formatCents(-left)} over budget")
        left == 0L -> tr("Has llegado justo al límite", "You've reached the limit exactly")
        else -> tr("Quedan ${formatCents(left)}", "${formatCents(left)} left")
    }
    val allowance = pace.dailyAllowanceCents
    val detail = when {
        // Presupuesto diario fijo: lo de hoy, con lo que se arrastra de días anteriores
        daily != null -> {
            val today = daily.availableCents
            val carried = daily.carriedCents ?: 0L
            (if (today >= 0) tr("Hoy puedes gastar ${formatCents(today)}", "You can spend ${formatCents(today)} today")
            else tr("Hoy te has pasado ${formatCents(-today)}", "${formatCents(-today)} over today")) + when {
                carried > 0 -> tr(", con ${formatCents(carried)} que te sobraron", ", with ${formatCents(carried)} left over")
                carried < 0 -> tr(", ya restados ${formatCents(-carried)} de antes", ", after ${formatCents(-carried)} from before")
                else -> ""
            }
        }
        allowance != null && fast -> tr("Vas rápido: unos ${formatCents(allowance)} al día", "Spending fast: about ${formatCents(allowance)} a day")
        allowance != null -> tr("${formatCents(allowance)} al día hasta fin de mes", "${formatCents(allowance)} a day until month end")
        else -> tr("${formatCents(pace.spentCents)} de ${formatCents(pace.limitCents)}", "${formatCents(pace.spentCents)} of ${formatCents(pace.limitCents)}")
    }
    val monthGone = tr("Hoy va el ${(pace.monthFraction * 100).toInt()} % del mes", "${(pace.monthFraction * 100).toInt()}% of the month has gone by")
    val tile = RoundedCornerShape(TileInner)
    val empty = MaterialTheme.colorScheme.surfaceContainerLowest
    Row(
        modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .pressScale(source)
            .clip(MaterialTheme.shapes.large)
            .clickable(interactionSource = source, indication = ripple(), role = Role.Button, onClickLabel = tr("Ver límites", "See limits"), onClick = onClick)
            .semantics { stateDescription = monthGone },
        horizontalArrangement = Arrangement.spacedBy(Grout),
    ) {
        Column(
            Modifier
                .weight(1f)
                .clip(tile)
                .background(empty)
                .budgetFill(shown, budgetWash(pace), pace.monthFraction, ink)
                .heightIn(min = 72.dp)
                .padding(start = 18.dp, end = 12.dp, top = 13.dp, bottom = 13.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                buildAnnotatedString {
                    append(title)
                    // La cifra del presupuesto, salvo que ya se diga debajo
                    if (allowance != null || daily != null) {
                        withStyle(SpanStyle(fontFamily = Figtree, fontWeight = FontWeight.Medium, fontSize = 13.sp)) {
                            append(tr(" de ${shortMoney(pace.limitCents)}", " of ${shortMoney(pace.limitCents)}"))
                        }
                    }
                },
                style = MaterialTheme.typography.titleMedium,
            )
            Text(detail, style = MaterialTheme.typography.bodySmall, color = ink.copy(alpha = 0.82f))
        }
        // El tanto por ciento va en su propia tesela: así el relleno nunca lo corta
        Box(
            Modifier.fillMaxHeight().clip(tile).background(if (pace.ratio > 1f) MaterialTheme.app.overWash else empty).padding(start = 14.dp, end = 17.dp),
            contentAlignment = Alignment.Center,
        ) { Text(percentLabel((pace.ratio * 100).toInt()), style = MaterialTheme.typography.titleLarge.merge(MoneyStyle), maxLines = 1) }
    }
}

/** Ritmo del mes: la curva de lo gastado acumulado y, debajo, ingresos, ahorro y previsión. */
@Composable
internal fun MonthRhythm(month: YearMonth, expenses: List<Expense>, budget: Long, stats: MonthStats?, modifier: Modifier = Modifier) {
    TileGroup(modifier) {
        Tile(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 12.dp)) {
                SpendingCurve(month, expenses, budget, Modifier.fillMaxWidth().height(104.dp))
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    val day = Lang.dateFormat("d MMM", "d MMM")
                    val small = MaterialTheme.typography.labelSmall
                    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
                    Text(month.startDate().format(day).replace(".", ""), style = small, color = quiet)
                    if (budget > 0) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Canvas(Modifier.size(width = 18.dp, height = 2.dp)) {
                                drawLine(quiet, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())))
                            }
                            Text(tr("Ritmo del presupuesto", "Budget pace"), style = small, color = quiet)
                        }
                    }
                    Text(month.endDateExclusive().minusDays(1).format(day).replace(".", ""), style = small, color = quiet)
                }
            }
        }
        if (stats != null) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(Grout)) {
                val tile = Modifier.weight(1f).fillMaxHeight()
                Figure(tr("Ingresos", "Income"), if (stats.incomeCents > 0) "+${formatCents(stats.incomeCents)}" else "—", tile)
                Figure(
                    if (stats.balanceCents >= 0) tr("Ahorro", "Saved") else tr("Déficit", "Deficit"),
                    if (stats.incomeCents > 0) formatCents(stats.balanceCents) else "—",
                    tile,
                )
                Figure(tr("Previsión", "Forecast"), stats.projectionCents?.takeIf { stats.totalCents > 0 }?.let { formatCents(it) } ?: "—", tile)
            }
        }
    }
}

@Composable
private fun Figure(label: String, value: String, modifier: Modifier) {
    Tile(modifier) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            FitText(value, style = MaterialTheme.typography.titleMedium.merge(MoneyStyle))
        }
    }
}

/**
 * Curva de lo gastado acumulado cada día del mes, que se dibuja de izquierda a derecha al aparecer.
 * Si hay presupuesto, una línea discontinua marca el ritmo «ideal» para no pasarse.
 */
@Composable
internal fun SpendingCurve(month: YearMonth, expenses: List<Expense>, budget: Long, modifier: Modifier) {
    // Por días del calendario, no de 24 h: los cambios de hora no descuadran la curva
    val days = month.lengthInDays().coerceAtLeast(1)
    val today = if (month == currentPeriod()) (month.dayIndex(LocalDate.now()) - 1).coerceIn(0, days - 1) else days - 1
    val cumulative = remember(expenses, month) {
        val perDay = LongArray(days)
        expenses.filter { !it.isIncome }.forEach { e ->
            val d = month.dayIndex(dateOf(e.timestamp)) - 1
            if (d in 0 until days) perDay[d] += e.amountCents
        }
        var run = 0L
        perDay.map { run += it; run }
    }
    val max = maxOf(cumulative.lastOrNull() ?: 0L, budget, 1L).toFloat()
    val reveal = animatedRatio(1f, delayMillis = 150)
    val total = cumulative.getOrNull(today) ?: 0L
    val line = MaterialTheme.colorScheme.primary
    val guide = MaterialTheme.colorScheme.onSurfaceVariant
    val surface = MaterialTheme.colorScheme.surfaceContainerLowest
    Canvas(modifier.semantics { contentDescription = tr("Gasto acumulado del mes: ${formatCents(total)}", "Spending so far this month: ${formatCents(total)}") }) {
        val dot = 6.dp.toPx()
        val w = size.width - dot
        val h = size.height - 2.dp.toPx()
        fun x(d: Int) = if (days == 1) 0f else w * d / (days - 1)
        fun y(v: Long) = h - (v / max) * (h - dot)
        drawLine(guide.copy(alpha = 0.25f), Offset(0f, h), Offset(size.width, h), 1.dp.toPx())
        if (budget > 0) {
            drawLine(
                guide.copy(alpha = 0.75f), Offset(0f, h), Offset(w, y(budget)), 1.5.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())),
            )
        }
        val last = (today * reveal).toInt().coerceAtLeast(0)
        val curve = Path().apply {
            moveTo(0f, y(cumulative.firstOrNull() ?: 0L))
            for (d in 1..last) lineTo(x(d), y(cumulative[d]))
        }
        val area = Path().apply {
            addPath(curve)
            lineTo(x(last), h)
            lineTo(0f, h)
            close()
        }
        drawPath(area, line.copy(alpha = 0.12f))
        drawPath(curve, line, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        val end = Offset(x(last), y(cumulative[last]))
        drawCircle(surface, radius = dot + 2.dp.toPx(), center = end)
        drawCircle(line, radius = dot, center = end)
    }
}

internal fun greeting(): String {
    val hour = java.time.LocalTime.now().hour
    val noon = if (Lang.english) 12 else 14
    return when {
        hour < 6 || hour > 20 -> tr("Buenas noches", "Good evening")
        hour < noon -> tr("Buenos días", "Good morning")
        else -> tr("Buenas tardes", "Good afternoon")
    }
}
