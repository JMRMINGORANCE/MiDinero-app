package com.midinero.control.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.midinero.control.domain.ExpenseDetails
import com.midinero.control.domain.FuelFill
import com.midinero.control.domain.FuelSummary
import com.midinero.control.domain.Garage
import com.midinero.control.domain.MeterEntry
import com.midinero.control.domain.MeterMonth
import com.midinero.control.domain.Meters
import com.midinero.control.domain.TrackerKind
import com.midinero.control.domain.formatCents
import com.midinero.control.domain.formatQuantity
import com.midinero.control.domain.formatUnitPrice
import com.midinero.control.domain.longName
import com.midinero.control.domain.percentLabel
import com.midinero.control.domain.shortMoney
import com.midinero.control.domain.shortName
import com.midinero.control.domain.tr
import com.midinero.control.ui.HouseholdViewModel
import com.midinero.control.ui.MainViewModel
import com.midinero.control.ui.theme.AppIcons
import com.midinero.control.ui.theme.motifFor
import java.time.YearMonth
import kotlin.math.roundToLong

/** Panel de combustible, luz, gas o agua: lo gastado, el consumo, el precio por unidad y cada recibo. */
@Composable
fun MeterScreen(kind: TrackerKind, vm: MainViewModel, onBack: () -> Unit, hvm: HouseholdViewModel = viewModel()) {
    val categories by hvm.categories.collectAsStateWithLifecycle()
    val expenses by hvm.expenses.collectAsStateWithLifecycle()
    val vehicles by hvm.vehicles.collectAsStateWithLifecycle()
    val selection = rememberRangeSelection()
    var assetId by rememberSaveable { mutableStateOf<Long?>(null) }
    var editingId by rememberSaveable { mutableStateOf<Long?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }

    val all = remember(kind, categories, expenses) { Meters.entries(kind, categories, expenses) }
    val range = selection.range
    // El combustible se filtra por coche; la luz, el agua y el gas, por vivienda
    val assets = vehicles.filter { (it.isHome == (kind != TrackerKind.FUEL)) && (!it.archived || it.id == assetId) }
    val entries = remember(all, range, assetId) { Garage.forAsset(Meters.inRange(all, range), assetId) }
    val byId = remember(categories) { categories.associateBy { it.id } }
    val kindCategories = remember(categories) { Meters.categoriesOf(kind, categories) }
    val fuel = remember(entries, kind) { if (kind == TrackerKind.FUEL) Meters.fuel(entries) else null }
    val months = remember(entries) { Meters.monthly(entries) }
    // El gráfico enseña los meses del tramo (como mucho los 12 últimos con datos si es «Todo»)
    val chartMonths: List<YearMonth> = remember(range, months) {
        range?.months()?.filter { !it.isAfter(YearMonth.now()) } ?: months.map { it.month }.takeLast(12)
    }
    val fills = remember(fuel) { fuel?.fills?.associateBy { it.entry.expense.id }.orEmpty() }

    Box(Modifier.fillMaxSize()) {
        ScreenGrid(bottom = 96.dp) {
            fullLine("header") { ScreenHeader(kind.label, subtitle = subtitleFor(kind), onBack = onBack) }
            if (kindCategories.isEmpty()) {
                fullLine("setup") { KindCategorySetup(kind, hvm) }
                return@ScreenGrid
            }
            fullLine("range") { RangeSelector(selection) }
            if (assets.size >= 2) fullLine("assets") { AssetFilter(assets, assetId, { assetId = it }) }
            item(key = "figures") { MeterFigures(kind, entries, months, fuel) }
            if (chartMonths.isNotEmpty() && entries.isNotEmpty()) item(key = "chart") {
                Section(tr("Mes a mes", "Month by month")) { MeterChart(kind, chartMonths, months, fuel) }
            }
            if (kind == TrackerKind.ELECTRICITY && months.any { it.kwhConsumed > 0 }) item(key = "split") { ElectricitySplit(months) }
            item(key = "entries") {
                Section(if (kind == TrackerKind.FUEL) tr("Repostajes", "Refuels") else tr("Recibos", "Bills")) {
                    if (entries.isEmpty()) TileGroup {
                        PlainTile {
                            SettingText(tr("Aún no hay nada en estas fechas. Apunta uno con el botón de abajo o desde el editor de gastos eligiendo su categoría.", "Nothing in these dates yet. Add one with the button below or from the expense editor by choosing its category."))
                        }
                    } else PagedTiles(entries.reversed()) { e ->
                        PanelEntryTile(e.expense, e.expense.categoryId?.let { byId[it] }, entryDetail(kind, e.details, fills[e.expense.id], e.cents)) { editingId = e.expense.id }
                    }
                }
            }
            item(key = "category") { TileGroup { KindCategoryRow(kind, hvm) } }
        }
        if (kindCategories.isNotEmpty()) {
            AppFab(
                text = if (kind == TrackerKind.FUEL) tr("Añadir repostaje", "Add refuel") else tr("Añadir recibo", "Add bill"),
                action = { adding = true },
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
            )
        }
    }

    if (adding) PanelExpenseEditor(
        vm, initialCategoryId = kindCategories.firstOrNull()?.id,
        initialDetails = assetId?.let { ExpenseDetails(vehicleId = it).encode() },
        onDismiss = { adding = false },
    )
    expenses.firstOrNull { it.id == editingId }?.let { old ->
        MovementSheet(vm, old, onDismiss = { editingId = null })
    }
}

private fun subtitleFor(kind: TrackerKind): String = when (kind) {
    TrackerKind.FUEL -> tr("Lo que gastas, el precio del litro y lo que consume el coche", "What you spend, the price per litre and what the car uses")
    TrackerKind.ELECTRICITY -> tr("Recibos, kWh por tramos y excedentes de tus placas", "Bills, kWh by period and what your panels export")
    TrackerKind.GAS -> tr("Recibos y kWh de cada mes", "Bills and kWh each month")
    else -> tr("Recibos y m³ de cada mes", "Bills and m³ each month")
}

/** Lo gastado y, debajo, el consumo y los precios que se puedan calcular. */
@Composable
private fun MeterFigures(kind: TrackerKind, entries: List<MeterEntry>, months: List<MeterMonth>, fuel: FuelSummary?) {
    val total = entries.sumOf { it.cents }
    val unit = Meters.unit(kind)
    /** Título, cifra y detalle de cada tesela. */
    val tiles = mutableListOf<Triple<String, String, String?>>()
    if (fuel != null) {
        tiles += Triple(tr("Litros", "Litres"), if (fuel.liters > 0) formatQuantity(fuel.liters) + " l" else "—", fuel.pricePerLiter?.let { formatUnitPrice(it) + tr(" el litro", " per litre") })
        tiles += Triple(tr("Cada 100 km", "Per 100 km"), fuel.costPer100?.let { formatCents(it.roundToLong()) } ?: "—", fuel.litersPer100?.let { formatQuantity(it) + tr(" litros", " litres") })
    } else {
        val quantity = entries.sumOf { Meters.quantity(kind, it.details) ?: 0.0 }
        tiles += Triple(tr("Consumo", "Usage"), if (quantity > 0) formatQuantity(quantity, 0) + " $unit" else "—", Meters.unitPrice(kind, entries)?.let { formatUnitPrice(it, 4) + " / $unit" })
        val exported = if (kind == TrackerKind.ELECTRICITY) entries.sumOf { it.details.kwhExported ?: 0.0 } else 0.0
        if (exported > 0) tiles += Triple(tr("Excedentes", "Exported"), formatQuantity(exported, 0) + " kWh", tr("vertidos a la red", "sent to the grid"))
        else if (months.isNotEmpty()) tiles += Triple(tr("Al mes", "Per month"), formatCents(total / months.size), tr("de media", "on average"))
    }
    TileGroup {
        LeadTile(
            kind.color, motifFor(kind.emoji), tr("Gastado", "Spent"), total,
            badge = { Icon(kind.icon, contentDescription = null, modifier = Modifier.size(32.dp)) },
        ) {
            Text(
                listOfNotNull(
                    countLabel(kind, entries.size),
                    fuel?.km?.takeIf { it > 0 }?.let { formatQuantity(it, 0) + " km" },
                ).joinToString(" · "),
                style = MaterialTheme.typography.titleSmall,
            )
        }
        TileRows(tiles.size, columns = 2) { i, tile -> StatTile(tiles[i].first, tiles[i].second, tiles[i].third, tile) }
        fuel?.let { Meters.consumptionAlert(it.fills) }?.let { over ->
            NoticeTile(
                tr("El último repostaje gastó un ${formatQuantity(over * 100, 0)} % más", "The last refuel used ${formatQuantity(over * 100, 0)}% more"),
                tr("Si se repite, puede ser buen momento para un limpiainyectores o una revisión (presión de ruedas, filtros…).", "If it happens again, it may be time for an injector cleaner or a check-up (tyre pressure, filters…)."),
            )
        }
    }
}

private fun countLabel(kind: TrackerKind, n: Int): String = when {
    kind == TrackerKind.FUEL -> if (n == 1) tr("1 repostaje", "1 refuel") else tr("$n repostajes", "$n refuels")
    else -> if (n == 1) tr("1 recibo", "1 bill") else tr("$n recibos", "$n bills")
}

/** Línea de datos de cada recibo o repostaje. */
private fun entryDetail(kind: TrackerKind, d: ExpenseDetails, fill: FuelFill?, cents: Long): String? {
    val parts = mutableListOf<String>()
    when (kind) {
        TrackerKind.FUEL -> {
            fill?.liters?.let { parts += formatQuantity(it, 2) + " l" }
            fill?.pricePerLiter?.let { parts += formatUnitPrice(it) + "/l" }
            fill?.litersPer100?.let { parts += formatQuantity(it) + " l/100" }
            fill?.km?.let { parts += formatQuantity(it, 0) + " km" }
        }
        TrackerKind.ELECTRICITY -> {
            d.kwhConsumed?.let { total ->
                parts += formatQuantity(total, 0) + " kWh"
                if (total > 0) parts += formatUnitPrice(cents / total, 4) + "/kWh"
            }
            d.kwhExported?.takeIf { it > 0 }?.let { parts += tr("vertidos ", "exported ") + formatQuantity(it, 0) + " kWh" }
        }
        TrackerKind.GAS, TrackerKind.WATER -> Meters.quantity(kind, d)?.let { q ->
            val unit = Meters.unit(kind)
            parts += formatQuantity(q, 1) + " $unit"
            if (q > 0) parts += formatUnitPrice(cents / q, 4) + "/$unit"
        }
        TrackerKind.CAR, TrackerKind.HOME -> Unit
    }
    return parts.joinToString(" · ").ifBlank { null }
}

/** Mes a mes: el importe, la cantidad o, con el combustible, lo que gasta el coche. */
@Composable
private fun MeterChart(kind: TrackerKind, chartMonths: List<YearMonth>, months: List<MeterMonth>, fuel: FuelSummary?) {
    var mode by rememberSaveable { mutableIntStateOf(0) }
    val byMonth = months.associateBy { it.month }
    val unit = if (kind == TrackerKind.FUEL) "l" else Meters.unit(kind)
    val fillsByMonth = fuel?.fills?.groupBy { YearMonth.from(it.entry.date) }.orEmpty()
    // Valores como enteros para el gráfico: céntimos, o la cantidad ×100
    val values: List<Long> = chartMonths.map { m ->
        when (mode) {
            0 -> byMonth[m]?.cents ?: 0L
            1 -> if (kind == TrackerKind.FUEL) ((fillsByMonth[m]?.sumOf { it.liters ?: 0.0 } ?: 0.0) * 100).roundToLong()
                else ((byMonth[m]?.let { Meters.quantity(kind, it) } ?: 0.0) * 100).roundToLong()
            else -> {
                val list = fillsByMonth[m].orEmpty().filter { it.liters != null && it.km != null }
                val km = list.sumOf { it.km!! }
                if (km > 0) (list.sumOf { it.liters!! } / km * 100 * 100).roundToLong() else 0L
            }
        }
    }
    // Mientras no se toque ninguna, la del último mes con datos
    var picked by rememberSaveable(chartMonths.firstOrNull().toString(), chartMonths.size) { mutableStateOf<Int?>(null) }
    ChartCard {
        SegmentedTabs(
            listOfNotNull(tr("Importe", "Amount"), if (kind == TrackerKind.FUEL) tr("Litros", "Litres") else unit, "l/100 km".takeIf { kind == TrackerKind.FUEL }),
            mode, { mode = it },
        )
        Spacer(Modifier.height(12.dp))
        BarChart(
            values = values,
            labels = chartMonths.map { it.shortName().take(3) },
            selected = picked ?: values.indexOfLast { it > 0 }.takeIf { it >= 0 },
            valueLabel = { v ->
                when {
                    mode == 0 -> formatCents(v)
                    mode == 1 -> formatQuantity(v / 100.0, 1) + " $unit"
                    v > 0 -> formatQuantity(v / 100.0) + " l/100 km"
                    else -> tr("Sin km", "No km")
                }
            },
            onSelect = { picked = it },
            names = chartMonths.map { it.longName() },
            color = kind.color,
            unitLabel = { v ->
                when (mode) {
                    0 -> shortMoney(v)
                    1 -> formatQuantity(v / 100.0) + " $unit"
                    else -> formatQuantity(v / 100.0) + " l/100 km"
                }
            },
        )
    }
}

/** Reparto de la luz por tramos y el resumen para comparar tarifas. */
@Composable
private fun ElectricitySplit(months: List<MeterMonth>) {
    val context = LocalContext.current
    val parts: List<Triple<String, Double, Color>> = listOf(
        Triple(tr("Punta", "Peak"), months.sumOf { it.kwhPeak }, SectionColors.peak),
        Triple(tr("Llano", "Flat"), months.sumOf { it.kwhFlat }, SectionColors.flat),
        Triple(tr("Valle", "Off-peak"), months.sumOf { it.kwhValley }, SectionColors.valley),
    )
    val total = parts.sumOf { it.second }
    Section(tr("Reparto por tramos", "Split by period")) {
        TileGroup {
            PlainTile { ShareBar(parts.map { (name, kwh, color) -> ShareSegment(name, (kwh * 10).roundToLong(), color) }) }
            parts.forEach { (name, kwh, color) ->
                ListTile(
                    title = name,
                    detail = null,
                    value = formatQuantity(kwh, 0) + " kWh",
                    valueDetail = if (total > 0) percentLabel(formatQuantity(kwh / total * 100, 0)) else null,
                ) { ShareSwatch(color) }
            }
            PlainTile {
                SettingText(
                    tr(
                        "Con estos datos y los precios de tu contrato (potencia, kWh y lo que te pagan por los excedentes) puedes comprobar en un comparador si hay una tarifa mejor.",
                        "With these figures and your contract prices (power, kWh and what you're paid for exports) you can check a comparison site for a better tariff.",
                    ),
                )
            }
            ActionRow(tr("Copiar resumen", "Copy summary"), icon = AppIcons.Copy) { copySummary(context, Meters.electricitySummary(months)) }
            ActionRow(tr("Abrir luzfija.es", "Open luzfija.es"), icon = AppIcons.ArrowUpRight) { openTariffs(context) }
        }
    }
}

private fun copySummary(context: Context, text: String) {
    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("MiDinero", text))
    Toast.makeText(context, tr("Resumen copiado", "Summary copied"), Toast.LENGTH_SHORT).show()
}

private fun openTariffs(context: Context) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, "https://www.luzfija.es".toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .onFailure { Toast.makeText(context, tr("No hay navegador para abrirlo", "No browser to open it"), Toast.LENGTH_SHORT).show() }
}
