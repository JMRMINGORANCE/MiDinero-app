package com.midinero.control.ui.screens

import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.midinero.control.data.AppPrefs
import com.midinero.control.domain.PaymentApps
import com.midinero.control.domain.Period
import com.midinero.control.domain.centsToInput
import com.midinero.control.domain.formatCents
import com.midinero.control.domain.parseUserAmount
import com.midinero.control.domain.tr
import com.midinero.control.service.PaymentNotificationListener
import com.midinero.control.ui.AppLock
import com.midinero.control.ui.theme.AppIcons
import com.midinero.control.ui.theme.Motif
import com.midinero.control.ui.theme.app
import com.midinero.control.ui.theme.tileMotif
import com.midinero.control.ui.theme.toneOf

// Los pasos de la configuración inicial. Cada uno guarda lo que se elige en el momento.

private fun batteryUnrestricted(context: Context): Boolean =
    context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) == true

private fun notificationsAllowed(context: Context): Boolean =
    // Incluye el caso de quien los bloqueó en los ajustes de Android (también antes de Android 13)
    NotificationManagerCompat.from(context).areNotificationsEnabled()

/** Título de un paso: una tesela con su icono y su dibujo y, debajo, qué se hace y por qué. */
@Composable
private fun StepHeader(icon: ImageVector, color: Color, motif: Motif, title: String, text: String) {
    val tone = toneOf(color)
    Box(
        Modifier
            .fillMaxWidth()
            .height(116.dp)
            .clip(MaterialTheme.shapes.large)
            .background(tone.container)
            .tileMotif(motif, tone.motif, share = 1f, max = 116.dp)
            .padding(20.dp),
    ) { Icon(icon, contentDescription = null, tint = tone.content, modifier = Modifier.size(38.dp)) }
    Text(title, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 20.dp).asHeading())
    Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp, bottom = 18.dp))
}

/** Estado de un permiso: activado o pendiente, con su icono y su texto (no solo el color). */
@Composable
private fun StatusRow(ok: Boolean, okText: String, koText: String) {
    Tile(Modifier.fillMaxWidth(), color = if (ok) MaterialTheme.app.okWash else MaterialTheme.app.warningWash) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (ok) AppIcons.CheckCircle else AppIcons.WarningCircle,
                contentDescription = null,
                tint = if (ok) MaterialTheme.app.ok else MaterialTheme.app.warning,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(12.dp))
            Text(if (ok) okText else koText, style = MaterialTheme.typography.titleSmall)
        }
    }
}

/** Paso 1: aviso destacado y claro de qué lee MiDinero antes de pedir el acceso a notificaciones. */
@Composable
internal fun DetectionStep() {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(PaymentNotificationListener.isEnabled(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { enabled = PaymentNotificationListener.isEnabled(context) }
    StepHeader(
        AppIcons.Contactless, SectionColors.import, Motif.RIPPLE,
        tr("Detección automática de pagos", "Automatic payment detection"),
        tr(
            "Para apuntar solos tus pagos, MiDinero necesita el permiso «Acceso a notificaciones» de Android.",
            "To log your payments by itself, MiDinero needs Android's “Notification access” permission.",
        ),
    )
    TileGroup {
        StatusRow(enabled, tr("Detección activada", "Detection is on"), tr("Detección desactivada", "Detection is off"))
        PlainTile {
            Text(tr("Qué hace MiDinero con ese permiso", "What MiDinero does with that permission"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 6.dp))
            Bullet(tr(
                "Solo lee las notificaciones de las apps de pago que elijas en el paso siguiente. Las demás se ignoran sin leerse.",
                "It only reads notifications from the payment apps you choose in the next step. Everything else is ignored unread.",
            ))
            Bullet(tr("De cada pago guarda el importe, el comercio y la hora.", "For each payment it saves the amount, the merchant and the time."))
            Bullet(tr(
                "Todo se queda en tu móvil: MiDinero solo usa Internet si más adelante compartes un perfil, y va cifrado.",
                "Everything stays on your phone: MiDinero only uses the Internet if you later share a profile, and it's encrypted.",
            ))
            Bullet(tr(
                "Puedes quitar el permiso cuando quieras. La app sigue sirviendo para apuntar a mano.",
                "You can remove the permission at any time. The app still works for logging by hand.",
            ))
        }
    }
    if (!enabled) {
        AppButton(
            onClick = {
                runCatching {
                    context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            },
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
        ) { Text(tr("Aceptar y dar acceso", "Accept and grant access")) }
        FieldHint(tr(
            "Se abrirán los ajustes de Android: busca MiDinero, actívalo y vuelve aquí.",
            "Android settings will open: find MiDinero, turn it on and come back here.",
        ))
    }
}

@Composable
private fun Bullet(text: String) {
    Row(Modifier.padding(vertical = 5.dp)) {
        Icon(AppIcons.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 2.dp).size(17.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 10.dp))
    }
}

/** Paso 2: de qué apps se leen los pagos. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AppsStep(prefs: AppPrefs) {
    var enabledApps by remember { mutableStateOf(prefs.enabledPaymentApps) }
    StepHeader(
        AppIcons.Cards, SectionColors.debts, Motif.DIAMOND,
        tr("¿Con qué pagas?", "What do you pay with?"),
        tr(
            "Marca las apps cuyos avisos de pago quieres que lea MiDinero. Google Wallet viene marcada.",
            "Tick the apps whose payment notifications MiDinero should read. Google Wallet is ticked already.",
        ),
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        PaymentApps.all.forEach { app ->
            val on = app.packageName in enabledApps
            AppChip(
                selected = on,
                onClick = {
                    prefs.setPaymentAppEnabled(app.packageName, !on)
                    enabledApps = prefs.enabledPaymentApps
                },
                label = { Text(app.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = if (on) { { Icon(AppIcons.Check, contentDescription = null) } } else null,
            )
        }
    }
    FieldHint(tr(
        "Los avisos de bancos cambian según cada banco: si alguno no se entiende, lo verás en Ajustes → «Avisos no reconocidos».",
        "Bank notifications vary from bank to bank: if one isn't understood, you'll see it in Settings → “Unrecognised notifications”.",
    ))
}

/** Paso 3: permiso de avisos, qué avisar y que Android no cierre la app. */
@Composable
internal fun AlertsStep(prefs: AppPrefs) {
    val context = LocalContext.current
    var notifOn by remember { mutableStateOf(notificationsAllowed(context)) }
    var batteryOk by remember { mutableStateOf(batteryUnrestricted(context)) }
    var notifyEach by remember { mutableStateOf(prefs.notifyDetected) }
    var weekly by remember { mutableStateOf(prefs.weeklySummary) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        notifOn = notificationsAllowed(context)
        batteryOk = batteryUnrestricted(context)
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        notifOn = it
        onNotificationPermissionResult(context, it)
    }
    StepHeader(
        AppIcons.Bell, SectionColors.limits, Motif.STAR,
        tr("Avisos", "Notifications"),
        tr(
            "MiDinero te avisa cuando apunta un pago, cuando se cobra un cargo fijo y antes de que te pases de un límite.",
            "MiDinero lets you know when it logs a payment, when a recurring charge is made and before you go over a limit.",
        ),
    )
    TileGroup {
        StatusRow(notifOn, tr("Avisos permitidos", "Notifications allowed"), tr("Avisos no permitidos", "Notifications not allowed"))
        SwitchRow(
            tr("Avisar de cada pago detectado", "Notify every detected payment"),
            tr("Si lo quitas, solo avisaremos cuando no sepamos la categoría", "If off, we'll only notify when we don't know the category"),
            notifyEach,
        ) { notifyEach = it; prefs.notifyDetected = it }
        SwitchRow(
            tr("Resumen semanal", "Weekly summary"),
            tr("Cada lunes, cuánto gastaste la semana anterior", "Every Monday, how much you spent the previous week"),
            weekly,
        ) { weekly = it; prefs.weeklySummary = it }
    }
    if (!notifOn) {
        AppButton(onClick = { requestNotifications(context, launcher) }, modifier = Modifier.fillMaxWidth().padding(top = 14.dp)) {
            Text(tr("Permitir avisos", "Allow notifications"))
        }
    }
    Text(tr("Funcionar en segundo plano", "Run in the background"), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 26.dp).asHeading())
    Text(
        tr(
            "Algunos móviles cierran las apps para ahorrar batería y entonces los pagos no se detectan.",
            "Some phones close apps to save battery and then payments aren't detected.",
        ),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
    )
    TileGroup { StatusRow(batteryOk, tr("Sin restricciones de batería", "No battery restrictions"), tr("Con restricciones de batería", "Battery restricted")) }
    if (!batteryOk) {
        TonalButton(
            onClick = {
                runCatching {
                    context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            },
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
        ) { Text(tr("Abrir ajustes de batería", "Open battery settings")) }
    }
}

/** Paso 4: cuándo empieza tu mes y cuánto quieres gastar como mucho. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MonthStep(prefs: AppPrefs) {
    var startDay by remember { mutableIntStateOf(prefs.periodStartDay) }
    var budgetText by remember { mutableStateOf(prefs.monthlyBudgetCents.takeIf { it > 0 }?.let { centsToInput(it) } ?: "") }
    val budget = parseUserAmount(budgetText)
    StepHeader(
        AppIcons.Calendar, SectionColors.trips, Motif.SAIL,
        tr("Tu mes y tu presupuesto", "Your month and your budget"),
        tr(
            "Si cobras a final de mes, tus meses pueden ir de nómina a nómina. Y un presupuesto te avisa antes de pasarte.",
            "If you're paid at the end of the month, your months can run from payday to payday. And a budget warns you before you overspend.",
        ),
    )
    FieldLabel(tr("Mi mes empieza el día", "My month starts on day"))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        listOf(1, 15, 20, 25, 26, 27, 28).forEach { d ->
            AppChip(
                selected = startDay == d,
                onClick = {
                    startDay = d
                    prefs.periodStartDay = d
                    Period.startDay = d
                },
                label = { Text(if (d == 1) tr("Día 1 (mes natural)", "Day 1 (calendar month)") else tr("Día $d", "Day $d")) },
            )
        }
    }
    FieldLabel(tr("Presupuesto del mes (opcional)", "Monthly budget (optional)"))
    AmountField(
        value = budgetText,
        onValueChange = {
            budgetText = it
            val cents = parseUserAmount(it)
            prefs.monthlyBudgetCents = if (it.isBlank()) 0 else cents ?: prefs.monthlyBudgetCents
        },
        isError = budgetText.isNotBlank() && budget == null,
        label = tr("Lo máximo que quieres gastar al mes", "The most you want to spend a month"),
    )
    FieldHint(tr(
        "Luego podrás poner límites por categoría (restaurantes, ocio…) en Más → Límites.",
        "Later you can set per-category limits (restaurants, leisure…) in More → Limits.",
    ))
}

/** Paso 5: bloqueo, importes ocultos y copias de seguridad. */
@Composable
internal fun PrivacyStep(prefs: AppPrefs) {
    val context = LocalContext.current
    val lockAvailable = remember { AppLock.isAvailable(context) }
    var lock by remember { mutableStateOf(prefs.appLock) }
    var hide by remember { mutableStateOf(prefs.hideAmounts) }
    StepHeader(
        AppIcons.Lock, SectionColors.goals, Motif.FLOWER,
        tr("Privacidad", "Privacy"),
        tr(
            "Tus datos solo están en este móvil. Protégelos como quieras.",
            "Your data is only on this phone. Protect it however you like.",
        ),
    )
    TileGroup {
        if (lockAvailable) {
            SwitchRow(
                tr("Bloquear con huella o PIN", "Lock with fingerprint or PIN"),
                tr("Se pide al abrir la app y tras 30 s en segundo plano", "Asked when opening the app and after 30 s in the background"),
                lock,
            ) { lock = it; prefs.appLock = it }
        }
        SwitchRow(
            tr("Ocultar importes", "Hide amounts"),
            tr("Muestra •••• en lugar de las cantidades", "Shows •••• instead of amounts"),
            hide,
        ) { hide = it; prefs.hideAmounts = it }
        Tile(Modifier.fillMaxWidth(), color = MaterialTheme.app.wash) {
            Row(Modifier.padding(16.dp)) {
                Icon(AppIcons.Database, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(24.dp))
                Text(
                    tr(
                        "Consejo: en Ajustes → Tus datos puedes activar una copia automática en una carpeta de Google Drive para no perder nada si cambias de móvil.",
                        "Tip: in Settings → Your data you can turn on an automatic backup to a Google Drive folder so you don't lose anything if you change phones.",
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(start = 14.dp),
                )
            }
        }
    }
}

/** Final: resumen de lo configurado. */
@Composable
internal fun DoneStep(prefs: AppPrefs) {
    val context = LocalContext.current
    val detection = remember { PaymentNotificationListener.isEnabled(context) }
    val notifications = remember { notificationsAllowed(context) }
    Spacer(Modifier.height(20.dp))
    MosaicArt("🎉")
    Text(tr("¡Todo listo!", "All set!"), style = MaterialTheme.typography.displaySmall, modifier = Modifier.padding(top = 24.dp).asHeading())
    Text(
        if (detection) tr("A partir de ahora, lo que pagues con el móvil aparecerá solo.", "From now on, what you pay with your phone will appear by itself.")
        else tr("Puedes apuntar a mano, o activar la detección más tarde en Ajustes.", "You can log by hand, or turn on detection later in Settings."),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp, bottom = 22.dp),
    )
    val budget = prefs.monthlyBudgetCents
    TileGroup {
        StatusRow(detection, tr("Detección de pagos activada", "Payment detection on"), tr("Detección de pagos pendiente", "Payment detection pending"))
        StatusRow(notifications, tr("Avisos permitidos", "Notifications allowed"), tr("Avisos no permitidos", "Notifications not allowed"))
        StatusRow(budget > 0, tr("Presupuesto del mes: ", "Monthly budget: ") + formatCents(budget), tr("Sin presupuesto del mes (opcional)", "No monthly budget (optional)"))
    }
}
