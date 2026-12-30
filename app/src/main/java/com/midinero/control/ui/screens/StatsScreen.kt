package com.midinero.control.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridScope
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.midinero.control.data.Category
import com.midinero.control.domain.Categorizer
import com.midinero.control.domain.Lang
import com.midinero.control.domain.MonthStats
import com.midinero.control.domain.Tip
import com.midinero.control.domain.currentPeriod
import com.midinero.control.domain.dateOf
import com.midinero.control.domain.formatCents
import com.midinero.control.domain.longName
import com.midinero.control.domain.percentLabel
import com.midinero.control.domain.roundMoney
import com.midinero.control.domain.shortLabel
import com.midinero.control.domain.shortName
import com.midinero.control.domain.tr
import com.midinero.control.ui.MainViewModel
import com.midinero.control.ui.ReportImage
import com.midinero.control.ui.theme.AppIcons
import com.midinero.control.ui.theme.BudgetColors
import com.midinero.control.ui.theme.Grout
import com.midinero.control.ui.theme.HeroMoneyStyle
import com.midinero.control.ui.theme.MoneyStyle
import com.midinero.control.ui.theme.NoCategory
import com.midinero.control.ui.theme.TileInner
import com.midinero.control.ui.theme.app
import com.midinero.control.ui.theme.parseHexColor
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs

private val weekdayLabels get() = if (Lang.english) listOf("M", "T", "W", "T", "F", "S", "S") else listOf("L", "M", "X", "J", "V", "S", "D")
private val weekdayNames get() = if (Lang.english) listOf("Mondays", "Tuesdays", "Wednesdays", "Thursdays", "Fridays", "Saturdays", "Sundays")
    else listOf("lunes", "martes", "miércoles", "jueves", "viernes", "sábados", "domingos")

internal fun categoryColor(category: Category?): Color = category?.let { parseHexColor(it.colorHex) } ?: NoCategory
internal fun categoryName(category: Category?): String = category?.name ?: tr("Sin categoría", "Uncategorised")

/** Análisis: el mes por dentro, el calendario de gasto y el año. */
@Composable
fun StatsScreen(
    vm: MainViewModel, onOpenCategory: (Long) -> Unit, onOpenMerchant: (String) -> Unit, onOpenMerchants: () -> Unit = {}, onOpenClosing: (YearMonth) -> Unit = {},
) {
    val context = LocalContext.current
    val month by vm.month.collectAsStateWithLifecycle()
    val stats by vm.stats.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val categoryById = remember(categories) { categories.associateBy { it.id } }
    val year by vm.year.collectAsStateWithLifecycle()
    val yearSummary by vm.yearSummary.collectAsStateWithLifecycle()
    val expenses by vm.expenses.collectAsStateWithLifecycle()
    val tips by vm.tips.collectAsStateWithLifecycle()
    var view by rememberSaveable { mutableIntStateOf(0) }
    var day by rememberSaveable(month) { mutableStateOf<Long?>(null) }

    val grid = rememberLazyStaggeredGridState()
    ScrollToTopOnReselect("stats", grid)
    ScreenGrid(state = grid) { wide ->
        fullLine("header") {
            val tabs: @Composable (Modifier) -> Unit = { modifier ->
                SegmentedTabs(listOf(tr("Mes", "Month"), tr("Calendario", "Calendar"), tr("Año", "Year")), view, { view = it }, modifier)
            }
            val period: @Composable () -> Unit = {
                if (view == 2) YearSwitcher(year, vm::previousYear, vm::nextYear) else MonthSwitcher(month, vm::previousMonth, vm::nextMonth)
            }
            Column {
                ScreenHeader(tr("Análisis", "Insights")) {
                    if (view == 2 && (yearSummary?.count ?: 0) > 0) {
                        RoundAction(AppIcons.Share, tr("Compartir resumen del año", "Share year summary"), {
                            vm.yearReportData()?.let { data -> runCatching { ReportImage.share(context, ReportImage.renderYear(context, data)) } }
                        })
                    }
                }
                if (wide) Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    tabs(Modifier.weight(1f))
                    period()
                } else {
                    tabs(Modifier.padding(top = 6.dp, bottom = 10.dp))
                    period()
                }
            }
        }
        if (view == 0) fullLine("hint") {
            HintCard(vm, "hint_stats", tr("Toca las barras para ver cada mes y usa Calendario o Año para otras vistas.", "Tap the bars to see each month and use Calendar or Year for other views."))
        }
        when (view) {
            2 -> yearBlocks(
                year, yearSummary, categoryById,
                onOpenMonth = { m -> vm.setMonth(m); view = 0 },
                onOpenMerchant = onOpenMerchant,
                onOpenMerchants = onOpenMerchants,
            )
            1 -> calendarBlocks(month, expenses, categoryById, day?.let(LocalDate::ofEpochDay), { day = it?.toEpochDay() }, onOpenMerchant)
            else -> stats?.takeIf { it.month == month }?.let { s ->
                monthBlocks(s, tips, categoryById, vm::setMonth, onOpenCategory, onOpenMerchant, onOpenMerchants, onOpenClosing)
            }
        }
    }
}

private fun LazyStaggeredGridScope.monthBlocks(
    s: MonthStats,
    tips: List<Tip>,
    categoryById: Map<Long, Category>,
    onMonth: (YearMonth) -> Unit,
    onOpenCategory: (Long) -> Unit,
    onOpenMerchant: (String) -> Unit,
    onOpenMerchants: () -> Unit,
    onOpenClosing: (YearMonth) -> Unit,
) {
    if (s.totalCents > 0) item(key = "figures") { MonthFigures(s, onOpenClosing) }
    else fullLine("empty") {
        EmptyState(
            emoji = "📊",
            title = tr("Aún no hay datos", "No data yet"),
            text = tr("Cuando apuntes gastos en ${s.month.longName()} verás aquí en qué se va tu dinero.", "Once you log expenses in ${s.month.longName()} you'll see here where your money goes."),
        )
    }
    if (s.byCategory.isNotEmpty()) item(key = "categories") {
        CategoryBreakdown(
            s.byCategory, s.totalCents, categoryById,
            hint = tr("Toca una categoría para ver su detalle", "Tap a category to see its details"),
            onOpenCategory = onOpenCategory,
        )
    }
    if (s.vsUsual.isNotEmpty()) item(key = "usual") { VersusUsual(s, categoryById, onOpenCategory) }
    if (tips.isNotEmpty()) item(key = "tips") {
        Section(tr("Ideas para ti", "Ideas for you")) {
            TileGroup {
                tips.forEach { tip ->
                    val open = tip.categoryId?.let { id -> { onOpenCategory(id) } }
                    Tile(Modifier.fillMaxWidth(), onClick = open) {
                        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            EmojiBadge(tip.emoji, size = 40)
                            Text(tip.text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(start = 13.dp))
                            if (open != null) Chevron()
                        }
                    }
                }
            }
        }
    }
    if (s.trend.any { it.second > 0 }) item(key = "trend") {
        Section(tr("Evolución", "Trend"), hint = tr("Últimos 6 meses · toca un mes para verlo", "Last 6 months · tap a month to see it")) {
            ChartCard {
                BarChart(
                    values = s.trend.map { it.second },
                    labels = s.trend.map { it.first.shortName() },
                    names = s.trend.map { it.first.longName() },
                    selected = s.trend.indexOfFirst { it.first == s.month },
                    valueLabel = ::formatCents,
                    onSelect = { onMonth(s.trend[it].first) },
                    average = s.usual.totalCents,
                )
            }
        }
    }
    if (s.incomeCents > 0 || s.incomeTrend.any { it.second > 0 }) item(key = "income") { IncomeAndSavings(s) }
    if (s.totalCents > 0) {
        item(key = "weekdays") {
            var chosen by rememberSaveable(s.month) { mutableStateOf<Int?>(null) }
            val busiest = s.byWeekday.indices.maxByOrNull { s.byWeekday[it] } ?: 0
            Section(
                tr("Por día de la semana", "By day of the week"),
                hint = tr("Los ${weekdayNames[busiest]} es cuando más gastas", "${weekdayNames[busiest]} are when you spend the most"),
            ) {
                ChartCard {
                    BarChart(
                        values = s.byWeekday,
                        labels = weekdayLabels,
                        names = weekdayNames,
                        selected = chosen ?: busiest,
                        valueLabel = ::formatCents,
                        onSelect = { chosen = it },
                        barAreaHeight = 92,
                    )
                }
            }
        }
        item(key = "merchants") {
            Section(tr("Dónde más gastas", "Where you spend the most"), action = tr("Ver todos", "See all"), onAction = onOpenMerchants) {
                TileGroup {
                    MerchantRanking(s.topMerchants, onOpen = onOpenMerchant)
                    s.biggest?.let { b ->
                        ListTile(
                            title = tr("Gasto más alto", "Biggest expense"),
                            detail = "${b.merchant} · ${dateOf(b.timestamp).shortLabel()}",
                            value = formatCents(b.amountCents),
                            onClick = { onOpenMerchant(Categorizer.merchantKey(b.merchant)) },
                        ) { IconBadge(AppIcons.TrendUp, MaterialTheme.colorScheme.error, size = 40.dp) }
                    }
                }
            }
        }
    }
}

/** Tesela con el margen que necesita un gráfico. */
@Composable
internal fun ChartCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    AppCard(modifier.fillMaxWidth()) { Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 14.dp)) { content() } }
}

/** Las cifras del mes: el total en cobalto y, alrededor, la media, los fijos y la previsión. */
@Composable
private fun MonthFigures(s: MonthStats, onOpenClosing: (YearMonth) -> Unit) {
    TileGroup {
        HeroWithFigures(
            hero = { modifier ->
                HeroTile(tr("Total del mes", "Month total"), s.totalCents, modifier) {
                    val change = s.changeVsPrevious
                    if (change != null) {
                        val previous = s.month.minusMonths(1).longName()
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            if (change != 0) Icon(if (change > 0) AppIcons.ArrowUp else AppIcons.ArrowDown, contentDescription = null, modifier = Modifier.size(15.dp))
                            Text(
                                when {
                                    change > 0 -> tr("$change % más que en $previous", "$change% more than in $previous")
                                    change < 0 -> tr("${-change} % menos que en $previous", "${-change}% less than in $previous")
                                    else -> tr("Igual que en $previous", "Same as in $previous")
                                },
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                }
            },
        ) { side ->
            StatTile(
                tr("Media al día", "Daily average"), formatCents(s.dailyAverageCents),
                if (s.count == 1) tr("1 movimiento", "1 transaction") else tr("${s.count} movimientos", "${s.count} transactions"),
                side,
            )
            val fixed = if (s.totalCents > 0) s.recurringCents * 100 / s.totalCents else 0
            StatTile(
                tr("Gastos fijos", "Recurring costs"), formatCents(s.recurringCents),
                if (s.pendingRecurringCents > 0) tr("Faltan ${formatCents(s.pendingRecurringCents)}", "${formatCents(s.pendingRecurringCents)} to come")
                else tr("$fixed % del total", "$fixed% of the total"),
                side,
            )
        }
        if (s.projectionCents != null) FigureTile(tr("Previsión a fin de mes", "Month-end forecast"), tr("Según tu ritmo y lo que sueles gastar", "From your pace and what you usually spend"), formatCents(s.projectionCents))
        else {
            FigureTile(tr("Mes anterior", "Previous month"), s.month.minusMonths(1).longName().replaceFirstChar { it.uppercase() }, formatCents(s.previousTotalCents))
            ListTile(tr("Cierre del mes", "Month closing"), tr("Lo que sobró, para pasarlo a una meta", "What was left, to put towards a goal"), onClick = { onOpenClosing(s.month) }, chevron = true)
        }
    }
}

/** La cifra grande y, a su lado, otras apiladas; con la letra del sistema muy grande, unas debajo de otras. */
@Composable
internal fun HeroWithFigures(hero: @Composable (Modifier) -> Unit, share: Float = 1.45f, figures: @Composable ColumnScope.(Modifier) -> Unit) {
    if (largeText()) {
        hero(Modifier.fillMaxWidth().height(IntrinsicSize.Min))
        Column(verticalArrangement = Arrangement.spacedBy(Grout)) { figures(Modifier.fillMaxWidth()) }
    } else Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(Grout)) {
        hero(Modifier.weight(share))
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(Grout)) { figures(Modifier.fillMaxWidth().weight(1f)) }
    }
}

/** Tesela protagonista de una rejilla: su cifra en grande sobre cobalto y, debajo, una nota. */
@Composable
internal fun HeroTile(title: String, cents: Long, modifier: Modifier = Modifier, note: @Composable () -> Unit = {}) {
    HeroCard(modifier.fillMaxHeight(), shape = RoundedCornerShape(TileInner)) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 15.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.weight(1f).heightIn(min = 34.dp))
            AnimatedMoney(cents, MaterialTheme.typography.displaySmall.merge(HeroMoneyStyle))
            note()
        }
    }
}

/** Tesela ancha y baja: qué es a la izquierda y la cifra a la derecha. */
@Composable
internal fun FigureTile(title: String, detail: String?, value: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified) {
    Tile(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(value, style = MaterialTheme.typography.titleLarge.merge(MoneyStyle), color = color, maxLines = 1)
        }
    }
}

/** Reparto por categoría: la barra con las mayores y, debajo, una fila por categoría que se llena según lo gastado. */
@Composable
internal fun CategoryBreakdown(
    byCategory: List<Pair<Long?, Long>>,
    totalCents: Long,
    categoryById: Map<Long, Category>,
    hint: String? = null,
    title: String = tr("En qué se va", "Where it goes"),
    onOpenCategory: ((Long) -> Unit)? = null,
) {
    var all by rememberSaveable { mutableStateOf(false) }
    val total = totalCents.coerceAtLeast(1)
    val top = byCategory.take(5)
    val rest = byCategory.drop(5).sumOf { it.second }
    val segments = top.map { (id, v) -> categoryById[id ?: -1L].let { ShareSegment(categoryName(it), v, categoryColor(it)) } } +
        listOfNotNull(if (rest > 0) ShareSegment(tr("Resto", "Other"), rest, NoCategory) else null)
    val max = byCategory.maxOf { it.second }.coerceAtLeast(1)
    // Con muchas, se enseñan las primeras; si solo sobra una, se enseña también
    val short = byCategory.size > COLLAPSED + 1 && !all
    val shown = if (short) byCategory.take(COLLAPSED) else byCategory
    Section(title, hint = hint) {
        TileGroup {
            Tile(Modifier.fillMaxWidth()) { ShareBar(segments, Modifier.padding(horizontal = 14.dp, vertical = 14.dp)) }
            shown.forEach { (id, cents) ->
                val category = id?.let { categoryById[it] }
                RankRow(cents.toFloat() / max, categoryColor(category), onClick = category?.let { c -> onOpenCategory?.let { open -> { open(c.id) } } }) {
                    Text(category?.emoji ?: "❔", style = MaterialTheme.typography.titleLarge, modifier = Modifier.width(30.dp))
                    Text(categoryName(category), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(percentLabel(cents * 100 / total), style = MaterialTheme.typography.bodySmall)
                    Text(formatCents(cents), style = MaterialTheme.typography.titleMedium.merge(MoneyStyle))
                }
            }
            if (short) MoreTile(tr("Ver las ${byCategory.size - COLLAPSED} restantes", "See the other ${byCategory.size - COLLAPSED}")) { all = true }
        }
    }
}

private const val COLLAPSED = 7

/** Comercios de más a menos gasto, cada uno en su fila. */
@Composable
internal fun MerchantRanking(merchants: List<Pair<String, Long>>, color: Color = MaterialTheme.colorScheme.primary, onOpen: (String) -> Unit) {
    val top = merchants.maxOfOrNull { it.second }?.coerceAtLeast(1) ?: 1L
    merchants.forEach { (name, cents) ->
        RankRow(cents.toFloat() / top, color, onClick = { onOpen(Categorizer.merchantKey(name)) }) {
            MerchantBadge(name, null, size = 36)
            Text(name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(formatCents(cents), style = MaterialTheme.typography.titleMedium.merge(MoneyStyle))
        }
    }
}

/** Cada categoría frente a lo que sueles gastar en ella (en el mes en curso, lo previsto a fin de mes). */
@Composable
private fun VersusUsual(s: MonthStats, categoryById: Map<Long, Category>, onOpenCategory: (Long) -> Unit) {
    val isCurrent = s.month == currentPeriod()
    val rows = s.vsUsual.take(6)
    val max = rows.maxOf { maxOf(it.projectedCents, it.usualCents) }.coerceAtLeast(1)
    val before = s.usual.months.size.let { if (it == 1) tr("lo del mes anterior", "last month's") else tr("tu media de $it meses", "your $it-month average") }
    Section(
        tr("Frente a lo normal", "Versus your usual"),
        hint = if (isCurrent) tr("La barra es lo que llevarás a fin de mes; la muesca, lo que sueles gastar ($before).", "The bar is what you'll reach by month-end; the notch, what you usually spend ($before).")
        else tr("La barra es lo que gastaste; la muesca, lo que sueles gastar ($before).", "The bar is what you spent; the notch, what you usually spend ($before)."),
    ) {
        TileGroup {
            rows.forEach { c ->
                val category = c.categoryId?.let { categoryById[it] }
                Tile(Modifier.fillMaxWidth(), onClick = category?.let { { onOpenCategory(it.id) } }) {
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                        CategoryBadge(category)
                        Column(Modifier.weight(1f).padding(start = 13.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(categoryName(category), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Pill(
                                    if (c.usualCents <= 0) tr("nueva", "new") else (if (c.deltaCents >= 50) "+" else if (c.deltaCents <= -50) "−" else "") + roundMoney(abs(c.deltaCents)),
                                    when {
                                        c.usualCents <= 0 || !c.notable -> NoCategory
                                        c.deltaCents > 0 -> BudgetColors.over
                                        else -> BudgetColors.ok
                                    },
                                )
                            }
                            NotchBar(c.projectedCents.toFloat() / max, if (c.usualCents > 0) c.usualCents.toFloat() / max else null, categoryColor(category), Modifier.padding(top = 5.dp, bottom = 3.dp))
                            Text(
                                (if (isCurrent) tr("Previsto ", "Expected ") else "") + formatCents(c.projectedCents) +
                                    if (c.usualCents > 0) tr(" · sueles gastar ", " · usually ") + formatCents(c.usualCents) else "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Lo que se ahorra este mes y la tabla de los últimos: dos medidas del mismo tipo se leen mejor en columnas que en un gráfico doble. */
@Composable
private fun IncomeAndSavings(s: MonthStats) {
    Section(tr("Ingresos y ahorro", "Income and savings")) {
        TileGroup {
            s.savingsRate?.let { rate ->
                val ok = rate >= 0
                val ink = if (ok) BudgetColors.ok else BudgetColors.over
                Tile(Modifier.fillMaxWidth(), color = if (ok) MaterialTheme.app.okWash else MaterialTheme.app.overWash) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(if (ok) tr("Este mes ahorras", "This month you're saving") else tr("Este mes gastas de más", "This month you're overspending"), style = MaterialTheme.typography.labelMedium)
                                FitText(formatCents(abs(s.balanceCents)), MaterialTheme.typography.headlineSmall.merge(MoneyStyle))
                            }
                            if (ok) Text(percentLabel(rate), style = MaterialTheme.typography.headlineLarge.merge(HeroMoneyStyle), color = ink)
                        }
                        if (ok) BudgetBar(animatedRatio(rate / 100f), ink, Modifier.padding(top = 10.dp))
                        Text(
                            if (ok) tr("de lo que ingresas", "of what you earn") else tr("Gastas más de lo que ingresas", "You're spending more than you earn"),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 5.dp),
                        )
                    }
                }
            }
            Tile(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 8.dp, vertical = 10.dp)) {
                    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
                    TableRow(null, listOf(tr("Mes", "Month"), tr("Ingresos", "Income"), tr("Gastos", "Expenses"), tr("Queda", "Left")), quiet)
                    s.trend.zip(s.incomeTrend).reversed().forEach { (spent, income) ->
                        val left = income.second - spent.second
                        TableRow(
                            if (spent.first == s.month) MaterialTheme.app.wash else null,
                            listOf(spent.first.shortName(), formatCents(income.second), formatCents(spent.second), (if (left < 0) "−" else "") + formatCents(abs(left))),
                            Color.Unspecified,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TableRow(background: Color?, cells: List<String>, color: Color) {
    val header = color != Color.Unspecified
    Row(
        Modifier.fillMaxWidth()
            .background(background ?: Color.Transparent, MaterialTheme.shapes.extraSmall)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        cells.forEachIndexed { i, cell ->
            Text(
                cell,
                style = if (header || i == 0) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodyMedium.merge(MoneyStyle).copy(fontWeight = if (background != null) FontWeight.Bold else FontWeight.SemiBold),
                color = color,
                textAlign = if (i == 0) TextAlign.Start else TextAlign.End,
                maxLines = 1,
                modifier = Modifier.weight(if (i == 0) 0.7f else 1.25f),
            )
        }
    }
}
