package com.midinero.control.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.tappableElement
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.midinero.control.MiDineroApp
import com.midinero.control.data.Expense
import com.midinero.control.domain.AssistantPhrase
import com.midinero.control.domain.amountsHidden
import com.midinero.control.domain.formatCents
import com.midinero.control.domain.tr
import com.midinero.control.service.AppNotifications
import com.midinero.control.service.CrashLog
import com.midinero.control.service.PaymentNotificationListener
import com.midinero.control.ui.screens.AppDialog
import com.midinero.control.ui.screens.BizumSheet
import com.midinero.control.ui.screens.ExpenseEditorDialog
import com.midinero.control.ui.screens.LocalBottomInset
import com.midinero.control.ui.screens.LocalTabReselect
import com.midinero.control.ui.screens.LockScreen
import com.midinero.control.ui.screens.OnboardingScreen
import com.midinero.control.ui.screens.QuietButton
import com.midinero.control.ui.screens.defaultDateFor
import com.midinero.control.ui.theme.MiDineroTheme
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {

    /** Ruta que pide abrir una notificación o un acceso directo ("home", "expenses?edit=3"...). */
    private val openRequest = mutableStateOf<String?>(null)

    /** true mientras la app está bloqueada esperando huella / PIN. */
    private val locked = mutableStateOf(false)
    private var stoppedAt = 0L

    private val app get() = application as MiDineroApp

    override fun onCreate(savedInstanceState: Bundle?) {
        Language.apply(this)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            openRequest.value = intent?.getStringExtra(AppNotifications.EXTRA_OPEN)
            handleAssistant(intent)
        }
        stoppedAt = savedInstanceState?.getLong(KEY_STOPPED_AT) ?: 0L
        // Al girar la pantalla se conserva el estado: no se vuelve a pedir la huella.
        locked.value = savedInstanceState?.getBoolean(KEY_LOCKED)
            ?: (app.prefs.appLock && AppLock.isAvailable(this))
        PrivacyState.hidden = app.prefs.hideAmounts
        amountsHidden = { PrivacyState.hidden }
        applySecureFlag()
        setContent {
            val prefsVersion by app.prefs.changes.collectAsStateWithLifecycle()
            val themeMode = remember(prefsVersion) { app.prefs.themeMode }
            val dark = when (themeMode) {
                "light" -> false
                "dark" -> true
                else -> isSystemInDarkTheme()
            }
            LaunchedEffect(dark) {
                val transparent = android.graphics.Color.TRANSPARENT
                enableEdgeToEdge(
                    statusBarStyle = if (dark) SystemBarStyle.dark(transparent) else SystemBarStyle.light(transparent, transparent),
                    navigationBarStyle = if (dark) SystemBarStyle.dark(transparent) else SystemBarStyle.light(transparent, transparent),
                )
            }
            LaunchedEffect(prefsVersion) {
                PrivacyState.hidden = app.prefs.hideAmounts
                applySecureFlag()
            }
            MiDineroTheme(mode = themeMode) {
                var onboardingDone by remember { mutableStateOf(app.prefs.onboardingDone) }
                CrashReport(this)
                // El bloqueo se dibuja encima: lo de debajo (un gasto a medias, la foto del ticket) no se pierde
                Box(Modifier.fillMaxSize()) {
                    Box(if (locked.value) Modifier.fillMaxSize().clearAndSetSemantics { } else Modifier.fillMaxSize()) {
                        if (onboardingDone) MiDineroRoot(openRequest = openRequest.value, onOpenHandled = { openRequest.value = null })
                        else OnboardingScreen(
                            onFinish = {
                                app.prefs.onboardingDone = true
                                onboardingDone = true
                            },
                            onTryDemo = {
                                app.appScope.launch { app.repository.loadDemo() }
                                app.prefs.onboardingDone = true
                                onboardingDone = true
                            },
                        )
                    }
                    if (locked.value) LockScreen(onUnlock = ::unlock)
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_LOCKED, locked.value)
        outState.putLong(KEY_STOPPED_AT, stoppedAt)
    }

    private fun unlock() {
        AppLock.authenticate(this) { ok -> if (ok) locked.value = false }
    }

    private fun applySecureFlag() {
        if (app.prefs.secureScreen) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    override fun onStart() {
        super.onStart()
        // Se vuelve a bloquear si la app ha estado en segundo plano más de 30 segundos.
        if (stoppedAt > 0 && app.prefs.appLock && AppLock.isAvailable(this) &&
            System.currentTimeMillis() - stoppedAt > 30_000
        ) {
            locked.value = true
        }
        // Lo que hayan apuntado los demás en los perfiles compartidos
        app.appScope.launch { com.midinero.control.share.ShareWorker.now(app) }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) stoppedAt = System.currentTimeMillis()
    }

    override fun onResume() {
        super.onResume()
        // Apunta los cargos recurrentes que hayan vencido mientras la app estaba cerrada.
        app.appScope.launch { app.repository.generateDueRecurring() }
        PaymentNotificationListener.ensureConnected(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openRequest.value = intent.getStringExtra(AppNotifications.EXTRA_OPEN)
        handleAssistant(intent)
    }

    /**
     * Asistente de Google: «apunta 4 euros de café» se apunta directamente (con su categoría automática);
     * si no se entiende, o se pidió solo «apuntar gasto», se abre el editor.
     */
    private fun handleAssistant(intent: Intent?) {
        intent ?: return
        val text = intent.getStringExtra("assistant_text")?.trim()
        val feature = intent.getStringExtra("assistant_feature")
        if (text.isNullOrEmpty() && feature == null) return
        val entry = text?.let { AssistantPhrase.toEntry(it) }
        if (entry == null) {
            openRequest.value = "expenses?add=true"
            if (!text.isNullOrEmpty()) Toast.makeText(this, tr("No he entendido el importe: apúntalo aquí", "I didn't catch the amount: log it here"), Toast.LENGTH_LONG).show()
            return
        }
        val time = if (entry.date == LocalDate.now()) LocalTime.now() else LocalTime.NOON
        val ts = entry.date.atTime(time).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        app.appScope.launch {
            val categoryId = if (entry.isIncome) null else app.repository.categorize(entry.merchant)
            app.repository.addExpense(
                Expense(
                    amountCents = entry.amountCents, merchant = entry.merchant.replaceFirstChar { it.uppercase() },
                    categoryId = categoryId, timestamp = ts, isIncome = entry.isIncome,
                )
            )
        }
        Toast.makeText(
            this,
            tr("Apuntado: ${formatCents(entry.amountCents)} · ${entry.merchant}", "Logged: ${formatCents(entry.amountCents)} · ${entry.merchant}"),
            Toast.LENGTH_LONG,
        ).show()
        openRequest.value = "expenses"
    }
}

private const val KEY_LOCKED = "locked"
private const val KEY_STOPPED_AT = "stopped_at"

/** Si la última vez la app se cerró por un error, se ofrece pasar el informe. */
@Composable
private fun CrashReport(context: Context) {
    var report by remember { mutableStateOf(CrashLog.read(context)) }
    val text = report ?: return
    fun close() {
        CrashLog.clear(context)
        report = null
    }
    AppDialog(
        onDismissRequest = ::close,
        title = { Text(tr("MiDinero se cerró la última vez", "MiDinero closed unexpectedly last time")) },
        text = {
            Text(
                tr(
                    "Se ha guardado qué falló (solo en tu móvil). Si lo compartes o lo copias, se puede arreglar.",
                    "What failed was saved (only on your phone). Share or copy it so it can be fixed.",
                ),
            )
        },
        confirmButton = {
            QuietButton(onClick = {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                runCatching { context.startActivity(Intent.createChooser(send, tr("Compartir informe", "Share report"))) }
                close()
            }) { Text(tr("Compartir", "Share")) }
        },
        dismissButton = {
            QuietButton(onClick = {
                context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("MiDinero", text))
                close()
            }) { Text(tr("Copiar", "Copy")) }
        },
    )
}

/** La app por dentro: las pantallas, la barra (abajo o de pie, según el ancho), los avisos breves y el editor del «+». */
@Composable
private fun MiDineroRoot(openRequest: String?, onOpenHandled: () -> Unit) {
    val nav = rememberNavController()
    val go = remember(nav) { Navigator(nav) }
    val snackbar = remember { SnackbarHostState() }
    val vm: MainViewModel = viewModel()
    val backStack by nav.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route?.substringBefore("?")
    var adding by rememberSaveable { mutableStateOf(false) }
    var bizumId by rememberSaveable { mutableStateOf<String?>(null) }
    val reselect = remember { MutableSharedFlow<String>(extraBufferCapacity = 1) }
    // Lo del editor del «+» se escucha siempre, para que se abra ya con todo
    val month by vm.month.collectAsStateWithLifecycle()
    val expenseCategories by vm.expenseCategories.collectAsStateWithLifecycle()
    val incomeCategories by vm.incomeCategories.collectAsStateWithLifecycle()
    val merchants by vm.merchants.collectAsStateWithLifecycle()
    val trips by vm.trips.collectAsStateWithLifecycle()

    // Pulsar la pestaña en la que ya se está sube su lista hasta arriba; si no, se cambia de pestaña.
    fun select(tab: Tab) {
        if (currentRoute == tab.route) reselect.tryEmit(tab.route) else go.go(tab.route)
    }

    LaunchedEffect(openRequest) {
        if (openRequest == null) return@LaunchedEffect
        // Lo que se abre va delante de una hoja que ya estuviera abierta
        bizumId = null
        if (openRequest.startsWith("expenses?")) {
            // Un aviso de un gasto nuevo: se muestra el mes actual.
            vm.goToCurrentMonth()
            go.open("$openRequest&n=${System.currentTimeMillis()}")
        } else if (openRequest.startsWith(AppNotifications.OPEN_BIZUM)) {
            bizumId = openRequest.removePrefix(AppNotifications.OPEN_BIZUM)
        } else go.request(openRequest)
        onOpenHandled()
    }

    // En tablets, plegables abiertos y en horizontal (ancho >= 600 dp) la barra va de pie, a un lado.
    val density = LocalDensity.current
    val screenWidth = with(density) { LocalWindowInfo.current.containerSize.width.toDp() }
    val wide = screenWidth >= 600.dp
    // En tablets (>= 1000 dp), Inicio muestra Actividad a su lado.
    val twoPane = screenWidth >= 1000.dp
    // La barra solo se ve en las cuatro pantallas principales; en el resto, y al escribir, se esconde.
    val rootScreen = currentRoute == null || Tab.entries.any { it.route == currentRoute }
    val ime = WindowInsets.ime
    val typing by remember(ime, density) { derivedStateOf { ime.getBottom(density) > 0 } }
    val dock = !wide && rootScreen && !typing
    val systemBottom = with(density) { WindowInsets.navigationBars.getBottom(this).toDp() }
    // Con los botones clásicos de Android (atrás, inicio, recientes); con gestos no hay nada que tapar.
    val systemButtons = WindowInsets.tappableElement.getBottom(density) > 0
    val canvas = MaterialTheme.colorScheme.background

    CompositionLocalProvider(
        LocalSnackbarHostState provides snackbar,
        LocalTabReselect provides reselect,
        // Las listas llegan hasta el borde de abajo y pasan por debajo de la barra; el margen lo pone cada una (screenPadding).
        LocalBottomInset provides systemBottom,
        LocalDockInset provides if (wide) systemBottom else systemBottom + DockSpace,
    ) {
        Surface(Modifier.fillMaxSize(), color = canvas, contentColor = MaterialTheme.colorScheme.onBackground) {
            Row(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal))) {
                if (wide) SideDock(currentRoute = currentRoute, onSelect = ::select, onAdd = { adding = true }, modifier = Modifier.align(Alignment.CenterVertically))
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .windowInsetsPadding(WindowInsets.statusBars)
                            .windowInsetsPadding(WindowInsets.ime.exclude(WindowInsets.navigationBars)),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        // El contenido no se estira más de 840 dp para que se lea bien en pantallas grandes.
                        val max = if (twoPane && currentRoute == Tab.HOME.route) 1500.dp else 840.dp
                        AppNavHost(nav, go, vm, twoPane, onAdd = { adding = true }, onOpenBizum = { bizumId = it }, Modifier.widthIn(max = max).fillMaxSize())
                    }
                    // La lista se funde con la barra de estado en lugar de cortarse en seco
                    Box(
                        Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).height(10.dp)
                            .background(Brush.verticalGradient(listOf(canvas, canvas.copy(alpha = 0f)))),
                    )
                    // Donde no está la barra de la app, un velo para que la lista no se lea por detrás de los botones del sistema
                    if (systemButtons && !dock && !typing) Box(
                        Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(systemBottom + 16.dp)
                            .background(Brush.verticalGradient(0f to canvas.copy(alpha = 0f), 0.4f to canvas)),
                    )
                    // Con nombre completo: dentro de una fila, el nombre corto sería el de sus elementos
                    androidx.compose.animation.AnimatedVisibility(
                        visible = dock,
                        modifier = Modifier.align(Alignment.BottomCenter),
                        enter = slideInVertically { it } + fadeIn(),
                        exit = slideOutVertically { it } + fadeOut(),
                    ) { Dock(currentRoute = currentRoute, onSelect = ::select, onAdd = { adding = true }) }
                    AppSnackbarHost(
                        snackbar,
                        Modifier
                            .align(Alignment.BottomCenter)
                            .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
                            .padding(bottom = if (dock) DockSpace else 0.dp),
                    )
                }
            }
        }
    }
    // Un Bizum recibido, desde su aviso o desde Inicio; si ya se resolvió (con un botón del aviso), no hay nada que abrir
    bizumId?.let { id ->
        val bizum = remember(id) { vm.prefs.pendingBizums.firstOrNull { it.id == id } }
        if (bizum == null) LaunchedEffect(id) { bizumId = null } else BizumSheet(bizum, snackbar, onDismiss = { bizumId = null })
    }
    if (adding) {
        ExpenseEditorDialog(
            expense = null,
            categories = expenseCategories,
            incomeCategories = incomeCategories,
            merchantSuggestions = merchants,
            trips = trips,
            rateFor = vm.prefs::rateFor,
            onCreateCategory = vm::createCategory,
            defaultDate = defaultDateFor(month),
            onDismiss = { adding = false },
            onSave = { d ->
                vm.addExpense(d)
                adding = false
            },
        )
    }
}
