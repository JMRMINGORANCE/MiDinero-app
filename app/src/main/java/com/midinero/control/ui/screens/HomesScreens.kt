package com.midinero.control.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.midinero.control.domain.DateRange
import com.midinero.control.domain.ExpenseDetails
import com.midinero.control.domain.Garage
import com.midinero.control.domain.HomeSummary
import com.midinero.control.domain.Meters
import com.midinero.control.domain.TrackerKind
import com.midinero.control.domain.formatCents
import com.midinero.control.domain.formatQuantity
import com.midinero.control.domain.tr
import com.midinero.control.ui.HouseholdViewModel
import com.midinero.control.ui.MainViewModel
import com.midinero.control.ui.theme.AppIcons
import com.midinero.control.ui.theme.motifFor
import java.time.LocalDate

/** Nombre corto de lo que se paga en una vivienda. */
private val TrackerKind.homeLabel: String get() = if (this == TrackerKind.HOME) tr("Mantenimiento", "Repairs") else label

/** Tus viviendas (la casa, el piso de la playa…) con lo que cuesta cada una. */
@Composable
fun HomesScreen(onBack: () -> Unit, onOpenHome: (Long) -> Unit, hvm: HouseholdViewModel = viewModel()) {
    val assets by hvm.vehicles.collectAsStateWithLifecycle()
    val homes = assets.filter { it.isHome }
    val categories by hvm.categories.collectAsStateWithLifecycle()
    val expenses by hvm.expenses.collectAsStateWithLifecycle()
    val policies by hvm.policies.collectAsStateWithLifecycle()
    val prices by hvm.prices.collectAsStateWithLifecycle()
    var creating by rememberSaveable { mutableStateOf(false) }
    val entries = remember(categories, expenses) { Garage.homeKinds.associateWith { Meters.entries(it, categories, expenses) } }
    val year = DateRange.year(LocalDate.now().year)

    Box(Modifier.fillMaxSize()) {
        ScreenGrid(bottom = 96.dp) {
            fullLine("header") {
                ScreenHeader(tr("Viviendas", "Homes"), subtitle = tr("Luz, agua, gas, mantenimiento y seguro de cada casa", "Electricity, water, gas, repairs and insurance for each home"), onBack = onBack)
            }
            if (homes.isEmpty()) fullLine("empty") {
                EmptyState(
                    "🏠", tr("Añade tus viviendas", "Add your homes"),
                    tr(
                        "Si tienes más de una casa (o compartes recibos), al apuntar la luz, el agua, el gas o un arreglo eliges de cuál es y ves lo que cuesta cada una. Con una sola no hace falta.",
                        "If you have more than one home (or share bills), when you log electricity, water, gas or a repair you pick which one it's for and see what each costs. With just one you don't need this.",
                    ),
                    action = tr("Añadir vivienda", "Add home"), onAction = { creating = true },
                )
            }
            items(homes, key = { it.id }) { h ->
                val s = remember(h, entries, policies, prices) { Garage.homeSummary(h, entries, policies, prices, year) }
                PostcardTile(
                    itemColor(h.id), h.emoji, h.name,
                    detail = if (h.archived) tr("archivada", "archived") else null,
                    amount = formatCents(s.totalCents),
                    amountDetail = tr("este año", "this year"),
                    onClick = { onOpenHome(h.id) },
                    note = Garage.homeKinds.mapNotNull { k -> s.byKind[k]?.takeIf { it != 0L }?.let { "${k.homeLabel} ${formatCents(it)}" } }.joinToString(" · ")
                        .ifBlank { tr("Sin gastos este año", "No spending this year") },
                )
            }
            item(key = "categories") {
                Section(tr("Dónde se apuntan", "Where they're logged")) {
                    TileGroup { Garage.homeKinds.forEach { KindCategoryRow(it, hvm, title = it.homeLabel) } }
                }
            }
        }
        if (homes.isNotEmpty()) AppFab(tr("Nueva vivienda", "New home"), action = { creating = true }, modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp))
    }
    if (creating) VehicleEditor(null, onDismiss = { creating = false }, onSave = { hvm.saveVehicle(it) }, onDelete = null, home = true)
}

/** Una vivienda: lo que ha costado en el tramo, por suministro, y cada recibo o arreglo. */
@Composable
fun HomeDetailScreen(homeId: Long, vm: MainViewModel, onBack: () -> Unit, hvm: HouseholdViewModel = viewModel()) {
    val assets by hvm.vehicles.collectAsStateWithLifecycle()
    val categories by hvm.categories.collectAsStateWithLifecycle()
    val expenses by hvm.expenses.collectAsStateWithLifecycle()
    val policies by hvm.policies.collectAsStateWithLifecycle()
    val prices by hvm.prices.collectAsStateWithLifecycle()
    val home = assets.firstOrNull { it.id == homeId }
    val selection = rememberRangeSelection()
    var editing by rememberSaveable { mutableStateOf(false) }
    var adding by rememberSaveable { mutableStateOf<String?>(null) }
    var editingId by rememberSaveable { mutableStateOf<Long?>(null) }
    if (home == null) {
        ScreenGrid { fullLine("header") { ScreenHeader(tr("Vivienda", "Home"), onBack = onBack) } }
        return
    }
    val entries = remember(categories, expenses) { Garage.homeKinds.associateWith { Meters.entries(it, categories, expenses) } }
    val s = remember(home, entries, policies, prices, selection.range) { Garage.homeSummary(home, entries, policies, prices, selection.range) }
    val byId = remember(categories) { categories.associateBy { it.id } }
    // Solo lo que ya tiene categoría donde apuntarse
    val loggable = Garage.homeKinds.filter { Meters.categoriesOf(it, categories).isNotEmpty() }

    ScreenGrid {
        fullLine("header") {
            ScreenHeader(home.name, onBack = onBack) { RoundAction(AppIcons.Edit, tr("Editar vivienda", "Edit home"), { editing = true }) }
        }
        fullLine("range") { RangeSelector(selection) }
        item(key = "figures") { HomeFigures(s) }
        if (loggable.isNotEmpty()) item(key = "add") {
            Section(tr("Apuntar", "Log")) { QuickActions(loggable.map { k -> QuickAction(k.icon, k.homeLabel) { adding = k.name } }) }
        }
        item(key = "history") {
            Section(tr("Historial", "History")) {
                if (s.entries.isEmpty()) TileGroup { PlainTile { SettingText(tr("Nada en estas fechas.", "Nothing in these dates.")) } }
                else PagedTiles(s.entries) { (k, e) ->
                    val quantity = Meters.quantity(k, e.details)?.takeIf { it > 0 }?.let { formatQuantity(it, 1) + " " + Meters.unit(k) }
                    PanelEntryTile(e.expense, e.expense.categoryId?.let { byId[it] }, quantity) { editingId = e.expense.id }
                }
            }
        }
    }

    adding?.let { name ->
        PanelExpenseEditor(
            vm, expense = null,
            initialCategoryId = TrackerKind.of(name)?.let { Meters.categoriesOf(it, categories).firstOrNull()?.id },
            initialDetails = ExpenseDetails(vehicleId = home.id).encode(),
            onDismiss = { adding = null },
        )
    }
    expenses.firstOrNull { it.id == editingId }?.let { old ->
        PanelExpenseEditor(vm, expense = old, initialCategoryId = null, onDismiss = { editingId = null })
    }
    if (editing) VehicleEditor(home, onDismiss = { editing = false }, onSave = { hvm.saveVehicle(it) }, onDelete = { hvm.deleteVehicle(home); onBack() }, home = true)
}

@Composable
private fun HomeFigures(s: HomeSummary) {
    val parts = Garage.homeKinds.map { it.homeLabel to (s.byKind[it] ?: 0L) } + (tr("Seguro", "Insurance") to s.insuranceCents)
    TileGroup {
        LeadTile(itemColor(s.home.id), motifFor(s.home.emoji), tr("En total", "In total"), s.totalCents, badge = { Text(s.home.emoji, fontSize = 34.sp) })
        TileRows(parts.size, columns = 2) { i, tile -> StatTile(parts[i].first, formatCents(parts[i].second), null, tile) }
    }
}
