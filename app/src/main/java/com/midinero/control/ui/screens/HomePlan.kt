package com.midinero.control.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.midinero.control.data.Category
import com.midinero.control.data.RecurringExpense
import com.midinero.control.data.Trip
import com.midinero.control.domain.PersonBalance
import com.midinero.control.domain.Recurrence
import com.midinero.control.domain.TripStats
import com.midinero.control.domain.TripStatus
import com.midinero.control.domain.formatCents
import com.midinero.control.domain.percentLabel
import com.midinero.control.domain.shortLabel
import com.midinero.control.domain.tr
import com.midinero.control.ui.GoalWithProgress
import com.midinero.control.ui.theme.AppIcons
import com.midinero.control.ui.theme.MoneyStyle
import com.midinero.control.ui.theme.Motif
import java.time.LocalDate

// «Tu plan» en Inicio: cada sección abre con su tesela de color y debajo lleva sus filas.

/** Fila de «Tu plan»: distintivo, dos líneas, un importe y, si hace falta, una barra. */
@Composable
private fun PlanRow(
    title: String,
    detail: String,
    amount: String?,
    onClick: () -> Unit,
    bar: (@Composable () -> Unit)? = null,
    badge: @Composable () -> Unit,
) {
    Tile(Modifier.fillMaxWidth(), onClick = onClick) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            badge()
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (amount != null) Text(amount, style = MaterialTheme.typography.titleSmall.merge(MoneyStyle), modifier = Modifier.padding(start = 10.dp))
                }
                if (bar != null) { Column(Modifier.padding(top = 7.dp)) { bar() } }
            }
        }
    }
}

@Composable
private fun Emoji(text: String) = Text(text, fontSize = 22.sp, modifier = Modifier.widthIn(min = 34.dp))

@Composable
internal fun RecurringPlanCard(activeRecurring: List<RecurringExpense>, categoryById: Map<Long, Category>, onOpenRecurring: () -> Unit, modifier: Modifier = Modifier) {
    TileGroup(modifier) {
        SectionBanner(
            AppIcons.Repeat, SectionColors.recurring, Motif.SAIL, tr("Cargos fijos", "Recurring"), onOpenRecurring,
            value = if (activeRecurring.isEmpty()) null else formatCents(activeRecurring.sumOf { Recurrence.monthlyEquivalentCents(it) }) + tr("/mes", "/month"),
            text = if (activeRecurring.isEmpty()) tr("Añade el alquiler, Netflix, Spotify… y se apuntarán solos cada mes.", "Add your rent, Netflix, Spotify… and they'll be logged automatically every month.") else null,
        )
        activeRecurring.sortedBy { it.nextDueEpochDay }.take(3).forEach { r ->
            PlanRow(r.name, Recurrence.nextLabel(r), formatCents(r.amountCents), onOpenRecurring) {
                MerchantBadge(r.name, r.categoryId?.let { categoryById[it] }, size = 38)
            }
        }
    }
}

@Composable
internal fun GoalsPlanCard(goals: List<GoalWithProgress>, onOpenGoals: () -> Unit, modifier: Modifier = Modifier) {
    val active = goals.filter { !it.goal.archived }
    TileGroup(modifier) {
        SectionBanner(
            AppIcons.Trophy, SectionColors.goals, Motif.FLOWER, tr("Metas de ahorro", "Savings goals"), onOpenGoals,
            value = if (active.isEmpty()) null else formatCents(active.sumOf { it.progress.savedCents }),
            text = if (active.isEmpty()) tr("Aparta dinero para un viaje, el coche o un colchón de emergencias.", "Put money aside for a trip, a car or an emergency fund.") else null,
        )
        active.take(3).forEach { g ->
            PlanRow(
                g.goal.name,
                tr("${formatCents(g.progress.savedCents)} ahorrado", "${formatCents(g.progress.savedCents)} saved"),
                percentLabel((g.progress.ratio * 100).toInt().coerceAtMost(100)),
                onOpenGoals,
                bar = { RankBar(g.progress.ratio, SectionColors.goals) },
            ) { Emoji(g.goal.emoji) }
        }
    }
}

@Composable
internal fun TripsPlanCard(trips: List<Trip>, tripTotals: Map<Long, Long>, onOpenTrips: () -> Unit, onOpenTrip: (Long) -> Unit, modifier: Modifier = Modifier) {
    val today = LocalDate.now()
    val current = trips.filter { TripStats.status(it, today) != TripStatus.FINISHED }.sortedBy { it.startDay }.take(2)
    TileGroup(modifier) {
        SectionBanner(
            AppIcons.Plane, SectionColors.trips, Motif.PINWHEEL, tr("Viajes y eventos", "Trips and events"), onOpenTrips,
            text = if (current.isEmpty()) tr("¿Vacaciones o una boda a la vista? Dales su propio presupuesto.", "Holidays or a wedding coming up? Give them their own budget.") else null,
        )
        current.forEach { t ->
            val spent = tripTotals[t.id] ?: 0L
            val budget = t.budgetCents?.takeIf { it > 0 }
            val upcoming = TripStats.status(t, today) == TripStatus.UPCOMING
            PlanRow(
                t.name,
                listOfNotNull(
                    if (upcoming) tr("Empieza el ${LocalDate.ofEpochDay(t.startDay).shortLabel()}", "Starts on ${LocalDate.ofEpochDay(t.startDay).shortLabel()}") else tr("En curso", "In progress"),
                    budget?.let { tr("de ${formatCents(it)}", "of ${formatCents(it)}") },
                ).joinToString(" · "),
                formatCents(spent),
                { onOpenTrip(t.id) },
                bar = budget?.let { b -> { BudgetBar(animatedRatio(spent.toFloat() / b), limitColor(spent.toFloat() / b), height = 8) } },
            ) { Emoji(t.emoji) }
        }
    }
}

@Composable
internal fun DebtsPlanCard(debtBalances: List<PersonBalance>, onOpenDebts: () -> Unit, modifier: Modifier = Modifier) {
    val owed = debtBalances.filter { it.balanceCents > 0 }.sumOf { it.balanceCents }
    val owe = -debtBalances.filter { it.balanceCents < 0 }.sumOf { it.balanceCents }
    TileGroup(modifier) {
        SectionBanner(
            AppIcons.People, SectionColors.debts, Motif.SCALES, tr("Cuentas con amigos", "Split with friends"), onOpenDebts,
            text = listOfNotNull(
                if (owed > 0) tr("Te deben ${formatCents(owed)}", "You're owed ${formatCents(owed)}") else null,
                if (owe > 0) tr("debes ${formatCents(owe)}", "you owe ${formatCents(owe)}") else null,
            ).joinToString(" · ").replaceFirstChar { it.uppercase() },
        )
    }
}
