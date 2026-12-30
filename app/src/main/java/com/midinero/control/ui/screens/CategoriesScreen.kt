package com.midinero.control.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.midinero.control.data.Category
import com.midinero.control.domain.formatCents
import com.midinero.control.domain.tr
import com.midinero.control.ui.LocalSnackbarHostState
import com.midinero.control.ui.MainViewModel
import com.midinero.control.ui.theme.AppIcons

/** Tus categorías: crear, editar, ordenar, ocultar y borrar (pasando sus movimientos a otra). */
@Composable
fun CategoriesScreen(vm: MainViewModel, onBack: () -> Unit) {
    val expense by vm.expenseCategories.collectAsStateWithLifecycle()
    val income by vm.incomeCategories.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = LocalSnackbarHostState.current
    var editingId by rememberSaveable { mutableStateOf<Long?>(null) }
    var creating by rememberSaveable { mutableStateOf(false) }
    var creatingIncome by rememberSaveable { mutableStateOf(false) }
    val all = expense + income

    Box(Modifier.fillMaxSize()) {
        ScreenGrid(bottom = 96.dp) {
            fullLine("header") {
                ScreenHeader(
                    tr("Categorías", "Categories"),
                    subtitle = tr("Crea las tuyas, ordénalas con las flechas y oculta las que no uses.", "Create your own, order them with the arrows and hide the ones you don't use."),
                    onBack = onBack,
                )
            }
            item(key = "expense") {
                Section(tr("Gastos", "Expenses")) {
                    TileGroup { expense.forEachIndexed { i, cat -> CategoryOrderRow(cat, i, expense, vm::reorderCategories) { editingId = cat.id } } }
                }
            }
            item(key = "income") {
                Section(tr("Ingresos", "Income")) {
                    TileGroup {
                        income.forEachIndexed { i, cat -> CategoryOrderRow(cat, i, income, vm::reorderCategories) { editingId = cat.id } }
                        Tile(Modifier.fillMaxWidth(), onClick = { creatingIncome = true }) {
                            Text(
                                tr("+ Nueva categoría de ingresos", "+ New income category"),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 17.dp),
                            )
                        }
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

    all.firstOrNull { it.id == editingId }?.let { cat ->
        CategoryDialog(
            category = cat,
            onDismiss = { editingId = null },
            onSave = { vm.saveCategory(it) { ok -> if (ok) editingId = null else duplicateName(context) } },
            onDelete = { to -> vm.deleteCategory(cat, to, snackbar); editingId = null },
            moveTargets = all,
        )
    }
    if (creating || creatingIncome) {
        val close = { creating = false; creatingIncome = false }
        CategoryDialog(
            category = null,
            onDismiss = close,
            onSave = { vm.saveCategory(it) { ok -> if (ok) close() else duplicateName(context) } },
            onDelete = null,
            isIncome = creatingIncome,
        )
    }
}

/** Una categoría con sus flechas para cambiarla de sitio dentro de [group]. */
@Composable
private fun CategoryOrderRow(category: Category, index: Int, group: List<Category>, onReorder: (List<Long>) -> Unit, onClick: () -> Unit) {
    fun move(delta: Int) {
        val ids = group.map { it.id }.toMutableList()
        val target = index + delta
        if (target !in ids.indices) return
        ids.add(target, ids.removeAt(index))
        onReorder(ids)
    }
    ListTile(
        title = category.name,
        detail = listOfNotNull(
            tr("Oculta", "Hidden").takeIf { category.hidden },
            category.monthlyLimitCents?.takeIf { it > 0 }?.let { tr("Límite ${formatCents(it)}", "Limit ${formatCents(it)}") },
        ).joinToString(" · "),
        titleColor = if (category.hidden) MaterialTheme.colorScheme.onSurfaceVariant else Color.Unspecified,
        onClick = onClick,
        trailing = {
            Row {
                MoveButton(AppIcons.Up, tr("Subir ${category.name}", "Move ${category.name} up"), enabled = index > 0) { move(-1) }
                MoveButton(AppIcons.Down, tr("Bajar ${category.name}", "Move ${category.name} down"), enabled = index < group.lastIndex) { move(1) }
            }
        },
    ) { Box(Modifier.alpha(if (category.hidden) 0.45f else 1f)) { CategoryBadge(category, size = 42) } }
}

/** Flecha para cambiar algo de sitio en una lista. */
@Composable
internal fun MoveButton(icon: ImageVector, description: String, enabled: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled) { Icon(icon, contentDescription = description, modifier = Modifier.size(18.dp)) }
}
