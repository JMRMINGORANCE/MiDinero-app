package com.midinero.control.wear

import android.content.ComponentName
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.Icon
import androidx.wear.compose.material.PositionIndicator
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Text
import com.midinero.control.link.WatchState

@Composable
fun SettingsScreen(state: WatchState, initiallyEnabled: Boolean, now: Long, onSync: () -> Unit) {
    val context = LocalContext.current
    val listState = rememberScalingLazyListState()
    var noPermissionScreen by remember { mutableStateOf(false) }
    // Se vuelve a mirar al volver de Ajustes del reloj
    var listenerEnabled by remember { mutableStateOf(initiallyEnabled) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        listenerEnabled = WatchPaymentListener.isEnabled(context)
        WatchSync.publishInfo(context)
    }
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()
    }
    Scaffold(positionIndicator = { PositionIndicator(scalingLazyListState = listState) }) {
        ScalingLazyColumn(
            modifier = Modifier.fillMaxSize().background(W.Black),
            state = listState,
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 28.dp),
            verticalArrangement = Arrangement.spacedBy(Grout),
        ) {
            item { Text(tr("Ajustes", "Settings"), style = title(20.sp, weight = FontWeight.ExtraBold), modifier = Modifier.padding(bottom = 6.dp).semantics { heading() }) }
            item {
                SettingRow(
                    WatchIcons.Pay,
                    tr("Pagos del reloj", "Watch payments"),
                    if (listenerEnabled) tr("Activado", "On") else tr("Desactivado", "Off"),
                    rowShape(0, 2),
                    on = listenerEnabled,
                ) {
                    if (!listenerEnabled) {
                        // Primero la pantalla del permiso de esta app; luego la lista general. Los Galaxy Watch no traen
                        // ninguna de las dos: entonces se explica la alternativa.
                        val component = ComponentName(context, WatchPaymentListener::class.java).flattenToString()
                        val candidates = listOf(
                            Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                                .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component),
                            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS),
                        )
                        val opened = candidates.any { intent ->
                            context.packageManager.resolveActivity(intent, 0) != null &&
                                runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
                        }
                        if (!opened) noPermissionScreen = true
                    }
                }
            }
            item {
                Note(
                    tr(
                        "Con acceso a notificaciones, los pagos con Google Wallet o Samsung Wallet del reloj se apuntan solos en el móvil, sin duplicarse con los avisos del banco. Las recargas de Revolut no cuentan.",
                        "With notification access, Google Wallet or Samsung Wallet payments made on the watch are added on your phone automatically, without duplicating your bank's alerts. Revolut top-ups are ignored.",
                    ),
                    rowShape(1, 2),
                )
            }
            if (state.detection.not() && !state.isEmpty) item {
                Note(tr("Activa también la detección de pagos en la app del móvil.", "Also turn on payment detection in the phone app."), title = tr("Falta un paso", "One more step"))
            }
            if (noPermissionScreen || !listenerEnabled) item {
                Note(
                    tr(
                        "Los Galaxy Watch no tienen la pantalla de acceso a notificaciones. En la app del móvil, Ajustes → Reloj → «Pagos del reloj» tienes los pasos para activarlo una sola vez.",
                        "Galaxy Watches have no notification access screen. In the phone app, Settings → Watch → “Watch payments” shows the steps to turn it on once.",
                    ),
                    title = tr("¿El reloj no muestra el permiso?", "Watch doesn't show the permission?"),
                )
            }
            item { Box(Modifier.padding(top = 5.dp)) { SettingRow(WatchIcons.Sync, tr("Sincronizar ahora", "Sync now"), updatedLabel(state.updated, now), rowShape(0, 1), onClick = onSync) } }
            item { Text("MiDinero $version", style = label(12.sp), modifier = Modifier.padding(top = 8.dp)) }
        }
    }
}

/** Un ajuste. [on] null si no es algo que esté activado o no. */
@Composable
private fun SettingRow(icon: ImageVector, title: String, value: String, shape: Shape, on: Boolean? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(shape).background(W.Tile).clickable(role = Role.Button, onClick = onClick).heightIn(min = 56.dp)
            .padding(start = 11.dp, end = 14.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(34.dp).clip(RoundedCornerShape(12.dp)).background(W.Accent), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = W.OnAccent, modifier = Modifier.size(19.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = label(14.sp, W.Text, FontWeight.Bold))
            Text(value, style = label(12.sp, if (on == true) W.Ok else W.Soft, FontWeight.SemiBold))
        }
        if (on == true) Icon(WatchIcons.Check, contentDescription = null, tint = W.Ok, modifier = Modifier.size(18.dp))
    }
}

/** Una explicación; con [title], es algo que hay que hacer. */
@Composable
private fun Note(text: String, shape: Shape? = null, title: String? = null) {
    Column(
        Modifier.fillMaxWidth().padding(top = if (shape == null) 5.dp else 0.dp).clip(shape ?: rowShape(0, 1))
            .background(if (title != null) W.WarningWash.copy(alpha = 0.6f) else W.Tile).padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        if (title != null) Text(title, style = label(13.sp, W.Warning, FontWeight.Bold), modifier = Modifier.padding(bottom = 3.dp))
        Text(text, style = label(12.5.sp, if (title != null) W.Text else W.Soft))
    }
}
