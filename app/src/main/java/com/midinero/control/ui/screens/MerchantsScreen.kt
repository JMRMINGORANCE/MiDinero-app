package com.midinero.control.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.midinero.control.data.Category
import com.midinero.control.domain.MerchantStat
import com.midinero.control.domain.dateOf
import com.midinero.control.domain.formatCents
import com.midinero.control.domain.percentLabel
import com.midinero.control.domain.tr
import com.midinero.control.ui.MainViewModel
import com.midinero.control.ui.theme.MoneyStyle
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Dónde se va el dinero: los comercios de más a menos gasto, con cuántas veces, el ticket medio y la última visita. */
@Composable
fun MerchantsScreen(vm: MainViewModel, onBack: () -> Unit, onOpenMerchant: (String) -> Unit) {
    val periods = listOf(30 to tr("30 días", "30 days"), 90 to tr("3 meses", "3 months"), 365 to tr("1 año", "1 year"), 0 to tr("Todo", "All"))
    var selected by rememberSaveable { mutableIntStateOf(1) }
    val days = periods[selected].first
    val flow = remember(days) { vm.merchantRanking(days) }
    val ranking by flow.collectAsState(initial = null)
    val categories by vm.expenseCategories.collectAsStateWithLifecycle()
    val byId = remember(categories) { categories.associateBy { it.id } }
    val list = ranking.orEmpty()

    ScreenGrid {
        fullLine("header") {
            ScreenHeader(
                tr("Comercios", "Merchants"),
                subtitle = tr("Dónde se va tu dinero, de más a menos.", "Where your money goes, from most to least."),
                onBack = onBack,
            )
        }
        fullLine("periods") { SegmentedTabs(periods.map { it.second }, selected, { selected = it }) }
        if (ranking != null && list.isEmpty()) fullLine("empty") {
            EmptyState("🏪", tr("Sin gastos en este periodo", "No expenses in this period"), tr("Prueba con un periodo más largo.", "Try a longer period."))
        }
        if (list.isNotEmpty()) {
            val top = list.first()
            fullLine("figures") {
                val total = list.sumOf { it.totalCents }.coerceAtLeast(1)
                TileGrid(count = 2, columns = 2) { i, tile ->
                    if (i == 0) StatTile(tr("Comercios", "Merchants"), list.size.toString(), null, tile)
                    else StatTile(tr("Donde más", "Top"), top.name, "${formatCents(top.totalCents)} · ${percentLabel(top.totalCents * 100 / total)}", tile)
                }
            }
            fullLine("ranking") {
                PagedTiles(list) { m -> MerchantRankRow(m, m.totalCents.toFloat() / top.totalCents.coerceAtLeast(1), byId[m.categoryId]) { onOpenMerchant(m.key) } }
            }
        }
    }
}

@Composable
private fun MerchantRankRow(m: MerchantStat, share: Float, category: Category?, onClick: () -> Unit) {
    val last = when (val ago = ChronoUnit.DAYS.between(dateOf(m.lastTimestamp), LocalDate.now())) {
        0L -> tr("hoy", "today")
        1L -> tr("ayer", "yesterday")
        else -> tr("hace $ago días", "$ago days ago")
    }
    val times = if (m.count == 1) tr("1 vez", "once") else tr("${m.count} veces", "${m.count} times")
    RankRow(share, categoryColor(category), onClick = onClick) {
        MerchantBadge(m.name, category, size = 40)
        Column(Modifier.weight(1f)) {
            Text(m.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "$times · $last",
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(formatCents(m.totalCents), style = MaterialTheme.typography.titleMedium.merge(MoneyStyle))
            if (m.count > 1) Text(tr("media ${formatCents(m.averageCents)}", "avg ${formatCents(m.averageCents)}"), style = MaterialTheme.typography.labelSmall)
        }
    }
}
