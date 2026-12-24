package com.midinero.control.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.midinero.control.data.Vehicle
import com.midinero.control.domain.DateRange
import com.midinero.control.domain.ExpenseDetails
import com.midinero.control.domain.FuelFill
import com.midinero.control.domain.Garage
import com.midinero.control.domain.Lang
import com.midinero.control.domain.MeterEntry
import com.midinero.control.domain.Meters
import com.midinero.control.domain.Reminder
import com.midinero.control.domain.ReminderKind
import com.midinero.control.domain.ServiceType
import com.midinero.control.domain.TrackerKind
import com.midinero.control.domain.VehicleSummary
import com.midinero.control.domain.formatCents
import com.midinero.control.domain.formatQuantity
import com.midinero.control.domain.tr
import com.midinero.control.ui.HouseholdViewModel
import com.midinero.control.ui.MainViewModel
import com.midinero.control.ui.theme.AppIcons
import com.midinero.control.ui.theme.TileInner
import com.midinero.control.ui.theme.motifFor
import java.time.LocalDate
import kotlin.math.roundToLong

private val longDate get() = Lang.dateFormat("d MMM yyyy")

private fun kilometres(km: Long): String = formatQuantity(km.toDouble(), 0) + " km"

/** Tus coches con lo que te cuestan y lo que les toca (ITV, aceite, seguro). */
@Composable
fun VehiclesScreen(onBack: () -> Unit, onOpenVehicle: (Long) -> Unit, hvm: HouseholdViewModel = viewModel()) {
    val allAssets by hvm.vehicles.collectAsStateWithLifecycle()
    val vehicles = allAssets.filter { !it.isHome }
    val categories by hvm.categories.collectAsStateWithLifecycle()
    val expenses by hvm.expenses.collectAsStateWithLifecycle()
    val policies by hvm.policies.collectAsStateWithLifecycle()
    val prices by hvm.prices.collectAsStateWithLifecycle()
    var creating by rememberSaveable { mutableStateOf(false) }
    val today = LocalDate.now()
    val fuel = remember(categories, expenses) { Meters.entries(TrackerKind.FUEL, categories, expenses) }
    val car = remember(categories, expenses) { Meters.entries(TrackerKind.CAR, categories, expenses) }
    val reminders = remember(vehicles, car, policies) { Garage.reminders(vehicles, car, policies).filter { it.kind != ReminderKind.POLICY } }
    val due = reminders.filter { it.isActive(today) }
    val year = DateRange.year(today.year)

    Box(Modifier.fillMaxSize()) {
        ScreenGrid(bottom = 96.dp) {
            fullLine("header") { ScreenHeader(tr("Coches", "Cars"), subtitle = tr("Gastos, km, ITV y mantenimientos de cada coche", "Costs, km, MOT and servicing for each car"), onBack = onBack) }
            if (due.isNotEmpty()) fullLine("due") { TileGroup { due.forEach { DueTile(it, today, title = it.title) } } }
            if (vehicles.isEmpty()) fullLine("empty") {
                EmptyState(
                    "🚗", tr("Añade tu coche", "Add your car"),
                    tr("Después, al apuntar un repostaje o un mantenimiento, elige el coche y apunta los km. Te avisaremos de la ITV y del cambio de aceite.", "Then, when you log a refuel or a service, pick the car and add the km. We'll remind you about the MOT and the oil change."),
                    action = tr("Añadir coche", "Add car"), onAction = { creating = true },
                )
            }
            items(vehicles, key = { it.id }) { v ->
                val s = remember(v, fuel, car, policies, prices) { Garage.summary(v, fuel, car, policies, prices, year) }
                PostcardTile(
                    itemColor(v.id), v.emoji, v.name,
                    detail = listOfNotNull(v.plate.ifBlank { null }, s.lastOdometer?.let(::kilometres), if (v.archived) tr("archivado", "archived") else null).joinToString(" · ").ifBlank { null },
                    amount = formatCents(s.totalCents),
                    amountDetail = tr("este año", "this year"),
                    onClick = { onOpenVehicle(v.id) },
                    note = listOfNotNull(
                        s.fuel.litersPer100?.let { formatQuantity(it) + " l/100 km" },
                        s.centsPerKm?.let { formatCents((it * 100).roundToLong()) + tr(" cada 100 km", " per 100 km") },
                    ).joinToString(" · ").ifBlank { null },
                )
            }
            item(key = "categories") {
                Section(tr("Dónde se apuntan", "Where they're logged")) {
                    TileGroup {
                        KindCategoryRow(TrackerKind.FUEL, hvm, title = tr("Repostajes", "Refuels"))
                        KindCategoryRow(TrackerKind.CAR, hvm, title = tr("Mantenimientos, ITV, impuesto…", "Servicing, MOT, tax…"))
                    }
                }
            }
        }
        if (vehicles.isNotEmpty()) {
            AppFab(tr("Nuevo coche", "New car"), action = { creating = true }, modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp))
        }
    }
    if (creating) VehicleEditor(null, onDismiss = { creating = false }, onSave = { hvm.saveVehicle(it) }, onDelete = null)
}

/** Algo que ya toca hacer: la ITV, el aceite… */
@Composable
private fun DueTile(r: Reminder, today: LocalDate, title: String?) =
    if (title != null) NoticeTile(title, r.message(today), icon = AppIcons.Bell) else NoticeTile(r.message(today), icon = AppIcons.Bell)

/** Un coche: lo que ha costado en el tramo, sus avisos y cada repostaje y mantenimiento. */
@Composable
fun VehicleDetailScreen(vehicleId: Long, vm: MainViewModel, onBack: () -> Unit, hvm: HouseholdViewModel = viewModel()) {
    val vehicles by hvm.vehicles.collectAsStateWithLifecycle()
    val categories by hvm.categories.collectAsStateWithLifecycle()
    val expenses by hvm.expenses.collectAsStateWithLifecycle()
    val policies by hvm.policies.collectAsStateWithLifecycle()
    val prices by hvm.prices.collectAsStateWithLifecycle()
    val vehicle = vehicles.firstOrNull { it.id == vehicleId }
    val selection = rememberRangeSelection()
    var editing by rememberSaveable { mutableStateOf(false) }
    var adding by rememberSaveable { mutableStateOf<String?>(null) }
    var editingId by rememberSaveable { mutableStateOf<Long?>(null) }
    if (vehicle == null) {
        ScreenGrid { fullLine("header") { ScreenHeader(tr("Coche", "Car"), onBack = onBack) } }
        return
    }
    val fuel = remember(categories, expenses) { Meters.entries(TrackerKind.FUEL, categories, expenses) }
    val car = remember(categories, expenses) { Meters.entries(TrackerKind.CAR, categories, expenses) }
    val s = remember(vehicle, fuel, car, policies, prices, selection.range) { Garage.summary(vehicle, fuel, car, policies, prices, selection.range) }
    val byId = remember(categories) { categories.associateBy { it.id } }
    val history = remember(s) { (s.fuel.fills.map { it.entry } + s.services).sortedByDescending { it.expense.timestamp } }
    val fills = remember(s) { s.fuel.fills.associateBy { it.entry.expense.id } }
    val fuelCategory = Meters.categoriesOf(TrackerKind.FUEL, categories).firstOrNull()
    val carCategory = Meters.categoriesOf(TrackerKind.CAR, categories).firstOrNull()

    ScreenGrid {
        fullLine("header") {
            ScreenHeader(
                vehicle.name,
                subtitle = listOfNotNull(vehicle.plate.ifBlank { null }, s.lastOdometer?.let(::kilometres)).joinToString(" · ").ifBlank { null },
                onBack = onBack,
            ) { RoundAction(AppIcons.Edit, tr("Editar coche", "Edit car"), { editing = true }) }
        }
        fullLine("range") { RangeSelector(selection) }
        item(key = "figures") { VehicleFigures(s) }
        item(key = "add") {
            TileGroup {
                val actions = listOfNotNull(
                    fuelCategory?.let { QuickAction(AppIcons.GasPump, tr("Repostaje", "Refuel")) { adding = TrackerKind.FUEL.name } },
                    carCategory?.let { QuickAction(AppIcons.Wrench, tr("Mantenimiento", "Service")) { adding = TrackerKind.CAR.name } },
                )
                if (actions.isNotEmpty()) QuickActions(actions)
                if (actions.size < 2) PlainTile {
                    SettingText(tr("Elige en Coches dónde se apuntan los repostajes y los mantenimientos.", "Choose in Cars where refuels and services are logged."))
                }
            }
        }
        item(key = "reminders") { VehicleReminders(vehicle, car) { hvm.saveVehicle(vehicle.copy(itvDueEpochDay = it.toEpochDay())) } }
        item(key = "history") {
            Section(tr("Historial", "History")) {
                if (history.isEmpty()) TileGroup { PlainTile { SettingText(tr("Nada en estas fechas.", "Nothing in these dates.")) } }
                else PagedTiles(history) { e ->
                    PanelEntryTile(e.expense, e.expense.categoryId?.let { byId[it] }, historyDetail(e, fills[e.expense.id])) { editingId = e.expense.id }
                }
            }
        }
    }

    adding?.let { what ->
        PanelExpenseEditor(
            vm, expense = null,
            initialCategoryId = if (what == TrackerKind.FUEL.name) fuelCategory?.id else carCategory?.id,
            initialDetails = ExpenseDetails(vehicleId = vehicle.id).encode(),
            onDismiss = { adding = null },
        )
    }
    expenses.firstOrNull { it.id == editingId }?.let { old ->
        PanelExpenseEditor(vm, expense = old, initialCategoryId = null, onDismiss = { editingId = null })
    }
    if (editing) VehicleEditor(vehicle, onDismiss = { editing = false }, onSave = { hvm.saveVehicle(it) }, onDelete = { hvm.deleteVehicle(vehicle); onBack() })
}

@Composable
private fun VehicleFigures(s: VehicleSummary) {
    val v = s.vehicle
    TileGroup {
        LeadTile(itemColor(v.id), motifFor(v.emoji), tr("En total", "In total"), s.totalCents, badge = { Text(v.emoji, fontSize = 34.sp) }) {
            s.centsPerKm?.let { Text(formatCents((it * 100).roundToLong()) + tr(" cada 100 km", " per 100 km"), style = MaterialTheme.typography.titleSmall) }
        }
        TileRows(4, columns = 2) { i, tile ->
            when (i) {
                0 -> StatTile(tr("Combustible", "Fuel"), formatCents(s.fuel.totalCents), s.fuel.litersPer100?.let { formatQuantity(it) + " l/100 km" }, tile)
                1 -> StatTile(tr("Mantenimiento", "Servicing"), formatCents(s.servicesCents), tr("ITV, impuesto y taller", "MOT, tax and garage"), tile)
                2 -> StatTile(tr("Seguro", "Insurance"), formatCents(s.insuranceCents), tr("renovaciones del tramo", "renewals in range"), tile)
                else -> StatTile(tr("Km", "Km"), if (s.km > 0) formatQuantity(s.km, 0) else "—", s.fuel.liters.takeIf { it > 0 }?.let { formatQuantity(it, 0) + tr(" litros", " litres") }, tile)
            }
        }
    }
}

/** ITV y aceite: cuándo tocan y, si ya toca algo, el aviso arriba. */
@Composable
private fun VehicleReminders(vehicle: Vehicle, car: List<MeterEntry>, onItvDate: (LocalDate) -> Unit) {
    val today = LocalDate.now()
    val reminders = remember(vehicle, car) { Garage.reminders(listOf(vehicle), car, emptyList()) }
    val lastOil = remember(vehicle, car) { Garage.lastService(vehicle.id, ServiceType.OIL, car) }
    val itv = reminders.firstOrNull { it.kind == ReminderKind.ITV }
    val oil = reminders.firstOrNull { it.kind == ReminderKind.OIL }
    var pickingItv by rememberSaveable { mutableStateOf(false) }
    Section(tr("Avisos", "Reminders")) {
        TileGroup {
            reminders.filter { it.isActive(today) }.forEach { DueTile(it, today, title = null) }
            ListTile(
                title = tr("ITV", "MOT"),
                detail = itv?.let { tr("El ${it.dueDate.format(longDate)} · aviso ${vehicle.itvNoticeDays} días antes", "On ${it.dueDate.format(longDate)} · reminder ${vehicle.itvNoticeDays} days before") }
                    ?: tr("Apunta la fecha de la próxima ITV y te avisamos", "Add the next MOT date and we'll remind you"),
                detailLines = 2,
                onClick = { pickingItv = true },
                chevron = true,
            ) { IconBadge(AppIcons.CalendarCheck, SectionColors.cars, 44.dp) }
            ListTile(
                title = tr("Cambio de aceite", "Oil change"),
                detail = when {
                    vehicle.oilReminderMonths == null -> tr("Sin aviso (actívalo editando el coche)", "No reminder (turn it on by editing the car)")
                    lastOil == null -> tr("Apunta un mantenimiento con «Aceite y filtros» y te avisamos ${vehicle.oilReminderMonths} meses después", "Log a service with “Oil and filters” and we'll remind you ${vehicle.oilReminderMonths} months later")
                    else -> listOfNotNull(
                        tr("Último: ${lastOil.date.format(longDate)}", "Last: ${lastOil.date.format(longDate)}"),
                        lastOil.details.odometerKm?.let(::kilometres),
                        oil?.let { tr("próximo aviso el ${it.dueDate.format(longDate)}", "next reminder on ${it.dueDate.format(longDate)}") },
                    ).joinToString(" · ")
                },
                detailLines = 3,
            ) { IconBadge(AppIcons.Drop, SectionColors.fuel, 44.dp) }
        }
    }
    if (pickingItv) {
        DatePickerModal(
            initial = vehicle.itvDueEpochDay?.let { LocalDate.ofEpochDay(it) } ?: today.plusYears(1),
            onDismiss = { pickingItv = false },
            onPicked = { pickingItv = false; onItvDate(it) },
        )
    }
}

/** Los datos de un repostaje (litros, consumo) o de un mantenimiento (qué se hizo), con los km. */
private fun historyDetail(e: MeterEntry, fill: FuelFill?): String? = (
    if (fill != null) listOf(fill.liters?.let { formatQuantity(it, 2) + " l" }, fill.litersPer100?.let { formatQuantity(it) + " l/100" })
    else listOf(e.details.services.joinToString(", ") { it.label }.ifBlank { null })
    ).plus(e.details.odometerKm?.let(::kilometres)).filterNotNull().joinToString(" · ").ifBlank { null }

private val vehicleEmojis = listOf("🚗", "🚙", "🚐", "🛻", "🏍️", "🛵", "🚚", "🏎️")
private val homeEmojis = listOf("🏠", "🏡", "🏢", "🏖️", "🏘️", "🏚️", "⛰️", "🏪")

@Composable
internal fun VehicleEditor(
    vehicle: Vehicle?,
    onDismiss: () -> Unit,
    onSave: (Vehicle) -> Unit,
    onDelete: (() -> Unit)?,
    /** Vivienda en lugar de coche: sin matrícula, ITV ni aceite. */
    home: Boolean = vehicle?.isHome == true,
) {
    var name by rememberSaveable { mutableStateOf(vehicle?.name ?: "") }
    var emoji by rememberSaveable { mutableStateOf(vehicle?.emoji ?: if (home) "🏠" else "🚗") }
    var plate by rememberSaveable { mutableStateOf(vehicle?.plate ?: "") }
    var oilOn by rememberSaveable { mutableStateOf(vehicle?.oilReminderMonths != null || vehicle == null) }
    var oilMonths by rememberSaveable { mutableStateOf((vehicle?.oilReminderMonths ?: 11).toString()) }
    var itvDays by rememberSaveable { mutableStateOf((vehicle?.itvNoticeDays ?: 30).toString()) }
    var archived by rememberSaveable { mutableStateOf(vehicle?.archived ?: false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val months = oilMonths.toIntOrNull()?.takeIf { it in 1..60 }
    val days = itvDays.toIntOrNull()?.takeIf { it in 0..120 }
    val inner = RoundedCornerShape(TileInner)
    EditorSheet(
        title = when {
            home -> if (vehicle == null) tr("Nueva vivienda", "New home") else tr("Editar vivienda", "Edit home")
            else -> if (vehicle == null) tr("Nuevo coche", "New car") else tr("Editar coche", "Edit car")
        },
        onDismiss = onDismiss,
        primaryText = tr("Guardar", "Save"),
        primaryEnabled = name.isNotBlank() && (home || ((!oilOn || months != null) && days != null)),
        onPrimary = {
            onSave(
                (vehicle ?: Vehicle(name = "", kind = if (home) Vehicle.KIND_HOME else Vehicle.KIND_CAR)).copy(
                    name = name.trim(), emoji = emoji, plate = if (home) "" else plate,
                    oilReminderMonths = if (oilOn && !home) months else null, itvNoticeDays = days ?: 30, archived = archived,
                    itvDueEpochDay = if (home) null else vehicle?.itvDueEpochDay,
                )
            )
        },
    ) {
        TileGroup {
            AppField(
                value = name, onValueChange = { name = it.take(40) }, label = { Text(tr("Nombre", "Name")) },
                placeholder = { Text(if (home) tr("Ej.: Piso, Casa de la playa…", "E.g. Flat, Beach house…") else tr("Ej.: León, el de papá…", "E.g. León, Dad's car…")) },
                singleLine = true, modifier = Modifier.fillMaxWidth(), shape = inner,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
            if (!home) AppField(
                value = plate, onValueChange = { plate = it.take(12) }, label = { Text(tr("Matrícula (opcional)", "Plate (optional)")) },
                singleLine = true, modifier = Modifier.fillMaxWidth(), shape = inner,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
            )
        }
        FieldLabel(tr("Icono", "Icon"))
        EmojiTiles(if (home) homeEmojis else vehicleEmojis, emoji, vehicle?.let { itemColor(it.id) } ?: if (home) SectionColors.homes else SectionColors.cars, columns = 4) { emoji = it }
        if (!home) {
            FieldLabel(tr("Avisos", "Reminders"))
            TileGroup {
                AppField(
                    value = itvDays, onValueChange = { itvDays = it.filter(Char::isDigit).take(3) },
                    label = { Text(tr("Avisar de la ITV estos días antes", "Remind me about the MOT this many days before")) },
                    isError = days == null, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = inner,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                SheetSwitch(tr("Avisar del cambio de aceite", "Remind me about the oil change"), null, oilOn) { oilOn = it }
                if (oilOn) AppField(
                    value = oilMonths, onValueChange = { oilMonths = it.filter(Char::isDigit).take(2) },
                    label = { Text(tr("Meses después del último cambio", "Months after the last change")) },
                    isError = months == null, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = inner,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            }
        }
        if (vehicle != null) {
            Spacer(Modifier.height(14.dp))
            TileGroup {
                SheetSwitch(
                    if (home) tr("Archivada", "Archived") else tr("Archivado", "Archived"),
                    if (home) tr("Ya no la tienes: no se ofrece al apuntar", "You no longer have it: not offered when logging")
                    else tr("Ya no lo tienes: no avisa ni se ofrece al apuntar", "You no longer have it: no reminders and not offered when logging"),
                    archived,
                ) { archived = it }
            }
        }
        if (onDelete != null) SheetActions(
            listOf(SheetAction(AppIcons.Delete, if (home) tr("Eliminar vivienda", "Delete home") else tr("Eliminar coche", "Delete car"), danger = true) { confirmDelete = true }),
        )
    }
    if (confirmDelete && onDelete != null) ConfirmDialog(
        title = tr("¿Eliminar «${vehicle?.name}»?", "Delete “${vehicle?.name}”?"),
        text = if (home) tr("Sus recibos y gastos no se borran: siguen en sus categorías, sin vivienda.", "Its bills and expenses aren't deleted: they stay in their categories, with no home.")
        else tr("Sus repostajes y mantenimientos no se borran: siguen en sus categorías, sin coche.", "Its refuels and services aren't deleted: they stay in their categories, with no car."),
        onDismiss = { confirmDelete = false },
    ) { onDismiss(); onDelete() }
}
