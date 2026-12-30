package com.midinero.control.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.midinero.control.data.Category
import com.midinero.control.data.Expense
import com.midinero.control.domain.Categorizer
import com.midinero.control.domain.Lang
import com.midinero.control.domain.SpendingCalendar
import com.midinero.control.domain.YearSummary
import com.midinero.control.domain.amountsHidden
import com.midinero.control.domain.dateOf
import com.midinero.control.domain.dayLabel
import com.midinero.control.domain.endDateExclusive
import com.midinero.control.domain.formatCents
import com.midinero.control.domain.longName
import com.midinero.control.domain.roundMoney
import com.midinero.control.domain.shortLabel
import com.midinero.control.domain.shortName
import com.midinero.control.domain.startDate
import com.midinero.control.domain.timeLabel
import com.midinero.control.domain.tr
import com.midinero.control.ui.theme.Grout
import com.midinero.control.ui.theme.MoneyStyle
import com.midinero.control.ui.theme.TileInner
import com.midinero.control.ui.theme.app
import java.text.NumberFormat
import java.time.LocalDate
import java.time.YearMonth

private val weekdays get() = if (Lang.english) listOf("M", "T", "W", "T", "F", "S", "S") else listOf("L", "M", "X", "J", "V", "S", "D")
private val monthInitials get() = if (Lang.english) listOf("J", "F", "M", "A", "M", "J", "J", "A", "S", "O", "N", "D") else listOf("E", "F", "M", "A", "M", "J", "J", "A", "S", "O", "N", "D")

private fun daysOf(month: YearMonth): List<LocalDate> {
    val end = month.endDateExclusive()
    return generateSequence(month.startDate()) { it.plusDays(1) }.takeWhile { it < end }.toList()
}

private fun daysLabel(n: Int) = if (n == 1) tr("1 día", "1 day") else tr("$n días", "$n days")

/** El mes en un calendario de teselas, más intensas cuanto más se gastó, y los gastos del día que se toque. */
internal fun LazyStaggeredGridScope.calendarBlocks(
    month: YearMonth,
    expenses: List<Expense>,
    categoryById: Map<Long, Category>,
    selected: LocalDate?,
    onSelect: (LocalDate?) -> Unit,
    onOpenMerchant: (String) -> Unit,
) {
    val totals = SpendingCalendar.dailyTotals(month, expenses)
    val today = LocalDate.now()
    item(key = "calendar") {
        Section(
            tr("Calendario de gasto", "Spending calendar"),
            hint = tr("Cuanto más intenso el color, más gastaste. Toca un día para ver sus gastos.", "The stronger the colour, the more you spent. Tap a day to see its expenses."),
        ) {
            HeatCalendar(month, totals, today, selected, onSelect)
            HeatLegend(Modifier.padding(start = 2.dp, top = 10.dp))
        }
    }
    val day = selected
    if (day != null) item(key = "day") {
        val ofDay = expenses.filter { !it.isIncome && dateOf(it.timestamp) == day }.sortedBy { it.timestamp }
        Section(day.dayLabel()) {
            TileGroup {
                if (ofDay.isEmpty()) Tile(Modifier.fillMaxWidth()) {
                    Text(tr("Sin gastos ese día 🎉", "No spending that day 🎉"), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(16.dp))
                }
                if (ofDay.size > 1) FigureTile(tr("Total del día", "Day total"), tr("${ofDay.size} gastos", "${ofDay.size} expenses"), formatCents(ofDay.sumOf { it.amountCents }))
                ofDay.forEach { e ->
                    val category = e.categoryId?.let { categoryById[it] }
                    MovementTile(e, category, "${timeLabel(e.timestamp)} · ${categoryName(category)}") { onOpenMerchant(Categorizer.merchantKey(e.merchant)) }
                }
            }
        }
    }
    item(key = "calendar_figures") {
        val days = daysOf(month)
        val free = days.count { it <= today && (totals[it] ?: 0L) <= 0L }
        val busiest = totals.maxByOrNull { it.value }?.takeIf { it.value > 0 }
        TileGrid(3, columns = 3) { i, modifier ->
            when (i) {
                0 -> StatTile(tr("Gastado", "Spent"), formatCents(totals.values.sum()), null, modifier)
                1 -> StatTile(tr("Sin gastar", "No spending"), daysLabel(free), null, modifier)
                else -> StatTile(tr("Día más caro", "Priciest day"), busiest?.let { formatCents(it.value) } ?: "—", busiest?.key?.shortLabel(), modifier)
            }
        }
    }
}

/** Rejilla de siete columnas pegadas. Los huecos de antes y después del mes también son teselas, más apagadas. */
@Composable
private fun HeatCalendar(month: YearMonth, totals: Map<LocalDate, Long>, today: LocalDate, selected: LocalDate?, onSelect: (LocalDate?) -> Unit) {
    val levels = remember(totals) { SpendingCalendar.levels(totals) }
    val days = daysOf(month)
    val cells = List<LocalDate?>(days.first().dayOfWeek.value - 1) { null } + days
    // Con la letra grande, las teselas crecen a lo alto para que quepan el día y el importe
    val ratio = 1f / LocalDensity.current.fontScale.coerceIn(1f, 1.7f)
    Column {
        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp).clearAndSetSemantics { }, horizontalArrangement = Arrangement.spacedBy(Grout)) {
            weekdays.forEach {
                Text(it, Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Column(Modifier.clip(MaterialTheme.shapes.large), verticalArrangement = Arrangement.spacedBy(Grout)) {
            cells.chunked(7).forEach { week ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Grout)) {
                    repeat(7) { i ->
                        val day = week.getOrNull(i)
                        val cell = Modifier.weight(1f).aspectRatio(ratio)
                        if (day == null) Spacer(cell.background(MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.55f), RoundedCornerShape(TileInner)))
                        else DayTile(day, totals[day] ?: 0L, levels[day] ?: 0, today, day == selected, cell) { onSelect(if (day == selected) null else day) }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayTile(day: LocalDate, cents: Long, level: Int, today: LocalDate, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(if (selected) 13.dp else TileInner)
    val fill = MaterialTheme.app.heat[level]
    val ink = MaterialTheme.app.onHeat[level]
    Column(
        modifier
            .clip(shape)
            .background(fill)
            .then(if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, shape).padding(1.dp) else Modifier)
            .clickable(onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = tr("Día ${day.dayOfMonth}: ${formatCents(cents)}", "Day ${day.dayOfMonth}: ${formatCents(cents)}")
                role = Role.Button
                this.selected = selected
                onClick { onClick(); true }
            }
            .padding(5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val number = MaterialTheme.typography.labelSmall
        if (day == today) {
            Box(Modifier.background(ink, RoundedCornerShape(6.dp)).padding(horizontal = 5.dp), contentAlignment = Alignment.Center) { FitText("${day.dayOfMonth}", number, color = fill) }
        } else FitText("${day.dayOfMonth}", number, color = if (day > today) ink.copy(alpha = 0.55f) else ink.copy(alpha = 0.85f))
        Spacer(Modifier.weight(1f))
        if (cents > 0 && !amountsHidden()) FitText(wholeUnits(cents), MaterialTheme.typography.titleSmall.merge(MoneyStyle), color = ink)
    }
}

/** Lo gastado sin decimales ni moneda, para las teselas del calendario. */
private fun wholeUnits(cents: Long): String = if (cents < 100) "<1" else NumberFormat.getIntegerInstance(Lang.locale).format((cents + 50) / 100)

@Composable
private fun HeatLegend(modifier: Modifier = Modifier) {
    val style = MaterialTheme.typography.labelSmall
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Row(modifier.clearAndSetSemantics { }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(tr("Menos", "Less"), style = style, color = quiet, modifier = Modifier.padding(end = 4.dp))
        MaterialTheme.app.heat.forEachIndexed { i, c ->
            Spacer(Modifier.size(width = 22.dp, height = 12.dp).background(if (i == 0) MaterialTheme.colorScheme.surfaceContainerHigh else c, RoundedCornerShape(3.dp)))
        }
        Text(tr("Más", "More"), style = style, color = quiet, modifier = Modifier.padding(start = 4.dp))
    }
}

/** El año: su total, los doce meses en mosaico, su evolución, las categorías y los comercios. */
internal fun LazyStaggeredGridScope.yearBlocks(
    year: Int,
    summary: YearSummary?,
    categoryById: Map<Long, Category>,
    onOpenMonth: (YearMonth) -> Unit,
    onOpenMerchant: (String) -> Unit,
    onOpenMerchants: () -> Unit,
) {
    val s = summary?.takeIf { it.year == year } ?: return
    if (s.count == 0) {
        fullLine("year_empty") {
            EmptyState(
                emoji = "📅",
                title = tr("Sin gastos en $year", "No spending in $year"),
                text = tr("Cuando apuntes gastos este año verás aquí su resumen.", "Once you log expenses this year you'll see its summary here."),
            )
        }
        return
    }
    item(key = "year_figures") { YearFigures(s) }
    item(key = "year_mosaic") { YearMosaic(s, onOpenMonth) }
    item(key = "year_months") {
        Section(
            tr("Mes a mes", "Month by month"),
            hint = listOfNotNull(
                s.maxMonth?.let { tr("El más caro, ${it.longName()}", "Priciest, ${it.longName()}") },
                s.minMonth?.takeIf { it != s.maxMonth }?.let { tr("el más barato, ${it.longName()}", "cheapest, ${it.longName()}") },
            ).joinToString(" · "),
        ) {
            var chosen by rememberSaveable(year) { mutableStateOf<Int?>(null) }
            ChartCard {
                BarChart(
                    values = s.byMonth.map { it.second },
                    labels = monthInitials,
                    names = s.byMonth.map { it.first.longName() },
                    selected = chosen ?: s.byMonth.indexOfFirst { it.first == s.maxMonth },
                    valueLabel = ::formatCents,
                    onSelect = { chosen = it },
                    average = s.monthlyAverageCents,
                )
            }
        }
    }
    item(key = "year_categories") { CategoryBreakdown(s.byCategory, s.totalCents, categoryById) }
    if (s.topMerchants.isNotEmpty()) item(key = "year_merchants") {
        Section(tr("Comercios del año", "Merchants of the year"), action = tr("Ver todos", "See all"), onAction = onOpenMerchants) {
            TileGroup { MerchantRanking(s.topMerchants, onOpen = onOpenMerchant) }
        }
    }
}

@Composable
private fun YearFigures(s: YearSummary) {
    TileGroup {
        HeroTile(tr("Gastado en ${s.year}", "Spent in ${s.year}"), s.totalCents, Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min)) {
            val change = s.versusPreviousPercent
            val previous = s.year - 1
            val soFar = if (s.year == LocalDate.now().year) tr(" a estas alturas", " so far") else ""
            Text(
                listOfNotNull(
                    tr("${s.count} movimientos", "${s.count} transactions"),
                    when {
                        change == null -> null
                        change > 0 -> tr("$change % más que en $previous", "$change% more than in $previous") + soFar
                        change < 0 -> tr("${-change} % menos que en $previous", "${-change}% less than in $previous") + soFar
                        else -> tr("igual que en $previous", "same as in $previous") + soFar
                    },
                ).joinToString(" · "),
                style = MaterialTheme.typography.labelMedium,
            )
        }
        val free = s.byMonth.flatMap { daysOf(it.first) }.count { it <= LocalDate.now() && (s.daily[it] ?: 0L) <= 0L && it >= (s.daily.keys.minOrNull() ?: it) }
        val tiles = buildList<@Composable (Modifier) -> Unit> {
            add { StatTile(tr("Media al mes", "Monthly average"), formatCents(s.monthlyAverageCents), null, it) }
            add { StatTile(tr("Sin gastar", "No spending"), daysLabel(free), null, it) }
            if (s.incomeCents > 0) {
                add { StatTile(tr("Ingresos", "Income"), formatCents(s.incomeCents), null, it) }
                add {
                    StatTile(
                        if (s.balanceCents >= 0) tr("Ahorrado", "Saved") else tr("Déficit", "Deficit"),
                        formatCents(kotlin.math.abs(s.balanceCents)),
                        tr("${kotlin.math.abs(s.balanceCents) * 100 / s.incomeCents} % de los ingresos", "${kotlin.math.abs(s.balanceCents) * 100 / s.incomeCents}% of income"),
                        it,
                    )
                }
            }
        }
        TileRows(tiles.size, columns = 2) { i, modifier -> tiles[i](modifier) }
    }
}

/** Los doce meses, cada uno con sus días en miniatura. Tocar un mes abre su análisis. */
@Composable
private fun YearMosaic(s: YearSummary, onOpenMonth: (YearMonth) -> Unit) {
    val levels = remember(s) { SpendingCalendar.levels(s.daily) }
    val busiest = s.daily.maxByOrNull { it.value }
    Section(
        tr("El año día a día", "The year day by day"),
        hint = listOfNotNull(
            busiest?.let { (d, c) -> tr("El día más caro, ${d.shortLabel()} (${formatCents(c)}).", "The priciest day, ${d.shortLabel()} (${formatCents(c)}).") },
            tr("Toca un mes para ver su análisis.", "Tap a month to see its insights."),
        ).joinToString(" "),
    ) {
        TileGrid(12, columns = 3) { i, modifier ->
            val (month, cents) = s.byMonth[i]
            Tile(modifier, onClick = { onOpenMonth(month) }) {
                Column(Modifier.padding(horizontal = 11.dp, vertical = 10.dp)) {
                    Text(month.shortName().replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.titleSmall)
                    FitText(if (cents > 0) roundMoney(cents) else "—", MaterialTheme.typography.labelMedium.merge(MoneyStyle), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    MiniMonth(month, levels, Modifier.padding(top = 7.dp))
                }
            }
        }
        HeatLegend(Modifier.padding(start = 2.dp, top = 10.dp))
    }
}

/** Un mes en miniatura: una fila por semana y una tesela por día. */
@Composable
private fun MiniMonth(month: YearMonth, levels: Map<LocalDate, Int>, modifier: Modifier = Modifier) {
    val days = remember(month) { daysOf(month) }
    val lead = days.first().dayOfWeek.value - 1
    val heat = MaterialTheme.app.heat
    val none = MaterialTheme.colorScheme.surfaceContainerHigh
    val today = LocalDate.now()
    Canvas(modifier.fillMaxWidth().aspectRatio(7f / 6f)) {
        val gap = 1.5.dp.toPx()
        val side = (size.width - gap * 6) / 7
        val radius = CornerRadius(side * 0.24f)
        days.forEachIndexed { i, day ->
            val cell = lead + i
            val level = levels[day] ?: 0
            val color: Color = when {
                level > 0 -> heat[level]
                day > today -> none.copy(alpha = 0.5f)
                else -> none
            }
            drawRoundRect(color, Offset((cell % 7) * (side + gap), (cell / 7) * (side + gap)), Size(side, side), radius)
        }
    }
}
