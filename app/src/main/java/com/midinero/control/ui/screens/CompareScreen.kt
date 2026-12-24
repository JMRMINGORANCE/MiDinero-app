package com.midinero.control.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.midinero.control.data.Category
import com.midinero.control.domain.Compare
import com.midinero.control.domain.CompareRow
import com.midinero.control.domain.DateRange
import com.midinero.control.domain.formatCents
import com.midinero.control.domain.formatQuantity
import com.midinero.control.domain.tr
import com.midinero.control.ui.HouseholdViewModel
import com.midinero.control.ui.theme.Grout
import com.midinero.control.ui.theme.TileInner
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs

/** Con qué se compara el tramo elegido. */
private enum class CompareWith(val es: String, val en: String) {
    PREVIOUS_YEAR("Un año antes", "A year earlier"), PREVIOUS_SPAN("El tramo anterior", "The previous span"),
    CUSTOM("Otras fechas", "Other dates"), NONE("Nada", "Nothing");

    val label: String get() = tr(es, en)
}

/**
 * Gasto entre dos fechas que elijas, por categoría, y comparado con otro tramo
 * (por ejemplo, la luz de todo 2025 frente a la de 2024).
 */
@Composable
fun CompareScreen(onBack: () -> Unit, onOpenCategory: (Long) -> Unit, hvm: HouseholdViewModel = viewModel()) {
    val categories by hvm.categories.collectAsStateWithLifecycle()
    val expenses by hvm.expenses.collectAsStateWithLifecycle()
    val today = LocalDate.now()
    var aStart by rememberSaveable { mutableStateOf(LocalDate.of(today.year, 1, 1).toEpochDay()) }
    var aEnd by rememberSaveable { mutableStateOf(LocalDate.of(today.year, 12, 31).toEpochDay()) }
    var compareWith by rememberSaveable { mutableStateOf(CompareWith.PREVIOUS_YEAR) }
    var bStart by rememberSaveable { mutableStateOf(LocalDate.of(today.year - 1, 1, 1).toEpochDay()) }
    var bEnd by rememberSaveable { mutableStateOf(LocalDate.of(today.year - 1, 12, 31).toEpochDay()) }
    var categoryId by rememberSaveable { mutableStateOf<Long?>(null) }

    val a = DateRange(LocalDate.ofEpochDay(minOf(aStart, aEnd)), LocalDate.ofEpochDay(maxOf(aStart, aEnd)))
    val b: DateRange? = when (compareWith) {
        CompareWith.PREVIOUS_YEAR -> a.previousYear()
        CompareWith.PREVIOUS_SPAN -> a.previousSpan()
        CompareWith.CUSTOM -> DateRange(LocalDate.ofEpochDay(minOf(bStart, bEnd)), LocalDate.ofEpochDay(maxOf(bStart, bEnd)))
        CompareWith.NONE -> null
    }
    val filter: Set<Long?>? = categoryId?.let { setOf(it) }
    val byId = remember(categories) { categories.associateBy { it.id } }
    val rows = remember(expenses, a, b, filter) { Compare.byCategory(expenses, a, b, filter) }
    val monthsA = remember(expenses, a, filter) { Compare.monthly(expenses, a, filter) }
    val monthsB = remember(expenses, b, filter) { b?.let { Compare.monthly(expenses, it, filter) } }
    val usedCategories = remember(expenses, categories) {
        val used = expenses.filter { !it.isIncome }.mapNotNull { it.categoryId }.toSet()
        categories.filter { !it.isIncome && it.id in used }
    }

    ScreenGrid {
        fullLine("header") {
            ScreenHeader(tr("Comparar periodos", "Compare periods"), subtitle = tr("Elige las fechas y con qué compararlas", "Pick the dates and what to compare them with"), onBack = onBack)
        }
        fullLine("choices") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val presets = listOf(
                    tr("Este año", "This year") to DateRange.year(today.year),
                    tr("Año pasado", "Last year") to DateRange.year(today.year - 1),
                    tr("Este mes", "This month") to DateRange.month(YearMonth.from(today)),
                    tr("12 meses", "12 months") to DateRange(today.withDayOfMonth(1).minusMonths(11), today),
                )
                SegmentedTabs(presets.map { it.first }, presets.indexOfFirst { it.second == a }, { i ->
                    aStart = presets[i].second.start.toEpochDay()
                    aEnd = presets[i].second.end.toEpochDay()
                })
                DateRangeFields(a.start, a.end, { aStart = it.toEpochDay(); aEnd = a.end.toEpochDay() }, { aEnd = it.toEpochDay(); aStart = a.start.toEpochDay() })
                TileGroup {
                    val inner = RoundedCornerShape(TileInner)
                    Row(horizontalArrangement = Arrangement.spacedBy(Grout)) {
                        MenuField(tr("Comparar con", "Compare with"), compareWith.label, CompareWith.entries, { it.label }, Modifier.weight(1f), inner) { compareWith = it }
                        MenuField(
                            tr("Categoría", "Category"), categoryId?.let { byId[it]?.name } ?: tr("Todas", "All"),
                            listOf<Category?>(null) + usedCategories, { if (it == null) tr("Todas", "All") else "${it.emoji} ${it.name}" }, Modifier.weight(1f), inner,
                        ) { categoryId = it?.id }
                    }
                }
                if (compareWith == CompareWith.CUSTOM && b != null) {
                    DateRangeFields(b.start, b.end, { bStart = it.toEpochDay(); bEnd = b.end.toEpochDay() }, { bEnd = it.toEpochDay(); bStart = b.start.toEpochDay() })
                }
            }
        }
        item(key = "totals") { CompareTotals(a, rows.sumOf { it.aCents }, b, rows.sumOf { it.bCents }) }
        if (monthsA.size in 2..24) item(key = "months") {
            var selected by rememberSaveable(a.start.toString(), a.end.toString()) { mutableStateOf<Int?>(null) }
            Section(tr("Mes a mes", "Month by month")) {
                ChartCard {
                    BarChart(
                        values = monthsA.map { it.second },
                        labels = monthsA.map { it.first.shortName().take(if (monthsA.size > 12) 1 else 3) },
                        selected = selected ?: monthsA.indexOfLast { it.second > 0 }.takeIf { it >= 0 },
                        valueLabel = { formatCents(it) },
                        onSelect = { selected = it },
                        names = monthsA.map { it.first.longName() },
                        color = categoryId?.let { categoryColor(byId[it]) },
                        reference = monthsB?.map { it.second },
                        referenceName = compareWith.label,
                    )
                }
            }
        }
        item(key = "categories") {
            Section(tr("Por categoría", "By category"), hint = if (b != null && rows.isNotEmpty()) tr("La raya marca lo de antes", "The mark shows the earlier amount") else null) {
                TileGroup {
                    if (rows.isEmpty()) PlainTile { SettingText(tr("Sin gastos en estas fechas.", "No spending in these dates.")) }
                    val max = rows.maxOfOrNull { maxOf(it.aCents, it.bCents) }?.coerceAtLeast(1L) ?: 1L
                    rows.forEach { r ->
                        val c = r.categoryId?.let { byId[it] }
                        CompareTile(r, c, max, compared = b != null, onClick = c?.let { { onOpenCategory(it.id) } })
                    }
                }
            }
        }
    }
}

/** El tramo elegido en cobalto y, al lado, con qué se compara y cuánto ha cambiado. */
@Composable
private fun CompareTotals(a: DateRange, totalA: Long, b: DateRange?, totalB: Long) {
    TileGroup {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(Grout)) {
            HeroTile(a.label(), totalA, Modifier.weight(1.25f)) {
                Text(tr("${a.days} días", "${a.days} days"), style = MaterialTheme.typography.bodySmall)
            }
            if (b != null) Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(Grout)) {
                StatTile(b.label(), formatCents(totalB), null, Modifier.fillMaxWidth().weight(1f))
                StatTile(tr("Cambio", "Change"), changeLabel(totalA, totalB), if (totalA != totalB) signedDifference(totalA - totalB) else null, Modifier.fillMaxWidth().weight(1f))
            }
        }
    }
}

/** Una categoría en los dos tramos: la barra es el elegido y la raya, el otro. */
@Composable
private fun CompareTile(r: CompareRow, category: Category?, max: Long, compared: Boolean, onClick: (() -> Unit)?) {
    ListTile(
        title = categoryName(category),
        detail = if (compared) tr("Antes ${formatCents(r.bCents)}", "Before ${formatCents(r.bCents)}") else null,
        value = formatCents(r.aCents),
        valueDetail = if (compared) changeLabel(r.aCents, r.bCents) else null,
        onClick = onClick,
        extra = {
            NotchBar(r.aCents.toFloat() / max, if (compared && r.bCents > 0) r.bCents.toFloat() / max else null, categoryColor(category), Modifier.padding(top = 5.dp, bottom = 3.dp))
        },
    ) { CategoryBadge(category) }
}

private fun signedDifference(cents: Long): String = (if (cents > 0) "+" else "−") + formatCents(abs(cents))

/** «+12 %», «−5 %» o «nuevo» si antes no hubo gasto. */
private fun changeLabel(a: Long, b: Long): String = when {
    b == 0L && a == 0L -> "="
    b == 0L -> tr("nuevo", "new")
    else -> {
        val pct = (a - b).toDouble() / b * 100
        (if (pct > 0) "+" else if (pct < 0) "−" else "") + formatQuantity(abs(pct), 0) + " %"
    }
}
