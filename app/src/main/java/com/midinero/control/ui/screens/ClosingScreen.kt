package com.midinero.control.ui.screens

import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.midinero.control.data.Category
import com.midinero.control.domain.MonthClosing
import com.midinero.control.domain.centsToInput
import com.midinero.control.domain.formatCents
import com.midinero.control.domain.longName
import com.midinero.control.domain.monthName
import com.midinero.control.domain.parseUserAmount
import com.midinero.control.domain.rangeLabel
import com.midinero.control.domain.roundMoney
import com.midinero.control.domain.shortMoney
import com.midinero.control.domain.tr
import com.midinero.control.ui.ClosingViewModel
import com.midinero.control.ui.GoalWithProgress
import com.midinero.control.ui.GoalsViewModel
import com.midinero.control.ui.LocalSnackbarHostState
import com.midinero.control.ui.MainViewModel
import com.midinero.control.ui.theme.AppIcons
import com.midinero.control.ui.theme.BudgetColors
import com.midinero.control.ui.theme.app
import java.time.YearMonth

/** El cierre de un mes: lo gastado frente a lo normal, lo que ha sobrado, para pasarlo a una meta con un toque, y en qué te saliste. */
@Composable
fun ClosingScreen(
    vm: MainViewModel,
    month: YearMonth,
    onBack: () -> Unit,
    onOpenGoals: () -> Unit,
    onOpenRecurring: () -> Unit,
    onOpenLimits: () -> Unit,
    onOpenStats: () -> Unit,
    closingVm: ClosingViewModel = viewModel(),
    goalsVm: GoalsViewModel = viewModel(),
) {
    val closing by remember(month) { closingVm.closing(month) }.collectAsStateWithLifecycle(null)
    val goals by goalsVm.goals.collectAsStateWithLifecycle()
    val categories by vm.expenseCategories.collectAsStateWithLifecycle()
    val snackbar = LocalSnackbarHostState.current
    LaunchedEffect(month) { closingVm.seen(month) }

    ScreenGrid {
        fullLine("header") { ScreenHeader(tr("Cierre de ${month.longName()}", "How ${month.longName()} closed"), subtitle = month.rangeLabel(), onBack = onBack) }
        val c = closing ?: return@ScreenGrid
        item(key = "spent") { Spent(c) }
        item(key = "left") {
            Section(tr("Lo que ha sobrado", "What's left over")) {
                Leftover(c, goals.filter { !it.goal.archived }, { goal, cents -> closingVm.save(month, goal.goal, cents, snackbar) }, onOpenGoals, onOpenRecurring, onOpenLimits)
            }
        }
        if (c.standouts.isNotEmpty()) item(key = "standouts") {
            Section(tr("Lo que se salió de lo normal", "What stood out")) {
                TileGroup {
                    c.standouts.forEach { s ->
                        val category = categories.firstOrNull { it.id == s.categoryId }
                        ListTile(
                            title = categoryName(category), detail = s.label().replaceFirstChar { it.uppercase() },
                            detailColor = if (s.deltaCents > 0) BudgetColors.over else BudgetColors.ok, value = formatCents(s.projectedCents),
                        ) { CategoryBadge(category) }
                    }
                }
            }
        }
        if (c.limits > 0) item(key = "limits") { Section(tr("Tus límites", "Your limits")) { Limits(c.limits, c.over) } }
        item(key = "more") {
            TileGroup {
                ActionRow(tr("Ver ${month.monthName()} en Análisis", "See ${month.monthName()} in Insights"), icon = AppIcons.Bars) { vm.setMonth(month); onOpenStats() }
            }
        }
    }
}

@Composable
private fun Spent(c: MonthClosing) = TileGroup {
    HeroTile(tr("Gastaste", "You spent"), c.spentCents, Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        c.vsUsual?.let { Text(it.label().replaceFirstChar { l -> l.uppercase() }, style = MaterialTheme.typography.labelLarge) }
    }
    if (c.incomeCents > 0) FigureTile(tr("Ingresos", "Income"), null, "+" + formatCents(c.incomeCents), color = BudgetColors.ok)
    if (c.budgetCents > 0) {
        val left = c.budgetCents - c.spentCents
        FigureTile(
            tr("Presupuesto", "Budget"), if (left >= 0) tr("Te sobraron ${formatCents(left)}", "${formatCents(left)} left") else tr("Te pasaste ${formatCents(-left)}", "${formatCents(-left)} over"),
            formatCents(c.budgetCents),
        )
    }
}

/** Lo que sobró y tus metas: al tocar una, se aparta para ella. */
@Composable
private fun Leftover(
    c: MonthClosing, goals: List<GoalWithProgress>, onSave: (GoalWithProgress, Long) -> Unit, onOpenGoals: () -> Unit, onOpenRecurring: () -> Unit, onOpenLimits: () -> Unit,
) {
    val left = c.leftCents
    if (left == null) {
        TileGroup {
            PlainTile { SettingText(tr("Para saber cuánto te sobra cada mes, apunta lo que ingresas o pon un presupuesto.", "To know what you have left each month, log your income or set a budget.")) }
            ActionRow(tr("Añadir la nómina a tus fijos", "Add your salary to Recurring"), icon = AppIcons.Repeat, onClick = onOpenRecurring)
            ActionRow(tr("Poner un presupuesto", "Set a budget"), icon = AppIcons.Gauge, onClick = onOpenLimits)
        }
        return
    }
    // Al apartar algo, propone lo que queda
    var text by rememberSaveable(left) { mutableStateOf(centsToInput(left.coerceAtLeast(0))) }
    val cents = parseUserAmount(text)?.takeIf { it > 0 }
    TileGroup {
        ListTile(
            title = c.leftLine().orEmpty(), detailLines = 3,
            detail = when {
                c.savedCents > 0 -> tr("Ya has apartado ${formatCents(c.savedCents)} de ese mes para tus metas.", "You've already put aside ${formatCents(c.savedCents)} of that month for your goals.")
                left > 0 && c.incomeCents > 0 -> tr("Es lo que ingresaste menos lo que gastaste.", "That's what you earned minus what you spent.")
                left > 0 -> tr("Es lo que no gastaste del presupuesto.", "That's what you didn't spend of the budget.")
                else -> null
            },
            color = if (left >= 0) MaterialTheme.app.okWash else MaterialTheme.app.warningWash,
        ) { IconBadge(if (left >= 0) AppIcons.Piggy else AppIcons.Warning, if (left >= 0) SectionColors.goals else SectionColors.limits) }
    }
    if (left <= 0) return
    if (goals.isEmpty()) {
        TileGroup(Modifier.padding(top = 14.dp)) {
            ActionRow(tr("Crear una meta para apartarlo", "Create a goal to put it towards"), tr("Un viaje, el coche, un colchón para imprevistos…", "A trip, a car, a rainy-day fund…"), icon = AppIcons.Trophy, onClick = onOpenGoals)
        }
        return
    }
    FieldLabel(tr("¿Para qué meta lo apartas?", "Which goal is it for?"))
    TileGroup {
        goals.forEach { g ->
            ListTile(
                title = g.goal.name,
                detail = tr("${shortMoney(g.progress.savedCents)} de ${shortMoney(g.progress.targetCents)}", "${shortMoney(g.progress.savedCents)} of ${shortMoney(g.progress.targetCents)}"),
                detailLines = 2,
                trailing = {
                    TonalButton(onClick = { cents?.let { onSave(g, it) } }, enabled = cents != null) {
                        Text(if (cents != null) tr("Apartar ${roundMoney(cents)}", "Put ${roundMoney(cents)} in") else tr("Apartar", "Put in"))
                    }
                },
            ) { EmojiBadge(g.goal.emoji, color = goalColor(g.goal.id)) }
        }
    }
    MoneyField(text, { text = it }, tr("Cuánto apartas", "How much to put aside"), isError = text.isNotEmpty() && cents == null, modifier = Modifier.padding(top = 14.dp))
}

@Composable
private fun Limits(count: Int, over: List<Pair<Category, Long>>) = TileGroup {
    if (over.isEmpty()) ListTile(
        if (count == 1) tr("Cumpliste tu límite", "You kept to your limit") else tr("Cumpliste tus $count límites", "You kept to your $count limits"), detail = null, color = MaterialTheme.app.okWash,
    ) { IconBadge(AppIcons.CheckCircle, SectionColors.goals) }
    else {
        over.forEach { (category, cents) ->
            ListTile(category.name, tr("Te pasaste ${formatCents(cents)}", "${formatCents(cents)} over"), detailColor = BudgetColors.over) { CategoryBadge(category) }
        }
        val kept = count - over.size
        if (kept > 0) PlainTile { SettingText(if (kept == 1) tr("El otro límite lo cumpliste.", "You kept to the other one.") else tr("Los otros $kept límites los cumpliste.", "You kept to the other $kept limits.")) }
    }
}
