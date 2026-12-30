package com.midinero.control.ui.screens

import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.provider.Settings
import android.text.format.DateUtils
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.midinero.control.data.Detection
import com.midinero.control.data.Profiles
import com.midinero.control.data.UnrecognizedNotification
import com.midinero.control.domain.Currencies
import com.midinero.control.domain.TaughtKind
import com.midinero.control.domain.TaughtNotice
import com.midinero.control.domain.percentLabel
import com.midinero.control.domain.tr
import com.midinero.control.service.PaymentNotificationListener
import com.midinero.control.ui.AppLock
import com.midinero.control.ui.DetectionViewModel
import com.midinero.control.ui.ExtrasViewModel
import com.midinero.control.ui.Language
import com.midinero.control.ui.MainViewModel
import com.midinero.control.ui.theme.AppIcons

// Los grupos de Ajustes. Cada uno lee lo suyo de las preferencias y se pinta por separado.

/** Política de privacidad pública: la misma URL que se pone en Play Console. */
private const val PRIVACY_URL = "https://jmrmingorance.github.io/midinero-legal/"

private fun notificationsAllowed(context: Context): Boolean =
    // Incluye el caso de quien los bloqueó en los ajustes de Android (también antes de Android 13)
    NotificationManagerCompat.from(context).areNotificationsEnabled()

private fun ignoresBatteryOptimizations(context: Context): Boolean =
    context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) == true

/** Abre una pantalla de los ajustes de Android; devuelve false en los móviles que no la traen. */
private fun openSystemSettings(context: Context, action: String): Boolean =
    runCatching { context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess

/** La pantalla de Android en la que se da acceso a las notificaciones. */
internal fun openNotificationAccess(context: Context) {
    // Algunos móviles (Android Go, perfiles de trabajo) no la traen
    if (!openSystemSettings(context, Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) {
        Toast.makeText(context, tr("Abre Ajustes → Notificaciones → Acceso a notificaciones", "Open Settings → Notifications → Notification access"), Toast.LENGTH_LONG).show()
    }
}

/** «hace 5 minutos», «ayer». */
private fun ago(at: Long): String = DateUtils.getRelativeTimeSpanString(at, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString().replaceFirstChar { it.lowercase() }

/** «Detección de pagos»: el permiso, las apps de las que se lee y si Android deja a la app trabajar en segundo plano. */
@Composable
internal fun DetectionSection(vm: MainViewModel, detectionVm: DetectionViewModel = viewModel()) {
    val context = LocalContext.current
    val prefsVersion by vm.prefs.changes.collectAsStateWithLifecycle()
    var detectionOn by remember { mutableStateOf(PaymentNotificationListener.isEnabled(context)) }
    var batteryOk by remember { mutableStateOf(ignoresBatteryOptimizations(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        detectionOn = PaymentNotificationListener.isEnabled(context)
        batteryOk = ignoresBatteryOptimizations(context)
    }
    val enabledApps = remember(prefsVersion) { vm.prefs.enabledPaymentApps }
    val lastDetection = remember(prefsVersion) { vm.prefs.lastDetectionAt }

    SettingsGroup(AppIcons.Bolt, SectionColors.rules, tr("Detección de pagos", "Payment detection")) {
        StatusTile(
            title = tr("Detección automática de pagos", "Automatic payment detection"),
            ok = detectionOn,
            status = if (detectionOn) tr("Activada", "On") else tr("Desactivada", "Off"),
            description = tr(
                "MiDinero lee solo las notificaciones de las apps de pago que marques abajo para apuntar el importe y el comercio de cada pago. Los avisos no salen de tu móvil; si compartes el perfil, los demás reciben el gasto, cifrado.",
                "MiDinero only reads notifications from the payment apps you tick below to log the amount and merchant of each payment. Notifications never leave your phone; if you share the profile, the others receive the expense, encrypted.",
            ),
            detail = listOfNotNull(
                if (lastDetection > 0) tr("Último pago detectado: ", "Last payment detected: ") + ago(lastDetection)
                else tr("Todavía no se ha detectado ningún pago.", "No payment has been detected yet."),
                // Dice si el lector está vivo aunque no haya pagos: solo se anota cuándo llega un aviso, no cuál
                Detection.lastNoticeAt.takeIf { detectionOn && it > 0 }?.let { tr("Android le está pasando los avisos: el último, ", "Android is passing notifications to it: the last one, ") + ago(it) + "." },
            ).joinToString("\n"),
            action = if (detectionOn) tr("Revisar permiso", "Check permission") else tr("Dar acceso a notificaciones", "Grant notification access"),
            onAction = { openNotificationAccess(context) },
        )
        PlainTile {
            Text(tr("Apps de pago", "Payment apps"), style = MaterialTheme.typography.titleSmall)
            SettingText(
                tr(
                    "Elige de qué apps se leen los pagos y los Bizums que te hacen. Cada banco escribe sus avisos a su manera: si alguno no se reconoce, aparecerá en «Avisos no reconocidos».",
                    "Choose which apps your payments and received Bizums are read from. Each bank words its notifications differently: if one isn't recognised, it will appear under “Unrecognised notifications”.",
                ),
            )
        }
        PaymentAppsPicker(enabledApps, detectionVm) { packageName, on -> vm.prefs.setPaymentAppEnabled(packageName, on) }
        StatusTile(
            title = tr("Funcionar en segundo plano", "Run in the background"),
            ok = batteryOk,
            status = if (batteryOk) tr("Sin restricciones", "Unrestricted") else tr("Restringido", "Restricted"),
            description = tr(
                "Algunos móviles cierran las apps para ahorrar batería y los pagos dejan de detectarse. Si te pasa, quita a MiDinero de la optimización de batería.",
                "Some phones close apps to save battery and payments stop being detected. If that happens, remove MiDinero from battery optimisation.",
            ),
            action = if (batteryOk) null else tr("Abrir ajustes de batería", "Open battery settings"),
            onAction = { openSystemSettings(context, Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS) },
        )
    }
}

/** Avisos de pago que no se han sabido leer, para enseñarle a leerlos o apuntarlos a mano, y lo que ya se le ha enseñado. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun UnrecognizedSection(
    notices: List<UnrecognizedNotification>, taught: Int, onTeach: (UnrecognizedNotification) -> Unit, onLog: (UnrecognizedNotification) -> Unit, onClear: () -> Unit, onOpenTaught: () -> Unit,
) {
    var showAll by rememberSaveable { mutableStateOf(false) }
    SettingsGroup(AppIcons.WarningCircle, SectionColors.limits, tr("Avisos no reconocidos", "Unrecognised notifications")) {
        PlainTile {
            SettingText(
                if (notices.isEmpty()) tr("Todos los avisos de tus apps de pago se están entendiendo.", "All notifications from your payment apps are being understood.")
                else tr(
                    "Tienen un importe, pero MiDinero no ha sabido leerlos. Con «Enseñar» marcas el importe y el comercio, y los siguientes se apuntarán solos.",
                    "They have an amount, but MiDinero couldn't read them. With “Teach” you mark the amount and the merchant, and the next ones will be logged automatically.",
                ),
            )
        }
        notices.take(if (showAll) notices.size else 5).forEach { n ->
            PlainTile {
                Text(
                    "${n.app} · " + DateUtils.getRelativeTimeSpanString(n.time, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(n.title, style = MaterialTheme.typography.titleSmall)
                Text(n.text, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Sin saber de qué app es (guardado con una versión antigua) no se le puede enseñar a leer los suyos
                    if (n.packageName.isNotEmpty()) TonalButton(onClick = { onTeach(n) }) { Text(tr("Enseñar", "Teach")) }
                    QuietButton(onClick = { onLog(n) }) { Text(if (n.packageName.isNotEmpty()) tr("Solo apuntar", "Just log it") else tr("Apuntar", "Log it")) }
                }
            }
        }
        if (notices.size > 5 && !showAll) MoreTile(tr("Ver los ${notices.size}", "Show all ${notices.size}")) { showAll = true }
        if (taught > 0) ActionRow(
            tr("Lo que le has enseñado", "What you've taught it"), if (taught == 1) tr("1 tipo de aviso", "1 kind of notification") else tr("$taught tipos de aviso", "$taught kinds of notifications"), onClick = onOpenTaught,
        )
        if (notices.isNotEmpty()) ActionRow(tr("Borrar lista", "Clear list"), danger = true, onClick = onClear)
    }
}

/** Los avisos que se le han enseñado, para quitar el que no vaya bien. */
@Composable
internal fun TaughtSheet(taught: List<TaughtNotice>, onForget: (String) -> Unit, onDismiss: () -> Unit) {
    LaunchedEffect(taught.isEmpty()) { if (taught.isEmpty()) onDismiss() }
    ListSheet(
        tr("Lo que le has enseñado", "What you've taught it"), onDismiss,
        top = { SheetText(tr("Si alguno se apunta mal, quítalo y vuelve a enseñárselo con otro aviso.", "If one gets logged wrong, remove it and teach it again with another notification.")) },
    ) {
        itemsIndexed(taught.asReversed(), key = { _, t -> t.id }) { i, t ->
            Row(Modifier.grouped(i, taught.size).fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        t.app + " · " + when (t.kind) {
                            TaughtKind.EXPENSE -> tr("Gasto", "Expense")
                            TaughtKind.REFUND -> tr("Devolución", "Refund")
                            TaughtKind.INCOME -> tr("Ingreso", "Income")
                            TaughtKind.IGNORE -> tr("No es un pago", "Not a payment")
                        },
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(t.summary(), style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = { onForget(t.id) }) { Icon(AppIcons.Delete, contentDescription = tr("Quitar", "Remove"), modifier = Modifier.size(20.dp)) }
            }
        }
    }
}

/** «Avisos»: el permiso de Android y de qué se avisa. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NoticesSection(vm: MainViewModel) {
    val context = LocalContext.current
    val prefsVersion by vm.prefs.changes.collectAsStateWithLifecycle()
    var allowed by remember { mutableStateOf(notificationsAllowed(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { allowed = notificationsAllowed(context) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        allowed = it
        onNotificationPermissionResult(context, it)
    }
    val notifyDetected = remember(prefsVersion) { vm.prefs.notifyDetected }
    val threshold = remember(prefsVersion) { vm.prefs.alertThreshold }
    val weekly = remember(prefsVersion) { vm.prefs.weeklySummary }

    SettingsGroup(AppIcons.Bell, SectionColors.debts, tr("Avisos", "Notifications")) {
        StatusTile(
            title = tr("Avisos de MiDinero", "MiDinero notifications"),
            ok = allowed,
            status = if (allowed) tr("Permitidos", "Allowed") else tr("Bloqueados", "Blocked"),
            description = tr("Para avisarte de cada gasto detectado, de los cargos fijos y cuando te acerques o superes un límite.", "To tell you about each detected expense, recurring charges and when you get close to or go over a limit."),
            action = if (allowed) null else tr("Permitir avisos", "Allow notifications"),
            onAction = { requestNotifications(context, permissionLauncher) },
        )
        SwitchRow(
            tr("Avisar de cada pago detectado", "Notify every detected payment"),
            tr("Si lo quitas, solo avisaremos cuando no sepamos la categoría", "If off, we'll only notify when we don't know the category"),
            checked = notifyDetected,
        ) { vm.prefs.notifyDetected = it }
        PlainTile {
            Text(tr("Avisos de límites", "Limit alerts"), style = MaterialTheme.typography.titleSmall)
            SettingText(tr("Además de al pasarte, MiDinero puede avisarte antes, al llegar a este porcentaje del límite:", "Besides when you go over, MiDinero can warn you earlier, when you reach this percentage of the limit:"))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                listOf(0 to tr("Solo al pasarme", "Only when I go over"), 50 to percentLabel(50), 80 to percentLabel(80), 90 to percentLabel(90)).forEach { (value, label) ->
                    AppChip(selected = threshold == value, onClick = { vm.prefs.alertThreshold = value }, label = { Text(label, maxLines = 1) })
                }
            }
        }
        SwitchRow(tr("Resumen semanal", "Weekly summary"), tr("Cada lunes, cuánto gastaste la semana anterior", "Every Monday, how much you spent the previous week"), checked = weekly) {
            vm.prefs.weeklySummary = it
        }
        SwitchRow(
            tr("Cierre de mes", "Month closing"), tr("Al empezar cada mes, cómo ha ido el anterior y lo que te ha sobrado", "At the start of each month, how the previous one went and what you have left over"),
            checked = remember(prefsVersion) { vm.prefs.monthClosing },
        ) { vm.prefs.monthClosing = it }
    }
}

/** «Privacidad y aspecto»: tema, idioma, moneda, día de inicio del mes, bloqueo, importes ocultos y pantalla privada. */
@Composable
internal fun AppearanceSection(vm: MainViewModel, onPickPeriod: () -> Unit) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val prefsVersion by vm.prefs.changes.collectAsStateWithLifecycle()
    val appLock = remember(prefsVersion) { vm.prefs.appLock }
    val hideAmounts = remember(prefsVersion) { vm.prefs.hideAmounts }
    val secureScreen = remember(prefsVersion) { vm.prefs.secureScreen }
    val themeMode = remember(prefsVersion) { vm.prefs.themeMode }
    val language = remember(prefsVersion) { vm.prefs.language }
    val mainCurrency = remember(prefsVersion) { vm.prefs.mainCurrency }
    val periodStartDay = remember(prefsVersion) { vm.prefs.periodStartDay }
    val lockAvailable = remember { AppLock.isAvailable(context) }
    var pendingCurrency by rememberSaveable { mutableStateOf<String?>(null) }
    var arrangingHome by rememberSaveable { mutableStateOf(false) }

    val themes = listOf("system" to tr("Sistema", "System"), "light" to tr("Claro", "Light"), "dark" to tr("Oscuro", "Dark"))
    val languages = listOf("system" to tr("Automático", "Automatic"), "es" to "Español", "en" to "English")
    val currencies = listOf(
        Currencies.EUR to tr("Euros €", "Euros €"),
        Currencies.USD to tr("Dólares $", "Dollars $"),
        Currencies.MXN to tr("Pesos MX$", "Pesos MX$"),
    )

    SettingsGroup(AppIcons.Palette, SectionColors.recurring, tr("Privacidad y aspecto", "Privacy and appearance")) {
        ChoiceRow(tr("Tema", "Theme"), themes.map { it.second }, themes.indexOfFirst { it.first == themeMode }) { vm.prefs.themeMode = themes[it].first }
        ChoiceRow(tr("Idioma", "Language"), languages.map { it.second }, languages.indexOfFirst { it.first == language }) { i ->
            val value = languages[i].first
            if (language != value && activity != null) Language.change(activity, value)
        }
        ChoiceRow(tr("Moneda", "Currency"), currencies.map { it.second }, currencies.indexOfFirst { it.first == mainCurrency }) { i ->
            currencies[i].first.takeIf { it != mainCurrency }?.let { pendingCurrency = it }
        }
        ActionRow(
            tr("Mi mes empieza el día", "My month starts on day"),
            if (periodStartDay == 1) tr("Día 1 (mes natural)", "Day 1 (calendar month)")
            else tr("Día $periodStartDay · útil si cobras a final de mes", "Day $periodStartDay · handy if you're paid at the end of the month"),
            value = "$periodStartDay",
            onClick = onPickPeriod,
        )
        ActionRow(tr("Inicio a tu gusto", "Home, your way"), tr("Qué bloques se ven y en qué orden", "Which blocks are shown, and in what order")) { arrangingHome = true }
        SwitchRow(
            tr("Bloquear con huella o PIN", "Lock with fingerprint or PIN"),
            if (lockAvailable) tr("Se pide al abrir la app y tras 30 s en segundo plano", "Asked when opening the app and after 30 s in the background")
            else tr("Configura un bloqueo de pantalla en el móvil para usarlo", "Set up a screen lock on your phone to use it"),
            checked = appLock && lockAvailable,
            enabled = lockAvailable,
        ) { on ->
            if (!on) vm.prefs.appLock = false
            else (context as? FragmentActivity)?.let { act -> AppLock.authenticate(act) { ok -> if (ok) vm.prefs.appLock = true } }
        }
        SwitchRow(tr("Ocultar importes", "Hide amounts"), tr("Muestra •••• en lugar de las cantidades (también en los avisos)", "Shows •••• instead of amounts (in notifications too)"), hideAmounts) {
            vm.prefs.hideAmounts = it
        }
        SwitchRow(tr("Pantalla privada", "Private screen"), tr("Oculta la app en «recientes» e impide capturas de pantalla", "Hides the app in “recents” and blocks screenshots"), secureScreen) {
            vm.prefs.secureScreen = it
        }
    }

    if (arrangingHome) HomeLayoutSheet(vm, onDismiss = { arrangingHome = false })
    pendingCurrency?.let { code ->
        AppDialog(
            onDismissRequest = { pendingCurrency = null },
            title = { Text(tr("¿Usar ${Currencies.mainName(code)}?", "Use ${Currencies.mainName(code)}?")) },
            text = {
                Text(
                    tr(
                        "Todos los importes se mostrarán en esta moneda y los avisos de pago en ella se apuntarán tal cual; los de otras monedas se convierten. Lo que ya tengas apuntado no se convierte: solo cambia cómo se muestra.",
                        "All amounts will be shown in this currency and payment notifications in it will be logged as they are; other currencies get converted. What you've already logged isn't converted: only how it's shown changes.",
                    )
                )
            },
            confirmButton = {
                QuietButton(onClick = {
                    vm.prefs.mainCurrency = code
                    pendingCurrency = null
                    // Se redibuja todo con la moneda nueva
                    activity?.recreate()
                }) { Text(tr("Cambiar", "Change")) }
            },
            dismissButton = { QuietButton(onClick = { pendingCurrency = null }) { Text(tr("Cancelar", "Cancel")) } },
        )
    }
}

/** Lo que MiDinero ha aprendido de las categorías que se cambian a mano. */
@Composable
internal fun LearnedSection(learned: Int, onOpen: () -> Unit, onForget: () -> Unit) {
    SettingsGroup(AppIcons.Sparkle, SectionColors.goals, tr("Categorización aprendida", "Learned categories")) {
        PlainTile {
            Text(
                if (learned == 1) tr("MiDinero recuerda la categoría de 1 comercio.", "MiDinero remembers the category of 1 merchant.")
                else tr("MiDinero recuerda la categoría de $learned comercios.", "MiDinero remembers the category of $learned merchants."),
                style = MaterialTheme.typography.titleSmall,
            )
            SettingText(
                tr("Cuando cambias la categoría de un gasto, la app la usa para los siguientes pagos en ese comercio.", "When you change an expense's category, the app uses it for future payments at that merchant.") + " " +
                    tr("Tus reglas y los comercios que ya conoce están en Más.", "Your rules and the merchants it already knows are in More."),
            )
        }
        if (learned > 0) {
            ActionRow(tr("Ver comercios", "View merchants"), onClick = onOpen)
            ActionRow(tr("Olvidar todo", "Forget all"), danger = true, onClick = onForget)
        }
    }
}

@Composable
internal fun PrivacySection() {
    val context = LocalContext.current
    SettingsGroup(AppIcons.Shield, SectionColors.insurance, tr("Privacidad", "Privacy")) {
        listOf(
            tr("MiDinero no pide cuenta y tus datos están en este móvil (y un resumen en tu reloj, si usas su app).", "MiDinero needs no account and your data is on this phone (and a summary on your watch, if you use its app)."),
            tr("Solo usa Internet si compartes un perfil, y entonces va cifrado: solo se puede leer en los móviles que lo comparten.", "It only uses the Internet if you share a profile, and then it's encrypted: only the phones sharing it can read it."),
            tr("Solo lee notificaciones de las apps de pago que marques, y de cada pago guarda el importe, el comercio, la hora y el texto del aviso.", "It only reads notifications from the payment apps you tick, and for each payment it saves the amount, merchant, time and the notification's text."),
            tr("Sin anuncios ni analítica. Las copias de seguridad las guardas tú donde quieras.", "No ads or analytics. You keep backups wherever you like."),
        ).forEach { PlainTile { Text(it, style = MaterialTheme.typography.bodySmall) } }
        ActionRow(tr("Política de privacidad completa", "Full privacy policy"), icon = AppIcons.ArrowUpRight) {
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, PRIVACY_URL.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }
}

/** Ajustes → «Activar más funciones»: métodos de pago y perfiles (apagados al principio). */
@Composable
internal fun ExtraFeaturesSection(onOpenPaymentMethods: () -> Unit, onOpenProfiles: () -> Unit, vm: ExtrasViewModel = viewModel()) {
    val features by vm.features.collectAsStateWithLifecycle()
    var leavingProfiles by rememberSaveable { mutableStateOf(false) }
    SettingsGroup(AppIcons.Puzzle, SectionColors.trips, tr("Activar más funciones", "Turn on more features")) {
        PlainTile { SettingText(tr("Están apagadas para que la app sea sencilla. Al apagarlas no se borra nada.", "They're off to keep the app simple. Turning them off deletes nothing.")) }
        SwitchRow(
            tr("Métodos de pago", "Payment methods"),
            tr("Elige con qué pagas cada gasto: «Crédito BBVA», «Efectivo», «Transferencia HSBC»…", "Choose what you paid each expense with: “BBVA credit card”, “Cash”, “HSBC transfer”…"),
            features.paymentMethods,
        ) { vm.setFeatures(features.copy(paymentMethods = it)) }
        if (features.paymentMethods) {
            ActionRow(tr("Tus métodos de pago", "Your payment methods"), tr("Crear, cambiar y ver lo gastado con cada uno", "Create, edit and see what you spent with each"), onClick = onOpenPaymentMethods)
        }
        SwitchRow(
            tr("Perfiles", "Profiles"),
            tr("Lleva aparte otras cuentas (tu negocio, la casa…), cada una con sus gastos, categorías y ajustes", "Keep other books apart (your business, the house…), each with its own expenses, categories and settings"),
            features.profiles,
        ) { on ->
            if (!on && Profiles.current != Profiles.MAIN) leavingProfiles = true
            else vm.setFeatures(features.copy(profiles = on))
        }
        if (features.profiles) {
            ActionRow(tr("Tus perfiles", "Your profiles"), tr("Crear, cambiar de perfil o borrarlos", "Create, switch or delete profiles"), onClick = onOpenProfiles)
        }
    }
    if (leavingProfiles) ConfirmDialog(
        title = tr("Apagar los perfiles", "Turn off profiles"),
        text = tr("Volverás a tu perfil principal. Los demás perfiles y sus datos se guardan por si los vuelves a activar.", "You'll go back to your main profile. Other profiles and their data are kept in case you turn them on again."),
        onDismiss = { leavingProfiles = false },
        confirm = tr("Apagar y volver", "Turn off and go back"),
        danger = false,
    ) {
        vm.setFeatures(features.copy(profiles = false))
        vm.switchTo(Profiles.MAIN)
    }
}
