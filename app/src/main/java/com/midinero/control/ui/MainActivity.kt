package com.midinero.control.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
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
import androidx.compose.runtime.compositionLocalOf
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
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.midinero.control.MiDineroApp
import com.midinero.control.domain.amountsHidden
import com.midinero.control.domain.tr
import com.midinero.control.service.AppNotifications
import com.midinero.control.service.PaymentNotificationListener
import com.midinero.control.ui.screens.AppDialog
import com.midinero.control.ui.screens.CategoriesScreen
import com.midinero.control.ui.screens.CategoryDetailScreen
import com.midinero.control.ui.screens.ChallengesScreen
import com.midinero.control.ui.screens.DebtsScreen
import com.midinero.control.ui.screens.ExpenseEditorDialog
import com.midinero.control.ui.screens.ExpensesScreen
import com.midinero.control.ui.screens.GoalsScreen
import com.midinero.control.ui.screens.HelpScreen
import com.midinero.control.ui.screens.HomeScreen
import com.midinero.control.ui.screens.ImportScreen
import com.midinero.control.ui.screens.LimitsScreen
import com.midinero.control.ui.screens.LocalBottomInset
import com.midinero.control.ui.screens.LockScreen
import com.midinero.control.ui.screens.MerchantDetailScreen
import com.midinero.control.ui.screens.MerchantsScreen
import com.midinero.control.ui.screens.MoreScreen
import com.midinero.control.ui.screens.OnboardingScreen
import com.midinero.control.ui.screens.QuietButton
import com.midinero.control.ui.screens.RecurringScreen
import com.midinero.control.ui.screens.RulesScreen
import com.midinero.control.ui.screens.SearchScreen
import com.midinero.control.ui.screens.SettingsScreen
import com.midinero.control.ui.screens.StatsScreen
import com.midinero.control.ui.screens.TripDetailScreen
import com.midinero.control.ui.screens.TripsScreen
import com.midinero.control.ui.screens.defaultDateFor
import com.midinero.control.ui.theme.MiDineroTheme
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
                // Si la última vez la app se cerró por un error, se ofrece pasar el informe
                var crash by remember { mutableStateOf(com.midinero.control.service.CrashLog.read(this@MainActivity)) }
                crash?.let { report ->
                    AppDialog(
                        onDismissRequest = { com.midinero.control.service.CrashLog.clear(this@MainActivity); crash = null },
                        title = { androidx.compose.material3.Text(tr("MiDinero se cerró la última vez", "MiDinero closed unexpectedly last time")) },
                        text = {
                            androidx.compose.material3.Text(
                                tr(
                                    "Se ha guardado qué falló (solo en tu móvil). Si lo compartes o lo copias, se puede arreglar.",
                                    "What failed was saved (only on your phone). Share or copy it so it can be fixed.",
                                ),
                            )
                        },
                        confirmButton = {
                            QuietButton(onClick = {
                                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, report)
                                runCatching { startActivity(Intent.createChooser(send, tr("Compartir informe", "Share report"))) }
                                com.midinero.control.service.CrashLog.clear(this@MainActivity)
                                crash = null
                            }) { androidx.compose.material3.Text(tr("Compartir", "Share")) }
                        },
                        dismissButton = {
                            QuietButton(onClick = {
                                getSystemService(android.content.ClipboardManager::class.java)
                                    ?.setPrimaryClip(android.content.ClipData.newPlainText("MiDinero", report))
                                com.midinero.control.service.CrashLog.clear(this@MainActivity)
                                crash = null
                            }) { androidx.compose.material3.Text(tr("Copiar", "Copy")) }
                        },
                    )
                }
                // El bloqueo se dibuja encima: lo de debajo (un gasto a medias, la foto del ticket) no se pierde
                androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
                androidx.compose.foundation.layout.Box(
                    if (locked.value) Modifier.fillMaxSize().clearAndSetSemantics { } else Modifier.fillMaxSize()
                ) {
                when {
                    !onboardingDone -> OnboardingScreen(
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
                    else -> MiDineroRoot(
                        openRequest = openRequest.value,
                        onOpenHandled = { openRequest.value = null },
                    )
                }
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
        val entry = text?.let { com.midinero.control.domain.AssistantPhrase.toEntry(it) }
        if (entry == null) {
            openRequest.value = "expenses?add=true"
            if (!text.isNullOrEmpty()) android.widget.Toast.makeText(this, tr("No he entendido el importe: apúntalo aquí", "I didn't catch the amount: log it here"), android.widget.Toast.LENGTH_LONG).show()
            return
        }
        val time = if (entry.date == java.time.LocalDate.now()) java.time.LocalTime.now() else java.time.LocalTime.NOON
        val ts = entry.date.atTime(time).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        app.appScope.launch {
            val categoryId = if (entry.isIncome) null else app.repository.categorize(entry.merchant)
            app.repository.addExpense(
                com.midinero.control.data.Expense(
                    amountCents = entry.amountCents, merchant = entry.merchant.replaceFirstChar { it.uppercase() },
                    categoryId = categoryId, timestamp = ts, isIncome = entry.isIncome,
                )
            )
        }
        android.widget.Toast.makeText(
            this,
            tr("Apuntado: ${com.midinero.control.domain.formatCents(entry.amountCents)} · ${entry.merchant}", "Logged: ${com.midinero.control.domain.formatCents(entry.amountCents)} · ${entry.merchant}"),
            android.widget.Toast.LENGTH_LONG,
        ).show()
        openRequest.value = "expenses"
    }
}

private const val KEY_LOCKED = "locked"
private const val KEY_STOPPED_AT = "stopped_at"

private const val SETTINGS_ROUTE = "settings"
private const val RECURRING_ROUTE = "recurring"
private const val LIMITS_ROUTE = "limits"

@Composable
private fun MiDineroRoot(openRequest: String?, onOpenHandled: () -> Unit) {
    val nav = rememberNavController()
    val snackbar = remember { SnackbarHostState() }
    val vm: MainViewModel = viewModel()
    val backStack by nav.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route?.substringBefore("?")
    var adding by rememberSaveable { mutableStateOf(false) }
    val reselect = remember { kotlinx.coroutines.flow.MutableSharedFlow<String>(extraBufferCapacity = 1) }
    val month by vm.month.collectAsStateWithLifecycle()
    val expenseCategories by vm.expenseCategories.collectAsStateWithLifecycle()
    val incomeCategories by vm.incomeCategories.collectAsStateWithLifecycle()
    val merchants by vm.merchants.collectAsStateWithLifecycle()
    val trips by vm.trips.collectAsStateWithLifecycle()

    fun go(route: String) {
        if (route == Tab.HOME.route) {
            // Inicio es la raíz: se vuelve a ella quitando lo que haya encima. No se «restaura» su pila guardada,
            // porque podía contener Actividad (abierta desde una categoría o un movimiento) y se volvía a abrir.
            val start = nav.graph.findStartDestination().id
            if (!nav.popBackStack(start, inclusive = false)) nav.navigate(route) { launchSingleTop = true }
            return
        }
        nav.navigate(route) {
            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }
    fun open(route: String) = nav.navigate(route) { launchSingleTop = true }
    // Pulsar la pestaña en la que ya se está sube su lista hasta arriba; si no, se cambia de pestaña.
    fun select(tab: Tab) {
        if (currentRoute == tab.route) reselect.tryEmit(tab.route) else go(tab.route)
    }

    fun openCategoryMovements(id: Long) = open("expenses?filter=category:$id")
    fun openCategory(id: Long) = open("category/$id")
    fun openMerchant(key: String) {
        // Un comercio sin letras ("1234") no tiene clave: no hay historial que abrir.
        if (key.isNotBlank()) open("merchant/${Uri.encode(key)}")
    }

    LaunchedEffect(openRequest) {
        if (openRequest != null) {
            if (openRequest.startsWith("expenses?")) {
                // Un aviso de un gasto nuevo: se muestra el mes actual.
                vm.goToCurrentMonth()
                nav.navigate(openRequest) { launchSingleTop = true }
            } else {
                go(openRequest)
            }
            onOpenHandled()
        }
    }

    CompositionLocalProvider(LocalSnackbarHostState provides snackbar, com.midinero.control.ui.screens.LocalTabReselect provides reselect) {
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
        val systemBottom = with(density) { WindowInsets.navigationBars.getBottom(this).toDp() }
        val canvas = MaterialTheme.colorScheme.background
        Surface(Modifier.fillMaxSize(), color = canvas, contentColor = MaterialTheme.colorScheme.onBackground) {
          Row(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal))) {
            if (wide) SideDock(currentRoute = currentRoute, onSelect = ::select, onAdd = { adding = true }, modifier = Modifier.align(Alignment.CenterVertically))
            Box(Modifier.weight(1f).fillMaxHeight()) {
            // Las listas llegan hasta el borde de abajo y pasan por debajo de la barra; el margen lo pone cada una (screenPadding).
            CompositionLocalProvider(LocalBottomInset provides systemBottom, LocalDockInset provides if (wide) systemBottom else systemBottom + DockSpace) {
            // El contenido no se estira más de 840 dp para que se lea bien en pantallas grandes.
            Box(
                Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .windowInsetsPadding(WindowInsets.ime.exclude(WindowInsets.navigationBars)),
                contentAlignment = Alignment.TopCenter,
            ) {
            NavHost(
                navController = nav,
                startDestination = Tab.HOME.route,
                modifier = Modifier.widthIn(max = if (twoPane && currentRoute == Tab.HOME.route) 1500.dp else 840.dp).fillMaxSize(),
                // Entre pestañas, un fundido; al entrar en una pantalla interior, se desliza desde la derecha y vuelve por donde vino.
                enterTransition = { if (betweenTabs()) fadeIn(tween(220)) else fadeIn(tween(240)) + slideInHorizontally(tween(320, easing = EaseOutCubic)) { it / 6 } },
                exitTransition = { fadeOut(tween(140)) },
                popEnterTransition = { fadeIn(tween(240)) },
                popExitTransition = { if (betweenTabs()) fadeOut(tween(140)) else fadeOut(tween(160)) + slideOutHorizontally(tween(260)) { it / 6 } },
            ) {
                composable(Tab.HOME.route) {
                 AboveDock {
                  Row(Modifier.fillMaxSize()) {
                   Box(Modifier.weight(1f).fillMaxHeight()) {
                    HomeScreen(
                        vm = vm,
                        onOpenUncategorized = {
                            nav.navigate("expenses?filter=uncategorized") { launchSingleTop = true }
                        },
                        onOpenCategory = ::openCategory,
                        onOpenLimits = { open(LIMITS_ROUTE) },
                        onOpenSettings = { open(SETTINGS_ROUTE) },
                        onOpenRecurring = { open(RECURRING_ROUTE) },
                        onAdd = { adding = true },
                        onOpenMovements = { go(Tab.EXPENSES.route) },
                        onOpenExpense = { id -> open("expenses?edit=$id") },
                        onOpenChallenges = { open("challenges") },
                        onOpenGoals = { nav.navigate("goals") { launchSingleTop = true } },
                        onOpenDebts = { nav.navigate("debts") { launchSingleTop = true } },
                        onOpenTrips = { nav.navigate("trips") { launchSingleTop = true } },
                        onOpenTrip = { id -> nav.navigate("trip/$id") { launchSingleTop = true } },
                        onOpenSearch = { nav.navigate("search") { launchSingleTop = true } },
                        onOpenCategoryMovements = ::openCategoryMovements,
                        onOpenProfiles = { open("profiles") },
                    )
                   }
                   if (twoPane) {
                       Box(Modifier.weight(1f).fillMaxHeight()) {
                           ExpensesScreen(
                               vm = vm,
                               onOpenMerchant = ::openMerchant,
                               initialFilter = null,
                               onOpenSearch = { open("search") },
                           )
                       }
                   }
                  }
                 }
                }
                composable(
                    route = "expenses?filter={filter}&edit={edit}&add={add}&cat={cat}",
                    arguments = listOf(
                        navArgument("filter") {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        },
                        navArgument("edit") {
                            type = NavType.LongType
                            defaultValue = -1L
                        },
                        navArgument("add") {
                            type = NavType.BoolType
                            defaultValue = false
                        },
                        navArgument("cat") {
                            type = NavType.LongType
                            defaultValue = -1L
                        },
                    ),
                ) { entry ->
                    AboveDock {
                        ExpensesScreen(
                            vm = vm,
                            onOpenMerchant = ::openMerchant,
                            initialFilter = entry.arguments?.getString("filter"),
                            openExpenseId = entry.arguments?.getLong("edit")?.takeIf { it > 0 },
                            openNewExpense = entry.arguments?.getBoolean("add") == true,
                            newExpenseCategory = entry.arguments?.getLong("cat")?.takeIf { it > 0 },
                            onOpenSearch = { nav.navigate("search") { launchSingleTop = true } },
                        )
                    }
                }
                composable(Tab.STATS.route) {
                    AboveDock { StatsScreen(vm = vm, onOpenCategory = ::openCategory, onOpenMerchant = ::openMerchant, onOpenMerchants = { open("merchants") }) }
                }
                composable("category/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
                    CategoryDetailScreen(
                        vm = vm,
                        categoryId = entry.arguments?.getLong("id") ?: 0L,
                        onBack = { nav.popBackStack() },
                        onOpenMerchant = ::openMerchant,
                        onOpenMovements = ::openCategoryMovements,
                    )
                }
                composable("merchant/{key}") { entry ->
                    MerchantDetailScreen(
                        vm = vm,
                        merchantKey = entry.arguments?.getString("key").orEmpty(),
                        onBack = { nav.popBackStack() },
                        onOpenCategory = ::openCategory,
                        onCreateRule = { name -> nav.navigate("rules?pattern=${Uri.encode(name)}") },
                    )
                }
                composable(RECURRING_ROUTE) { RecurringScreen(vm = vm, onBack = { nav.popBackStack() }) }
                composable(LIMITS_ROUTE) { LimitsScreen(vm = vm, onBack = { nav.popBackStack() }) }
                composable(Tab.MORE.route) {
                    AboveDock { MoreScreen(
                        vm = vm,
                        onOpenRecurring = { open(RECURRING_ROUTE) },
                        onOpenLimits = { open(LIMITS_ROUTE) },
                        onOpenGoals = { open("goals") },
                        onOpenTrips = { open("trips") },
                        onOpenDebts = { open("debts") },
                        onOpenRules = { open("rules") },
                        onOpenImport = { open("import") },
                        onOpenSearch = { open("search") },
                        onOpenMerchants = { open("merchants") },
                        onOpenCategories = { open("categories") },
                        onOpenChallenges = { open("challenges") },
                        onOpenPanel = { kind -> open("panel/${kind.name}") },
                        onOpenVehicles = { open("vehicles") },
                        onOpenHomes = { open("homes") },
                        onOpenPolicies = { open("policies") },
                        onOpenCompare = { open("compare") },
                        onOpenPaymentMethods = { open("methods") },
                        onOpenProfiles = { open("profiles") },
                        onOpenSettings = { open(SETTINGS_ROUTE) },
                        onOpenHelp = { open("help") },
                    ) }
                }
                composable(
                    "rules?pattern={pattern}",
                    arguments = listOf(navArgument("pattern") { type = NavType.StringType; nullable = true; defaultValue = null }),
                ) { entry ->
                    RulesScreen(vm = vm, onBack = { nav.popBackStack() }, initialPattern = entry.arguments?.getString("pattern"))
                }
                composable("search") { SearchScreen(vm = vm, onBack = { nav.popBackStack() }) }
                composable("merchants") { MerchantsScreen(vm = vm, onBack = { nav.popBackStack() }, onOpenMerchant = ::openMerchant) }
                composable("trips") {
                    TripsScreen(vm = vm, onBack = { nav.popBackStack() }, onOpenTrip = { id -> nav.navigate("trip/$id") })
                }
                composable("trip/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
                    TripDetailScreen(vm = vm, tripId = entry.arguments?.getLong("id") ?: 0L, onBack = { nav.popBackStack() })
                }
                composable("categories") { CategoriesScreen(vm = vm, onBack = { nav.popBackStack() }) }
                composable("challenges") { ChallengesScreen(vm = vm, onBack = { nav.popBackStack() }) }
                composable("panel/{kind}") { entry ->
                    val kind = com.midinero.control.domain.TrackerKind.of(entry.arguments?.getString("kind")) ?: com.midinero.control.domain.TrackerKind.FUEL
                    com.midinero.control.ui.screens.MeterScreen(kind = kind, vm = vm, onBack = { nav.popBackStack() })
                }
                composable("vehicles") {
                    com.midinero.control.ui.screens.VehiclesScreen(onBack = { nav.popBackStack() }, onOpenVehicle = { id -> nav.navigate("vehicle/$id") })
                }
                composable("vehicle/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
                    com.midinero.control.ui.screens.VehicleDetailScreen(vehicleId = entry.arguments?.getLong("id") ?: 0L, vm = vm, onBack = { nav.popBackStack() })
                }
                composable("methods") { com.midinero.control.ui.screens.PaymentMethodsScreen(onBack = { nav.popBackStack() }) }
                composable("profiles") { com.midinero.control.ui.screens.ProfilesScreen(onBack = { nav.popBackStack() }) }
                composable("homes") {
                    com.midinero.control.ui.screens.HomesScreen(onBack = { nav.popBackStack() }, onOpenHome = { id -> nav.navigate("home/$id") })
                }
                composable("home/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
                    com.midinero.control.ui.screens.HomeDetailScreen(homeId = entry.arguments?.getLong("id") ?: 0L, vm = vm, onBack = { nav.popBackStack() })
                }
                composable("policies") { com.midinero.control.ui.screens.PoliciesScreen(onBack = { nav.popBackStack() }) }
                composable("compare") { com.midinero.control.ui.screens.CompareScreen(onBack = { nav.popBackStack() }, onOpenCategory = ::openCategory) }
                composable("debts") { DebtsScreen(onBack = { nav.popBackStack() }) }
                composable("help") { HelpScreen(onBack = { nav.popBackStack() }) }
                composable("import") { ImportScreen(onBack = { nav.popBackStack() }) }
                composable("goals") { GoalsScreen(onBack = { nav.popBackStack() }) }
                composable(SETTINGS_ROUTE) {
                    SettingsScreen(
                        vm = vm,
                        onBack = { nav.popBackStack() },
                        onOpenHelp = { nav.navigate("help") },
                        onOpenPaymentMethods = { nav.navigate("methods") },
                        onOpenProfiles = { nav.navigate("profiles") },
                    )
                }
            }
            }
            }
            // La lista se funde con la barra de estado en lugar de cortarse en seco
            Box(
                Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).height(10.dp)
                    .background(Brush.verticalGradient(listOf(canvas, canvas.copy(alpha = 0f)))),
            )
            androidx.compose.animation.AnimatedVisibility(
                visible = !wide && rootScreen && !typing,
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
            ) { Dock(currentRoute = currentRoute, onSelect = ::select, onAdd = { adding = true }) }
            AppSnackbarHost(
                snackbar,
                Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
                    .padding(bottom = if (!wide && rootScreen && !typing) DockSpace else 0.dp),
            )
            }
          }
        }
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

/** Una pestaña: su lista termina por encima de la barra flotante. */
@Composable
private fun AboveDock(content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalBottomInset provides LocalDockInset.current, content = content)

/** Lo que tapan por abajo la barra flotante y la del sistema. */
private val LocalDockInset = compositionLocalOf { 0.dp }

private fun AnimatedContentTransitionScope<NavBackStackEntry>.betweenTabs(): Boolean {
    fun isTab(e: NavBackStackEntry) = Tab.entries.any { it.route == e.destination.route?.substringBefore("?") }
    return isTab(initialState) && isTab(targetState)
}
