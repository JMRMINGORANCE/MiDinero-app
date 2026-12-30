package com.midinero.control.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.midinero.control.data.Category
import com.midinero.control.data.Frequency
import com.midinero.control.data.RecurringExpense
import com.midinero.control.data.RecurringHistory
import com.midinero.control.data.SharersState
import com.midinero.control.domain.Categorizer
import com.midinero.control.domain.CategoryNames
import com.midinero.control.domain.Lang
import com.midinero.control.domain.Recurrence
import com.midinero.control.domain.Renewals
import com.midinero.control.domain.centsToInput
import com.midinero.control.domain.formatCents
import com.midinero.control.domain.parseUserAmount
import com.midinero.control.domain.recurringTemplates
import com.midinero.control.domain.shortLabel
import com.midinero.control.domain.tr
import com.midinero.control.share.SharedWho
import com.midinero.control.ui.LocalSnackbarHostState
import com.midinero.control.ui.MainViewModel
import com.midinero.control.ui.theme.AppIcons
import com.midinero.control.ui.theme.BudgetColors
import com.midinero.control.ui.theme.app
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.launch

private val frequencyLabels get() = listOf(
    Frequency.WEEKLY to tr("Semanal", "Weekly"),
    Frequency.MONTHLY to tr("Mensual", "Monthly"),
    Frequency.QUARTERLY to tr("Trimestral", "Quarterly"),
    Frequency.YEARLY to tr("Anual", "Yearly"),
)

/** Cargos fijos: cuánto suman, los próximos y los que están en pausa. */
@Composable
fun RecurringScreen(vm: MainViewModel, onBack: (() -> Unit)? = null) {
    val recurring by vm.recurring.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val expenseCategories by vm.expenseCategories.collectAsStateWithLifecycle()
    val incomeCategories by vm.incomeCategories.collectAsStateWithLifecycle()
    val candidates by vm.subscriptionCandidates.collectAsStateWithLifecycle()
    val categoryById = remember(categories) { categories.associateBy { it.id } }
    var editingId by rememberSaveable { mutableStateOf<Long?>(null) }
    var creating by rememberSaveable { mutableStateOf(false) }
    val snackbar = LocalSnackbarHostState.current
    val scope = rememberCoroutineScope()

    val today = LocalDate.now()
    val active = recurring.filter { it.active }.sortedBy { it.nextDueEpochDay }
    val stopped = recurring.filter { !it.active }.sortedBy { it.name }
    val renewals = Renewals.upcoming(recurring)

    Box(Modifier.fillMaxSize()) {
        ScreenGrid(bottom = 96.dp) {
            fullLine("header") {
                ScreenHeader(tr("Cargos fijos", "Recurring"), subtitle = tr("Se apuntan solos el día que toca.", "They're logged automatically on the due date."), onBack = onBack)
            }
            fullLine("hint") {
                HintCard(vm, "hint_recurring", tr("Añade alquileres, suscripciones o tu nómina: se apuntan solos el día que toca.", "Add rent, subscriptions or your salary: they're logged automatically on the due date."))
            }
            item(key = "figures") { RecurringFigures(active, today) }
            if (recurring.isEmpty()) fullLine("empty") {
                EmptyState(
                    emoji = "🔁",
                    title = tr("Todavía no tienes cargos fijos", "No recurring charges yet"),
                    text = tr("Añade el alquiler, Netflix, Spotify o la cuota del coche y se apuntarán solos el día que toca.", "Add your rent, Netflix, Spotify or car payment and they'll be logged automatically on the due date."),
                )
            }
            if (candidates.isNotEmpty()) item(key = "candidates") {
                Section(
                    tr("Parecen suscripciones", "Look like subscriptions"),
                    hint = tr("Pagos que se repiten cada mes por un importe parecido", "Payments that repeat every month for a similar amount"),
                ) {
                    TileGroup {
                        candidates.take(5).forEach { c ->
                            ListTile(
                                title = c.merchant,
                                detail = tr("${formatCents(c.amountCents)}, el día ${c.dayOfMonth} · ${c.occurrences} pagos", "${formatCents(c.amountCents)}, on day ${c.dayOfMonth} · ${c.occurrences} payments"),
                                trailing = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        QuietButton(onClick = { vm.ignoreSubscription(c) }) { Text(tr("No", "No")) }
                                        TonalButton(onClick = {
                                            vm.addSubscription(c)
                                            scope.launch { snackbar.showSnackbar(tr("${c.merchant} añadido a tus cargos fijos", "${c.merchant} added to your recurring charges")) }
                                        }) { Text(tr("Añadir", "Add")) }
                                    }
                                },
                            ) { MerchantBadge(c.merchant, null) }
                        }
                    }
                }
            }
            if (active.isNotEmpty()) item(key = "active") {
                Section(tr("Próximos cargos", "Upcoming charges")) {
                    TileGroup {
                        active.forEach { r -> RecurringRow(r, r.categoryId?.let { categoryById[it] }, today, onClick = { editingId = r.id }) }
                    }
                }
            }
            if (renewals.isNotEmpty()) item(key = "renewals") {
                Section(
                    tr("Próximas renovaciones", "Upcoming renewals"),
                    hint = tr("Anuales y trimestrales de los próximos 60 días. Te avisamos una semana antes de cada anual, por si quieres darte de baja.", "Yearly and quarterly ones in the next 60 days. You get a reminder a week before each yearly one, in case you want to cancel."),
                ) {
                    TileGroup {
                        renewals.forEach { r ->
                            val due = LocalDate.ofEpochDay(r.nextDueEpochDay)
                            ListTile(
                                title = r.name,
                                detail = when (val days = ChronoUnit.DAYS.between(today, due)) {
                                    0L -> tr("Hoy", "Today")
                                    1L -> tr("Mañana", "Tomorrow")
                                    else -> tr("En $days días", "In $days days") + " · " + due.format(Lang.dateFormat("d 'de' MMMM", "d MMMM"))
                                },
                                value = formatCents(r.amountCents),
                                valueDetail = Recurrence.periodLabel(r.frequency),
                                onClick = { editingId = r.id },
                            ) { MerchantBadge(r.name, r.categoryId?.let { categoryById[it] }) }
                        }
                    }
                }
            }
            if (stopped.isNotEmpty()) item(key = "stopped") {
                Section(tr("En pausa", "Paused")) {
                    TileGroup {
                        stopped.forEach { r ->
                            RecurringRow(r, r.categoryId?.let { categoryById[it] }, today, onClick = { editingId = r.id }, onResume = { vm.setRecurringActive(r, true) })
                        }
                    }
                }
            }
        }

        AppFab(
            text = tr("Añadir", "Add"),
            action = { creating = true },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        )
    }

    val chargeWho by vm.chargeWho.collectAsStateWithLifecycle()
    editingId?.let { id -> recurring.firstOrNull { it.id == id } }?.let { r ->
        var history by remember(r.id) { mutableStateOf<RecurringHistory?>(null) }
        LaunchedEffect(r.id) { history = vm.recurringHistory(r.id) }
        fun say(text: String) = scope.launch { snackbar.showSnackbar(text) }
        RecurringDialog(
            recurring = r,
            categories = expenseCategories,
            incomeCategories = incomeCategories,
            onCreateCategory = vm::createCategory,
            history = history,
            who = chargeWho[r.id],
            onDismiss = { editingId = null },
            onSave = { charge, payer, forWhom -> vm.saveRecurring(charge, payer, forWhom); editingId = null },
            onDelete = { vm.deleteRecurring(r); editingId = null },
            onSkip = {
                vm.skipNextCharge(r)
                editingId = null
                say(tr("Se ha saltado el cargo del ${LocalDate.ofEpochDay(r.nextDueEpochDay).shortLabel()}", "Skipped the charge on ${LocalDate.ofEpochDay(r.nextDueEpochDay).shortLabel()}"))
            },
            onChargeNow = {
                vm.chargeNow(r)
                editingId = null
                say(tr("Apuntado ${r.name}: ${formatCents(r.amountCents)}", "Logged ${r.name}: ${formatCents(r.amountCents)}"))
            },
            onPause = {
                vm.setRecurringActive(r, false)
                editingId = null
                say(tr("${r.name}, en pausa", "${r.name} paused"))
            },
        )
    }
    if (creating) {
        RecurringDialog(
            recurring = null,
            categories = expenseCategories,
            incomeCategories = incomeCategories,
            onCreateCategory = vm::createCategory,
            onDismiss = { creating = false },
            onSave = { charge, payer, forWhom -> vm.saveRecurring(charge, payer, forWhom); creating = false },
        )
    }
}

/** Lo que suman al mes y al año, lo que viene en 30 días y, con ingresos fijos, lo que queda libre. */
@Composable
private fun RecurringFigures(active: List<RecurringExpense>, today: LocalDate) {
    val costs = active.filter { !it.isIncome }
    val monthly = costs.sumOf { Recurrence.monthlyEquivalentCents(it) }
    val next30 = today.plusDays(30).toEpochDay()
    val upcoming = costs.filter { it.nextDueEpochDay <= next30 }.sumOf { it.amountCents }
    val income = active.filter { it.isIncome }.sumOf { Recurrence.monthlyEquivalentCents(it) }
    TileGroup {
        HeroTile(tr("Gastos fijos al mes", "Recurring costs per month"), monthly, Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            Text(tr("${formatCents(costs.sumOf { Recurrence.yearlyCents(it) })} al año", "${formatCents(costs.sumOf { Recurrence.yearlyCents(it) })} a year"), style = MaterialTheme.typography.labelLarge)
        }
        val free = income - monthly
        if (upcoming > 0) FigureTile(tr("Próximos 30 días", "Next 30 days"), null, formatCents(upcoming))
        if (income > 0) FigureTile(
            tr("Ingresos fijos", "Recurring income"),
            if (free >= 0) tr("Te quedan ${formatCents(free)} libres al mes", "${formatCents(free)} left free per month") else tr("Faltan ${formatCents(-free)} para cubrirlos", "${formatCents(-free)} short"),
            "+${formatCents(income)}", color = BudgetColors.ok,
        )
    }
}

/** Un cargo fijo: cuándo toca y cuánto es. Con [onResume], uno en pausa que se puede reanudar. */
@Composable
private fun RecurringRow(r: RecurringExpense, category: Category?, today: LocalDate, onClick: () -> Unit, onResume: (() -> Unit)? = null) {
    val soon = r.active && r.nextDueEpochDay - today.toEpochDay() < 7
    val finished = !r.active && r.remainingCharges == 0
    ListTile(
        title = r.name,
        detail = listOfNotNull(
            when {
                r.active -> Recurrence.nextLabel(r, today)
                finished -> tr("Terminado", "Finished")
                else -> Recurrence.describe(r)
            },
            if (r.active && Recurrence.days(r.weekdays).size > 1) Recurrence.weekdaysLabel(r.weekdays) else null,
            r.remainingCharges?.takeIf { r.active }?.let { Recurrence.leftLabel(it, r.isIncome) },
            if (r.active && r.remindDayBefore) tr("con aviso", "with reminder") else null,
        ).joinToString(" · "),
        detailLines = 3,
        value = (if (r.isIncome) "+" else "") + formatCents(r.amountCents),
        valueColor = when {
            !r.active -> MaterialTheme.colorScheme.onSurfaceVariant
            r.isIncome -> BudgetColors.ok
            else -> Color.Unspecified
        },
        valueDetail = Recurrence.periodLabel(r.frequency),
        titleColor = if (r.active) Color.Unspecified else MaterialTheme.colorScheme.onSurfaceVariant,
        detailColor = if (soon) MaterialTheme.colorScheme.primary else Color.Unspecified,
        onClick = onClick,
        trailing = onResume?.takeIf { !finished }?.let { resume -> { TonalButton(onClick = resume) { Text(tr("Reanudar", "Resume")) } } },
    ) { MerchantBadge(r.name, category) }
}

@Composable
private fun RecurringDialog(
    recurring: RecurringExpense?,
    categories: List<Category>,
    incomeCategories: List<Category>,
    onCreateCategory: (Category, (Long?) -> Unit) -> Unit,
    onDismiss: () -> Unit,
    /** Con quién lo paga y para quién es, si en este perfil se llevan las cuentas. */
    onSave: (RecurringExpense, payer: String?, forWhom: String?) -> Unit,
    who: SharedWho? = null,
    history: RecurringHistory? = null,
    onDelete: (() -> Unit)? = null,
    onSkip: (() -> Unit)? = null,
    onChargeNow: (() -> Unit)? = null,
    onPause: (() -> Unit)? = null,
) {
    var isIncome by rememberSaveable { mutableStateOf(recurring?.isIncome ?: false) }
    var name by rememberSaveable { mutableStateOf(recurring?.name ?: "") }
    var amountText by rememberSaveable { mutableStateOf(recurring?.let { centsToInput(it.amountCents) } ?: "") }
    var categoryId by rememberSaveable { mutableStateOf(recurring?.categoryId) }
    var frequency by rememberSaveable { mutableStateOf(recurring?.frequency ?: Frequency.MONTHLY) }
    // Semanal en varios días (L, X, V y D…); sin ninguno, cada semana el mismo día que la fecha
    var weekdays by rememberSaveable { mutableStateOf(recurring?.weekdays ?: 0) }
    var date by rememberSaveable {
        mutableStateOf(recurring?.let { LocalDate.ofEpochDay(it.nextDueEpochDay) } ?: LocalDate.now())
    }
    var note by rememberSaveable { mutableStateOf(recurring?.note ?: "") }
    var limited by rememberSaveable { mutableStateOf(recurring?.remainingCharges != null) }
    var chargesText by rememberSaveable { mutableStateOf(recurring?.remainingCharges?.toString() ?: "") }
    // Fin por fecha («acaba el 7 de marzo») en lugar de contar las cuotas: se guarda como cargos que quedan
    var endByDate by rememberSaveable { mutableStateOf(false) }
    var endDate by rememberSaveable {
        mutableStateOf(
            recurring?.remainingCharges?.takeIf { it > 0 }?.let {
                Recurrence.lastCharge(LocalDate.ofEpochDay(recurring.nextDueEpochDay), it, recurring.frequency, recurring.dayOfMonth, recurring.weekdays)
            },
        )
    }
    var remind by rememberSaveable { mutableStateOf(recurring?.remindDayBefore ?: false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val sharers by SharersState.current.collectAsState()
    var payer by rememberSaveable { mutableStateOf(who?.payer?.id) }
    var forWhom by rememberSaveable { mutableStateOf(who?.forWhom?.id) }

    val amount = parseUserAmount(amountText)
    val tooBig = amount != null && amount > MAX_AMOUNT_CENTS
    val weekdaysUsed = if (frequency == Frequency.WEEKLY) weekdays else 0
    val chargesByDate = endDate?.let { Recurrence.chargesUntil(date, it, frequency, date.dayOfMonth, weekdaysUsed) }
    val charges = if (endByDate) chargesByDate?.takeIf { it in 1..Recurrence.MAX_CHARGES } else chargesText.toIntOrNull()?.takeIf { it in 1..999 }
    val canSave = amount != null && !tooBig && name.isNotBlank() && (!limited || charges != null)
    val today = LocalDate.now()
    // Al editar, cambiar la fecha a una pasada volvería a apuntar cargos: se avisa.
    val dateChanged = recurring != null && date.toEpochDay() != recurring.nextDueEpochDay

    EditorSheet(
        title = when {
            recurring == null && isIncome -> tr("Nuevo ingreso fijo", "New recurring income")
            recurring == null -> tr("Nuevo cargo fijo", "New recurring charge")
            isIncome -> tr("Editar ingreso fijo", "Edit recurring income")
            else -> tr("Editar cargo fijo", "Edit recurring charge")
        },
        onDismiss = onDismiss,
        primaryText = tr("Guardar", "Save"),
        primaryEnabled = canSave,
        onPrimary = {
            val base = recurring ?: RecurringExpense(name = "", amountCents = 0, dayOfMonth = 1, nextDueEpochDay = 0)
            val remaining = if (limited) charges else null
            onSave(
                base.copy(
                    name = name.trim(),
                    amountCents = amount!!,
                    categoryId = categoryId,
                    frequency = frequency,
                    dayOfMonth = date.dayOfMonth,
                    weekdays = if (frequency == Frequency.WEEKLY) weekdays else 0,
                    nextDueEpochDay = (if (frequency == Frequency.WEEKLY) Recurrence.alignToWeekdays(date, weekdays) else date).toEpochDay(),
                    note = note.trim(),
                    remainingCharges = remaining,
                    remindDayBefore = remind,
                    isIncome = isIncome,
                    active = if (remaining != null && remaining > 0) true else base.active || recurring == null,
                ),
                sharers?.takeIf { !isIncome }?.let { payer ?: it.me }, forWhom,
            )
        },
    ) {
        SegmentedTabs(
            listOf(tr("Gasto", "Expense"), tr("Ingreso", "Income")),
            selected = if (isIncome) 1 else 0,
            onSelect = { i ->
                if (isIncome != (i == 1)) {
                    isIncome = i == 1
                    categoryId = null
                }
            },
        )
        if (history != null && history.count > 0) {
            SheetNote(
                if (history.count == 1) tr("Apuntado 1 vez · ${formatCents(history.totalCents)}", "Logged once · ${formatCents(history.totalCents)}")
                else tr("Apuntado ${history.count} veces · ${formatCents(history.totalCents)} en total", "Logged ${history.count} times · ${formatCents(history.totalCents)} in total"),
            )
        }
        AmountField(
            value = amountText,
            onValueChange = { amountText = it },
            isError = (amountText.isNotEmpty() && amount == null) || tooBig,
            supportingText = if (tooBig) tr("Importe demasiado alto", "Amount too high") else null,
        )
        AppField(
            value = name,
            onValueChange = { name = it.take(80) },
            label = { Text(if (isIncome) tr("Nombre (ej. Nómina)", "Name (e.g. Salary)") else tr("Nombre (ej. Alquiler cochera)", "Name (e.g. Parking rent)")) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth(),
        )
        if (recurring == null && !isIncome) {
            // Los más habituales, para no escribirlos: se desliza y se filtra con lo que se vaya poniendo
            val query = Categorizer.normalize(name)
            val offered = recurringTemplates.filter { t -> Categorizer.normalize(t.name).let { it != query && it.contains(query) } }
            if (offered.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                offered.forEach { t ->
                    HintChip(
                        onClick = {
                            name = t.name
                            categoryId = categories.firstOrNull { CategoryNames.matches(it.name, t.categoryName) }?.id
                        },
                        label = { Text("${t.emoji} ${t.name}") },
                    )
                }
            }
        }

        FieldLabel(tr("Se repite", "Repeats"))
        SegmentedTabs(
            frequencyLabels.map { it.second },
            selected = frequencyLabels.indexOfFirst { it.first == frequency },
            onSelect = { frequency = frequencyLabels[it].first },
        )
        if (frequency == Frequency.WEEKLY) {
            Spacer(Modifier.height(8.dp))
            WeekdayTiles(weekdays) { weekdays = it }
            FieldHint(
                if (weekdays == 0) tr("Sin elegir: una vez por semana, el mismo día que la fecha de abajo.", "None picked: once a week, on the same day as the date below.")
                else tr("Se apunta cada ${Recurrence.weekdaysLabel(weekdays)}: ${Recurrence.timesPerWeek(frequency, weekdays)} veces por semana.", "Logged every ${Recurrence.weekdaysLabel(weekdays)}: ${Recurrence.timesPerWeek(frequency, weekdays)} times a week."),
            )
        }
        Spacer(Modifier.height(8.dp))
        DateField(
            if (recurring == null) tr("Primer cargo", "First charge") else tr("Próximo cargo", "Next charge"),
            date, { date = it },
        )
        val past = date < today && (recurring == null || dateChanged)
        FieldHint(
            if (past) tr("Esa fecha ya ha pasado: se apuntarán también los cargos desde ese día hasta hoy.", "That date has passed: charges from that day until today will be logged too.")
            else tr("Después se repetirá ", "Then it will repeat ") + when (frequency) {
                Frequency.WEEKLY -> if (weekdays != 0) tr("cada ${Recurrence.weekdaysLabel(weekdays)}.", "every ${Recurrence.weekdaysLabel(weekdays)}.") else tr("cada semana.", "every week.")
                Frequency.MONTHLY -> tr("el día ${date.dayOfMonth} de cada mes.", "on day ${date.dayOfMonth} of every month.")
                Frequency.QUARTERLY -> tr("cada 3 meses, el día ${date.dayOfMonth}.", "every 3 months, on day ${date.dayOfMonth}.")
                Frequency.YEARLY -> tr("cada año en la misma fecha.", "every year on the same date.")
            },
        )
        TileGroup(Modifier.padding(top = 6.dp)) {
            SheetSwitch(tr("Avisarme el día antes", "Remind me the day before"), null, remind) { remind = it }
            SheetSwitch(tr("Tiene fin (cuotas o fecha)", "Has an end (instalments or date)"), tr("Para financiaciones o pagos a plazos", "For financing or payment plans"), limited) { limited = it }
        }
        if (limited) {
            Spacer(Modifier.height(8.dp))
            SegmentedTabs(
                listOf(tr("Cargos que quedan", "Charges left"), tr("Fecha de fin", "End date")),
                selected = if (endByDate) 1 else 0,
                onSelect = { i ->
                    endByDate = i == 1
                    // Al pasar de un modo a otro se lleva lo ya puesto
                    if (endByDate && endDate == null) chargesText.toIntOrNull()?.takeIf { it > 0 }?.let { endDate = Recurrence.lastCharge(date, it, frequency, date.dayOfMonth, weekdaysUsed) }
                    if (!endByDate) chargesByDate?.takeIf { it > 0 }?.let { chargesText = it.toString() }
                },
            )
            Spacer(Modifier.height(8.dp))
            if (endByDate) {
                DateField(tr("Último cargo, como tarde", "Last charge, at the latest"), endDate, { endDate = it }, initial = endDate ?: date.plusMonths(3))
                if (endDate != null && chargesByDate == 0) FieldHint(tr("Esa fecha es anterior al primer cargo.", "That date is before the first charge."), error = true)
            } else {
                AppField(
                    value = chargesText,
                    onValueChange = { chargesText = it.filter(Char::isDigit).take(3) },
                    label = { Text(tr("Cargos que quedan", "Charges left")) },
                    singleLine = true,
                    isError = chargesText.isNotEmpty() && charges == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (charges != null) {
                val last = Recurrence.lastCharge(date, charges, frequency, date.dayOfMonth, weekdaysUsed)
                FieldHint(
                    listOfNotNull(
                        if (charges == 1) tr("Queda 1 cargo", "1 charge left") else tr("Quedan $charges cargos", "$charges charges left"),
                        tr("el último, el ${last.shortLabel()}", "the last on ${last.shortLabel()}"),
                        amount?.let { tr("total pendiente: ${formatCents(it * charges)}", "total pending: ${formatCents(it * charges)}") },
                    ).joinToString(" · "),
                )
            }
        }

        FieldLabel(tr("Categoría", "Category"))
        CategoryPicker(if (isIncome) incomeCategories else categories, categoryId, onCreate = onCreateCategory, isIncome = isIncome) { categoryId = it }
        if (categoryId == null && !isIncome) {
            FieldHint(tr("Si no eliges ninguna, MiDinero la intentará adivinar por el nombre.", "If you don't pick one, MiDinero will try to guess it from the name."))
        }
        if (!isIncome) sharers?.let { s ->
            TileGroup(Modifier.padding(top = 14.dp)) { WhoTile(s, payer ?: s.me, forWhom, charge = true) { p, w -> payer = p; forWhom = w } }
        }
        Spacer(Modifier.height(14.dp))
        AppField(
            value = note,
            onValueChange = { note = it.take(300) },
            label = { Text(tr("Nota (opcional)", "Note (optional)")) },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth(),
        )
        SheetActions(
            buildList {
                if (recurring?.active == true) {
                    if (onChargeNow != null) add(SheetAction(AppIcons.CheckCircle, tr("Apuntar ya", "Log now"), onClick = onChargeNow))
                    if (onSkip != null) add(SheetAction(AppIcons.Skip, tr("Saltar el próximo", "Skip the next one"), onClick = onSkip))
                    if (onPause != null) add(SheetAction(AppIcons.Pause, tr("Pausar", "Pause"), onClick = onPause))
                }
                if (onDelete != null) add(SheetAction(AppIcons.Delete, tr("Eliminar", "Delete"), danger = true) { confirmDelete = true })
            },
        )
    }

    if (confirmDelete && onDelete != null) {
        ConfirmDialog(
            title = tr("¿Eliminar «${recurring?.name}»?", "Delete “${recurring?.name}”?"),
            text = tr("Dejará de apuntarse. Los cargos ya apuntados se conservan en Actividad.", "It will stop being logged. Charges already logged stay in Activity."),
            onDismiss = { confirmDelete = false },
            onConfirm = onDelete,
        )
    }
}

/** Los siete días de la semana, para elegir varios. [mask] lleva un bit por día (ver [Recurrence.bit]). */
@Composable
private fun WeekdayTiles(mask: Int, onChange: (Int) -> Unit) {
    val locale = Lang.locale
    TileGrid(count = 7, columns = 7) { i, tile ->
        val day = DayOfWeek.of(i + 1)
        val bit = Recurrence.bit(day)
        val on = mask and bit != 0
        Tile(
            tile.semantics {
                selected = on
                contentDescription = day.getDisplayName(TextStyle.FULL, locale)
            },
            onClick = { onChange(if (on) mask and bit.inv() else mask or bit) },
            color = if (on) MaterialTheme.app.selected else MaterialTheme.controlSurface,
        ) {
            Box(Modifier.fillMaxWidth().height(48.dp), contentAlignment = Alignment.Center) {
                Text(
                    if (Lang.english) day.getDisplayName(TextStyle.NARROW, locale) else listOf("L", "M", "X", "J", "V", "S", "D")[i],
                    style = MaterialTheme.typography.titleSmall,
                    color = if (on) MaterialTheme.app.onSelected else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}
