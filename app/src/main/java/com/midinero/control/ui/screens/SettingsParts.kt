package com.midinero.control.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.midinero.control.domain.tr
import com.midinero.control.ui.MainViewModel
import com.midinero.control.ui.theme.AppIcons
import com.midinero.control.ui.theme.app

// Piezas de Ajustes: un grupo de teselas por tema y, dentro, una tesela por ajuste.

/** Grupo de ajustes: su icono y su título sobre el lienzo y, debajo, sus teselas. */
@Composable
internal fun SettingsGroup(icon: ImageVector, color: Color, title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 4.dp, top = 10.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon, color, size = 34.dp)
            Spacer(Modifier.width(11.dp))
            Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.asHeading())
        }
        TileGroup(content = content)
    }
}

/** Texto u otra cosa suelta dentro de un grupo de ajustes. */
@Composable
internal fun PlainTile(modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.surfaceContainerLowest, content: @Composable ColumnScope.() -> Unit) {
    Tile(modifier.fillMaxWidth(), color = color) { Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), content = content) }
}

/** Explicación de un ajuste. */
@Composable
internal fun SettingText(text: String, modifier: Modifier = Modifier, error: Boolean = false) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(top = 2.dp),
    )
}

/** Un permiso del que depende algo: la tesela entera cambia de color y su estado se lee con palabras y con un icono. */
@Composable
internal fun StatusTile(
    title: String,
    ok: Boolean,
    status: String,
    description: String,
    detail: String? = null,
    action: String? = null,
    onAction: () -> Unit = {},
) {
    PlainTile(color = if (ok) MaterialTheme.app.okWash else MaterialTheme.app.warningWash) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(12.dp))
            Icon(
                if (ok) AppIcons.CheckCircle else AppIcons.Warning,
                contentDescription = null,
                tint = if (ok) MaterialTheme.app.ok else MaterialTheme.app.warning,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(5.dp))
            Text(status, style = MaterialTheme.typography.labelLarge)
        }
        Text(description, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
        if (detail != null) Text(detail, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 8.dp))
        if (action != null) {
            Spacer(Modifier.height(12.dp))
            // Si ya funciona, revisar el permiso es una acción menor
            if (ok) TonalButton(onClick = onAction) { Text(action) } else AppButton(onClick = onAction) { Text(action) }
        }
    }
}

/** Un ajuste que se enciende o se apaga: toda la tesela es el interruptor. Va dentro de un [TileGroup]. */
@Composable
internal fun SwitchRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    enabled: Boolean = true,
    color: Color = MaterialTheme.colorScheme.surfaceContainerLowest,
    onChange: (Boolean) -> Unit,
) {
    Tile(Modifier.fillMaxWidth(), color = color) {
        Row(
            Modifier
                .fillMaxWidth()
                .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).alpha(if (enabled) 1f else 0.6f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                if (subtitle != null) SettingText(subtitle)
            }
            Spacer(Modifier.width(14.dp))
            // La fila entera ya es el interruptor para el lector de pantalla
            AppSwitch(checked = checked, onCheckedChange = null, enabled = enabled)
        }
    }
}

/** Un ajuste que abre algo o hace algo al tocarlo. [danger] para lo que borra. Va dentro de un [TileGroup]. */
@Composable
internal fun ActionRow(
    title: String,
    subtitle: String? = null,
    danger: Boolean = false,
    value: String? = null,
    icon: ImageVector = if (danger) AppIcons.Delete else AppIcons.Right,
    onClick: () -> Unit,
) {
    val accent = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Tile(Modifier.fillMaxWidth(), onClick = onClick) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = accent)
                if (subtitle != null) SettingText(subtitle)
            }
            if (value != null) Text(value, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 12.dp))
            Icon(
                icon,
                contentDescription = null,
                tint = if (danger) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 10.dp).size(18.dp),
            )
        }
    }
}

/** Un ajuste con varias opciones a la vista: su nombre y, debajo, el selector. */
@Composable
internal fun ChoiceRow(title: String, options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    PlainTile {
        Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(bottom = 9.dp))
        SegmentedTabs(options, selected.coerceAtLeast(0), onSelect)
    }
}

/** Elegir el día en que empieza «mi mes»: los 28 posibles, como en un calendario. */
@Composable
internal fun PeriodSheet(current: Int, onDismiss: () -> Unit, onSave: (Int) -> Unit) {
    var day by rememberSaveable { mutableIntStateOf(current) }
    EditorSheet(
        title = tr("¿Qué día empieza tu mes?", "Which day does your month start?"),
        onDismiss = onDismiss,
        primaryText = tr("Guardar", "Save"),
        primaryEnabled = true,
        onPrimary = { onSave(day) },
    ) {
        Text(
            tr(
                "Si cobras a final de mes, elige ese día y tus meses irán de nómina a nómina. Por ejemplo, con el día 25, «septiembre» va del 25 de agosto al 24 de septiembre.",
                "If you're paid at the end of the month, choose that day and your months will run from payday to payday. For example, with day 25, “September” runs from 25 August to 24 September.",
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))
        TileGrid(count = 28, columns = 7) { i, tile ->
            val chosen = i + 1 == day
            Tile(
                tile.semantics { selected = chosen },
                onClick = { day = i + 1 },
                color = if (chosen) MaterialTheme.app.selected else MaterialTheme.controlSurface,
            ) {
                Box(Modifier.fillMaxWidth().height(50.dp), contentAlignment = Alignment.Center) {
                    Text("${i + 1}", style = MaterialTheme.typography.titleMedium, color = if (chosen) MaterialTheme.app.onSelected else MaterialTheme.colorScheme.onSurface)
                }
            }
        }
    }
}

/** Los comercios aprendidos y su categoría, para olvidar los que no convengan. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LearnedRulesSheet(vm: MainViewModel, onDismiss: () -> Unit) {
    val rules by vm.rules.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val byId = categories.associateBy { it.id }
    AppSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Text(tr("Comercios aprendidos", "Learned merchants"), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(horizontal = 22.dp).padding(bottom = 14.dp).asHeading())
        if (rules.isEmpty()) {
            Text(tr("No hay comercios aprendidos.", "No learned merchants."), modifier = Modifier.padding(horizontal = 22.dp).padding(bottom = 24.dp).navigationBarsPadding())
        } else {
            LazyColumn(Modifier.navigationBarsPadding(), contentPadding = screenPadding(bottom = 20.dp, sides = 0.dp)) {
                itemsIndexed(rules, key = { _, r -> r.merchantKey }) { i, rule ->
                    val cat = byId[rule.categoryId]
                    Row(Modifier.fillMaxWidth().grouped(i, rules.size).padding(start = 14.dp, top = 8.dp, bottom = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        CategoryBadge(cat, size = 38)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(rule.merchantKey, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(cat?.name ?: "—", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { vm.deleteRule(rule) }) {
                            Icon(AppIcons.Delete, contentDescription = tr("Olvidar ${rule.merchantKey}", "Forget ${rule.merchantKey}"), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}
