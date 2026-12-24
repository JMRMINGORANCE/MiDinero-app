package com.midinero.control.ui.screens

import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.midinero.control.domain.tr
import com.midinero.control.ui.theme.AppIcons
import com.midinero.control.watch.WatchBridge

// «Reloj» de Ajustes: si está conectado, cómo instalar su app y cómo darle acceso a los pagos del propio reloj.

private const val WATCH_GRANT_COMMAND =
    "cmd notification allow_listener com.midinero.control/com.midinero.control.wear.WatchPaymentListener"

/** Bugjaeger (gratis y de pago): conecta el móvil al reloj por depuración inalámbrica y ejecuta el comando. */
private val BUGJAEGER_PACKAGES = listOf("eu.sisik.hackendebug", "eu.sisik.hackendebug.full")

private fun isSamsungPhone(): Boolean = Build.MANUFACTURER.equals("samsung", ignoreCase = true)

/** Estado de la app del reloj (Wear OS): si hay un reloj con MiDinero conectado y cómo instalarla desde Google Play. */
@Composable
internal fun WatchSection() {
    val context = LocalContext.current
    val watch by produceState<String?>(initialValue = null) { value = WatchBridge.connectedWatch(context.applicationContext) }
    val listener by produceState<Boolean?>(initialValue = null, watch) { value = WatchBridge.watchListenerEnabled(context.applicationContext) }
    var showGrant by rememberSaveable { mutableStateOf(false) }

    SettingsGroup(AppIcons.Watch, SectionColors.compare, tr("Reloj", "Watch")) {
        PlainTile {
            Text(
                watch?.let { tr("Conectado a $it. El reloj muestra lo que puedes gastar hoy y puedes apuntar gastos desde él.", "Connected to $it. The watch shows what you can spend today and lets you add expenses.") }
                    ?: tr(
                        "Instala MiDinero en tu reloj Wear OS desde Google Play para ver lo que puedes gastar hoy, añadir una tarjeta y una complicación a la esfera y apuntar gastos desde la muñeca.",
                        "Install MiDinero on your Wear OS watch from Google Play to see what you can spend today, add a tile and a watch face complication and log expenses from your wrist.",
                    ),
                style = MaterialTheme.typography.bodySmall,
            )
            if (watch == null) {
                AppButton(onClick = { openPlayListing(context) }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
                    Text(tr("Instalar en el reloj", "Install on the watch"))
                }
                SettingText(
                    tr(
                        "En la ficha de MiDinero en Google Play, elige tu reloj en «Disponible en más dispositivos». También puedes abrir Google Play en el reloj y buscar MiDinero.",
                        "On MiDinero's Google Play page, pick your watch under “Available on more devices”. You can also open Google Play on the watch and search for MiDinero.",
                    ),
                    Modifier.padding(top = 8.dp),
                )
            }
        }
        // Pagos hechos con el reloj: necesitan que la app del reloj tenga acceso a notificaciones
        if (listener != null || watch != null) {
            ActionRow(
                tr("Pagos del reloj", "Watch payments"),
                when (listener) {
                    true -> tr("Activados: los pagos de Wallet en el reloj se apuntan solos", "On: Wallet payments on the watch are logged automatically")
                    false -> tr("Sin acceso a notificaciones en el reloj · toca para ver cómo activarlo", "No notification access on the watch · tap to see how to turn it on")
                    null -> tr("Abre MiDinero en el reloj para ver su estado", "Open MiDinero on the watch to see its status")
                },
                icon = if (showGrant) AppIcons.Up else AppIcons.Down,
            ) { showGrant = !showGrant }
        }
        if (showGrant) {
            PlainTile {
                Text(
                    tr(
                        "En el reloj, abre MiDinero → ⚙ → «Pagos del reloj» y da el acceso a notificaciones. En la mayoría de relojes con Wear OS basta con eso.",
                        "On the watch, open MiDinero → ⚙ → “Watch payments” and grant notification access. On most Wear OS watches that's all it takes.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            // Los Galaxy Watch no tienen esa pantalla: el permiso solo se puede dar por depuración (ADB)
            if (isSamsungPhone()) GalaxyWatchGuide()
        }
        if (watch != null) {
            ActionRow(tr("Sincronizar ahora", "Sync now"), icon = AppIcons.Renew) {
                WatchBridge.publishSoon(context.applicationContext)
                Toast.makeText(context, tr("Enviando el resumen al reloj", "Sending the summary to the watch"), Toast.LENGTH_SHORT).show()
            }
        }
    }
}

/**
 * Pasos para dar el acceso a notificaciones a MiDinero en un Galaxy Watch, que no tiene esa pantalla.
 * MiDinero no se conecta al reloj por la red (no tiene permiso de Internet): lo hace Bugjaeger, una sola vez.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GalaxyWatchGuide() {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    PlainTile {
        Text(tr("Solo para relojes Galaxy Watch", "Galaxy Watch only"), style = MaterialTheme.typography.titleSmall)
        SettingText(
            tr(
                "Los Galaxy Watch no tienen la pantalla de acceso a notificaciones, así que el permiso se da una sola vez desde el móvil con la app Bugjaeger. Con cualquier otro reloj Wear OS no hace falta: se da en el propio reloj.",
                "Galaxy Watches have no notification access screen, so the permission is granted once from the phone with the Bugjaeger app. With any other Wear OS watch this isn't needed: it's granted on the watch itself.",
            ),
            Modifier.padding(bottom = 8.dp),
        )
        listOf(
            tr("En el reloj: Ajustes → Información del reloj → Información de software y toca 7 veces «Versión de software».", "On the watch: Settings → About watch → Software information and tap “Software version” 7 times."),
            tr("Ajustes → Opciones de desarrollador: activa «Depuración ADB» y «Depuración inalámbrica». Reloj y móvil, en la misma wifi.", "Settings → Developer options: turn on “ADB debugging” and “Wireless debugging”. Watch and phone on the same Wi-Fi."),
            tr("En «Depuración inalámbrica» pulsa «Emparejar nuevo dispositivo». Abre Bugjaeger en el móvil y empareja con el código y la dirección que muestra el reloj.", "In “Wireless debugging” tap “Pair new device”. Open Bugjaeger on the phone and pair using the code and address the watch shows."),
            tr("En Bugjaeger, abre la consola (Shell), pega el comando y ejecútalo.", "In Bugjaeger, open the console (Shell), paste the command and run it."),
            tr("Abre MiDinero en el reloj para que se actualice el estado. Ya puedes desactivar la depuración: el permiso se mantiene al actualizar la app.", "Open MiDinero on the watch so the status updates. You can now turn debugging off: the permission stays when the app updates."),
        ).forEachIndexed { i, step ->
            Row(Modifier.padding(vertical = 4.dp)) {
                Text("${i + 1}", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.width(22.dp))
                Text(step, style = MaterialTheme.typography.bodySmall)
            }
        }
        Text(
            WATCH_GRANT_COMMAND,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            modifier = Modifier.padding(top = 8.dp).fillMaxWidth()
                .background(MaterialTheme.controlSurface, MaterialTheme.shapes.small)
                .padding(12.dp),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 10.dp)) {
            TonalButton(onClick = {
                clipboard.setText(AnnotatedString(WATCH_GRANT_COMMAND))
                Toast.makeText(context, tr("Comando copiado", "Command copied"), Toast.LENGTH_SHORT).show()
            }) { Text(tr("Copiar comando", "Copy command")) }
            TonalButton(onClick = { openBugjaeger(context) }) {
                Text(if (bugjaegerLaunch(context) != null) tr("Abrir Bugjaeger", "Open Bugjaeger") else tr("Conseguir Bugjaeger", "Get Bugjaeger"))
            }
        }
    }
}

private fun bugjaegerLaunch(context: Context): Intent? =
    BUGJAEGER_PACKAGES.firstNotNullOfOrNull { context.packageManager.getLaunchIntentForPackage(it) }

private fun openBugjaeger(context: Context) {
    val launch = bugjaegerLaunch(context)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (launch != null && runCatching { context.startActivity(launch) }.isSuccess) return
    openPlay(context, BUGJAEGER_PACKAGES.first())
}

/** Abre la ficha de MiDinero en Google Play, desde donde se instala también en el reloj. */
private fun openPlayListing(context: Context) = openPlay(context, context.packageName)

/** La ficha de una app en Google Play o, si no está instalada la tienda, en el navegador. */
private fun openPlay(context: Context, id: String) {
    fun open(url: String) = runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    open("market://details?id=$id").onFailure { open("https://play.google.com/store/apps/details?id=$id") }
}
