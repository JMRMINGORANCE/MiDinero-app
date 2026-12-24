package com.midinero.control.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.midinero.control.data.Trip
import com.midinero.control.domain.TripStats
import com.midinero.control.domain.TripStatus
import com.midinero.control.domain.TripSummary
import com.midinero.control.domain.centsToInput
import com.midinero.control.domain.dateOf
import com.midinero.control.domain.formatCents
import com.midinero.control.domain.parseUserAmount
import com.midinero.control.domain.shortLabel
import com.midinero.control.domain.tr
import com.midinero.control.ui.LocalSnackbarHostState
import com.midinero.control.ui.MainViewModel
import com.midinero.control.ui.theme.AppIcons
import com.midinero.control.ui.theme.Grout
import com.midinero.control.ui.theme.HeroMoneyStyle
import com.midinero.control.ui.theme.MoneyStyle
import com.midinero.control.ui.theme.TileInner
import com.midinero.control.ui.theme.motifFor
import java.time.LocalDate
import kotlinx.coroutines.launch

/** Viajes y eventos: cada uno con su presupuesto y sus gastos, aunque abarque varios meses. */
@Composable
fun TripsScreen(vm: MainViewModel, onBack: () -> Unit, onOpenTrip: (Long) -> Unit) {
    val trips by vm.trips.collectAsStateWithLifecycle()
    val totals by vm.tripTotals.collectAsStateWithLifecycle()
    var creating by rememberSaveable { mutableStateOf(false) }
    val snackbar = LocalSnackbarHostState.current
    val scope = rememberCoroutineScope()
    val today = LocalDate.now()
    val groups = trips.groupBy { TripStats.status(it, today) }
    val finished = groups[TripStatus.FINISHED].orEmpty()

    Box(Modifier.fillMaxSize()) {
        ScreenGrid(bottom = 96.dp) {
            fullLine("header") {
                ScreenHeader(
                    tr("Viajes y eventos", "Trips and events"),
                    subtitle = tr("Unas vacaciones, una boda, la reforma de casa… con su presupuesto y sus gastos, aunque duren varios meses.", "A holiday, a wedding, a home renovation… with its own budget and expenses, even if it lasts several months."),
                    onBack = onBack,
                )
            }
            if (trips.isEmpty()) fullLine("empty") {
                EmptyState(
                    emoji = "✈️",
                    title = tr("Aún no tienes viajes ni eventos", "No trips or events yet"),
                    text = tr("Crea uno antes de irte y lo que pagues esos días se apuntará en él.", "Create one before you go and what you pay on those days will be logged in it."),
                )
            }
            listOf(TripStatus.ACTIVE to tr("En curso", "In progress"), TripStatus.UPCOMING to tr("Próximos", "Upcoming")).forEach { (status, title) ->
                val list = groups[status].orEmpty()
                if (list.isNotEmpty()) item(key = "$status") {
                    Section(title) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            list.forEach { trip -> TripTile(trip, totals[trip.id] ?: 0L) { onOpenTrip(trip.id) } }
                        }
                    }
                }
            }
            if (finished.isNotEmpty()) item(key = "finished") {
                Section(tr("Terminados", "Finished")) {
                    PagedTiles(finished) { trip ->
                        ListTile(
                            title = trip.name,
                            detail = TripStats.dateLabel(trip),
                            value = formatCents(totals[trip.id] ?: 0L),
                            valueDetail = trip.budgetCents?.takeIf { it > 0 }?.let { tr("de ${formatCents(it)}", "of ${formatCents(it)}") },
                            onClick = { onOpenTrip(trip.id) },
                        ) { EmojiBadge(trip.emoji, color = itemColor(trip.id)) }
                    }
                }
            }
        }
        AppFab(
            text = tr("Nuevo", "New"),
            action = { creating = true },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        )
    }

    if (creating) {
        TripDialog(
            trip = null,
            onDismiss = { creating = false },
            onSave = { trip, collect ->
                creating = false
                vm.saveTrip(trip, collect) { n ->
                    if (n > 0) scope.launch {
                        snackbar.showSnackbar(
                            if (n == 1) tr("1 gasto ya apuntado se ha añadido a ${trip.name}", "1 existing expense has been added to ${trip.name}")
                            else tr("$n gastos ya apuntados se han añadido a ${trip.name}", "$n existing expenses have been added to ${trip.name}"),
                        )
                    }
                }
            },
        )
    }
}

/** Un viaje como una postal: su color, su dibujo y lo gastado, que llena la tesela si tiene presupuesto. */
@Composable
private fun TripTile(trip: Trip, spentCents: Long, onClick: () -> Unit) {
    val budget = trip.budgetCents?.takeIf { it > 0 }
    FillTile(itemColor(trip.id), motifFor(trip.emoji), budget?.let { spentCents.toFloat() / it }, onClick = onClick) {
        Text(trip.emoji, fontSize = 32.sp)
        Spacer(Modifier.height(30.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(trip.name, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(TripStats.dateLabel(trip), style = MaterialTheme.typography.labelMedium)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(formatCents(spentCents), style = MaterialTheme.typography.titleLarge.merge(MoneyStyle), maxLines = 1)
                if (budget != null) Text(tr("de ${formatCents(budget)}", "of ${formatCents(budget)}"), style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

/** Detalle de un viaje: cuánto va, a qué ritmo, en qué, y sus movimientos. */
@Composable
fun TripDetailScreen(vm: MainViewModel, tripId: Long, onBack: () -> Unit) {
    val trips by vm.trips.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val expenseCategories by vm.expenseCategories.collectAsStateWithLifecycle()
    val incomeCategories by vm.incomeCategories.collectAsStateWithLifecycle()
    val merchants by vm.merchants.collectAsStateWithLifecycle()
    var editingId by rememberSaveable { mutableStateOf<Long?>(null) }
    val trip = trips.firstOrNull { it.id == tripId }
    val expenses by remember(tripId) { vm.tripExpenses(tripId) }.collectAsStateWithLifecycle(emptyList())
    var editing by rememberSaveable { mutableStateOf(false) }

    if (trip == null) {
        ScreenGrid { fullLine("header") { ScreenHeader(tr("Este viaje ya no existe", "This trip no longer exists"), onBack = onBack) } }
        return
    }
    val summary = TripStats.summarize(trip, expenses)
    val byId = categories.associateBy { it.id }

    ScreenGrid {
        fullLine("header") {
            ScreenHeader(
                trip.name,
                subtitle = TripStats.dateLabel(trip) + when (TripStats.status(trip)) {
                    TripStatus.ACTIVE -> tr(" · en curso", " · in progress")
                    TripStatus.UPCOMING -> tr(" · próximamente", " · coming up")
                    TripStatus.FINISHED -> tr(" · terminado", " · finished")
                },
                onBack = onBack,
            ) { RoundAction(AppIcons.Edit, tr("Editar viaje", "Edit trip"), { editing = true }) }
        }
        item(key = "figures") { TripFigures(trip, summary) }
        if (summary.byCategory.isNotEmpty()) item(key = "categories") {
            CategoryBreakdown(summary.byCategory, summary.totalCents, byId, title = tr("En qué se ha ido", "Where it went"))
        }
        item(key = "expenses") {
            Section(tr("Movimientos", "Transactions")) {
                if (expenses.isEmpty()) PlainTile {
                    Text(
                        if (trip.autoAssign) tr("Lo que apuntes entre esas fechas aparecerá aquí. También puedes elegir el viaje al editar un gasto.", "What you log between those dates will appear here. You can also choose the trip when editing an expense.")
                        else tr("Elige este viaje al apuntar o editar un gasto para que aparezca aquí.", "Choose this trip when logging or editing an expense for it to appear here."),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else PagedTiles(expenses) { e ->
                    MovementTile(e, e.categoryId?.let { byId[it] }, dateOf(e.timestamp).shortLabel()) { editingId = e.id }
                }
            }
        }
    }

    expenses.firstOrNull { it.id == editingId }?.let { old ->
        ExpenseEditorDialog(
            expense = old,
            categories = expenseCategories,
            incomeCategories = incomeCategories,
            merchantSuggestions = merchants,
            trips = trips,
            rateFor = vm.prefs::rateFor,
            onCreateCategory = vm::createCategory,
            onDismiss = { editingId = null },
            onSave = { d -> vm.updateExpense(old, d); editingId = null },
            onDelete = { editingId = null; vm.deleteExpense(old) },
        )
    }

    if (editing) {
        TripDialog(
            trip = trip,
            onDismiss = { editing = false },
            onSave = { t, collect -> editing = false; vm.saveTrip(t, collect) },
            onDelete = { editing = false; vm.deleteTrip(trip); onBack() },
        )
    }
}

/** Lo gastado en grande (llena la tesela si hay presupuesto), con lo que queda, y debajo el ritmo. */
@Composable
private fun TripFigures(trip: Trip, s: TripSummary) {
    val budget = trip.budgetCents?.takeIf { it > 0 }
    Column(verticalArrangement = Arrangement.spacedBy(Grout)) {
        TileGroup {
            FillTile(itemColor(trip.id), motifFor(trip.emoji), budget?.let { s.totalCents.toFloat() / it }, shape = RoundedCornerShape(TileInner)) {
                Text(trip.emoji, fontSize = 34.sp)
                Spacer(Modifier.height(24.dp))
                Text(tr("Gastado", "Spent"), style = MaterialTheme.typography.labelLarge)
                AnimatedMoney(s.totalCents, MaterialTheme.typography.displaySmall.merge(HeroMoneyStyle))
                if (budget != null) {
                    val left = s.remainingCents ?: 0L
                    Text(
                        tr("de ${formatCents(budget)}", "of ${formatCents(budget)}") + " · " +
                            if (left >= 0) tr("quedan ${formatCents(left)}", "${formatCents(left)} left") else tr("te has pasado ${formatCents(-left)}", "${formatCents(-left)} over"),
                        style = MaterialTheme.typography.titleSmall,
                    )
                }
                s.projectedCents?.let { p ->
                    Text(
                        tr("A este ritmo acabarás gastando unos ${formatCents(p)}", "At this pace you'll spend about ${formatCents(p)}") + if (budget != null && p > budget) tr(", más de lo previsto.", ", more than planned.") else ".",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
            TileRows(3, columns = 3) { i, modifier ->
                when (i) {
                    0 -> StatTile(tr("Por día", "Per day"), formatCents(s.perDayCents), null, modifier)
                    1 -> StatTile(tr("Días", "Days"), "${s.days}", null, modifier)
                    else -> StatTile(tr("Gastos", "Expenses"), "${s.count}", null, modifier)
                }
            }
        }
    }
}

private val tripEmojis = listOf("✈️", "🏖️", "🏔️", "🚗", "🎉", "💍", "🎄", "🏠", "🎓", "⚽")

/** Crear o editar un viaje: nombre, icono, fechas, presupuesto y si recoge solo los gastos. */
@Composable
private fun TripDialog(trip: Trip?, onDismiss: () -> Unit, onSave: (Trip, collectExisting: Boolean) -> Unit, onDelete: (() -> Unit)? = null) {
    var name by rememberSaveable { mutableStateOf(trip?.name ?: "") }
    var emoji by rememberSaveable { mutableStateOf(trip?.emoji ?: tripEmojis.first()) }
    var budgetText by rememberSaveable { mutableStateOf(trip?.budgetCents?.let { centsToInput(it) } ?: "") }
    var start by rememberSaveable { mutableStateOf(trip?.let { LocalDate.ofEpochDay(it.startDay) } ?: LocalDate.now()) }
    var end by rememberSaveable {
        mutableStateOf<LocalDate?>(if (trip != null) trip.endDay?.let { LocalDate.ofEpochDay(it) } else LocalDate.now().plusDays(6))
    }
    var autoAssign by rememberSaveable { mutableStateOf(trip?.autoAssign ?: true) }
    var collect by rememberSaveable { mutableStateOf(true) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val budget = if (budgetText.isBlank()) null else parseUserAmount(budgetText)
    val validDates = end.let { it == null || !it.isBefore(start) }
    val startsInPast = !start.isAfter(LocalDate.now())

    EditorSheet(
        title = if (trip == null) tr("Nuevo viaje o evento", "New trip or event") else tr("Editar ${trip.name}", "Edit ${trip.name}"),
        onDismiss = onDismiss,
        primaryText = tr("Guardar", "Save"),
        primaryEnabled = name.isNotBlank() && (budgetText.isBlank() || budget != null) && validDates,
        onPrimary = {
            val base = trip ?: Trip(name = "", startDay = 0)
            onSave(
                base.copy(
                    name = name.trim(),
                    emoji = emoji,
                    budgetCents = budget?.takeIf { it > 0 },
                    startDay = start.toEpochDay(),
                    endDay = end?.toEpochDay(),
                    autoAssign = autoAssign,
                ),
                startsInPast && collect,
            )
        },
    ) {
        AppField(
            value = name,
            onValueChange = { name = it.take(40) },
            label = { Text(tr("Nombre (ej. Verano en Lisboa)", "Name (e.g. Summer in Lisbon)")) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        EmojiTiles(tripEmojis, emoji, itemColor(trip?.id ?: 1L), columns = 5) { emoji = it }

        FieldLabel(tr("Fechas", "Dates"))
        TileGroup {
            Row(horizontalArrangement = Arrangement.spacedBy(Grout)) {
                val inner = RoundedCornerShape(TileInner)
                DateField(tr("Desde", "From"), start, { picked -> start = picked; end?.let { e -> if (e.isBefore(picked)) end = picked } }, Modifier.weight(1f), shape = inner)
                DateField(tr("Hasta", "To"), end, { end = it }, Modifier.weight(1f), placeholder = tr("Sin fin", "No end"), initial = end ?: start, onClear = { end = null }, shape = inner)
            }
        }
        if (!validDates) FieldHint(tr("La fecha de fin es anterior a la de inicio", "The end date is before the start date"), error = true)
        else FieldHint(tr("Quita la fecha de fin si aún no la sabes (una reforma, un bebé…).", "Remove the end date if you don't know it yet (a renovation, a baby…)."))

        MoneyField(budgetText, { budgetText = it }, tr("Presupuesto (opcional)", "Budget (optional)"), isError = budgetText.isNotBlank() && budget == null)
        Spacer(Modifier.height(10.dp))
        TileGroup {
            SheetSwitch(tr("Apuntar aquí lo de esas fechas", "Log those dates here"), tr("Los gastos nuevos de esos días se asignan solos a este viaje.", "New expenses on those days are assigned to this trip automatically."), autoAssign) { autoAssign = it }
            if (startsInPast) SheetSwitch(tr("Añadir también lo ya apuntado", "Also add what's already logged"), tr("Los gastos que ya tengas en esas fechas.", "The expenses you already have on those dates."), collect) { collect = it }
        }
        if (onDelete != null) SheetActions(listOf(SheetAction(AppIcons.Delete, tr("Eliminar viaje", "Delete trip"), danger = true) { confirmDelete = true }))
    }

    if (confirmDelete && onDelete != null) {
        ConfirmDialog(
            title = tr("¿Eliminar ${trip?.name}?", "Delete ${trip?.name}?"),
            text = tr("Sus gastos no se borran: siguen en su mes y su categoría, solo dejan de estar agrupados en este viaje.", "Its expenses aren't deleted: they stay in their month and category, they're just no longer grouped in this trip."),
            onDismiss = { confirmDelete = false },
            onConfirm = onDelete,
        )
    }
}
