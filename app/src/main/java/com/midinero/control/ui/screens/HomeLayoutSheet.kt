package com.midinero.control.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.midinero.control.domain.HomeBlock
import com.midinero.control.domain.HomeLayout
import com.midinero.control.domain.tr
import com.midinero.control.ui.MainViewModel
import com.midinero.control.ui.theme.AppIcons

/** Elegir qué bloques se ven en Inicio y en qué orden. Se nota al momento, sin guardar. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeLayoutSheet(vm: MainViewModel, onDismiss: () -> Unit) {
    val prefsVersion by vm.prefs.changes.collectAsStateWithLifecycle()
    val layout = remember(prefsVersion) { vm.prefs.homeLayout }
    AppSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(start = 22.dp, end = 22.dp, bottom = 22.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(tr("Inicio a tu gusto", "Home, your way"), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f).asHeading())
                if (layout != HomeLayout.DEFAULT) QuietButton(onClick = { vm.prefs.homeLayout = HomeLayout.DEFAULT }) { Text(tr("Como al principio", "Reset")) }
            }
            SheetNote(tr("Marca lo que quieres ver y ordénalo con las flechas. Lo gastado y el presupuesto van siempre arriba.", "Tick what you want to see and order it with the arrows. Spending and budget always stay on top."))
            TileGroup(Modifier.padding(top = 14.dp)) {
                layout.blocks.forEachIndexed { i, (block, shown) ->
                    BlockRow(
                        block, shown, first = i == 0, last = i == layout.blocks.lastIndex,
                        onShow = { vm.prefs.homeLayout = layout.show(block, it) },
                        onMove = { vm.prefs.homeLayout = layout.move(block, it) },
                    )
                }
            }
        }
    }
}

@Composable
private fun BlockRow(block: HomeBlock, shown: Boolean, first: Boolean, last: Boolean, onShow: (Boolean) -> Unit, onMove: (Int) -> Unit) {
    Tile(Modifier.fillMaxWidth(), color = MaterialTheme.controlSurface) {
        Row(Modifier.fillMaxWidth().padding(end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).toggleable(value = shown, role = Role.Checkbox, onValueChange = onShow).heightIn(min = 62.dp).padding(start = 10.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked = shown, onCheckedChange = null, modifier = Modifier.padding(horizontal = 6.dp))
                Column(Modifier.padding(start = 8.dp)) {
                    Text(block.title, style = MaterialTheme.typography.titleSmall, color = if (shown) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                    if (block.about.isNotEmpty()) Text(block.about, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            MoveButton(AppIcons.Up, tr("Subir ${block.title}", "Move ${block.title} up"), enabled = !first) { onMove(-1) }
            MoveButton(AppIcons.Down, tr("Bajar ${block.title}", "Move ${block.title} down"), enabled = !last) { onMove(1) }
        }
    }
}
