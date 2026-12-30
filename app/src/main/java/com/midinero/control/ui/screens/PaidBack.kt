package com.midinero.control.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.midinero.control.data.Expense
import com.midinero.control.domain.Bizum
import com.midinero.control.domain.Categorizer
import com.midinero.control.domain.PendingBizum
import com.midinero.control.domain.PersonBalance
import com.midinero.control.domain.centsToInput
import com.midinero.control.domain.dateOf
import com.midinero.control.domain.formatCents
import com.midinero.control.domain.parseUserAmount
import com.midinero.control.domain.shortLabel
import com.midinero.control.domain.shortMoney
import com.midinero.control.domain.tr
import com.midinero.control.ui.PaidBackViewModel
import com.midinero.control.ui.theme.AppIcons
import com.midinero.control.ui.theme.BudgetColors
import com.midinero.control.ui.theme.MoneyStyle
import com.midinero.control.ui.theme.app

// Lo que te devuelven los amigos: un Bizum recibido se resta del gasto que pagaste tú por todos.

/** Los Bizums recibidos, en Inicio: cada uno se toca para decir de qué gasto es. */
@Composable
internal fun PendingBizums(list: List<PendingBizum>, onOpen: (String) -> Unit) = PagedTiles(list, page = 3) { b ->
    ListTile(
        title = b.title(),
        detail = listOf(if (b.concept.isBlank()) "" else "«${b.concept}»", tr("¿De qué gasto es?", "Which expense is it for?")).filter { it.isNotEmpty() }.joinToString(" · "),
        detailLines = 2,
        value = "+" + formatCents(b.amountCents),
        valueColor = BudgetColors.ok,
        onClick = { onOpen(b.id) },
    ) { SenderBadge(b.from) }
}

/** Las iniciales de quien envía el dinero; si no se sabe quién es, un icono. */
@Composable
private fun SenderBadge(name: String) = if (name.isBlank()) IconBadge(AppIcons.Coins, SectionColors.goals) else PersonBadge(name)

/** De qué gasto es un Bizum recibido. También puede saldar lo que esa persona te debía o ser un ingreso de verdad. */
@Composable
internal fun BizumSheet(bizum: PendingBizum, snackbar: SnackbarHostState, onDismiss: () -> Unit, vm: PaidBackViewModel = viewModel()) {
    val debtor by produceState<PersonBalance?>(null, bizum.id) { value = vm.debtor(bizum) }
    PurchasePicker(
        title = bizum.title(),
        money = bizum,
        vm = vm,
        onDismiss = onDismiss,
        onPick = { vm.assign(bizum, it, snackbar); onDismiss() },
        first = {
            debtor?.let { d ->
                item(key = "debt") {
                    val rest = d.balanceCents - bizum.amountCents
                    ListTile(
                        title = if (rest == 0L) tr("Saldar lo que te debía ${d.person}", "Settle what ${d.person} owed you")
                        else tr("Restarlo de lo que te debe ${d.person}", "Take it off what ${d.person} owes you"),
                        detail = when {
                            rest == 0L && d.sharedId != null -> tr("Te debía ${formatCents(d.balanceCents)} en las cuentas de este perfil", "Owed you ${formatCents(d.balanceCents)} in this profile's accounts")
                            rest == 0L -> tr("Te debía ${formatCents(d.balanceCents)} en Cuentas con amigos", "Owed you ${formatCents(d.balanceCents)} in Split with friends")
                            rest > 0 -> tr("Te debe ${formatCents(d.balanceCents)}: le quedarán ${formatCents(rest)}", "Owes you ${formatCents(d.balanceCents)}: ${formatCents(rest)} will be left")
                            else -> tr("Te debía ${formatCents(d.balanceCents)}: ahora le deberás ${formatCents(-rest)}", "Owed you ${formatCents(d.balanceCents)}: now you'll owe ${formatCents(-rest)}")
                        },
                        detailLines = 2,
                        modifier = Modifier.padding(bottom = 14.dp).grouped(0, 1),
                        color = MaterialTheme.app.okWash,
                        onClick = { vm.settle(bizum, d, snackbar); onDismiss() },
                        chevron = true,
                    ) { IconBadge(AppIcons.Hand, SectionColors.debts) }
                }
            }
        },
        last = {
            item(key = "other") { SheetGroupTitle(tr("¿No es de ningún gasto?", "Not for any expense?")) }
            item(key = "income") {
                ListTile(
                    title = tr("Apuntarlo como ingreso", "Log it as income"),
                    detail = tr("Un regalo, una venta, dinero que te dan…", "A gift, a sale, money you were given…"),
                    detailLines = 2,
                    modifier = Modifier.grouped(0, 2),
                    onClick = { vm.logAsIncome(bizum, snackbar); onDismiss() },
                ) { IconBadge(AppIcons.ArrowDown, SectionColors.goals) }
            }
            item(key = "ignore") {
                ListTile(
                    title = tr("No apuntarlo", "Don't log it"),
                    detail = tr("Se quita de la lista y no cuenta en nada", "It's removed from the list and doesn't count"),
                    detailLines = 2,
                    modifier = Modifier.grouped(1, 2),
                    onClick = { vm.ignore(bizum, snackbar); onDismiss() },
                ) { IconBadge(AppIcons.Close, SectionColors.settings) }
            }
        },
    )
}

/** De qué gasto restar un ingreso ya apuntado que era la parte de un amigo. */
@Composable
internal fun IncomeToExpenseSheet(income: Expense, onDismiss: () -> Unit, onPick: (Expense) -> Unit, vm: PaidBackViewModel = viewModel()) = PurchasePicker(
    title = tr("Restar de un gasto", "Take it off an expense"),
    money = remember(income) { PendingBizum("", income.amountCents, Bizum.personIn(income.merchant), income.note, income.timestamp) },
    vm = vm,
    onDismiss = onDismiss,
    onPick = onPick,
)

/** Los gastos recientes de los que puede ser un dinero recibido, los más probables primero. */
@Composable
private fun PurchasePicker(
    title: String,
    money: PendingBizum,
    vm: PaidBackViewModel,
    onDismiss: () -> Unit,
    onPick: (Expense) -> Unit,
    first: LazyListScope.() -> Unit = {},
    last: LazyListScope.() -> Unit = {},
) {
    val purchases by produceState<List<Expense>?>(null, money) { value = vm.purchasesFor(money) }
    val refunded by vm.refunded.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val byId = remember(categories) { categories.associateBy { it.id } }
    var query by rememberSaveable { mutableStateOf("") }
    var all by rememberSaveable { mutableStateOf(false) }
    val list = purchases.orEmpty()
    val found = remember(list, query, byId) {
        val q = Categorizer.normalize(query)
        if (q.isEmpty()) list else list.filter { e ->
            q in Categorizer.normalize("${e.merchant} ${e.note} ${e.categoryId?.let { byId[it]?.name }.orEmpty()}") || centsToInput(e.amountCents).startsWith(query.trim())
        }
    }
    val shown = if (all || query.isNotBlank()) found else found.take(FIRST)
    ListSheet(
        title, onDismiss,
        top = {
            Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(bottom = 6.dp)) {
                Text("+" + formatCents(money.amountCents), style = MaterialTheme.typography.displaySmall.merge(MoneyStyle), color = BudgetColors.ok)
                Text(
                    listOf(if (money.concept.isBlank()) "" else "«${money.concept}»", dateOf(money.time).shortLabel()).filter { it.isNotEmpty() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (list.size > FIRST) SheetSearch(query, tr("Buscar el gasto", "Search the expense")) { query = it }
        },
    ) {
        if (query.isBlank()) first()
        if (purchases == null) return@ListSheet
        item(key = "which") {
            SheetGroupTitle(tr("¿De qué gasto es?", "Which expense is it for?"))
        }
        item(key = "why") {
            SheetText(
                when {
                    list.isEmpty() -> tr("No hay gastos de los últimos dos meses de los que pueda ser.", "There are no expenses from the last two months it could be for.")
                    found.isEmpty() -> tr("Ningún gasto coincide con «${query.trim()}».", "No expense matches “${query.trim()}”.")
                    else -> tr("Se resta de él, y en tus cuentas queda solo lo que te ha costado a ti.", "It's subtracted from it, so your accounts keep only what it cost you.")
                },
            )
        }
        itemsIndexed(shown, key = { _, e -> e.id }) { i, e ->
            val category = e.categoryId?.let { byId[it] }
            val back = refunded[e.id] ?: 0
            ListTile(
                title = e.merchant,
                detail = listOfNotNull(dateOf(e.timestamp).shortLabel(), category?.name, e.note.takeIf { it.isNotBlank() }).joinToString(" · "),
                modifier = Modifier.padding(top = if (i == 0) 6.dp else 0.dp).grouped(i, shown.size),
                value = formatCents(e.amountCents - back),
                valueDetail = if (back > 0) tr("de ${formatCents(e.amountCents)}", "of ${formatCents(e.amountCents)}") else null,
                onClick = { onPick(e) },
            ) { MerchantBadge(e.merchant, category) }
        }
        if (shown.size < found.size) item(key = "all") {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                MoreTile(tr("Ver los ${found.size} gastos de los últimos dos meses", "Show all ${found.size} expenses from the last two months")) { all = true }
            }
        }
        if (query.isBlank()) last()
    }
}

/** Cuántos gastos se enseñan de entrada: el suyo casi siempre está entre los primeros. */
private const val FIRST = 6

/** En el editor de un gasto: quién te ha devuelto algo de él y lo que te ha costado al final. */
@Composable
internal fun PaidBackSection(expense: Expense, vm: PaidBackViewModel = viewModel()) {
    val refunds by remember(expense.id) { vm.refundsOf(expense.id) }.collectAsStateWithLifecycle(emptyList())
    var removing by remember { mutableStateOf<Expense?>(null) }
    if (refunds.isEmpty()) return
    FieldLabel(tr("Te han devuelto", "Paid back to you"))
    TileGroup {
        refunds.forEach { r ->
            val date = dateOf(r.paidBackAt ?: r.timestamp).shortLabel()
            ListTile(
                title = r.note.removeSuffix(" ($date)").ifBlank { Bizum.label(r.note) },
                detail = date,
                value = "+" + formatCents(-r.amountCents),
                valueColor = BudgetColors.ok,
                color = MaterialTheme.controlSurface,
                trailing = {
                    IconButton(onClick = { removing = r }) {
                        Icon(AppIcons.Close, contentDescription = tr("Quitar", "Remove"), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    }
                },
            )
        }
        Tile(Modifier.fillMaxWidth(), color = MaterialTheme.app.okWash) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(tr("Te ha costado", "It cost you"), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Text(formatCents(expense.amountCents + refunds.sumOf { it.amountCents }), style = MaterialTheme.typography.titleLarge.merge(MoneyStyle))
            }
        }
    }
    removing?.let { r ->
        ConfirmDialog(
            title = tr("¿Quitar ${formatCents(-r.amountCents)}?", "Remove ${formatCents(-r.amountCents)}?"),
            text = tr("Dejará de restarse de este gasto.", "It will no longer be subtracted from this expense."),
            onDismiss = { removing = null },
            confirm = tr("Quitar", "Remove"),
            onConfirm = { vm.remove(r) },
        )
    }
}

/** Apunta que te devuelven dinero de un gasto: la parte de un amigo o una devolución de la tienda. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PaidBackEditor(expense: Expense, leftCents: Long, onDismiss: () -> Unit, vm: PaidBackViewModel = viewModel()) {
    val pending by vm.pending.collectAsStateWithLifecycle()
    var shop by rememberSaveable { mutableStateOf(false) }
    var person by rememberSaveable { mutableStateOf("") }
    var text by rememberSaveable { mutableStateOf("") }
    val cents = parseUserAmount(text)
    val valid = cents != null && cents in 1..leftCents
    EditorSheet(
        title = tr("Me han devuelto", "I was paid back"),
        onDismiss = onDismiss,
        primaryText = tr("Apuntar", "Log"),
        primaryEnabled = valid,
        onPrimary = { if (shop) vm.refund(expense, cents!!) else vm.payBack(expense, cents!!, person.trim()) },
    ) {
        val full = centsToInput(leftCents)
        SegmentedTabs(
            listOf(tr("Un amigo", "A friend"), tr("La tienda", "The shop")),
            selected = if (shop) 1 else 0,
            onSelect = {
                shop = it == 1
                // La tienda suele devolverlo entero; un amigo, su parte
                if (shop && text.isBlank()) text = full else if (!shop && text == full) text = ""
            },
        )
        val waiting = pending.filter { it.amountCents <= leftCents }.take(3)
        if (!shop && waiting.isNotEmpty()) {
            FieldLabel(tr("Bizums recibidos", "Bizums received"))
            TileGroup {
                waiting.forEach { b ->
                    ListTile(
                        title = b.title(),
                        detail = listOf(dateOf(b.time).shortLabel(), b.concept).filter { it.isNotBlank() }.joinToString(" · "),
                        value = "+" + formatCents(b.amountCents),
                        valueColor = BudgetColors.ok,
                        color = MaterialTheme.controlSurface,
                        onClick = { vm.assign(b, expense); onDismiss() },
                    ) { SenderBadge(b.from) }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        AmountField(
            text, { text = it },
            isError = text.isNotEmpty() && !valid,
            label = tr("Importe devuelto", "Amount paid back"),
            supportingText = if (cents != null && cents > leftCents) tr("Como mucho ${formatCents(leftCents)}", "At most ${formatCents(leftCents)}") else null,
        )
        if (!shop) {
            // Lo que toca a cada uno si se paga a partes iguales
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), modifier = Modifier.fillMaxWidth()) {
                (2..4).map { it to Math.round(expense.amountCents / it.toDouble()) }.filter { (_, part) -> part in 1..leftCents }.forEach { (n, part) ->
                    HintChip(onClick = { text = centsToInput(part) }, label = {
                        Text(if (n == 2) tr("A medias: ${shortMoney(part)}", "Half: ${shortMoney(part)}") else tr("Entre $n: ${shortMoney(part)}", "$n ways: ${shortMoney(part)}"))
                    })
                }
            }
            AppField(
                value = person,
                onValueChange = { person = it.take(40) },
                label = { Text(tr("¿Quién? (opcional)", "Who? (optional)")) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            )
        }
        FieldHint(
            if (shop) tr("Se apunta hoy, en la misma categoría, y resta de lo gastado. Si te devuelven solo una parte, cambia el importe.", "It's logged today, in the same category, and subtracted from your spending. If only part is refunded, change the amount.")
            else tr("Se resta de este gasto: en tus cuentas queda solo lo que te ha costado a ti.", "It's subtracted from this expense: your accounts keep only what it cost you."),
        )
    }
}

/** De qué gasto es una devolución que ya está enlazada, para decirlo al editarla. */
@Composable
internal fun rememberRefundedPurchase(refund: Expense?, vm: PaidBackViewModel = viewModel()): Expense? {
    val purchase by produceState<Expense?>(null, refund?.refundOf) { value = refund?.let { vm.purchase(it) } }
    return purchase
}
