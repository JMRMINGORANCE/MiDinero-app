package com.midinero.control.ui.screens

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.midinero.control.domain.Categorizer
import com.midinero.control.domain.CategoryNames
import com.midinero.control.domain.CustomMerchants
import com.midinero.control.domain.MerchantCatalog
import com.midinero.control.domain.tr
import com.midinero.control.ui.MainViewModel
import com.midinero.control.ui.theme.AppIcons

/** Los comercios que MiDinero reconoce desde el primer día, por categoría y con buscador; los tuyos, delante. */
@Composable
fun KnownMerchantsSheet(vm: MainViewModel, onDismiss: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val q = Categorizer.normalize(query)
    val mine by vm.customMerchants.collectAsStateWithLifecycle()
    val categories by vm.expenseCategories.collectAsStateWithLifecycle()
    // null: cerrado; nombre vacío: comercio nuevo
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    val shownMine = mine.filter { m -> q.isBlank() || CustomMerchants.patterns(m).any { Categorizer.normalize(it).contains(q) } }
    val groups = remember(q) {
        MerchantCatalog.all
            .filter { m -> q.isBlank() || m.aliases.any { it.contains(q) } || Categorizer.normalize(CategoryNames.localized(m.category)).contains(q) }
            .sortedBy { Categorizer.normalize(it.name) }
            .groupBy { it.category }
            .toSortedMap(compareBy { CategoryNames.localized(it) })
    }
    ListSheet(
        tr("Comercios que ya conoce", "Merchants it already knows"), onDismiss,
        top = {
            SheetText(
                tr(
                    "${MerchantCatalog.all.size} comercios habituales: sus pagos se clasifican solos y se muestran con su nombre limpio. Si cambias la categoría de uno, manda la tuya.",
                    "${MerchantCatalog.all.size} common merchants: their payments are sorted automatically and shown with a clean name. If you change one's category, yours wins.",
                ),
            )
            SheetSearch(query, tr("Buscar comercio o categoría", "Search merchant or category")) { query = it }
        },
    ) {
        item(key = "mine_header") {
            SheetGroupTitle(tr("Tus comercios", "Your merchants") + if (mine.isNotEmpty()) " · ${mine.size}" else "") {
                QuietButton(onClick = { editing = query.trim() }) {
                    Icon(AppIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(tr("Añadir", "Add"))
                }
            }
        }
        if (mine.isEmpty()) item(key = "mine_empty") {
            SheetText(
                tr(
                    "Añade el bar de tu barrio o cualquier comercio con una foto de tu móvil. También puedes tocar uno de la lista para ponerle tu foto.",
                    "Add your local bar or any merchant with a photo from your phone. You can also tap one on the list to give it your photo.",
                ),
            )
        }
        itemsIndexed(shownMine, key = { _, m -> "mine_${m.id}" }) { i, m ->
            val category = categories.firstOrNull { it.id == m.categoryId }
            ListTile(
                title = m.name,
                detail = listOfNotNull(category?.name, m.aliases.takeIf { it.isNotBlank() }).joinToString(" · ").ifEmpty { null },
                modifier = Modifier.grouped(i, shownMine.size),
                onClick = { editing = m.name },
                chevron = true,
            ) { CustomMerchantBadge(m, category, size = 42) }
        }
        if (groups.isEmpty()) item(key = "none") {
            SheetText(tr("No está en la lista. Añádelo arriba en «Tus comercios» o crea una regla.", "Not on the list. Add it above under “Your merchants” or create a rule."))
        }
        groups.forEach { (category, merchants) ->
            item(key = "h_$category") { SheetGroupTitle("${CategoryNames.localized(category)} · ${merchants.size}") }
            itemsIndexed(merchants, key = { _, m -> m.name }) { i, m ->
                ListTile(title = m.name, detail = null, modifier = Modifier.grouped(i, merchants.size), onClick = { editing = m.name }) { MerchantBadge(m.name, null) }
            }
        }
    }
    editing?.let { name ->
        val existing = mine.firstOrNull { it.name.equals(name, ignoreCase = true) }
        CustomMerchantEditor(
            existing = existing,
            initialName = name,
            categories = categories,
            onDismiss = { editing = null },
            onSave = { merchant, done -> vm.saveCustomMerchant(merchant, done) },
            onDelete = existing?.let { { vm.deleteCustomMerchant(it) } },
        )
    }
}
