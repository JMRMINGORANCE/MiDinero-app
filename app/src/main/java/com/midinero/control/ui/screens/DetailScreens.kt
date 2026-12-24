package com.midinero.control.ui.screens

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.midinero.control.data.Category
import com.midinero.control.domain.Categorizer
import com.midinero.control.domain.CategoryInsight
import com.midinero.control.domain.CustomMerchants
import com.midinero.control.domain.MerchantInsight
import com.midinero.control.domain.dateOf
import com.midinero.control.domain.formatCents
import com.midinero.control.domain.shortLabel
import com.midinero.control.domain.tr
import com.midinero.control.ui.LocalSnackbarHostState
import com.midinero.control.ui.MainViewModel
import com.midinero.control.ui.theme.AppIcons
import com.midinero.control.ui.theme.motifFor
import java.time.YearMonth
import kotlin.math.abs

/** Detalle de una categoría: lo que lleva en el mes, su evolución, los comercios y los gastos. */
@Composable
fun CategoryDetailScreen(
    vm: MainViewModel,
    categoryId: Long,
    onBack: () -> Unit,
    onOpenMerchant: (String) -> Unit,
    onOpenMovements: (Long) -> Unit,
) {
    val categories by vm.categories.collectAsStateWithLifecycle()
    val month by vm.month.collectAsStateWithLifecycle()
    val suggestions by vm.limitSuggestions.collectAsStateWithLifecycle()
    val flow = remember(categoryId) { vm.categoryInsight(categoryId) }
    val insight by flow.collectAsState(initial = null)
    val category = categories.firstOrNull { it.id == categoryId }
    var editing by rememberSaveable { mutableStateOf(false) }
    val snackbar = LocalSnackbarHostState.current
    val context = LocalContext.current

    ScreenGrid {
        fullLine("header") {
            ScreenHeader(category?.name ?: tr("Categoría", "Category"), onBack = onBack) {
                if (category != null) RoundAction(AppIcons.Edit, tr("Editar categoría", "Edit category"), { editing = true })
            }
        }
        fullLine("month") { MonthSwitcher(month, vm::previousMonth, vm::nextMonth) }
        val c = insight ?: return@ScreenGrid
        item(key = "figures") { CategoryFigures(c, category) }
        item(key = "trend") {
            Section(tr("Evolución", "Trend")) {
                TrendChart(c.trend, c.trend.indexOfFirst { it.first == month }, category, average = c.averageCents) { vm.setMonth(c.trend[it].first) }
            }
        }
        if (c.topMerchants.isNotEmpty()) item(key = "merchants") {
            Section(tr("Dónde", "Where")) { TileGroup { MerchantRanking(c.topMerchants, categoryColor(category), onOpenMerchant) } }
        }
        if (c.monthExpenses.isNotEmpty()) item(key = "expenses") {
            Section(tr("Gastos del mes", "This month's expenses"), action = tr("Ver en Actividad", "View in Activity"), onAction = { onOpenMovements(categoryId) }) {
                PagedTiles(c.monthExpenses) { e ->
                    MovementTile(e, category, dateOf(e.timestamp).shortLabel()) { onOpenMerchant(Categorizer.merchantKey(e.merchant)) }
                }
            }
        }
    }

    if (editing && category != null) {
        CategoryDialog(
            category = category,
            onDismiss = { editing = false },
            onSave = { vm.saveCategory(it) { ok -> if (ok) editing = false else duplicateName(context) } },
            onDelete = { to -> vm.deleteCategory(category, to, snackbar); editing = false; onBack() },
            suggestionCents = suggestions[category.id],
            moveTargets = categories,
        )
    }
}

/** Lo gastado este mes (llena la tesela si hay límite), frente al mes anterior y a lo habitual. */
@Composable
private fun CategoryFigures(c: CategoryInsight, category: Category?) {
    val limit = category?.monthlyLimitCents?.takeIf { it > 0 }
    TileGroup {
        LeadTile(
            categoryColor(category), motifFor(category), tr("Este mes", "This month"), c.totalCents, limit?.let { c.totalCents.toFloat() / it },
            badge = { Text(category?.emoji ?: "❔", fontSize = 34.sp) },
        ) {
            if (limit != null) {
                val left = limit - c.totalCents
                Text(
                    tr("de ${formatCents(limit)}", "of ${formatCents(limit)}") + " · " +
                        if (left >= 0) tr("quedan ${formatCents(left)}", "${formatCents(left)} left") else tr("te has pasado ${formatCents(-left)}", "${formatCents(-left)} over"),
                    style = MaterialTheme.typography.titleSmall,
                )
            }
            if (c.previousCents > 0) {
                val change = ((c.totalCents - c.previousCents) * 100 / c.previousCents).toInt()
                Text(
                    when {
                        change > 0 -> tr("$change % más que el mes anterior", "$change % more than the previous month")
                        change < 0 -> tr("${abs(change)} % menos que el mes anterior", "${abs(change)} % less than the previous month")
                        else -> tr("Igual que el mes anterior", "Same as the previous month")
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        TileRows(2, columns = 2) { i, tile ->
            if (i == 0) StatTile(tr("Sueles gastar", "You usually spend"), formatCents(c.averageCents), tr("al mes", "a month"), tile)
            else StatTile(tr("Mes anterior", "Previous month"), formatCents(c.previousCents), null, tile)
        }
    }
}

/** Lo gastado mes a mes, del color de su categoría. */
@Composable
private fun TrendChart(trend: List<Pair<YearMonth, Long>>, selected: Int, category: Category?, average: Long? = null, onSelect: (Int) -> Unit) {
    ChartCard {
        BarChart(
            values = trend.map { it.second },
            labels = trend.map { it.first.shortName() },
            selected = selected,
            valueLabel = { formatCents(it) },
            onSelect = onSelect,
            names = trend.map { it.first.longName() },
            average = average?.takeIf { it > 0 },
            color = categoryColor(category),
        )
    }
}

/** Historial de un comercio: cuánto, cuántas veces, ticket medio y categoría. */
@Composable
fun MerchantDetailScreen(
    vm: MainViewModel,
    merchantKey: String,
    onBack: () -> Unit,
    onOpenCategory: (Long) -> Unit,
    onCreateRule: (String) -> Unit = {},
) {
    val categories by vm.expenseCategories.collectAsStateWithLifecycle()
    val flow = remember(merchantKey) { vm.merchantInsight(merchantKey) }
    val insight by flow.collectAsState(initial = null)
    var changing by rememberSaveable { mutableStateOf(false) }
    var editingPhoto by rememberSaveable { mutableStateOf(false) }
    val mine by vm.customMerchants.collectAsStateWithLifecycle()
    val m = insight
    val category = m?.categoryId?.let { id -> categories.firstOrNull { it.id == id } }
    val custom = remember(m?.displayName, mine) {
        m?.displayName?.let { name -> mine.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: CustomMerchants.find(mine, name) }
    }

    ScreenGrid {
        fullLine("header") { ScreenHeader(m?.displayName ?: tr("Comercio", "Merchant"), onBack = onBack) }
        if (m == null) return@ScreenGrid
        if (m.count == 0) {
            fullLine("empty") { EmptyState("🏪", tr("Sin gastos en este comercio", "No expenses at this merchant"), tr("Cuando apuntes uno, aquí verás su historial.", "When you log one, you'll see its history here.")) }
            return@ScreenGrid
        }
        item(key = "figures") { MerchantFigures(m, category) }
        item(key = "about") {
            TileGroup {
                ListTile(
                    title = category?.name ?: tr("Sin categoría", "Uncategorised"),
                    detail = tr("Su categoría", "Its category"),
                    onClick = category?.let { { onOpenCategory(it.id) } },
                    trailing = { TonalButton(onClick = { changing = true }) { Text(tr("Cambiar", "Change")) } },
                ) { CategoryBadge(category) }
                ListTile(
                    title = if (custom?.photo != null) tr("Con tu foto", "With your photo") else tr("Ponle una foto", "Give it a photo"),
                    detail = tr("Para reconocerlo de un vistazo", "To spot it at a glance"),
                    trailing = { TonalButton(onClick = { editingPhoto = true }) { Text(if (custom?.photo != null) tr("Cambiar", "Change") else tr("Elegir", "Choose")) } },
                ) { MerchantBadge(m.displayName, category) }
                ListTile(
                    title = tr("Crear una regla", "Create a rule"),
                    detail = tr("Clasificarlo o llamarlo siempre igual", "Always categorise or name it the same way"),
                    onClick = { onCreateRule(m.displayName) },
                    chevron = true,
                ) { IconBadge(AppIcons.Rule, SectionColors.rules, 44.dp) }
            }
        }
        item(key = "trend") {
            var selected by rememberSaveable(m.trend.size) { mutableIntStateOf(m.trend.lastIndex) }
            Section(tr("Últimos 6 meses", "Last 6 months")) { TrendChart(m.trend, selected, category) { selected = it } }
        }
        item(key = "history") {
            Section(tr("Historial", "History")) {
                PagedTiles(m.recent) { e ->
                    ListTile(
                        title = dateOf(e.timestamp).shortLabel(),
                        detail = e.note.ifBlank { null },
                        value = formatCents(e.amountCents),
                    )
                }
            }
        }
    }

    if (changing && m != null) {
        var picked by rememberSaveable { mutableStateOf(m.categoryId) }
        EditorSheet(
            title = tr("Categoría de «${m.displayName}»", "Category for “${m.displayName}”"),
            onDismiss = { changing = false },
            primaryText = tr("Cambiar", "Change"),
            primaryEnabled = picked != null && picked != m.categoryId,
            onPrimary = { picked?.let { vm.recategorizeMerchant(merchantKey, it) } },
        ) {
            SheetNote(
                if (m.count == 1) tr("Se cambiará en su gasto y en los próximos pagos de este comercio.", "It will change in its expense and in future payments at this merchant.")
                else tr("Se cambiará en sus ${m.count} gastos y en los próximos pagos de este comercio.", "It will change in its ${m.count} expenses and in future payments at this merchant."),
            )
            Spacer(Modifier.height(12.dp))
            CategoryPicker(categories, picked) { if (it != null) picked = it }
        }
    }
    if (editingPhoto && m != null) CustomMerchantEditor(
        existing = custom,
        initialName = m.displayName,
        categories = categories,
        onDismiss = { editingPhoto = false },
        onSave = { merchant, done -> vm.saveCustomMerchant(merchant, done) },
        onDelete = custom?.let { { vm.deleteCustomMerchant(it) } },
    )
}

@Composable
private fun MerchantFigures(m: MerchantInsight, category: Category?) {
    TileGroup {
        LeadTile(
            categoryColor(category), motifFor(category), tr("En total", "In total"), m.totalCents,
            badge = { MerchantBadge(m.displayName, category, size = 56) },
        ) {
            Text(
                listOfNotNull(
                    if (m.count == 1) tr("1 vez", "once") else tr("${m.count} veces", "${m.count} times"),
                    m.first?.let { tr("desde el ${it.shortLabel()}", "since ${it.shortLabel()}") },
                ).joinToString(" · "),
                style = MaterialTheme.typography.titleSmall,
            )
        }
        TileRows(2, columns = 2) { i, tile ->
            if (i == 0) StatTile(tr("Ticket medio", "Average ticket"), formatCents(m.averageTicketCents), null, tile)
            else StatTile(tr("Última vez", "Last time"), m.last?.shortLabel() ?: "—", null, tile)
        }
    }
}
