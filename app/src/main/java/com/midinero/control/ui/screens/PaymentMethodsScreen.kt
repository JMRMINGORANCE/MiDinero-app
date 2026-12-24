package com.midinero.control.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.midinero.control.data.Account
import com.midinero.control.data.Expense
import com.midinero.control.domain.MethodTotal
import com.midinero.control.domain.PaymentApps
import com.midinero.control.domain.PaymentMethods
import com.midinero.control.domain.dateOf
import com.midinero.control.domain.formatCents
import com.midinero.control.domain.shortLabel
import com.midinero.control.domain.signedAmount
import com.midinero.control.domain.tr
import com.midinero.control.ui.ExtrasViewModel
import com.midinero.control.ui.theme.AppIcons
import com.midinero.control.ui.theme.HeroMoneyStyle
import com.midinero.control.ui.theme.NoCategory

private fun countLabel(n: Int): String = if (n == 1) tr("1 gasto", "1 expense") else tr("$n gastos", "$n expenses")

/** Métodos de pago con lo gastado con cada uno en el mes. */
@Composable
fun PaymentMethodsScreen(onBack: () -> Unit, vm: ExtrasViewModel = viewModel()) {
    val methods by vm.methods.collectAsStateWithLifecycle()
    val month by vm.month.collectAsStateWithLifecycle()
    val expenses by vm.monthExpenses.collectAsStateWithLifecycle()
    val prefsVersion by vm.prefs.changes.collectAsStateWithLifecycle()
    val defaultId = remember(prefsVersion) { vm.prefs.defaultPaymentMethod }
    val byApp = remember(prefsVersion) { vm.prefs.paymentMethodApps }
    var editingId by rememberSaveable { mutableStateOf<Long?>(null) }
    var creating by rememberSaveable { mutableStateOf(false) }
    val totals = remember(expenses) { PaymentMethods.totals(expenses).associateBy { it.methodId } }

    Box(Modifier.fillMaxSize()) {
        ScreenGrid(bottom = 96.dp) {
            fullLine("header") { ScreenHeader(tr("Métodos de pago", "Payment methods"), subtitle = tr("Con qué pagas cada gasto", "What you pay each expense with"), onBack = onBack) }
            if (methods.isEmpty()) {
                fullLine("empty") {
                    EmptyState(
                        "💳", tr("Crea tus métodos de pago", "Create your payment methods"),
                        tr("Por ejemplo «Crédito BBVA», «Débito Santander», «Efectivo» o «Transferencia HSBC». Luego los eliges al apuntar cada gasto.", "For example “BBVA credit card”, “Santander debit card”, “Cash” or “HSBC transfer”. Then pick one when you log each expense."),
                        action = tr("Añadir método", "Add method"), onAction = { creating = true },
                    )
                }
                return@ScreenGrid
            }
            fullLine("month") { MonthSwitcher(month, vm::previousMonth, vm::nextMonth) }
            item(key = "split") { MethodSplit(methods, totals) }
            item(key = "methods") {
                TileGroup {
                    methods.forEach { m ->
                        MethodTile(
                            m, totals[m.id], expenses.filter { it.accountId == m.id && !it.isIncome },
                            detail = listOfNotNull(
                                if (m.id == defaultId) tr("Por defecto", "Default") else null,
                                byApp.filterValues { it == m.id }.keys.takeIf { it.isNotEmpty() }?.let { apps -> tr("Avisos de ", "Alerts from ") + apps.joinToString(", ") { PaymentApps.nameOf(it) } },
                                if (m.archived) tr("Archivado", "Archived") else null,
                            ).joinToString(" · ").ifBlank { null },
                        ) { editingId = m.id }
                    }
                    totals[null]?.let { none ->
                        ListTile(title = tr("Sin método", "No method"), detail = countLabel(none.count), value = formatCents(none.cents)) { EmojiBadge("❔") }
                    }
                }
            }
        }
        if (methods.isNotEmpty()) AppFab(tr("Nuevo método", "New method"), action = { creating = true }, modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp))
    }

    if (creating) MethodEditor(null, false, emptySet(), vm, onDismiss = { creating = false })
    methods.firstOrNull { it.id == editingId }?.let { m ->
        MethodEditor(m, m.id == defaultId, byApp.filterValues { it == m.id }.keys, vm, onDismiss = { editingId = null })
    }
}

/** El gasto del mes repartido entre los métodos, cada uno del color de su icono en la lista. */
@Composable
private fun MethodSplit(methods: List<Account>, totals: Map<Long?, MethodTotal>) {
    val names = methods.associateBy { it.id }
    AppCard {
        Column(Modifier.fillMaxWidth().padding(18.dp)) {
            Text(tr("Gastado en el mes", "Spent this month"), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            AnimatedMoney(totals.values.sumOf { it.cents }, MaterialTheme.typography.displaySmall.merge(HeroMoneyStyle))
            if (totals.isNotEmpty()) ShareBar(
                totals.values.map { t -> ShareSegment(names[t.methodId]?.name ?: tr("Sin método", "No method"), t.cents.coerceAtLeast(0), t.methodId?.let(::itemColor) ?: NoCategory) },
                Modifier.padding(top = 14.dp),
            )
        }
    }
}

/** Un método: se toca para cambiarlo y la flecha despliega sus gastos del mes. */
@Composable
private fun MethodTile(method: Account, total: MethodTotal?, expenses: List<Expense>, detail: String?, onEdit: () -> Unit) {
    var open by rememberSaveable(method.id) { mutableStateOf(false) }
    ListTile(
        title = method.name,
        detail = detail,
        detailLines = 2,
        value = formatCents(total?.cents ?: 0),
        valueDetail = countLabel(total?.count ?: 0),
        onClick = onEdit,
        trailing = if (expenses.isEmpty()) null else ({
            RoundAction(
                if (open) AppIcons.Up else AppIcons.Down,
                if (open) tr("Ocultar los gastos de ${method.name}", "Hide ${method.name} expenses") else tr("Ver los gastos de ${method.name}", "Show ${method.name} expenses"),
                { open = !open },
            )
        }),
    ) { EmojiBadge(method.emoji, color = itemColor(method.id)) }
    if (open) expenses.forEach { e ->
        ListTile(title = e.merchant, detail = dateOf(e.timestamp).shortLabel(), value = signedAmount(e)) { MerchantBadge(e.merchant, null, size = 36) }
    }
}

private val methodEmojis = listOf("💳", "🏦", "💶", "💵", "📲", "🔁", "🪙", "🧾", "💼", "🎁")

@Composable
private fun MethodEditor(method: Account?, isDefault: Boolean, apps: Set<String>, vm: ExtrasViewModel, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(method?.name ?: "") }
    var emoji by rememberSaveable { mutableStateOf(method?.emoji ?: "💳") }
    var asDefault by rememberSaveable { mutableStateOf(isDefault) }
    var chosenApps by rememberSaveable { mutableStateOf(apps.toList()) }
    var archived by rememberSaveable { mutableStateOf(method?.archived ?: false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val enabledApps = remember { vm.prefs.enabledPaymentApps }
    val appChoices = PaymentApps.all.filter { it.packageName in enabledApps || it.packageName in apps }
    EditorSheet(
        title = if (method == null) tr("Nuevo método de pago", "New payment method") else tr("Editar método de pago", "Edit payment method"),
        onDismiss = onDismiss,
        primaryText = tr("Guardar", "Save"),
        primaryEnabled = name.isNotBlank(),
        onPrimary = { vm.saveMethod((method ?: Account(name = "")).copy(name = name, emoji = emoji, archived = archived), asDefault && !archived, chosenApps.toSet()) },
    ) {
        AppField(
            value = name, onValueChange = { name = it.take(40) },
            label = { Text(tr("Nombre", "Name")) },
            placeholder = { Text(tr("Ej.: Crédito BBVA, Efectivo…", "E.g. BBVA credit card, Cash…")) },
            singleLine = true, modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        )
        FieldLabel(tr("Icono", "Icon"))
        EmojiTiles(methodEmojis, emoji, itemColor(method?.id ?: 1L), columns = 5) { emoji = it }
        if (appChoices.isNotEmpty()) {
            FieldLabel(tr("Pagos detectados de…", "Detected payments from…"))
            ChoiceChips(appChoices, { it.packageName in chosenApps }, { it.name }) { a ->
                chosenApps = if (a.packageName in chosenApps) chosenApps - a.packageName else chosenApps + a.packageName
            }
            FieldHint(tr("Los pagos que se apunten solos desde estas apps llevarán este método.", "Payments logged automatically from these apps get this method."))
        }
        Spacer(Modifier.height(14.dp))
        TileGroup {
            SheetSwitch(tr("Por defecto", "Default"), tr("Se elige solo al apuntar un gasto nuevo", "Picked automatically for new expenses"), asDefault) { asDefault = it }
            if (method != null) SheetSwitch(tr("Archivado", "Archived"), tr("Ya no lo usas: no se ofrece al apuntar, pero sus gastos lo conservan", "You no longer use it: not offered when logging, but its expenses keep it"), archived) { archived = it }
        }
        if (method != null) SheetActions(listOf(SheetAction(AppIcons.Delete, tr("Eliminar método", "Delete method"), danger = true) { confirmDelete = true }))
    }
    if (confirmDelete && method != null) ConfirmDialog(
        title = tr("¿Eliminar «${method.name}»?", "Delete “${method.name}”?"),
        text = tr("Sus gastos no se borran: solo se quedan sin método de pago.", "Its expenses aren't deleted: they just lose their payment method."),
        onDismiss = { confirmDelete = false },
    ) { vm.deleteMethod(method); onDismiss() }
}
