package com.midinero.control.ui.screens

import android.content.Intent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.midinero.control.data.Category
import com.midinero.control.data.DEMO_MARKER
import com.midinero.control.data.Expense
import com.midinero.control.data.ExpenseSource
import com.midinero.control.data.PaymentMethodsState
import com.midinero.control.data.Profile
import com.midinero.control.data.Profiles
import com.midinero.control.data.ReceiptStore
import com.midinero.control.data.SharersState
import com.midinero.control.data.VehiclesState
import com.midinero.control.domain.Bizum
import com.midinero.control.domain.Categorizer
import com.midinero.control.domain.Currencies
import com.midinero.control.domain.ExpenseDetails
import com.midinero.control.domain.Recurrence
import com.midinero.control.domain.amountsHidden
import com.midinero.control.domain.dateOf
import com.midinero.control.domain.dayLabel
import com.midinero.control.domain.formatCents
import com.midinero.control.domain.shortLabel
import com.midinero.control.domain.summary
import com.midinero.control.domain.timeLabel
import com.midinero.control.domain.tr
import com.midinero.control.ui.DebtsViewModel
import com.midinero.control.ui.DetectionViewModel
import com.midinero.control.ui.LocalSnackbarHostState
import com.midinero.control.ui.MainViewModel
import com.midinero.control.ui.PaidBackViewModel
import com.midinero.control.ui.theme.AppIcons
import com.midinero.control.ui.theme.HeroMoneyStyle
import com.midinero.control.ui.theme.TileInner
import com.midinero.control.ui.theme.motifFor
import java.time.LocalDate
import kotlin.math.abs

/**
 * Un movimiento ya apuntado, para verlo de un vistazo: cuánto, dónde, cuándo y lo demás que se sabe de él. La categoría se
 * cambia con un toque; el resto, en «Editar», y debajo va lo que se puede hacer con él. Es la misma en todas las listas.
 */
@Composable
fun MovementSheet(
    vm: MainViewModel,
    expense: Expense,
    onDismiss: () -> Unit,
    onOpenMerchant: ((String) -> Unit)? = null,
    paidBackVm: PaidBackViewModel = viewModel(),
    debtsVm: DebtsViewModel = viewModel(),
    detectionVm: DetectionViewModel = viewModel(),
) {
    val expenseCategories by vm.expenseCategories.collectAsStateWithLifecycle()
    val incomeCategories by vm.incomeCategories.collectAsStateWithLifecycle()
    val trips by vm.trips.collectAsStateWithLifecycle()
    val paymentsLeft by vm.paymentsLeft.collectAsStateWithLifecycle()
    val who by vm.who.collectAsStateWithLifecycle()
    val refunded by paidBackVm.refunded.collectAsStateWithLifecycle()
    val sharers by SharersState.current.collectAsState()
    val features by Profiles.features.collectAsState()
    val methods by PaymentMethodsState.list.collectAsState()
    val vehicles by VehiclesState.list.collectAsState()
    val snackbar = LocalSnackbarHostState.current
    val context = LocalContext.current
    val receipts = remember { ReceiptStore(context.applicationContext) }

    var editing by rememberSaveable(expense.id) { mutableStateOf(false) }
    var sharing by rememberSaveable(expense.id) { mutableStateOf(false) }
    var refunding by rememberSaveable(expense.id) { mutableStateOf(false) }
    var subtracting by rememberSaveable(expense.id) { mutableStateOf(false) }
    var viewingReceipt by rememberSaveable(expense.id) { mutableStateOf(false) }
    var choosing by rememberSaveable(expense.id) { mutableStateOf(expense.isUncategorized) }
    var teaching by rememberSaveable(expense.id) { mutableStateOf(false) }

    val categories = if (expense.isIncome) incomeCategories else expenseCategories
    val category = categories.firstOrNull { it.id == expense.categoryId }
    val left = if (expense.isIncome) 0L else expense.amountCents - (refunded[expense.id] ?: 0L)
    val profile = remember(features) { Profiles.currentAmongSeveral(context) }
    val otherProfiles = remember(features) { if (features.profiles) Profiles.list(context).filter { it.id != Profiles.current } else emptyList() }
    fun move(target: Profile) {
        onDismiss()
        vm.moveToProfile(expense, target) { ok ->
            vm.say(if (ok) tr("Movido a ${target.emoji} ${target.name}", "Moved to ${target.emoji} ${target.name}") else tr("No se ha podido mover", "Couldn't move it"), snackbar)
        }
    }

    EditorSheet(
        title = expense.merchant,
        onDismiss = onDismiss,
        primaryText = tr("Editar", "Edit"),
        primaryEnabled = true,
        closeOnPrimary = false,
        onPrimary = { editing = true },
    ) {
        TileGroup {
            MovementLead(expense, category)
            // Lo que te devuelven de un gasto sigue a su categoría
            if (!choosing && (category != null || expense.refundOf == null)) FactTile(
                label = tr("Categoría", "Category"),
                value = category?.name ?: tr("Sin categoría", "Uncategorised"),
                action = if (expense.refundOf == null) tr("Cambiar", "Change") else null,
                onClick = if (expense.refundOf == null) ({ choosing = true }) else null,
            ) { CategoryBadge(category, size = 38) }
        }
        if (choosing) CategoryQuestion(vm, expense, categories) { choosing = false }

        if (left < expense.amountCents) PaidBackSection(expense, paidBackVm)
        rememberRefundedPurchase(expense.takeIf { it.refundOf != null }, paidBackVm)?.let { p ->
            SheetNote(tr("Resta de ${p.merchant} (${formatCents(p.amountCents)}, ${dateOf(p.timestamp).shortLabel()}).", "Taken off ${p.merchant} (${formatCents(p.amountCents)}, ${dateOf(p.timestamp).shortLabel()})."))
        }

        // Lo demás que se sabe de él: solo lo que tenga
        TileGroup(Modifier.padding(top = 14.dp)) {
            if (expense.note.isNotBlank()) FactTile(tr("Nota", "Note"), expense.note)
            who[expense.id]?.takeIf { !expense.isIncome }?.let { w ->
                sharers?.let { s -> WhoTile(s, w.payer.id, w.forWhom?.id) { payer, forWhom -> vm.setPayer(expense, payer, forWhom) } }
                    ?: w.author.takeIf { it.id != w.me }?.let { FactTile(tr("Lo apuntó", "Logged by"), it.name) { EmojiBadge(it.emoji, size = 38, color = it.color()) } }
            }
            if (profile != null) ProfileTile(profile, otherProfiles, ::move)
            methods.firstOrNull { it.id == expense.accountId }?.takeIf { features.paymentMethods }?.let {
                FactTile(if (expense.isIncome) tr("Cobrado en", "Received in") else tr("Pagado con", "Paid with"), it.name) { EmojiBadge(it.emoji, size = 38) }
            }
            trips.firstOrNull { it.id == expense.tripId }?.let { FactTile(tr("Viaje o evento", "Trip or event"), it.name) { EmojiBadge(it.emoji, size = 38, color = itemColor(it.id)) } }
            if (expense.source == ExpenseSource.RECURRING) FactTile(
                if (expense.isIncome) tr("Ingreso fijo", "Recurring income") else tr("Cargo fijo", "Recurring charge"),
                paymentsLeft[expense.id]?.let { Recurrence.leftSentence(it, expense.isIncome) } ?: tr("Se apunta solo", "It's logged automatically"),
            ) { IconBadge(AppIcons.Repeat, SectionColors.recurring, 38.dp) }
            ExpenseDetails.parse(expense.details).summary { id -> vehicles.firstOrNull { it.id == id }?.name }.takeIf { it.isNotEmpty() }?.let {
                FactTile(tr("Datos", "Details"), it) { IconBadge(AppIcons.Gauge, SectionColors.electricity, 38.dp) }
            }
            expense.receipt?.let { receipts.file(it) }?.let { file ->
                FactTile(tr("Ticket", "Receipt"), tr("Foto adjunta", "Photo attached"), tr("Ver", "View"), onClick = { viewingReceipt = true }) {
                    ReceiptThumbnail(file, onClick = { viewingReceipt = true })
                }
            }
        }
        sourceText(expense)?.let { FieldHint(it, Modifier.padding(top = 10.dp)) }
        val notice = remember(expense.rawText) { if (expense.source == ExpenseSource.GOOGLE_PAY && expense.refundOf == null) DetectionViewModel.noticeOf(expense) else null }
        if (notice != null) QuietButton(onClick = { teaching = true }) { Text(tr("¿Ha leído mal el comercio? Enséñale", "Wrong merchant? Teach it")) }

        val actions = buildList {
            if (left > 0) add(SheetAction(AppIcons.Undo, tr("Me han devuelto", "I was paid back")) { refunding = true })
            if (expense.isIncome && expense.source != ExpenseSource.RECURRING) add(SheetAction(AppIcons.Undo, tr("Restar de un gasto", "Take off an expense")) { subtracting = true })
            if (left > 0) add(SheetAction(AppIcons.People, tr("Dividir", "Split")) { sharing = true })
            if (onOpenMerchant != null && !expense.isIncome) add(SheetAction(AppIcons.Clock, tr("Historial", "History")) { onDismiss(); onOpenMerchant(Categorizer.merchantKey(expense.merchant)) })
            add(SheetAction(AppIcons.Copy, tr("Duplicar", "Duplicate")) {
                onDismiss()
                vm.duplicateExpense(expense)
                vm.say(tr("Duplicado con fecha de hoy", "Duplicated with today's date"), snackbar)
            })
            add(SheetAction(AppIcons.Delete, tr("Eliminar", "Delete"), danger = true) { onDismiss(); vm.deleteMovement(expense, snackbar) })
        }
        SheetActions(actions)
    }

    if (editing) {
        val merchants by vm.merchants.collectAsStateWithLifecycle()
        ExpenseEditorDialog(
            expense = expense,
            categories = expenseCategories.filter { !it.hidden || it.id == expense.categoryId },
            incomeCategories = incomeCategories,
            merchantSuggestions = merchants,
            trips = trips,
            rateFor = vm.prefs::rateFor,
            onCreateCategory = vm::createCategory,
            onDismiss = { editing = false },
            onSave = { d -> vm.updateExpense(expense, d) },
        )
    }
    if (refunding) PaidBackEditor(expense, left, onDismiss = { refunding = false }, vm = paidBackVm)
    if (subtracting) IncomeToExpenseSheet(expense, onDismiss = { subtracting = false }, onPick = { purchase ->
        onDismiss()
        paidBackVm.subtractIncome(expense, purchase, snackbar)
    }, vm = paidBackVm)
    if (sharing) ShareExpenseDialog(
        totalCents = left,
        onDismiss = { sharing = false },
        onShare = { people ->
            onDismiss()
            debtsVm.shareExpense(expense, people)
            vm.say(tr("Dividido: queda tu parte y lo que te deben está en Cuentas con amigos", "Split: your part stays here and what you're owed is in Split with friends"), snackbar)
        },
    )
    if (teaching) DetectionViewModel.noticeOf(expense)?.let { n -> TeachSheet(n, onDismiss = { teaching = false }, corrects = true) { onDismiss(); detectionVm.teach(it, snackbar, wrong = expense) } }
    if (viewingReceipt) expense.receipt?.let { receipts.file(it) }?.let { file ->
        ReceiptViewer(
            file = file,
            onDismiss = { viewingReceipt = false },
            onShare = {
                receipts.shareIntent(file.name)?.let { runCatching { context.startActivity(Intent.createChooser(it, tr("Compartir ticket", "Share receipt"))) } }
            },
        )
    }
}

/** La tesela que abre la ficha: del color de su categoría, con el logo, la fecha y el importe en grande. */
@Composable
private fun MovementLead(expense: Expense, category: Category?) = FillTile(categoryColor(category), motifFor(category), null, shape = RoundedCornerShape(TileInner)) {
    MerchantBadge(expense.merchant, category, size = 52)
    Spacer(Modifier.height(20.dp))
    val day = dateOf(expense.timestamp)
    val kind = when {
        expense.isIncome -> tr("Ingreso · ", "Income · ")
        expense.isRefund -> Bizum.label(expense.note) + " · "
        else -> ""
    }
    Text(
        kind + (if (day.year == LocalDate.now().year) day.dayLabel() else day.shortLabel()) + " · " + timeLabel(expense.timestamp),
        style = MaterialTheme.typography.labelLarge,
    )
    AnimatedMoney(abs(expense.amountCents), MaterialTheme.typography.displaySmall.merge(HeroMoneyStyle), prefix = if (expense.isIncome || expense.isRefund) "+" else "")
    val code = expense.originalCurrency
    val original = expense.originalAmountCents
    if (code != null && original != null && !amountsHidden()) Text(Currencies.format(abs(original), code), style = MaterialTheme.typography.bodyMedium)
}

/** Elegir su categoría sin abrir el editor: al tocarla ya queda puesta. */
@Composable
private fun CategoryQuestion(vm: MainViewModel, expense: Expense, categories: List<Category>, onDone: () -> Unit) {
    var always by rememberSaveable { mutableStateOf(true) }
    FieldLabel(tr("¿De qué categoría es?", "Which category is it?"))
    CategoryPicker(categories, expense.categoryId, onCreate = vm::createCategory, isIncome = expense.isIncome) { id ->
        // Tocar la que ya tiene la deja como estaba
        if (id != null) vm.setCategory(expense, id, always && !expense.isIncome)
        onDone()
    }
    if (!expense.isIncome) AlwaysRow(expense.merchant, always) { always = it }
}

/** Si la categoría elegida vale también para los próximos pagos en ese comercio. */
@Composable
internal fun AlwaysRow(merchant: String, checked: Boolean, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
        .toggleable(value = checked, role = Role.Checkbox, onValueChange = onChange)
        .heightIn(min = 48.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Checkbox(checked = checked, onCheckedChange = null, modifier = Modifier.padding(horizontal = 6.dp))
    Text(
        tr("Usar siempre esta categoría para «${merchant.trim()}»", "Always use this category for “${merchant.trim()}”"),
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.padding(start = 6.dp),
    )
}

/** Un dato: qué es, en pequeño, y su valor. Con [action], se toca para cambiarlo. */
@Composable
internal fun FactTile(label: String, value: String, action: String? = null, onClick: (() -> Unit)? = null, badge: (@Composable () -> Unit)? = null) {
    // Se lee de una vez: «Nota, Cumple de Ana»
    Tile(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, onClick = onClick, color = MaterialTheme.controlSurface) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 58.dp).padding(start = if (badge == null) 16.dp else 10.dp, top = 9.dp, end = 16.dp, bottom = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            badge?.invoke()
            Column(Modifier.weight(1f).padding(start = if (badge == null) 0.dp else 12.dp, end = 10.dp)) {
                Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(value, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            }
            if (action != null) Text(action, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        }
    }
}

/** El perfil en el que está el movimiento. Al tocarlo se pasa a otro. */
@Composable
private fun ProfileTile(profile: Profile, others: List<Profile>, onMove: (Profile) -> Unit) {
    var choosing by remember { mutableStateOf(false) }
    Box {
        FactTile(tr("Perfil", "Profile"), profile.name, tr("Mover", "Move").takeIf { others.isNotEmpty() }, if (others.isEmpty()) null else ({ choosing = true })) {
            EmojiBadge(profile.emoji, size = 38, color = profile.color())
        }
        MoveMenu(choosing, others, { choosing = false }, onMove)
    }
}

/** Los perfiles a los que se puede pasar un movimiento. */
@Composable
private fun MoveMenu(expanded: Boolean, profiles: List<Profile>, onDismiss: () -> Unit, onMove: (Profile) -> Unit) {
    AppMenu(expanded = expanded, onDismissRequest = onDismiss) {
        profiles.forEach { p ->
            DropdownMenuItem(
                text = { Text(tr("Mover a ${p.emoji} ${p.name}", "Move to ${p.emoji} ${p.name}")) },
                onClick = { onDismiss(); onMove(p) },
            )
        }
    }
}

/** De dónde ha salido lo que no se ha apuntado a mano, con el texto original del banco. */
private fun sourceText(e: Expense): String? {
    val raw = e.rawText.takeIf { it.isNotBlank() && it != DEMO_MARKER }
    return when (e.source) {
        ExpenseSource.GOOGLE_PAY -> tr("Detectado automáticamente en una notificación de pago", "Detected automatically from a payment notification") + raw?.let { ":\n$it" }.orEmpty()
        ExpenseSource.IMPORTED -> tr("Importado de un fichero del banco", "Imported from a bank file") + raw?.let { ":\n$it" }.orEmpty()
        else -> null
    }
}
