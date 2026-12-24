package com.midinero.control.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.midinero.control.data.Category
import com.midinero.control.data.CustomRule
import com.midinero.control.data.RuleMatch
import com.midinero.control.domain.RuleMatcher
import com.midinero.control.domain.tr
import com.midinero.control.ui.LocalSnackbarHostState
import com.midinero.control.ui.MainViewModel
import com.midinero.control.ui.theme.AppIcons
import kotlinx.coroutines.launch

private val matchLabels get() = listOf(RuleMatch.CONTAINS to tr("Contiene", "Contains"), RuleMatch.STARTS_WITH to tr("Empieza por", "Starts with"), RuleMatch.EXACT to tr("Es igual a", "Equals"))

/** Tus reglas: cómo clasificar y cómo llamar a un comercio según su texto. */
@Composable
fun RulesScreen(vm: MainViewModel, onBack: () -> Unit, initialPattern: String? = null) {
    val rules by vm.customRules.collectAsStateWithLifecycle()
    val categories by vm.expenseCategories.collectAsStateWithLifecycle()
    val byId = categories.associateBy { it.id }
    var editingId by rememberSaveable { mutableStateOf<Long?>(null) }
    var creating by rememberSaveable { mutableStateOf(initialPattern != null) }
    val snackbar = LocalSnackbarHostState.current
    val scope = rememberCoroutineScope()

    fun save(rule: CustomRule, apply: Boolean) {
        vm.saveCustomRule(rule, apply) { n ->
            scope.launch {
                snackbar.showSnackbar(
                    if (apply) tr("Regla guardada", "Rule saved") + " · " + (if (n == 1) tr("1 gasto actualizado", "1 expense updated") else tr("$n gastos actualizados", "$n expenses updated")) else tr("Regla guardada", "Rule saved")
                )
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        ScreenGrid(bottom = 96.dp) {
            fullLine("header") {
                ScreenHeader(
                    tr("Tus reglas", "Your rules"),
                    subtitle = tr("Di a MiDinero cómo clasificar y cómo llamar a tus comercios. Mandan sobre lo aprendido.", "Tell MiDinero how to categorise and name your merchants. They take priority over what it has learned."),
                    onBack = onBack,
                )
            }
            if (rules.isEmpty()) fullLine("empty") {
                EmptyState(
                    emoji = "🧩",
                    title = tr("No tienes reglas todavía", "No rules yet"),
                    text = tr("Por ejemplo: si el comercio contiene «amzn», categoría Compras y llamarlo «Amazon».", "For example: if the merchant contains “amzn”, category Shopping and name it “Amazon”."),
                )
            } else fullLine("rules") {
                TileGroup {
                    rules.forEach { r ->
                        val category = r.categoryId?.let { byId[it] }
                        ListTile(
                            title = "${matchLabels.first { it.first == r.match }.second} «${r.pattern}»",
                            detail = listOfNotNull(
                                category?.let { "→ ${it.name}" },
                                r.renameTo?.takeIf { it.isNotBlank() }?.let { tr("se llamará «$it»", "will be named “$it”") },
                                if (r.priority > 0) tr("prioridad alta", "high priority") else null,
                            ).joinToString(" · "),
                            detailLines = 2,
                            onClick = { editingId = r.id },
                            chevron = true,
                        ) { if (category != null) CategoryBadge(category) else IconBadge(AppIcons.Edit, SectionColors.rules, 44.dp) }
                    }
                }
            }
        }
        AppFab(
            text = tr("Nueva regla", "New rule"),
            action = { creating = true },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        )
    }

    if (creating) {
        RuleDialog(
            rule = CustomRule(pattern = initialPattern.orEmpty()),
            isNew = true,
            categories = categories,
            onCreateCategory = vm::createCategory,
            onDismiss = { creating = false },
            onSave = { r, apply -> save(r, apply); creating = false },
        )
    }
    rules.firstOrNull { it.id == editingId }?.let { r ->
        RuleDialog(
            rule = r,
            isNew = false,
            categories = categories,
            onCreateCategory = vm::createCategory,
            onDismiss = { editingId = null },
            onSave = { updated, apply -> save(updated, apply); editingId = null },
            onDelete = { vm.deleteCustomRule(r); editingId = null },
        )
    }
}

@Composable
private fun RuleDialog(
    rule: CustomRule,
    isNew: Boolean,
    categories: List<Category>,
    onCreateCategory: (Category, (Long?) -> Unit) -> Unit,
    onDismiss: () -> Unit,
    onSave: (CustomRule, Boolean) -> Unit,
    onDelete: (() -> Unit)? = null,
) {
    var pattern by rememberSaveable { mutableStateOf(rule.pattern) }
    var match by rememberSaveable { mutableStateOf(rule.match) }
    var categoryId by rememberSaveable { mutableStateOf(rule.categoryId) }
    var rename by rememberSaveable { mutableStateOf(rule.renameTo.orEmpty()) }
    var highPriority by rememberSaveable { mutableStateOf(rule.priority > 0) }
    var apply by rememberSaveable { mutableStateOf(true) }
    var test by rememberSaveable { mutableStateOf("") }
    val draft = rule.copy(
        pattern = pattern.trim(),
        match = match,
        categoryId = categoryId,
        renameTo = rename.trim().ifBlank { null },
        priority = if (highPriority) 10 else 0,
    )
    val valid = pattern.isNotBlank() && (categoryId != null || rename.isNotBlank())

    EditorSheet(
        title = if (isNew) tr("Nueva regla", "New rule") else tr("Editar regla", "Edit rule"),
        onDismiss = onDismiss,
        primaryText = tr("Guardar", "Save"),
        primaryEnabled = valid,
        onPrimary = { onSave(draft, apply) },
    ) {
        FieldLabel(tr("Si el comercio…", "If the merchant…"))
        SegmentedTabs(
            matchLabels.map { it.second },
            selected = matchLabels.indexOfFirst { it.first == match },
            onSelect = { match = matchLabels[it].first },
        )
        Spacer(Modifier.height(8.dp))
        AppField(
            value = pattern,
            onValueChange = { pattern = it.take(60) },
            label = { Text(tr("Texto (ej. amzn)", "Text (e.g. amzn)")) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        FieldLabel(tr("…entonces categoría", "…then category"))
        CategoryPicker(categories, categoryId, onCreate = onCreateCategory) { categoryId = it }
        Spacer(Modifier.height(14.dp))
        AppField(
            value = rename,
            onValueChange = { rename = it.take(60) },
            label = { Text(tr("Y llamarlo (opcional)", "And name it (optional)")) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        TileGroup(Modifier.padding(top = 14.dp)) {
            SheetSwitch(tr("Aplicar también a los gastos que ya tengo", "Also apply to my existing expenses"), null, apply) { apply = it }
            SheetSwitch(tr("Prioridad alta", "High priority"), tr("Si coinciden varias reglas, gana esta", "If several rules match, this one wins"), highPriority) { highPriority = it }
        }
        FieldLabel(tr("Pruébala", "Try it"))
        AppField(
            value = test,
            onValueChange = { test = it },
            label = { Text(tr("Probar con un comercio", "Test with a merchant")) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        if (test.isNotBlank() && pattern.isNotBlank()) FieldHint(
            if (RuleMatcher.matches(draft, test)) tr("Coincide", "It matches") + (draft.renameTo?.let { tr(" · se guardará como «$it»", " · will be saved as “$it”") } ?: "")
            else tr("No coincide", "It doesn't match"),
        )
        if (onDelete != null) SheetActions(listOf(SheetAction(AppIcons.Delete, tr("Eliminar regla", "Delete rule"), danger = true, onClick = onDelete)))
    }
}
