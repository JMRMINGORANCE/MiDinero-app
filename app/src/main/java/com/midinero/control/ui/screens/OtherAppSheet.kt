package com.midinero.control.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.midinero.control.domain.Categorizer
import com.midinero.control.domain.tr
import com.midinero.control.ui.DetectionViewModel
import com.midinero.control.ui.PhoneApp
import com.midinero.control.ui.theme.AppIcons

/** Elegir entre las apps del móvil una que no está en la lista de apps de pago. */
@Composable
internal fun OtherAppSheet(vm: DetectionViewModel, onDismiss: () -> Unit, onPick: (PhoneApp) -> Unit) {
    val apps by produceState<List<PhoneApp>?>(null) { value = vm.otherApps() }
    var query by rememberSaveable { mutableStateOf("") }
    val wanted = Categorizer.normalize(query)
    val shown = apps.orEmpty().filter { wanted.isEmpty() || wanted in Categorizer.normalize(it.name) }
    ListSheet(
        title = tr("Añadir otra app", "Add another app"),
        onDismiss = onDismiss,
        top = {
            SheetText(tr("Elige la de tu banco o la que uses para pagar. MiDinero solo mira esta lista ahora: ni se guarda ni se envía.", "Pick your bank's app or the one you pay with. MiDinero only looks at this list now: it isn't saved or sent."))
            SheetSearch(query, tr("Buscar una app", "Search for an app")) { query = it }
        },
    ) {
        if (apps != null && shown.isEmpty()) item { SheetText(tr("No hay ninguna app con ese nombre.", "There's no app with that name.")) }
        itemsIndexed(shown, key = { _, a -> a.packageName }) { i, app -> PhoneAppRow(app, Modifier.grouped(i, shown.size)) { onPick(app) } }
    }
}

@Composable
private fun PhoneAppRow(app: PhoneApp, modifier: Modifier, onClick: () -> Unit) {
    val icon = remember(app.packageName) { runCatching { app.icon?.toBitmap(96, 96)?.asImageBitmap() }.getOrNull() }
    Row(
        modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 60.dp).padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Image(icon, contentDescription = null, modifier = Modifier.size(42.dp).clip(badgeShape(42)))
        else IconBadge(AppIcons.Grid, SectionColors.rules, 42.dp)
        Text(app.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f).padding(start = 13.dp))
    }
}
