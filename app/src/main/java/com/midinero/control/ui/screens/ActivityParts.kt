package com.midinero.control.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.midinero.control.data.Category
import com.midinero.control.data.Expense
import com.midinero.control.data.ExpenseSource
import com.midinero.control.domain.Bizum
import com.midinero.control.domain.Currencies
import com.midinero.control.domain.DateRange
import com.midinero.control.domain.Recurrence
import com.midinero.control.domain.amountsHidden
import com.midinero.control.domain.dateOf
import com.midinero.control.domain.dayLabel
import com.midinero.control.domain.formatCents
import com.midinero.control.domain.shortLabel
import com.midinero.control.domain.signedAmount
import com.midinero.control.domain.timeLabel
import com.midinero.control.domain.tr
import com.midinero.control.share.SharedPerson
import com.midinero.control.ui.theme.AppIcons
import com.midinero.control.ui.theme.Grout
import com.midinero.control.ui.theme.MoneyStyle
import com.midinero.control.ui.theme.TileInner
import com.midinero.control.ui.theme.TileOuter
import com.midinero.control.ui.theme.app
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import kotlin.math.abs

// Piezas de Actividad: orden, periodo, totales, filtros y las filas de movimientos.

internal enum class ExpenseFilter(private val es: String, private val en: String) {
    ALL("Todos", "All"),
    EXPENSES("Gastos", "Expenses"),
    INCOME("Ingresos", "Income"),
    REFUNDS("Devoluciones", "Refunds"),
    UNCATEGORIZED("Sin categoría", "Uncategorised"),
    GOOGLE_PAY("Detectados", "Detected"),
    RECURRING("Recurrentes", "Recurring"),
    IMPORTED("Banco", "Bank"),
    MANUAL("Manuales", "Manual"),
    RECEIPT("Con ticket", "With receipt"),
    DUPLICATES("Posibles duplicados", "Possible duplicates");

    val label: String get() = tr(es, en)
}

/** Orden de la lista de Actividad (se recuerda). */
internal enum class ActivitySort(private val es: String, private val en: String) {
    NEWEST("Más recientes primero", "Newest first"),
    OLDEST("Más antiguos primero", "Oldest first"),
    LARGEST("Mayor importe primero", "Largest amount first"),
    SMALLEST("Menor importe primero", "Smallest amount first");

    val label: String get() = tr(es, en)
    val byDate: Boolean get() = this == NEWEST || this == OLDEST
}

/**
 * Ordena los movimientos: por fecha (con hora) o por importe (las devoluciones, por lo que devuelven). Lo que te devuelve un
 * amigo lleva la hora de su gasto, y va justo detrás de él.
 */
internal fun sortActivity(list: List<Expense>, sort: ActivitySort): List<Expense> = when (sort) {
    ActivitySort.NEWEST -> list.sortedWith(compareByDescending<Expense> { it.timestamp }.thenByDescending { it.refundOf ?: it.id }.thenBy { it.id })
    ActivitySort.OLDEST -> list.sortedWith(compareBy<Expense> { it.timestamp }.thenBy { it.refundOf ?: it.id }.thenBy { it.id })
    ActivitySort.LARGEST -> list.sortedByDescending { abs(it.amountCents) }
    ActivitySort.SMALLEST -> list.sortedBy { abs(it.amountCents) }
}

/** "-45,00 €" o "-45,00 € · +1.200,00 €" si hay ingresos. */
internal fun signedTotals(list: List<Expense>): String {
    val spent = list.filter { !it.isIncome }.sumOf { it.amountCents }
    val income = list.filter { it.isIncome }.sumOf { it.amountCents }
    return listOfNotNull(
        when {
            // Un día en que solo te devuelven algo
            spent < 0 -> "+${formatCents(-spent)}"
            spent > 0 || income == 0L -> "-${formatCents(spent)}"
            else -> null
        },
        if (income > 0) "+${formatCents(income)}" else null,
    ).joinToString(" · ")
}

/** «2026», «2025» o «1 ene 2026 – 9 dic 2026». */
private fun periodLabel(r: DateRange): String =
    if (r.start.dayOfYear == 1 && r.end == r.start.withDayOfYear(r.start.lengthOfYear())) r.start.year.toString() else r.label()

/** Una opción de un menú, con ✓ en la elegida. */
@Composable
private fun MenuOption(text: String, selected: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(text, style = MaterialTheme.typography.bodyLarge, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium) },
        trailingIcon = if (selected) { { Icon(AppIcons.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp)) } } else null,
        onClick = onClick,
    )
}

@Composable
internal fun SortAction(sort: ActivitySort, onChange: (ActivitySort) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        RoundAction(
            AppIcons.Sort,
            tr("Ordenar: ${sort.label}", "Sort: ${sort.label}"),
            { open = true },
            tint = if (sort != ActivitySort.NEWEST) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
        AppMenu(expanded = open, onDismissRequest = { open = false }) {
            ActivitySort.entries.forEach { MenuOption(it.label, it == sort) { onChange(it); open = false } }
        }
    }
}

/** El periodo que se está viendo: el mes con sus flechas (o el rango elegido) y un botón para cambiarlo. */
@Composable
internal fun PeriodBar(
    month: YearMonth,
    range: DateRange?,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onRange: (DateRange?) -> Unit,
    onPickRange: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (range == null) MonthSwitcher(month, onPrevious, onNext)
        else ActionCluster {
            Box(
                Modifier.weight(1f, fill = false).heightIn(min = 48.dp).background(MaterialTheme.app.wash, RoundedCornerShape(TileInner)).padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) { Text(periodLabel(range), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onPrimaryContainer) }
            RoundAction(AppIcons.Close, tr("Volver al mes", "Back to the month"), { onRange(null) })
        }
        Spacer(Modifier.weight(1f).width(8.dp))
        Box {
            ActionCluster { RoundAction(AppIcons.Calendar, tr("Elegir el periodo", "Choose the period"), { menu = true }) }
            AppMenu(expanded = menu, onDismissRequest = { menu = false }) {
                val today = LocalDate.now()
                listOf(
                    tr("Mes a mes", "Month by month") to null,
                    tr("Este año", "This year") to DateRange.year(today.year),
                    tr("Año pasado", "Last year") to DateRange.year(today.year - 1),
                    tr("Últimos 3 meses", "Last 3 months") to DateRange(today.minusMonths(3).plusDays(1), today),
                    tr("Últimos 12 meses", "Last 12 months") to DateRange(today.minusYears(1).plusDays(1), today),
                ).forEach { (label, r) -> MenuOption(label, r == range) { onRange(r); menu = false } }
                MenuOption(tr("Elegir fechas…", "Choose dates…"), selected = false) { menu = false; onPickRange() }
            }
        }
    }
}

/** Lo gastado y lo ingresado en el periodo, en dos teselas unidas; debajo, lo que han devuelto. */
@Composable
internal fun ActivityTotals(expenses: List<Expense>, inPeriod: String) {
    val spent = expenses.filter { !it.isIncome }.sumOf { it.amountCents }
    val income = expenses.filter { it.isIncome }.sumOf { it.amountCents }
    // Las devoluciones no son ingresos: ya restan de «Gastos»; aquí se ve cuánto te han devuelto
    val refunded = expenses.filter { it.isRefund }.sumOf { -it.amountCents }
    TileGroup {
        TileRows(count = 2, columns = 2) { i, tile ->
            if (i == 0) StatTile(tr("Gastos", "Spent"), formatCents(spent), null, tile)
            else StatTile(tr("Ingresos", "Income"), formatCents(income), null, tile, container = if (income > 0) MaterialTheme.app.okWash else null)
        }
        if (refunded > 0) Tile(Modifier.fillMaxWidth()) {
            Text(
                tr("Gastos, ya descontadas las devoluciones (${formatCents(refunded)} $inPeriod)", "Spending net of refunds (${formatCents(refunded)} $inPeriod)"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 15.dp, vertical = 10.dp),
            )
        }
    }
}

/** Filtros: la categoría y el tipo. En el móvil corren de lado hasta el borde; con [wrap] ocupan varias líneas. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ActivityFilters(
    filter: ExpenseFilter,
    onFilter: (ExpenseFilter) -> Unit,
    category: Category?,
    onCategory: (Long?) -> Unit,
    categories: List<Category>,
    available: List<ExpenseFilter>,
    counts: Map<ExpenseFilter, Int>,
    wrap: Boolean,
) {
    val chips: @Composable () -> Unit = {
        var menu by remember { mutableStateOf(false) }
        Box {
            AppChip(
                selected = category != null,
                onClick = { menu = true },
                label = { Text(category?.let { "${it.emoji} ${it.name}" } ?: tr("Categoría", "Category"), maxLines = 1) },
                trailingIcon = { Icon(AppIcons.Down, null) },
            )
            AppMenu(expanded = menu, onDismissRequest = { menu = false }) {
                MenuOption(tr("Todas las categorías", "All categories"), category == null) { onCategory(null); menu = false }
                categories.forEach { MenuOption("${it.emoji} ${it.name}", it.id == category?.id) { onCategory(it.id); menu = false } }
            }
        }
        available.forEach { f ->
            val count = counts[f] ?: 0
            AppChip(selected = filter == f, onClick = { onFilter(f) }, label = { Text(if (count > 0) "${f.label} ($count)" else f.label, maxLines = 1) })
        }
    }
    if (wrap) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { chips() }
    else Row(
        // Sale de los márgenes de la pantalla para que se vea que sigue hacia los lados
        Modifier
            .layout { measurable, constraints ->
                val extra = 16.dp.roundToPx()
                val placeable = measurable.measure(constraints.copy(minWidth = constraints.maxWidth + extra * 2, maxWidth = constraints.maxWidth + extra * 2))
                layout(constraints.maxWidth, placeable.height) { placeable.place(-extra, 0) }
            }
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) { chips() }
}

/** El día y lo que suma, sobre el lienzo; debajo van sus movimientos. */
@Composable
internal fun DayHeader(day: LocalDate, list: List<Expense>) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(day.dayLabel(), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).asHeading())
        Text(signedTotals(list), style = MaterialTheme.typography.titleSmall.merge(MoneyStyle), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Un movimiento de la lista: se toca para editarlo, se mantiene pulsado para seleccionarlo y se desliza para borrarlo. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SwipeableExpenseRow(
    expense: Expense,
    category: Category?,
    showDate: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onDelete: () -> Unit,
    index: Int,
    count: Int,
    selected: Boolean,
    duplicate: Boolean,
    /** De un pago de un cargo fijo con fin: cuántos quedan después de él. */
    paymentsLeft: Int?,
    /** En un perfil compartido, quién lo apuntó si no eres tú. */
    author: SharedPerson?,
    /** Lo que ya te han devuelto de este gasto. */
    refundedCents: Long,
) {
    val top = if (index == 0) TileOuter else TileInner
    val bottom = if (index == count - 1) TileOuter else TileInner
    val shape = RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
    val state = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.EndToStart) {
                onDelete()
                true
            } else false
        },
    )
    val delete = tr("Eliminar", "Delete")
    SwipeToDismissBox(
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = if (index == 0) 0.dp else Grout).clip(shape),
        state = state,
        enableDismissFromStartToEnd = false,
        backgroundContent = {
            val active = state.targetValue == SwipeToDismissBoxValue.EndToStart
            Box(
                Modifier
                    .fillMaxSize()
                    .background(if (active) MaterialTheme.colorScheme.errorContainer else Color.Transparent)
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Icon(AppIcons.Delete, contentDescription = delete, tint = MaterialTheme.colorScheme.onErrorContainer)
            }
        },
    ) {
        Box(
            Modifier
                .clip(shape)
                .background(if (selected) MaterialTheme.app.wash else MaterialTheme.colorScheme.surfaceContainerLowest)
                // Quien usa TalkBack no puede deslizar: se le ofrece eliminar como acción
                .semantics { customActions = listOf(CustomAccessibilityAction(delete) { onDelete(); true }) },
        ) { ExpenseRow(expense, category, showDate, onClick, onLongClick, selected, duplicate, paymentsLeft, author, refundedCents) }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun ExpenseRow(
    expense: Expense,
    category: Category?,
    showDate: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    selected: Boolean,
    duplicate: Boolean,
    paymentsLeft: Int?,
    author: SharedPerson?,
    refundedCents: Long,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick, onLongClickLabel = tr("Seleccionar", "Select"))
            .semantics { this.selected = selected }
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selected) {
            Box(Modifier.size(44.dp).background(MaterialTheme.app.action, badgeShape(44)), contentAlignment = Alignment.Center) {
                Icon(AppIcons.Check, contentDescription = null, tint = MaterialTheme.app.onAction)
            }
        } else MerchantBadge(expense.merchant, category)
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) {
            Text(expense.merchant, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val uncategorised = expense.isUncategorized
            Text(
                (category?.name ?: when {
                    expense.isIncome -> tr("Ingreso", "Income")
                    uncategorised -> tr("Sin categoría · toca para asignar", "Uncategorised · tap to assign")
                    else -> tr("Sin categoría", "Uncategorised")
                }) +
                    " · " + if (showDate) dateOf(expense.timestamp).shortLabel() else timeLabel(expense.timestamp),
                style = MaterialTheme.typography.bodySmall,
                color = if (uncategorised) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (expense.note.isNotBlank()) {
                Text(expense.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val source = when (expense.source) {
                ExpenseSource.GOOGLE_PAY -> "G Pay"
                ExpenseSource.RECURRING -> listOfNotNull(tr("Fijo", "Recurring"), paymentsLeft?.let { Recurrence.leftLabel(it, expense.isIncome) }).joinToString(" · ")
                ExpenseSource.IMPORTED -> tr("Banco", "Bank")
                ExpenseSource.MANUAL -> null
            }
            if (duplicate || expense.isRefund || source != null || expense.receipt != null || author != null || refundedCents > 0) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 5.dp)) {
                    if (author != null) Pill("${author.emoji} ${author.name}", author.color())
                    when {
                        duplicate -> Pill(tr("¿Repetido?", "Repeated?"), SectionColors.limits)
                        expense.isRefund -> Pill(Bizum.label(expense.note), SectionColors.goals)
                        source != null -> Pill(source, if (expense.source == ExpenseSource.RECURRING) SectionColors.recurring else SectionColors.import)
                    }
                    if (refundedCents > 0) (expense.amountCents - refundedCents).let { Pill(tr("Te ha costado ${formatCents(it)}", "It cost you ${formatCents(it)}"), SectionColors.goals) }
                    if (expense.receipt != null) Pill(tr("Ticket", "Receipt"), SectionColors.settings)
                }
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                signedAmount(expense),
                style = MaterialTheme.typography.titleMedium.merge(MoneyStyle),
                color = if (expense.isIncome || expense.isRefund) MaterialTheme.app.ok else MaterialTheme.colorScheme.onSurface,
            )
            val code = expense.originalCurrency
            val original = expense.originalAmountCents
            if (code != null && original != null && !amountsHidden()) {
                Text(Currencies.format(original, code), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Barra que sustituye a la cabecera mientras hay movimientos seleccionados. */
@Composable
internal fun SelectionBar(count: Int, onClose: () -> Unit, onSelectAll: () -> Unit, onCategory: () -> Unit, onDelete: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        ActionCluster { RoundAction(AppIcons.Close, tr("Cancelar la selección", "Cancel selection"), onClose) }
        Text(
            if (count == 1) tr("1 seleccionado", "1 selected") else tr("$count seleccionados", "$count selected"),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.weight(1f).padding(horizontal = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
        )
        ActionCluster {
            RoundAction(AppIcons.SelectAll, tr("Seleccionar todos", "Select all"), onSelectAll)
            RoundAction(AppIcons.Shapes, tr("Cambiar categoría", "Change category"), onCategory)
            RoundAction(AppIcons.Delete, tr("Borrar", "Delete"), onDelete, tint = MaterialTheme.colorScheme.error)
        }
    }
}

/** Elegir un rango de fechas (de un día a otro, los dos incluidos). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DateRangePickerModal(initial: DateRange, onDismiss: () -> Unit, onPicked: (DateRange) -> Unit) {
    fun millis(d: LocalDate) = d.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    fun date(m: Long) = Instant.ofEpochMilli(m).atZone(ZoneOffset.UTC).toLocalDate()
    val state = rememberDateRangePickerState(
        initialSelectedStartDateMillis = millis(initial.start),
        initialSelectedEndDateMillis = millis(initial.end),
    )
    val colors = DatePickerDefaults.colors(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        selectedDayContainerColor = MaterialTheme.app.action,
        selectedDayContentColor = MaterialTheme.app.onAction,
        dayInSelectionRangeContainerColor = MaterialTheme.app.wash,
        dayInSelectionRangeContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            QuietButton(
                enabled = state.selectedStartDateMillis != null,
                onClick = {
                    val start = state.selectedStartDateMillis?.let(::date)
                    val end = state.selectedEndDateMillis?.let(::date) ?: start
                    if (start != null && end != null && !end.isBefore(start)) onPicked(DateRange(start, end)) else onDismiss()
                },
            ) { Text(tr("Aceptar", "OK")) }
        },
        dismissButton = { QuietButton(onClick = onDismiss) { Text(tr("Cancelar", "Cancel")) } },
        shape = MaterialTheme.shapes.extraLarge,
        colors = colors,
    ) {
        DateRangePicker(
            state = state,
            title = { Text(tr("Elige el periodo", "Choose the period"), modifier = Modifier.padding(start = 24.dp, top = 16.dp)) },
            modifier = Modifier.weight(1f),
            colors = colors,
        )
    }
}
