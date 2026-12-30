package com.midinero.control.ui.screens

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.midinero.control.data.Detection
import com.midinero.control.domain.PaymentApp
import com.midinero.control.domain.PaymentAppGroup
import com.midinero.control.domain.PaymentApps
import com.midinero.control.domain.tr
import com.midinero.control.ui.DetectionViewModel
import com.midinero.control.ui.theme.AppIcons
import com.midinero.control.ui.theme.Grout
import com.midinero.control.ui.theme.app

private val PaymentAppGroup.icon: ImageVector
    get() = when (this) {
        PaymentAppGroup.WALLETS -> AppIcons.Contactless
        PaymentAppGroup.NEOBANKS -> AppIcons.Phone
        PaymentAppGroup.BANKS -> AppIcons.Vault
    }

/** ¿Está en el móvil? Solo se puede saber de las apps que declara el manifiesto (<queries>). */
private fun isInstalled(context: Context, packageName: String): Boolean =
    runCatching { context.packageManager.getPackageInfo(packageName, 0) }.isSuccess

/**
 * De qué apps se leen los pagos, en tres pestañas: cada una despliega las suyas, con su logo y su interruptor, y las que
 * tienes en el móvil salen primero. Va dentro de un [TileGroup]. [initial] es la que empieza desplegada.
 */
@Composable
internal fun PaymentAppsPicker(enabled: Set<String>, detectionVm: DetectionViewModel, initial: PaymentAppGroup? = null, onChange: (String, Boolean) -> Unit) {
    val context = LocalContext.current
    val added by Detection.apps.collectAsStateWithLifecycle()
    var choosing by rememberSaveable { mutableStateOf(false) }
    var removing by remember { mutableStateOf<PaymentApp?>(null) }
    val installed = remember { PaymentApps.all.map { it.packageName }.filter { isInstalled(context, it) }.toSet() }
    var open by rememberSaveable { mutableStateOf(initial) }
    TileRows(count = PaymentAppGroup.entries.size, columns = 3) { i, tile ->
        val group = PaymentAppGroup.entries[i]
        GroupTab(group, PaymentApps.of(group).count { it.packageName in enabled }, open == group, tile) { open = if (open == group) null else group }
    }
    PaymentAppGroup.entries.forEach { group ->
        AnimatedVisibility(visible = open == group) {
            Column(verticalArrangement = Arrangement.spacedBy(Grout)) {
                PaymentApps.of(group).sortedByDescending { it.packageName in installed }.forEach { a ->
                    PaymentAppRow(a, a.packageName in installed, a.packageName in enabled) { onChange(a.packageName, it) }
                }
            }
        }
    }
    // Las que has añadido tú, siempre a la vista
    added.forEach { a ->
        PaymentAppRow(a, installed = true, a.packageName in enabled, onRemove = { removing = a }) { onChange(a.packageName, it) }
    }
    ActionRow(tr("¿No está la tuya? Añádela", "Can't find yours? Add it"), tr("De cualquier banco o app que avise de tus pagos", "Any bank or app that notifies your payments"), icon = AppIcons.Add) { choosing = true }

    if (choosing) OtherAppSheet(detectionVm, onDismiss = { choosing = false }) { app -> detectionVm.addApp(app.packageName, app.name); choosing = false }
    removing?.let { a ->
        ConfirmDialog(
            title = tr("¿Quitar ${a.name}?", "Remove ${a.name}?"),
            text = tr("Dejarán de leerse sus avisos y se olvidará lo que le hayas enseñado de ella. Lo ya apuntado se queda.", "Its notifications will no longer be read and what you've taught about it will be forgotten. What's already logged stays."),
            onDismiss = { removing = null },
            confirm = tr("Quitar", "Remove"),
            onConfirm = { detectionVm.removeApp(a.packageName) },
        )
    }
}

/** Una pestaña: qué apps son, cuántas están activas y una flecha que dice que se despliega. */
@Composable
private fun GroupTab(group: PaymentAppGroup, active: Int, open: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val turn by animateFloatAsState(if (open) 180f else 0f, label = "group")
    val ink = if (open) MaterialTheme.app.onSelected else MaterialTheme.colorScheme.onSurface
    val quiet = if (open) MaterialTheme.app.onSelected else MaterialTheme.colorScheme.onSurfaceVariant
    Tile(
        modifier.semantics { stateDescription = if (open) tr("Desplegado", "Expanded") else tr("Plegado", "Collapsed") },
        onClick = onClick,
        color = if (open) MaterialTheme.app.selected else MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 13.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(group.icon, contentDescription = null, tint = if (open) ink else MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
            FitText(group.label, MaterialTheme.typography.titleSmall, Modifier.padding(top = 7.dp), color = ink)
            Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when (active) { 0 -> tr("Ninguna", "None"); 1 -> tr("1 activa", "1 on"); else -> tr("$active activas", "$active on") },
                    style = MaterialTheme.typography.labelSmall,
                    color = quiet,
                )
                Icon(AppIcons.Down, contentDescription = null, tint = quiet, modifier = Modifier.padding(start = 4.dp).size(13.dp).graphicsLayer { rotationZ = turn })
            }
        }
    }
}

/** Una app: toda la tesela es el interruptor. */
@Composable
private fun PaymentAppRow(app: PaymentApp, installed: Boolean, on: Boolean, onRemove: (() -> Unit)? = null, onChange: (Boolean) -> Unit) {
    Tile(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .toggleable(value = on, role = Role.Switch, onValueChange = onChange)
                .heightIn(min = 60.dp)
                .padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PaymentAppLogo(app, size = 42)
            Spacer(Modifier.width(13.dp))
            Column(Modifier.weight(1f)) {
                Text(app.name, style = MaterialTheme.typography.titleSmall)
                when {
                    app.hint != null -> SettingText(app.hint)
                    installed -> SettingText(tr("En tu móvil", "On your phone"))
                }
            }
            if (onRemove != null) IconButton(onClick = onRemove) {
                Icon(AppIcons.Delete, contentDescription = tr("Quitar ${app.name}", "Remove ${app.name}"), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(14.dp))
            // La fila entera ya es el interruptor para el lector de pantalla
            AppSwitch(checked = on, onCheckedChange = null)
        }
    }
}
