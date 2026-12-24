package com.midinero.control.ui.screens

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.midinero.control.data.Category
import com.midinero.control.domain.Budgets
import com.midinero.control.domain.centsToInput
import com.midinero.control.domain.formatCents
import com.midinero.control.domain.label
import com.midinero.control.domain.lengthInDays
import com.midinero.control.domain.parseUserAmount
import com.midinero.control.domain.tr
import com.midinero.control.ui.LocalSnackbarHostState
import com.midinero.control.ui.MainViewModel
import com.midinero.control.ui.theme.AppIcons
import com.midinero.control.ui.theme.HeroMoneyStyle
import com.midinero.control.ui.theme.MoneyStyle
import com.midinero.control.ui.theme.TileInner
import com.midinero.control.ui.theme.app
import java.time.YearMonth

/** Límites: el presupuesto del mes y cuánto queda en cada categoría. */
@Composable
fun LimitsScreen(vm: MainViewModel, onBack: (() -> Unit)? = null) {
    val categories by vm.expenseCategories.collectAsStateWithLifecycle()
    val totals by vm.totals.collectAsStateWithLifecycle()
    val month by vm.month.collectAsStateWithLifecycle()
    val suggestions by vm.limitSuggestions.collectAsStateWithLifecycle()
    val compliance by vm.compliance.collectAsStateWithLifecycle()
    val prefsVersion by vm.prefs.changes.collectAsStateWithLifecycle()
    val monthlyBudget = remember(prefsVersion) { vm.prefs.monthlyBudgetCents }
    val rolloverOn = remember(prefsVersion) { vm.prefs.rolloverEnabled }
    val fixedDaily = remember(prefsVersion) { vm.prefs.fixedDailyBudget }
    val rollover by vm.rollover.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = LocalSnackbarHostState.current
    var editingId by rememberSaveable { mutableStateOf<Long?>(null) }
    var creating by rememberSaveable { mutableStateOf(false) }
    var editingBudget by rememberSaveable { mutableStateOf(false) }

    val spent = totals.associate { it.categoryId to it.totalCents }
    fun ratio(c: Category) = (spent[c.id] ?: 0L).toFloat() / ((c.monthlyLimitCents ?: 0L) + (rollover[c.id] ?: 0L)).coerceAtLeast(1L)
    // Primero los que están más cerca de pasarse
    val withLimit = categories.filter { (it.monthlyLimitCents ?: 0L) > 0L }.sortedByDescending(::ratio)
    // Las ocultas sin límite no se listan, salvo que tengan gasto este mes
    val withoutLimit = categories.filter { (it.monthlyLimitCents ?: 0L) <= 0L && (!it.hidden || (spent[it.id] ?: 0L) > 0L) }
        .sortedByDescending { spent[it.id] ?: 0L }
    val limitsSum = withLimit.sumOf { it.monthlyLimitCents ?: 0L }

    Box(Modifier.fillMaxSize()) {
        ScreenGrid(bottom = 96.dp) {
            fullLine("header") { ScreenHeader(tr("Límites", "Limits"), subtitle = month.label(), onBack = onBack) }
            fullLine("hint") {
                HintCard(vm, "hint_limits", tr("Pon un presupuesto total y límites por categoría: te avisaremos antes de pasarte.", "Set a total budget and limits per category: we'll warn you before you go over."))
            }
            item(key = "budget") {
                TileGroup {
                    BudgetTile(month, totals.sumOf { it.totalCents }, monthlyBudget, rollover[null] ?: 0L) { editingBudget = true }
                    if (monthlyBudget in 1 until limitsSum) {
                        PlainTile(color = MaterialTheme.app.warningWash) {
                            Text(
                                tr("La suma de tus límites (${formatCents(limitsSum)}) supera el presupuesto total.", "The sum of your limits (${formatCents(limitsSum)}) is more than the total budget."),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                    SwitchRow(
                        tr("Presupuesto diario fijo", "Fixed daily budget"),
                        if (monthlyBudget > 0) tr(
                            "${formatCents(monthlyBudget / month.lengthInDays())} al día. Lo que no gastes un día pasa al siguiente; si te pasas, se resta. Se ve en Inicio, el widget y el reloj.",
                            "${formatCents(monthlyBudget / month.lengthInDays())} a day. Whatever you don't spend one day goes to the next; overspending is taken off. Shown on Home, the widget and the watch.",
                        ) else tr("Reparte el presupuesto del mes por días: lo que no gastes un día pasa al siguiente.", "Splits the monthly budget per day: whatever you don't spend one day goes to the next."),
                        checked = fixedDaily,
                    ) { vm.prefs.fixedDailyBudget = it }
                    SwitchRow(
                        tr("Arrastrar lo que sobra", "Carry over what's left"),
                        tr("Lo que no gastes de un límite este mes se suma al del mes que viene.", "Whatever you don't spend of a limit this month is added to next month's."),
                        checked = rolloverOn,
                    ) { vm.prefs.rolloverEnabled = it }
                }
            }
            if (withLimit.isNotEmpty()) item(key = "limits") {
                Section(tr("Con límite", "With a limit"), hint = tr("${formatCents(limitsSum)} en total", "${formatCents(limitsSum)} in total")) {
                    TileGroup {
                        withLimit.forEach { cat ->
                            LimitRow(cat, spent[cat.id] ?: 0L, compliance[cat.id], rollover[cat.id] ?: 0L) { editingId = cat.id }
                        }
                    }
                }
            }
            if (withoutLimit.isNotEmpty()) item(key = "free") {
                Section(tr("Sin límite", "No limit"), hint = tr("Toca una categoría para ponérselo", "Tap a category to set one")) {
                    TileGroup {
                        withoutLimit.forEach { cat -> FreeRow(cat, spent[cat.id] ?: 0L, suggestions[cat.id]) { editingId = cat.id } }
                    }
                }
            }
        }
        AppFab(
            text = tr("Nueva categoría", "New category"),
            action = { creating = true },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        )
    }

    editingId?.let { id -> categories.firstOrNull { it.id == id } }?.let { cat ->
        CategoryDialog(
            category = cat,
            onDismiss = { editingId = null },
            onSave = { vm.saveCategory(it) { ok -> if (ok) editingId = null else duplicateName(context) } },
            onDelete = { to -> vm.deleteCategory(cat, to, snackbar); editingId = null },
            suggestionCents = suggestions[cat.id],
            moveTargets = categories,
        )
    }
    if (creating) {
        CategoryDialog(
            category = null,
            onDismiss = { creating = false },
            onSave = { vm.saveCategory(it) { ok -> if (ok) creating = false else duplicateName(context) } },
            onDelete = null,
        )
    }
    if (editingBudget) {
        BudgetDialog(
            current = monthlyBudget,
            suggestion = suggestions.values.sum().takeIf { it > 0 }?.let { Budgets.roundSuggestion(it) },
            onDismiss = { editingBudget = false },
            onSave = { vm.prefs.monthlyBudgetCents = it; editingBudget = false },
        )
    }
}

internal fun duplicateName(context: Context) =
    Toast.makeText(context, tr("Ya hay una categoría con ese nombre", "A category with that name already exists"), Toast.LENGTH_SHORT).show()

/** El presupuesto del mes en grande: lo gastado sobre lo previsto, con la tesela llena hasta donde se va. */
@Composable
private fun BudgetTile(month: YearMonth, spentCents: Long, budgetCents: Long, carriedCents: Long, onEdit: () -> Unit) {
    val title = tr("Presupuesto total del mes", "Total monthly budget")
    val shape = RoundedCornerShape(TileInner)
    if (budgetCents <= 0) {
        Tile(Modifier.fillMaxWidth(), onClick = onEdit, color = MaterialTheme.app.wash) {
            Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Text(tr("¿Cuánto quieres gastar como máximo cada mes?", "What's the most you want to spend each month?"), style = MaterialTheme.typography.bodyMedium)
                }
                Icon(AppIcons.Add, contentDescription = tr("Poner presupuesto", "Set a budget"), modifier = Modifier.padding(start = 12.dp).size(24.dp))
            }
        }
        return
    }
    val pace = Budgets.pace(month, spentCents, budgetCents + carriedCents)
    val left = pace.remainingCents
    val allowance = pace.dailyAllowanceCents
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            .budgetFill(animatedRatio(pace.ratio.coerceIn(0f, 1f)), budgetWash(pace), pace.monthFraction, MaterialTheme.colorScheme.onSurface)
            .clickable(role = Role.Button, onClickLabel = tr("Editar presupuesto", "Edit budget"), onClick = onEdit)
            .padding(18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            Icon(AppIcons.Edit, contentDescription = null, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.height(30.dp))
        FitText(formatCents(spentCents), MaterialTheme.typography.displaySmall.merge(HeroMoneyStyle))
        Text(
            tr("de ${formatCents(pace.limitCents)}", "of ${formatCents(pace.limitCents)}") + " · ${(pace.ratio * 100).toInt()} %",
            style = MaterialTheme.typography.titleSmall,
        )
        Text(
            listOfNotNull(
                when {
                    left < 0 -> tr("Te has pasado ${formatCents(-left)}", "${formatCents(-left)} over budget")
                    allowance != null -> tr("Quedan ${formatCents(left)}, ${formatCents(allowance)} al día", "${formatCents(left)} left, ${formatCents(allowance)} a day")
                    else -> tr("Quedan ${formatCents(left)}", "${formatCents(left)} left")
                },
                if (carriedCents > 0) tr("incluye ${formatCents(carriedCents)} del mes pasado", "includes ${formatCents(carriedCents)} from last month") else null,
            ).joinToString(" · "),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = 10.dp),
        )
    }
}

@Composable
private fun BudgetDialog(current: Long, suggestion: Long?, onDismiss: () -> Unit, onSave: (Long) -> Unit) {
    var text by rememberSaveable { mutableStateOf(if (current > 0) centsToInput(current) else "") }
    val amount = parseUserAmount(text)
    EditorSheet(
        title = tr("Presupuesto del mes", "Monthly budget"),
        onDismiss = onDismiss,
        primaryText = tr("Guardar", "Save"),
        primaryEnabled = text.isBlank() || amount != null,
        onPrimary = { onSave(if (text.isBlank()) 0L else amount!!) },
    ) {
        Text(
            tr("Lo máximo que quieres gastar en total cada mes. Te avisaremos al acercarte y al pasarte.", "The most you want to spend in total each month. We'll warn you when you get close and when you go over."),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        AmountField(value = text, onValueChange = { text = it }, isError = text.isNotBlank() && amount == null)
        if (suggestion != null) {
            HintChip(
                onClick = { text = centsToInput(suggestion) },
                label = { Text(tr("Lo que sueles gastar: ${formatCents(suggestion)}", "What you usually spend: ${formatCents(suggestion)}")) },
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
        }
        if (current > 0) SheetActions(listOf(SheetAction(AppIcons.Delete, tr("Quitar el presupuesto", "Remove the budget"), danger = true) { onSave(0L); onDismiss() }))
    }
}

/** Una categoría con límite: su tesela se llena según lo gastado y dice cuánto queda. */
@Composable
private fun LimitRow(category: Category, spentCents: Long, compliance: Pair<Int, Int>?, carried: Long, onClick: () -> Unit) {
    val limit = (category.monthlyLimitCents ?: 0L) + carried
    val ratio = if (limit > 0) spentCents.toFloat() / limit else 0f
    val left = limit - spentCents
    val state = if (left < 0) tr("Te has pasado ${formatCents(-left)}", "${formatCents(-left)} over") else tr("Quedan ${formatCents(left)}", "${formatCents(left)} left")
    val notes = listOfNotNull(
        if (carried > 0) tr("+${formatCents(carried)} del mes pasado", "+${formatCents(carried)} from last month") else null,
        compliance?.takeIf { it.second > 0 }?.let { (ok, all) -> tr("cumplido $ok de $all meses", "met in $ok of $all months") },
    )
    RankRow(ratio, categoryColor(category), onClick = onClick) {
        RowEmoji(category)
        Column(Modifier.weight(1f)) {
            Text(category.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (ratio >= 0.8f) {
                    Icon(AppIcons.Warning, contentDescription = null, tint = limitColor(ratio), modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                }
                Text(state, style = MaterialTheme.typography.labelMedium)
            }
            if (notes.isNotEmpty()) Text(notes.joinToString(" · ").replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f))
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(formatCents(spentCents), style = MaterialTheme.typography.titleMedium.merge(MoneyStyle))
            Text(tr("de ${formatCents(limit)}", "of ${formatCents(limit)}"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f))
        }
    }
}

/** Una categoría sin límite: lo gastado y, si se sabe, lo que se suele gastar. */
@Composable
private fun FreeRow(category: Category, spentCents: Long, suggestion: Long?, onClick: () -> Unit) {
    RankRow(0f, categoryColor(category), onClick = onClick) {
        RowEmoji(category)
        Column(Modifier.weight(1f)) {
            Text(category.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (suggestion != null) {
                Text(tr("Sueles gastar ${formatCents(suggestion)}", "You usually spend ${formatCents(suggestion)}"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Text(
            if (spentCents > 0) formatCents(spentCents) else "—",
            style = MaterialTheme.typography.titleMedium.merge(MoneyStyle),
            color = if (spentCents > 0) Color.Unspecified else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Icon(AppIcons.Add, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun RowEmoji(category: Category) = Text(category.emoji, fontSize = 22.sp, modifier = Modifier.widthIn(min = 30.dp))
