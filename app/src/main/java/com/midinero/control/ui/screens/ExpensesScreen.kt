package com.midinero.control.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.midinero.control.data.Expense
import com.midinero.control.data.ExpenseSource
import com.midinero.control.data.Profiles
import com.midinero.control.domain.Categorizer
import com.midinero.control.domain.DateRange
import com.midinero.control.domain.Duplicates
import com.midinero.control.domain.centsToInput
import com.midinero.control.domain.dateOf
import com.midinero.control.domain.formatCents
import com.midinero.control.domain.tr
import com.midinero.control.service.AppNotifications
import com.midinero.control.ui.DebtsViewModel
import com.midinero.control.ui.LocalSnackbarHostState
import com.midinero.control.ui.MainViewModel
import com.midinero.control.ui.PaidBackViewModel
import com.midinero.control.ui.theme.AppIcons
import kotlinx.coroutines.launch

/** Filtros que pueden llegar desde otras pantallas: "uncategorized" o "category:ID". */
private fun initialCategory(initialFilter: String?): Long? =
    if (initialFilter != null && initialFilter.startsWith("category:")) {
        initialFilter.removePrefix("category:").toLongOrNull()
    } else null

@Composable
fun ExpensesScreen(
    vm: MainViewModel,
    initialFilter: String?,
    openExpenseId: Long? = null,
    openNewExpense: Boolean = false,
    onOpenMerchant: (String) -> Unit = {},
    newExpenseCategory: Long? = null,
    /** Cambia cada vez que un aviso, un widget o un acceso directo piden abrir algo de lo anterior. */
    request: Long = 0L,
    onOpenSearch: () -> Unit = {},
    debtsVm: DebtsViewModel = viewModel(),
    paidBackVm: PaidBackViewModel = viewModel(),
) {
    val month by vm.month.collectAsStateWithLifecycle()
    val monthExpenses by vm.expenses.collectAsStateWithLifecycle()
    // Un año, los últimos meses o el rango que elijas en lugar del mes
    val range by vm.activityRange.collectAsStateWithLifecycle()
    val rangeExpenses by vm.rangeExpenses.collectAsStateWithLifecycle()
    val expenses = if (range != null) rangeExpenses else monthExpenses
    // Con perfiles: a cuáles se puede pasar un movimiento desde su edición
    val appContext = LocalContext.current.applicationContext
    val profileFeatures by Profiles.features.collectAsStateWithLifecycle()
    val moveProfiles = remember(profileFeatures) {
        if (!profileFeatures.profiles) emptyList()
        else Profiles.list(appContext).filter { it.id != Profiles.current }
    }
    var pickingRange by remember { mutableStateOf(false) }
    val inPeriod = if (range != null) tr("en este periodo", "in this period") else tr("este mes", "this month")
    val categories by vm.categories.collectAsStateWithLifecycle()
    val pickerCategories by vm.expenseCategories.collectAsStateWithLifecycle()
    val incomeCategories by vm.incomeCategories.collectAsStateWithLifecycle()
    val merchants by vm.merchants.collectAsStateWithLifecycle()
    val trips by vm.trips.collectAsStateWithLifecycle()
    val paymentsLeft by vm.paymentsLeft.collectAsStateWithLifecycle()
    val authors by vm.authors.collectAsStateWithLifecycle()
    val refunded by paidBackVm.refunded.collectAsStateWithLifecycle()
    val categoryById = remember(categories) { categories.associateBy { it.id } }
    val snackbar = LocalSnackbarHostState.current
    val scope = rememberCoroutineScope()

    var filter by rememberSaveable {
        mutableStateOf(if (initialFilter == "uncategorized") ExpenseFilter.UNCATEGORIZED else ExpenseFilter.ALL)
    }
    var categoryFilter by rememberSaveable { mutableStateOf(initialCategory(initialFilter)) }
    var query by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var sort by remember { mutableStateOf(ActivitySort.entries.getOrElse(vm.prefs.activitySort) { ActivitySort.NEWEST }) }
    var editingId by rememberSaveable { mutableStateOf(openExpenseId) }
    var creating by rememberSaveable { mutableStateOf(openNewExpense) }
    var sharingId by rememberSaveable { mutableStateOf<Long?>(null) }
    // Si Actividad ya estaba abierta, al llegar una petición nueva se recupera su estado guardado: lo que se pide se pone aquí
    var attended by rememberSaveable { mutableLongStateOf(request) }
    LaunchedEffect(request) {
        if (attended == request) return@LaunchedEffect
        attended = request
        editingId = openExpenseId
        creating = openNewExpense
        if (initialFilter != null) {
            filter = if (initialFilter == "uncategorized") ExpenseFilter.UNCATEGORIZED else ExpenseFilter.ALL
            categoryFilter = initialCategory(initialFilter)
        }
    }
    val editing = editingId?.let { id -> expenses.firstOrNull { it.id == id } }
    val context = LocalContext.current
    val haptics = rememberHaptics()
    // Selección múltiple (mantener pulsado un movimiento)
    var selected by remember { mutableStateOf(emptySet<Long>()) }
    val selecting = selected.isNotEmpty()
    var bulkCategory by remember { mutableStateOf(false) }
    var bulkDelete by remember { mutableStateOf(false) }
    fun toggle(id: Long) { selected = if (id in selected) selected - id else selected + id }
    // Posibles duplicados (mismo importe con pocos minutos de diferencia)
    val prefsVersion by vm.prefs.changes.collectAsStateWithLifecycle()
    val duplicates = remember(expenses, prefsVersion) { Duplicates.find(expenses, ignored = vm.prefs.notDuplicates) }
    LaunchedEffect(openExpenseId) {
        // Abierto desde el aviso de un pago: ese aviso ya no hace falta.
        openExpenseId?.let { AppNotifications.cancelPayment(context, it) }
    }

    if (pickingRange) {
        DateRangePickerModal(
            initial = range ?: DateRange(month.atDay(1), month.atEndOfMonth()),
            onDismiss = { pickingRange = false },
            onPicked = { vm.setActivityRange(it); pickingRange = false },
        )
    }

    fun delete(expense: Expense) {
        val deleted = when {
            expense.isIncome -> tr("Ingreso eliminado", "Income deleted")
            expense.isRefund -> tr("Devolución eliminada", "Refund deleted")
            else -> tr("Gasto eliminado", "Expense deleted")
        }
        vm.deleteExpenses(listOf(expense), "$deleted: ${expense.merchant}", snackbar)
    }

    val normalizedQuery = Categorizer.normalize(query)
    // Filtrar y agrupar solo cuando cambian los datos o los filtros, no en cada recomposición.
    val visible = remember(expenses, filter, categoryFilter, normalizedQuery, duplicates) {
        expenses.filter {
            when (filter) {
                ExpenseFilter.ALL -> true
                ExpenseFilter.EXPENSES -> !it.isIncome && !it.isRefund
                ExpenseFilter.REFUNDS -> it.isRefund
                ExpenseFilter.UNCATEGORIZED -> it.isUncategorized
                ExpenseFilter.INCOME -> it.isIncome
                ExpenseFilter.GOOGLE_PAY -> it.source == ExpenseSource.GOOGLE_PAY
                ExpenseFilter.RECURRING -> it.source == ExpenseSource.RECURRING
                ExpenseFilter.IMPORTED -> it.source == ExpenseSource.IMPORTED
                ExpenseFilter.MANUAL -> it.source == ExpenseSource.MANUAL
                ExpenseFilter.RECEIPT -> it.receipt != null
                ExpenseFilter.DUPLICATES -> it.id in duplicates
            }
        }.filter { categoryFilter == null || it.categoryId == categoryFilter }
            .filter { e ->
                normalizedQuery.isEmpty() ||
                    Categorizer.normalize(e.merchant).contains(normalizedQuery) ||
                    Categorizer.normalize(e.note).contains(normalizedQuery) ||
                    centsToInput(e.amountCents).startsWith(query.trim().replace('.', ','))
            }
    }
    val filtered = filter != ExpenseFilter.ALL || categoryFilter != null || normalizedQuery.isNotEmpty()
    val sorted = remember(visible, sort) { sortActivity(visible, sort) }
    val byDay = remember(sorted) { sorted.groupBy { dateOf(it.timestamp) } }
    val selectedCategory = categoryFilter?.let { categoryById[it] }


    // Las filas de una lista de movimientos, con su comportamiento de siempre: tocar, mantener pulsado y deslizar
    @Composable
    fun Row(expense: Expense, index: Int, count: Int, showDate: Boolean) = SwipeableExpenseRow(
        expense = expense,
        category = expense.categoryId?.let { categoryById[it] },
        showDate = showDate,
        onClick = { if (selecting) toggle(expense.id) else editingId = expense.id },
        onLongClick = { haptics.longPress(); toggle(expense.id) },
        onDelete = { delete(expense) },
        index = index,
        count = count,
        selected = expense.id in selected,
        duplicate = expense.id in duplicates,
        paymentsLeft = paymentsLeft[expense.id],
        author = authors[expense.id],
        refundedCents = refunded[expense.id] ?: 0,
    )

    val controls: @Composable (wide: Boolean) -> Unit = { wide ->
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (selecting) {
                SelectionBar(
                    count = selected.size,
                    onClose = { selected = emptySet() },
                    onSelectAll = { selected = visible.map { it.id }.toSet() },
                    onCategory = { bulkCategory = true },
                    onDelete = { bulkDelete = true },
                )
            } else ScreenHeader(tr("Actividad", "Activity")) {
                SortAction(sort) { sort = it; vm.prefs.activitySort = it.ordinal }
                RoundAction(if (searching) AppIcons.Close else AppIcons.Search, tr("Buscar", "Search"), {
                    searching = !searching
                    if (!searching) query = ""
                })
            }
            AnimatedVisibility(visible = searching) {
                AppField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(tr("Buscar comercio, nota o importe", "Search merchant, note or amount")) },
                    leadingIcon = { Icon(AppIcons.Search, null, Modifier.size(21.dp)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            PeriodBar(month, range, vm::previousMonth, vm::nextMonth, vm::setActivityRange, onPickRange = { pickingRange = true })
            ActivityTotals(expenses, inPeriod)
            ActivityFilters(
                filter, { filter = it }, selectedCategory, { categoryFilter = it }, categories,
                available = ExpenseFilter.entries.filter { f ->
                    when (f) {
                        ExpenseFilter.RECEIPT -> filter == f || expenses.any { it.receipt != null }
                        ExpenseFilter.DUPLICATES -> filter == f || duplicates.isNotEmpty()
                        ExpenseFilter.REFUNDS -> filter == f || expenses.any { it.isRefund }
                        else -> true
                    }
                },
                counts = mapOf(
                    ExpenseFilter.UNCATEGORIZED to expenses.count { it.isUncategorized },
                    ExpenseFilter.DUPLICATES to duplicates.size,
                ),
                wrap = wide,
            )
            if (filtered && visible.isNotEmpty()) {
                Text(
                    "${visible.size} ${if (visible.size == 1) tr("movimiento", "transaction") else tr("movimientos", "transactions")} · " + signedTotals(visible),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
        }
    }

    fun LazyListScope.transactions() {
        if (duplicates.isNotEmpty() && filter != ExpenseFilter.DUPLICATES && !selecting) {
            item(key = "duplicates") {
                InfoCard(
                    title = if (duplicates.size == 2) tr("2 movimientos parecen el mismo pago", "2 transactions look like the same payment")
                    else tr("${duplicates.size} movimientos parecen pagos repetidos", "${duplicates.size} transactions look like repeated payments"),
                    text = tr("Mismo importe con pocos minutos de diferencia: a veces Google Wallet y el banco avisan del mismo pago.", "Same amount a few minutes apart: sometimes Google Wallet and your bank both report the same payment."),
                    button = tr("Revisar", "Review"),
                    onClick = { filter = ExpenseFilter.DUPLICATES },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    secondary = tr("No lo son", "They're not") to { vm.markNotDuplicates(duplicates) },
                    icon = AppIcons.Copy,
                    color = SectionColors.limits,
                )
            }
        }
        if (visible.isNotEmpty()) {
            item(key = "hint") {
                HintCard(vm, "hint_expenses", tr("Toca un movimiento para editarlo; desliza a la izquierda para borrarlo.", "Tap a transaction to edit it; swipe left to delete it."), Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            }
        } else {
            item(key = "empty") {
                when {
                    normalizedQuery.isNotEmpty() -> EmptyState(
                        "🔎",
                        tr("Nada coincide con «${query.trim()}» $inPeriod.", "Nothing matches “${query.trim()}” $inPeriod."),
                        tr("Prueba con otra palabra o busca en todos los meses.", "Try another word or search all months."),
                        action = tr("Buscar en todos los meses", "Search all months"),
                        onAction = {
                            vm.setSearch(query)
                            onOpenSearch()
                        },
                    )
                    filter == ExpenseFilter.UNCATEGORIZED -> EmptyState(
                        "👌",
                        tr("Todo categorizado", "Everything categorised"),
                        tr("No te queda ningún gasto sin categoría $inPeriod.", "You have no uncategorised expenses $inPeriod."),
                    )
                    filtered -> EmptyState(
                        "🧐",
                        tr("No hay movimientos con estos filtros.", "No transactions with these filters."),
                        tr("Quita algún filtro para ver más.", "Remove a filter to see more."),
                    )
                    else -> EmptyState(
                        "🌱",
                        if (range != null) tr("No hay movimientos en este periodo", "No transactions in this period") else tr("Aún no hay movimientos este mes", "No transactions this month yet"),
                        tr("Añade uno con el botón o paga con Google Pay y aparecerá aquí solo.", "Add one with the button or pay with Google Pay and it will show up here by itself."),
                        action = tr("Añadir gasto", "Add expense"),
                        onAction = { creating = true },
                    )
                }
            }
        }
        if (!sort.byDate) {
            item(key = "top") { Spacer(Modifier.height(10.dp)) }
            itemsIndexed(sorted, key = { _, e -> e.id }) { i, expense -> Row(expense, i, sorted.size, showDate = true) }
        } else {
            byDay.forEach { (day, list) ->
                item(key = "h$day", contentType = "day") { DayHeader(day, list) }
                itemsIndexed(list, key = { _, e -> e.id }, contentType = { _, _ -> "expense" }) { i, expense -> Row(expense, i, list.size, showDate = false) }
            }
        }
    }

    val listState = rememberLazyListState()
    ScrollToTopOnReselect("expenses", listState)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val panel = maxWidth * 0.42f
        if (maxWidth >= 680.dp) {
            // Pantalla ancha: los controles se quedan a la izquierda y la lista corre a la derecha
            Row {
                Column(Modifier.width(panel).fillMaxHeight().verticalScroll(rememberScrollState()).padding(start = 16.dp, bottom = 24.dp)) { controls(true) }
                LazyColumn(Modifier.weight(1f), state = listState, contentPadding = screenPadding(sides = 0.dp)) { transactions() }
            }
        } else {
            LazyColumn(state = listState, contentPadding = screenPadding(sides = 0.dp)) {
                item(key = "controls") { Box(Modifier.padding(horizontal = 16.dp)) { controls(false) } }
                transactions()
            }
        }
    }

    if (bulkCategory) {
        var chosen by remember { mutableStateOf<Long?>(null) }
        EditorSheet(
            title = if (selected.size == 1) tr("Categoría de 1 movimiento", "Category for 1 transaction") else tr("Categoría de ${selected.size} movimientos", "Category for ${selected.size} transactions"),
            onDismiss = { bulkCategory = false },
            primaryText = tr("Aplicar", "Apply"),
            primaryEnabled = chosen != null,
            onPrimary = {
                chosen?.let { vm.setCategory(selected.toList(), it) }
                haptics.confirm()
                selected = emptySet()
            },
        ) {
            CategoryPicker(pickerCategories, chosen, onCreate = vm::createCategory) { chosen = it }
            Spacer(Modifier.height(8.dp))
        }
    }
    if (bulkDelete) {
        val toDelete = expenses.filter { it.id in selected }
        AppDialog(
            onDismissRequest = { bulkDelete = false },
            title = { Text(if (toDelete.size == 1) tr("¿Borrar 1 movimiento?", "Delete 1 transaction?") else tr("¿Borrar ${toDelete.size} movimientos?", "Delete ${toDelete.size} transactions?")) },
            text = { Text(tr("Suman ${formatCents(toDelete.sumOf { it.amountCents })}. Podrás deshacerlo justo después.", "They add up to ${formatCents(toDelete.sumOf { it.amountCents })}. You can undo it right after.")) },
            confirmButton = {
                QuietButton(onClick = {
                    bulkDelete = false
                    selected = emptySet()
                    haptics.reject()
                    vm.deleteExpenses(toDelete, tr("${toDelete.size} movimientos eliminados", "${toDelete.size} transactions deleted"), snackbar)
                }) { Text(tr("Borrar", "Delete"), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { QuietButton(onClick = { bulkDelete = false }) { Text(tr("Cancelar", "Cancel")) } },
        )
    }
    BackHandler(enabled = selecting) { selected = emptySet() }

    editing?.let { old ->
        ExpenseEditorDialog(
            expense = old,
            paymentsLeft = paymentsLeft[old.id],
            author = authors[old.id],
            categories = pickerCategories,
            incomeCategories = incomeCategories,
            merchantSuggestions = merchants,
            onDismiss = { editingId = null },
            rateFor = vm.prefs::rateFor,
            onCreateCategory = vm::createCategory,
            trips = trips,
            onSave = { d ->
                vm.updateExpense(old, d)
                editingId = null
            },
            onDelete = {
                editingId = null
                delete(old)
            },
            onShare = {
                editingId = null
                sharingId = old.id
            },
            moveProfiles = moveProfiles,
            onMoveToProfile = { target ->
                editingId = null
                vm.moveToProfile(old, target) { ok ->
                    scope.launch {
                        snackbar.showSnackbar(
                            if (ok) tr("Movido a ${target.emoji} ${target.name}", "Moved to ${target.emoji} ${target.name}")
                            else tr("No se ha podido mover", "Couldn't move it")
                        )
                    }
                }
            },
            onOpenHistory = {
                editingId = null
                onOpenMerchant(Categorizer.merchantKey(old.merchant))
            },
            onDuplicate = {
                editingId = null
                vm.duplicateExpense(old)
                scope.launch { snackbar.showSnackbar(tr("Gasto duplicado con fecha de hoy", "Expense duplicated with today's date")) }
            },
        )
    }

    sharingId?.let { id ->
        expenses.firstOrNull { it.id == id }?.let { e ->
            ShareExpenseDialog(
                totalCents = e.amountCents - (refunded[e.id] ?: 0),
                onDismiss = { sharingId = null },
                onShare = { people ->
                    debtsVm.shareExpense(e, people)
                    sharingId = null
                    scope.launch { snackbar.showSnackbar(tr("Compartido: queda tu parte y lo que te deben está en Cuentas con amigos", "Shared: your part stays here and what you're owed is in Split with friends")) }
                },
            )
        }
    }

    if (creating) {
        ExpenseEditorDialog(
            expense = null,
            categories = pickerCategories,
            incomeCategories = incomeCategories,
            merchantSuggestions = merchants,
            onDismiss = { creating = false },
            rateFor = vm.prefs::rateFor,
            onCreateCategory = vm::createCategory,
            trips = trips,
            onSave = { d ->
                vm.addExpense(d)
                creating = false
            },
            defaultDate = defaultDateFor(month),
            initialCategoryId = newExpenseCategory,
        )
    }
}
