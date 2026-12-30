package com.midinero.control.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.midinero.control.data.GoalContribution
import com.midinero.control.data.SavingsGoal
import com.midinero.control.domain.Goals
import com.midinero.control.domain.Lang
import com.midinero.control.domain.centsToInput
import com.midinero.control.domain.dateOf
import com.midinero.control.domain.formatCents
import com.midinero.control.domain.parseUserAmount
import com.midinero.control.domain.percentLabel
import com.midinero.control.domain.shortLabel
import com.midinero.control.domain.tr
import com.midinero.control.ui.GoalWithProgress
import com.midinero.control.ui.GoalsViewModel
import com.midinero.control.ui.theme.AppIcons
import com.midinero.control.ui.theme.BudgetColors
import com.midinero.control.ui.theme.HeroMoneyStyle
import com.midinero.control.ui.theme.motifFor
import java.time.LocalDate

private val monthYear get() = Lang.dateFormat("MMMM yyyy", "MMMM yyyy")

/** Metas de ahorro: cada una es una tesela que se va llenando. */
@Composable
fun GoalsScreen(onBack: () -> Unit, vm: GoalsViewModel = viewModel()) {
    val goals by vm.goals.collectAsStateWithLifecycle()
    var editingId by rememberSaveable { mutableStateOf<Long?>(null) }
    var creating by rememberSaveable { mutableStateOf(false) }
    var contributingId by rememberSaveable { mutableStateOf<Long?>(null) }
    var showArchived by rememberSaveable { mutableStateOf(false) }
    val active = goals.filter { !it.goal.archived }
    val archived = goals.filter { it.goal.archived }

    Box(Modifier.fillMaxSize()) {
        ScreenGrid(bottom = 96.dp) {
            fullLine("header") {
                ScreenHeader(
                    tr("Metas de ahorro", "Savings goals"),
                    subtitle = tr("Dinero que apartas para lo que quieras. No cuenta como gasto.", "Money you put aside for anything you like. It doesn't count as spending."),
                    onBack = onBack,
                )
            }
            if (active.isEmpty()) fullLine("empty") {
                EmptyState(
                    emoji = "🎯",
                    title = tr("Aún no tienes metas", "No goals yet"),
                    text = tr("Aparta dinero para un viaje, el coche o un colchón de emergencias. Crea una con «Nueva meta».", "Put money aside for a trip, a car or an emergency fund. Create one with “New goal”."),
                )
            }
            // Con una sola meta, su tesela ya lo dice todo
            if (active.size > 1) item(key = "total") {
                val target = active.sumOf { it.goal.targetCents }
                val saved = active.sumOf { it.progress.savedCents }
                TileGroup {
                    HeroTile(tr("Ahorrado en tus metas", "Saved in your goals"), saved, Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                        Text(
                            tr("de ${formatCents(target)}", "of ${formatCents(target)}") + if (target > 0) " · ${percentLabel(saved * 100 / target)}" else "",
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
            items(active, key = { it.goal.id }) { g ->
                GoalTile(g, onContribute = { contributingId = g.goal.id }, onEdit = { editingId = g.goal.id })
            }
            if (archived.isNotEmpty()) item(key = "archived") {
                TileGroup {
                    if (!showArchived) MoreTile(tr("Ver metas archivadas (${archived.size})", "Show archived goals (${archived.size})")) { showArchived = true }
                    else archived.forEach { g ->
                        ListTile(
                            title = g.goal.name,
                            detail = tr("Archivada · de ${formatCents(g.progress.targetCents)}", "Archived · of ${formatCents(g.progress.targetCents)}"),
                            value = formatCents(g.progress.savedCents),
                            onClick = { editingId = g.goal.id },
                        ) { EmojiBadge(g.goal.emoji, color = goalColor(g.goal.id)) }
                    }
                }
            }
        }
        AppFab(
            text = tr("Nueva meta", "New goal"),
            action = { creating = true },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        )
    }

    if (creating) GoalDialog(null, onDismiss = { creating = false }, onSave = { vm.saveGoal(it); creating = false })
    fun find(id: Long?) = goals.firstOrNull { it.goal.id == id }
    find(editingId)?.let { g ->
        GoalDialog(
            g.goal,
            onDismiss = { editingId = null },
            onSave = { vm.saveGoal(it); editingId = null },
            onDelete = { vm.deleteGoal(g.goal); editingId = null },
            onArchive = { vm.saveGoal(g.goal.copy(archived = !g.goal.archived)); editingId = null },
        )
    }
    find(contributingId)?.let { g ->
        ContributionDialog(
            g,
            onDismiss = { contributingId = null },
            onSave = { cents, note -> vm.contribute(g.goal.id, cents, note); contributingId = null },
            onDeleteContribution = { vm.deleteContribution(it) },
        )
    }
}

/** Una meta: lo ahorrado llena la tesela y debajo dice cuánto hay que apartar para llegar. */
@Composable
private fun GoalTile(g: GoalWithProgress, onContribute: () -> Unit, onEdit: () -> Unit) {
    val p = g.progress
    val deadline = g.goal.deadlineEpochDay?.let { LocalDate.ofEpochDay(it) }
    val onTrack = Goals.onTrack(p, deadline)
    FillTile(goalColor(g.goal.id), motifFor(g.goal.emoji), p.ratio, onClick = onEdit, onClickLabel = tr("Editar meta", "Edit goal")) { tone ->
        Text(g.goal.emoji, fontSize = 32.sp)
        Spacer(Modifier.height(22.dp))
        Text(g.goal.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        AnimatedMoney(p.savedCents, MaterialTheme.typography.displaySmall.merge(HeroMoneyStyle))
        Text(
            tr("de ${formatCents(p.targetCents)}", "of ${formatCents(p.targetCents)}") + " · ${percentLabel((p.ratio * 100).toInt().coerceAtMost(999))}",
            style = MaterialTheme.typography.titleSmall,
        )
        Text(
            when {
                p.completed -> tr("¡Meta conseguida! 🎉", "Goal reached! 🎉")
                p.monthlyNeededCents != null && deadline != null ->
                    tr("Aparta ${formatCents(p.monthlyNeededCents)} al mes para llegar el ${deadline.shortLabel()}", "Put aside ${formatCents(p.monthlyNeededCents)} a month to get there by ${deadline.shortLabel()}")
                p.estimatedDate != null -> tr("A este ritmo lo consigues en ${p.estimatedDate.format(monthYear)}", "At this pace you'll get there in ${p.estimatedDate.format(monthYear)}")
                else -> tr("Te faltan ${formatCents(p.remainingCents)}", "${formatCents(p.remainingCents)} to go")
            },
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = 6.dp),
        )
        if (!p.completed) Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            TileButton(tone, onClick = onContribute) { Text(tr("Aportar", "Contribute")) }
            if (onTrack != null) {
                Icon(if (onTrack) AppIcons.CheckCircle else AppIcons.Warning, contentDescription = null, modifier = Modifier.padding(start = 14.dp).size(18.dp))
                Text(
                    if (onTrack) tr("Vas a buen ritmo", "You're on track") else tr("A este ritmo no llegas a tiempo", "At this pace you won't make it in time"),
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
        }
    }
}

private val goalEmojis = listOf("🎯", "✈️", "🏖️", "🚗", "🏠", "💍", "🎓", "☂️", "💻", "📱", "🎁", "👶")

@Composable
private fun GoalDialog(
    goal: SavingsGoal?,
    onDismiss: () -> Unit,
    onSave: (SavingsGoal) -> Unit,
    onDelete: (() -> Unit)? = null,
    onArchive: (() -> Unit)? = null,
) {
    var name by rememberSaveable { mutableStateOf(goal?.name ?: "") }
    var emoji by rememberSaveable { mutableStateOf(goal?.emoji ?: goalEmojis.first()) }
    var targetText by rememberSaveable { mutableStateOf(goal?.let { centsToInput(it.targetCents) } ?: "") }
    var deadline by rememberSaveable { mutableStateOf(goal?.deadlineEpochDay?.let { LocalDate.ofEpochDay(it) }) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val target = parseUserAmount(targetText)

    EditorSheet(
        title = if (goal == null) tr("Nueva meta", "New goal") else tr("Editar meta", "Edit goal"),
        onDismiss = onDismiss,
        primaryText = tr("Guardar", "Save"),
        primaryEnabled = name.isNotBlank() && target != null,
        onPrimary = {
            val base = goal ?: SavingsGoal(name = "", targetCents = 0)
            onSave(base.copy(name = name.trim(), emoji = emoji, targetCents = target!!, deadlineEpochDay = deadline?.toEpochDay()))
        },
    ) {
        AmountField(targetText, { targetText = it }, isError = targetText.isNotEmpty() && target == null, label = tr("Objetivo", "Target"), supportingText = tr("Lo que quieres reunir", "What you want to save up"))
        Spacer(Modifier.height(6.dp))
        AppField(
            value = name,
            onValueChange = { name = it.take(60) },
            label = { Text(tr("Nombre (ej. Viaje a Japón)", "Name (e.g. Trip to Japan)")) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        DateField(
            tr("Fecha límite", "Deadline"), deadline, { deadline = it },
            placeholder = tr("Sin fecha límite", "No deadline"),
            initial = deadline ?: LocalDate.now().plusMonths(6),
            onClear = { deadline = null },
        )
        FieldLabel(tr("Icono", "Icon"))
        EmojiTiles(goalEmojis, emoji, goalColor(goal?.id ?: 1L)) { emoji = it }
        SheetActions(
            listOfNotNull(
                onArchive?.let { SheetAction(AppIcons.Archive, if (goal?.archived == true) tr("Desarchivar", "Unarchive") else tr("Archivar", "Archive"), onClick = it) },
                onDelete?.let { SheetAction(AppIcons.Delete, tr("Eliminar", "Delete"), danger = true) { confirmDelete = true } },
            ),
        )
    }
    if (confirmDelete && onDelete != null) {
        ConfirmDialog(
            title = tr("¿Eliminar «${goal?.name}»?", "Delete “${goal?.name}”?"),
            text = tr("Se borrarán también sus aportaciones.", "Its contributions will also be deleted."),
            onDismiss = { confirmDelete = false },
            onConfirm = onDelete,
        )
    }
}

/** Apartar dinero para una meta (o sacarlo), y lo que se ha ido aportando. */
@Composable
private fun ContributionDialog(
    g: GoalWithProgress,
    onDismiss: () -> Unit,
    onSave: (Long, String) -> Unit,
    onDeleteContribution: (GoalContribution) -> Unit,
) {
    var text by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var withdraw by rememberSaveable { mutableStateOf(false) }
    val amount = parseUserAmount(text)
    EditorSheet(
        title = "${g.goal.emoji} ${g.goal.name}",
        onDismiss = onDismiss,
        primaryText = if (withdraw) tr("Retirar", "Withdraw") else tr("Aportar", "Contribute"),
        primaryEnabled = amount != null,
        onPrimary = { onSave(if (withdraw) -amount!! else amount!!, note.trim()) },
    ) {
        SegmentedTabs(listOf(tr("Aportar", "Contribute"), tr("Retirar", "Withdraw")), selected = if (withdraw) 1 else 0, onSelect = { withdraw = it == 1 })
        AmountField(text, { text = it }, isError = text.isNotEmpty() && amount == null)
        g.progress.monthlyNeededCents?.let { needed ->
            HintChip(
                onClick = { text = centsToInput(needed); withdraw = false },
                label = { Text(tr("Lo de este mes: ${formatCents(needed)}", "This month's amount: ${formatCents(needed)}")) },
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
        }
        Spacer(Modifier.height(6.dp))
        AppField(
            value = note,
            onValueChange = { note = it.take(100) },
            label = { Text(tr("Nota (opcional)", "Note (optional)")) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        if (g.contributions.isNotEmpty()) {
            FieldLabel(tr("Historial", "History"))
            TileGroup {
                g.contributions.take(10).forEach { c ->
                    ListTile(
                        title = (if (c.amountCents >= 0) "+" else "") + formatCents(c.amountCents),
                        detail = listOfNotNull(dateOf(c.timestamp).shortLabel(), c.note.ifBlank { null }).joinToString(" · "),
                        titleColor = if (c.amountCents >= 0) BudgetColors.ok else MaterialTheme.colorScheme.onSurface,
                        trailing = {
                            IconButton(onClick = { onDeleteContribution(c) }) {
                                Icon(AppIcons.Delete, contentDescription = tr("Borrar aportación", "Delete contribution"), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                            }
                        },
                    )
                }
            }
        }
    }
}
