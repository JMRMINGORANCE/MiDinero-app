package com.midinero.control.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.midinero.control.domain.dateOf
import com.midinero.control.domain.formatCents
import com.midinero.control.domain.label
import com.midinero.control.domain.monthOf
import com.midinero.control.domain.shortLabel
import com.midinero.control.domain.tr
import com.midinero.control.ui.MainViewModel
import com.midinero.control.ui.theme.AppIcons

/** Buscar en todos los meses por comercio, nota, categoría o importe. */
@Composable
fun SearchScreen(vm: MainViewModel, onBack: () -> Unit) {
    val text by vm.search.collectAsStateWithLifecycle()
    val results by vm.searchResults.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val expenseCategories by vm.expenseCategories.collectAsStateWithLifecycle()
    val incomeCategories by vm.incomeCategories.collectAsStateWithLifecycle()
    val merchants by vm.merchants.collectAsStateWithLifecycle()
    val trips by vm.trips.collectAsStateWithLifecycle()
    val byId = categories.associateBy { it.id }
    var editingId by rememberSaveable { mutableStateOf<Long?>(null) }
    val focus = remember { FocusRequester() }
    val recent = remember(text.isEmpty()) { vm.prefs.recentSearches }

    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    // El campo se queda arriba al desplazar los resultados
    Column(Modifier.fillMaxSize().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ActionCluster { RoundAction(AppIcons.Back, tr("Volver", "Back"), onBack) }
            AppField(
                value = text,
                onValueChange = vm::setSearch,
                placeholder = { Text(tr("Comercio, importe o fecha", "Merchant, amount or date")) },
                leadingIcon = { Icon(AppIcons.Search, contentDescription = null, modifier = Modifier.size(21.dp)) },
                trailingIcon = if (text.isEmpty()) null else ({
                    IconButton(onClick = { vm.setSearch("") }) { Icon(AppIcons.Close, contentDescription = tr("Borrar búsqueda", "Clear search"), modifier = Modifier.size(18.dp)) }
                }),
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { vm.rememberSearch(text) }),
                modifier = Modifier.weight(1f).focusRequester(focus),
            )
        }
        ScreenGrid(modifier = Modifier.weight(1f)) {
            if (text.isBlank()) {
                fullLine("tips") { SearchTips(recent, vm::setSearch) }
                return@ScreenGrid
            }
            fullLine("count") {
                val spent = results.filter { !it.isIncome }.sumOf { it.amountCents }
                Text(
                    if (results.isEmpty()) tr("Nada coincide con «${text.trim()}».", "Nothing matches “${text.trim()}”.")
                    else "${results.size}${if (results.size >= 300) "+" else ""} ${if (results.size == 1) tr("movimiento", "transaction") else tr("movimientos", "transactions")}" +
                        if (spent > 0) tr(" · ${formatCents(spent)} en gastos", " · ${formatCents(spent)} in expenses") else "",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            results.groupBy { monthOf(it.timestamp) }.forEach { (month, list) ->
                item(key = "m_$month") {
                    Section(month.label(), hint = list.filter { !it.isIncome }.sumOf { it.amountCents }.takeIf { it > 0 }?.let { formatCents(it) }) {
                        PagedTiles(list) { e ->
                            val category = e.categoryId?.let { byId[it] }
                            MovementTile(e, category, listOfNotNull(dateOf(e.timestamp).shortLabel(), category?.name, e.note.takeIf { it.isNotBlank() }).joinToString(" · ")) {
                                vm.rememberSearch(text)
                                editingId = e.id
                            }
                        }
                    }
                }
            }
        }
    }

    results.firstOrNull { it.id == editingId }?.let { old ->
        ExpenseEditorDialog(
            expense = old,
            categories = expenseCategories,
            incomeCategories = incomeCategories,
            merchantSuggestions = merchants,
            trips = trips,
            rateFor = vm.prefs::rateFor,
            onCreateCategory = vm::createCategory,
            onDismiss = { editingId = null },
            onSave = { d ->
                vm.updateExpense(old, d)
                editingId = null
            },
            onDelete = {
                editingId = null
                vm.deleteExpense(old)
            },
        )
    }
}

/** Antes de escribir: lo que se puede buscar, con ejemplos que se tocan, y las últimas búsquedas. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SearchTips(recent: List<String>, onPick: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (recent.isNotEmpty()) Section(tr("Recientes", "Recent")) {
            TileGroup {
                recent.forEach { r ->
                    Tile(Modifier.fillMaxWidth(), onClick = { onPick(r) }) {
                        Row(Modifier.padding(horizontal = 16.dp, vertical = 15.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(AppIcons.Clock, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                            Text(r, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 14.dp))
                        }
                    }
                }
            }
        }
        TileGroup {
            PlainTile {
                Text(tr("Busca en todos tus meses", "Search across all your months"), style = MaterialTheme.typography.titleMedium)
                SettingText(
                    tr("Por comercio, nota o categoría, y también por importe y por fecha. Todo se combina: «amazon >30 septiembre».", "By merchant, note or category, and also by amount and date. Everything combines: “amazon >30 september”."),
                )
                SearchExamples(tr("Importes", "Amounts"), listOf(tr("12,50", "12.50"), ">50", "<10", "20-40"), onPick)
                SearchExamples(tr("Fechas", "Dates"), listOf(tr("ayer", "yesterday"), tr("septiembre", "september"), "12/09", tr("mes pasado", "last month")), onPick)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SearchExamples(title: String, examples: List<String>, onPick: (String) -> Unit) {
    Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 14.dp, bottom = 6.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        examples.forEach { e -> HintChip(onClick = { onPick(e) }, label = { Text(e) }) }
    }
}
