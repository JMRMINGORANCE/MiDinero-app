package com.midinero.control.ui.screens

import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.midinero.control.domain.Tags.TagTotal
import com.midinero.control.domain.dateOf
import com.midinero.control.domain.formatCents
import com.midinero.control.domain.shortLabel
import com.midinero.control.domain.tr
import com.midinero.control.ui.MainViewModel
import com.midinero.control.ui.theme.AppIcons
import kotlin.math.absoluteValue

/** Tus etiquetas (#cumpleaños, #coche…) con lo gastado en cada una; al tocar una, sus movimientos. */
@Composable
fun TagsSheet(vm: MainViewModel, onDismiss: () -> Unit) {
    val totals by vm.tagTotals.collectAsState(initial = null)
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val tag = selected?.let { k -> totals?.firstOrNull { it.key == k } }
    if (tag != null) {
        TagMovements(tag, vm, onBack = { selected = null }, onDismiss)
        return
    }
    ListSheet(
        tr("Etiquetas", "Tags"), onDismiss,
        top = {
            SheetText(
                tr(
                    "Escribe #etiquetas en la nota de un gasto para juntar gastos de categorías distintas: #cumpleaños, #coche, #trabajo… También puedes buscarlas en el buscador.",
                    "Write #tags in an expense's note to group expenses from different categories: #birthday, #car, #work… You can also search for them.",
                ),
            )
        },
    ) {
        val list = totals ?: return@ListSheet
        if (list.isEmpty()) item { SheetText(tr("Aún no has usado ninguna etiqueta.", "You haven't used any tags yet.")) }
        itemsIndexed(list, key = { _, t -> t.key }) { i, t ->
            ListTile(
                title = "#${t.label}",
                detail = if (t.count == 1) tr("1 gasto", "1 expense") else tr("${t.count} gastos", "${t.count} expenses"),
                modifier = Modifier.grouped(i, list.size),
                value = formatCents(t.totalCents),
                onClick = { selected = t.key },
                chevron = true,
            ) { IconBadge(AppIcons.Hash, itemColor(t.key.hashCode().absoluteValue.toLong())) }
        }
    }
}

/** Los movimientos de una etiqueta. */
@Composable
private fun TagMovements(tag: TagTotal, vm: MainViewModel, onBack: () -> Unit, onDismiss: () -> Unit) {
    val categories by vm.expenseCategories.collectAsStateWithLifecycle()
    val byId = categories.associateBy { it.id }
    val flow = remember(tag.key) { vm.taggedExpenses(tag.key) }
    val movements by flow.collectAsState(initial = emptyList())
    ListSheet(
        "#${tag.label}", onDismiss,
        action = { QuietButton(onClick = onBack) { Text(tr("Todas", "All")) } },
        top = { SheetText(tr("${formatCents(tag.totalCents)} en ${if (tag.count == 1) "1 gasto" else "${tag.count} gastos"}", "${formatCents(tag.totalCents)} in ${if (tag.count == 1) "1 expense" else "${tag.count} expenses"}")) },
    ) {
        itemsIndexed(movements, key = { _, e -> e.id }) { i, e ->
            val category = e.categoryId?.let { byId[it] }
            ListTile(
                title = e.merchant,
                detail = listOfNotNull(dateOf(e.timestamp).shortLabel(), category?.name, e.note.takeIf { it.isNotBlank() }).joinToString(" · "),
                modifier = Modifier.grouped(i, movements.size),
                value = (if (e.isIncome) "+" else "") + formatCents(e.amountCents),
            ) { MerchantBadge(e.merchant, category) }
        }
    }
}
