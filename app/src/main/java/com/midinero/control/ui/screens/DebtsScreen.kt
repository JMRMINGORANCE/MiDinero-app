package com.midinero.control.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.midinero.control.data.Debt
import com.midinero.control.domain.MoneyRequest
import com.midinero.control.domain.PersonBalance
import com.midinero.control.domain.RequestItem
import com.midinero.control.domain.Split
import com.midinero.control.domain.centsToInput
import com.midinero.control.domain.dateOf
import com.midinero.control.domain.formatCents
import com.midinero.control.domain.parseUserAmount
import com.midinero.control.domain.shortLabel
import com.midinero.control.domain.tr
import com.midinero.control.ui.DebtsViewModel
import com.midinero.control.ui.LocalSnackbarHostState
import com.midinero.control.ui.showUndo
import com.midinero.control.ui.theme.AppIcons
import com.midinero.control.ui.theme.BudgetColors
import com.midinero.control.ui.theme.app
import kotlin.math.abs
import kotlinx.coroutines.launch

/** Cuentas con amigos: quién te debe, a quién debes y saldar. */
@Composable
fun DebtsScreen(onBack: () -> Unit, vm: DebtsViewModel = viewModel()) {
    val debts by vm.debts.collectAsStateWithLifecycle()
    val balances = Split.balances(debts)
    var adding by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<Long?>(null) }
    var settling by rememberSaveable { mutableStateOf<String?>(null) }
    val snackbar = LocalSnackbarHostState.current
    val scope = rememberCoroutineScope()

    Box(Modifier.fillMaxSize()) {
        ScreenGrid(bottom = 96.dp) {
            fullLine("header") {
                ScreenHeader(
                    tr("Cuentas con amigos", "Split with friends"),
                    subtitle = tr("Al compartir un gasto solo cuenta tu parte; aquí ves lo que te deben y lo que debes.", "When you share an expense only your part counts; here you see what you're owed and what you owe."),
                    onBack = onBack,
                )
            }
            if (balances.isEmpty()) fullLine("empty") {
                EmptyState(
                    emoji = "🤝",
                    title = tr("Todo en paz", "All square"),
                    text = tr("Nadie te debe nada y no debes nada. Al compartir un gasto verás aquí quién te debe.", "Nobody owes you anything and you owe nothing. When you share an expense you'll see here who owes you."),
                )
            } else fullLine("figures") {
                val owedToMe = balances.filter { it.balanceCents > 0 }.sumOf { it.balanceCents }
                val iOwe = -balances.filter { it.balanceCents < 0 }.sumOf { it.balanceCents }
                TileGrid(count = 2, columns = 2) { i, tile ->
                    if (i == 0) StatTile(tr("Te deben", "You're owed"), formatCents(owedToMe), null, tile, container = if (owedToMe > 0) MaterialTheme.app.okWash else null)
                    else StatTile(tr("Debes", "You owe"), formatCents(iOwe), null, tile, container = if (iOwe > 0) MaterialTheme.app.warningWash else null)
                }
            }
            items(balances, key = { it.person.lowercase() }) { b ->
                PersonTiles(
                    b,
                    pending = debts.filter { it.settledAt == null && it.person.trim().equals(b.person, ignoreCase = true) },
                    onSettle = { settling = b.person },
                    onEdit = { editingId = it.id },
                )
            }
        }
        AppFab(
            text = tr("Apuntar deuda", "Add debt"),
            action = { adding = true },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        )
    }

    if (adding) DebtDialog(debt = null, onDismiss = { adding = false }, onSave = { vm.saveDebt(it); adding = false })
    debts.firstOrNull { it.id == editingId }?.let { d ->
        DebtDialog(
            debt = d,
            onDismiss = { editingId = null },
            onSave = { vm.saveDebt(it); editingId = null },
            onDelete = {
                editingId = null
                vm.deleteDebt(d)
                scope.launch { snackbar.showUndo(tr("Apunte borrado: ${d.person}", "Entry deleted: ${d.person}")) { vm.restoreDebt(d) } }
            },
        )
    }
    settling?.let { person ->
        ConfirmDialog(
            title = tr("¿Saldar con $person?", "Settle up with $person?"),
            text = tr("Se marcarán como pagadas todas las cuentas pendientes con $person.", "All pending amounts with $person will be marked as paid."),
            onDismiss = { settling = null },
            confirm = tr("Saldar", "Settle"),
            danger = false,
            onConfirm = { vm.settlePerson(person) },
        )
    }
}

/** Una persona: su saldo contigo y, debajo, cada apunte, que se toca para corregirlo o borrarlo. */
@Composable
private fun PersonTiles(balance: PersonBalance, pending: List<Debt>, onSettle: () -> Unit, onEdit: (Debt) -> Unit) {
    val owesMe = balance.balanceCents > 0
    val amount = formatCents(abs(balance.balanceCents))
    TileGroup {
        ListTile(
            title = balance.person,
            detail = if (owesMe) tr("Te debe $amount", "Owes you $amount") else tr("Le debes $amount", "You owe $amount"),
            detailColor = if (owesMe) BudgetColors.ok else BudgetColors.warning,
        ) { PersonBadge(balance.person) }
        val context = LocalContext.current
        val actions = listOfNotNull(
            if (!owesMe) null else Triple(AppIcons.Share, tr("Pedir", "Ask for it")) {
                sendText(context, MoneyRequest.of(balance.person, pending.map { RequestItem(it.note, it.amountCents) }, balance.balanceCents))
            },
            Triple(AppIcons.Hand, tr("Saldar", "Settle"), onSettle),
        )
        TileRows(actions.size, columns = actions.size) { i, tile -> ActionTile(actions[i].first, actions[i].second, tile, onClick = actions[i].third) }
        pending.forEach { d ->
            ListTile(
                title = d.note.ifBlank { tr("Sin concepto", "No description") },
                detail = dateOf(d.createdAt).shortLabel(),
                value = (if (d.amountCents > 0) "+" else "−") + formatCents(abs(d.amountCents)),
                onClick = { onEdit(d) },
            )
        }
    }
}

@Composable
private fun DebtDialog(debt: Debt?, onDismiss: () -> Unit, onSave: (Debt) -> Unit, onDelete: (() -> Unit)? = null) {
    var person by rememberSaveable { mutableStateOf(debt?.person ?: "") }
    var amountText by rememberSaveable { mutableStateOf(debt?.let { centsToInput(abs(it.amountCents)) } ?: "") }
    var note by rememberSaveable { mutableStateOf(debt?.note ?: "") }
    var theyOweMe by rememberSaveable { mutableStateOf((debt?.amountCents ?: 1L) > 0) }
    val amount = parseUserAmount(amountText)
    EditorSheet(
        title = if (debt == null) tr("Apuntar deuda", "Add debt") else tr("Editar deuda", "Edit debt"),
        onDismiss = onDismiss,
        primaryText = tr("Guardar", "Save"),
        primaryEnabled = person.isNotBlank() && amount != null && amount > 0,
        onPrimary = {
            val signed = if (theyOweMe) amount!! else -amount!!
            onSave((debt ?: Debt(person = "", amountCents = 0)).copy(person = person.trim(), amountCents = signed, note = note.trim()))
        },
    ) {
        SegmentedTabs(listOf(tr("Me debe", "Owes me"), tr("Le debo", "I owe")), selected = if (theyOweMe) 0 else 1, onSelect = { theyOweMe = it == 0 })
        AmountField(amountText, { amountText = it }, isError = amountText.isNotEmpty() && amount == null)
        TileGroup(Modifier.padding(top = 6.dp)) {
            AppField(
                value = person,
                onValueChange = { person = it.take(40) },
                label = { Text(tr("Persona", "Person")) },
                singleLine = true,
                shape = tileShape(top = true),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                modifier = Modifier.fillMaxWidth(),
            )
            AppField(
                value = note,
                onValueChange = { note = it.take(80) },
                label = { Text(tr("Concepto (opcional)", "Description (optional)")) },
                singleLine = true,
                shape = tileShape(bottom = true),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (onDelete != null) SheetActions(listOf(SheetAction(AppIcons.Delete, tr("Borrar este apunte", "Delete this entry"), danger = true, onClick = onDelete)))
    }
}

/** Hoja para compartir un gasto: con quién, y se apunta solo tu parte. */
@Composable
fun ShareExpenseDialog(totalCents: Long, onDismiss: () -> Unit, onShare: (List<String>) -> Unit) {
    var peopleText by rememberSaveable { mutableStateOf("") }
    val people = Split.parsePeople(peopleText)
    EditorSheet(
        title = tr("Compartir gasto", "Share expense"),
        onDismiss = onDismiss,
        primaryText = tr("Compartir", "Share"),
        primaryEnabled = people.isNotEmpty(),
        onPrimary = { onShare(people) },
    ) {
        SheetNote(
            tr("Se repartirá ${formatCents(totalCents)} a partes iguales. En tus gastos quedará solo tu parte y ", "${formatCents(totalCents)} will be split equally. Only your part will stay in your expenses and ") +
                tr("MiDinero apuntará lo que te debe cada uno.", "MiDinero will log what each person owes you."),
        )
        Spacer(Modifier.height(10.dp))
        AppField(
            value = peopleText,
            onValueChange = { peopleText = it.take(200) },
            label = { Text(tr("Con quién (ej. Ana, Luis y Marta)", "With whom (e.g. Ana, Luis and Marta)")) },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
            modifier = Modifier.fillMaxWidth(),
        )
        if (people.isNotEmpty()) {
            val (mine, others) = Split.equal(totalCents, people)
            Spacer(Modifier.height(14.dp))
            TileGroup {
                ListTile(tr("Tu parte", "Your part"), null, value = formatCents(mine), color = MaterialTheme.app.wash)
                others.forEach { (person, cents) ->
                    ListTile(person, tr("Te debe", "Owes you"), value = formatCents(cents), color = MaterialTheme.controlSurface) { PersonBadge(person, size = 38) }
                }
            }
        }
    }
}
