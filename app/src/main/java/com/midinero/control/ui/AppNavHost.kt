package com.midinero.control.ui

import android.net.Uri
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.midinero.control.data.Profiles
import com.midinero.control.domain.TrackerKind
import com.midinero.control.domain.currentPeriod
import com.midinero.control.ui.screens.CategoriesScreen
import com.midinero.control.ui.screens.CategoryDetailScreen
import com.midinero.control.ui.screens.ChallengesScreen
import com.midinero.control.ui.screens.ClosingScreen
import com.midinero.control.ui.screens.CompareScreen
import com.midinero.control.ui.screens.DebtsScreen
import com.midinero.control.ui.screens.ExpensesScreen
import com.midinero.control.ui.screens.GoalsScreen
import com.midinero.control.ui.screens.HelpScreen
import com.midinero.control.ui.screens.HomeDetailScreen
import com.midinero.control.ui.screens.HomeScreen
import com.midinero.control.ui.screens.HomesScreen
import com.midinero.control.ui.screens.ImportScreen
import com.midinero.control.ui.screens.LimitsScreen
import com.midinero.control.ui.screens.LocalBottomInset
import com.midinero.control.ui.screens.MerchantDetailScreen
import com.midinero.control.ui.screens.MerchantsScreen
import com.midinero.control.ui.screens.MeterScreen
import com.midinero.control.ui.screens.MoreScreen
import com.midinero.control.ui.screens.PaymentMethodsScreen
import com.midinero.control.ui.screens.PoliciesScreen
import com.midinero.control.ui.screens.ProfilesScreen
import com.midinero.control.ui.screens.RecurringScreen
import com.midinero.control.ui.screens.RulesScreen
import com.midinero.control.ui.screens.SearchScreen
import com.midinero.control.ui.screens.SettingsScreen
import com.midinero.control.ui.screens.ShareScreen
import com.midinero.control.ui.screens.StatsScreen
import com.midinero.control.ui.screens.TripDetailScreen
import com.midinero.control.ui.screens.TripsScreen
import com.midinero.control.ui.screens.VehicleDetailScreen
import com.midinero.control.ui.screens.VehiclesScreen
import java.time.YearMonth

// Las pantallas de la app y cómo se va de una a otra.

/** Cómo se navega: cambiar de pestaña, abrir una pantalla encima de la actual o volver. */
internal class Navigator(private val nav: NavHostController) {

    /** Cambia de pestaña, y cada una recuerda dónde estaba. */
    fun go(route: String) {
        val start = nav.graph.findStartDestination().id
        if (route == Tab.HOME.route) {
            // Inicio es la raíz: se vuelve a ella quitando lo que haya encima. No se «restaura» su pila guardada,
            // porque podía contener Actividad (abierta desde una categoría o un movimiento) y se volvía a abrir.
            if (!nav.popBackStack(start, inclusive = false)) open(route)
            return
        }
        nav.navigate(route) {
            popUpTo(start) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    fun open(route: String) = nav.navigate(route) { launchSingleTop = true }

    /**
     * Abre lo que pide un aviso o un acceso directo. Lo que no es una pestaña va encima de Inicio: como pestaña recuperaría lo que
     * se dejó abierto sobre ello la última vez, y no se vería lo que se ha pedido.
     */
    fun request(route: String) {
        if (Tab.entries.any { it.route == route }) return go(route)
        nav.popBackStack(nav.graph.findStartDestination().id, inclusive = false)
        open(route)
    }

    fun back() { nav.popBackStack() }

    fun category(id: Long) = open("category/$id")

    fun categoryMovements(id: Long) = open("expenses?filter=category:$id")

    fun merchant(key: String) {
        // Un comercio sin letras ("1234") no tiene clave: no hay historial que abrir.
        if (key.isNotBlank()) open("merchant/${Uri.encode(key)}")
    }
}

/** Todas las pantallas. [twoPane]: Inicio enseña Actividad a su lado. [onAdd] abre el editor de un gasto nuevo; [onOpenBizum], un Bizum recibido. */
@Composable
internal fun AppNavHost(nav: NavHostController, go: Navigator, vm: MainViewModel, twoPane: Boolean, onAdd: () -> Unit, onOpenBizum: (String) -> Unit, modifier: Modifier = Modifier) {
    NavHost(
        navController = nav,
        startDestination = Tab.HOME.route,
        modifier = modifier,
        // Entre pestañas, un fundido; al entrar en una pantalla interior, se desliza desde la derecha y vuelve por donde vino.
        enterTransition = { if (betweenTabs()) fadeIn(tween(220)) else fadeIn(tween(240)) + slideInHorizontally(tween(320, easing = EaseOutCubic)) { it / 6 } },
        exitTransition = { fadeOut(tween(140)) },
        popEnterTransition = { fadeIn(tween(240)) },
        popExitTransition = { if (betweenTabs()) fadeOut(tween(140)) else fadeOut(tween(160)) + slideOutHorizontally(tween(260)) { it / 6 } },
    ) {
        tabs(go, vm, twoPane, onAdd, onOpenBizum)
        plan(go, vm)
        homeAndCar(go, vm)
        organize(go, vm)
    }
}

/** Las cuatro pestañas. */
private fun NavGraphBuilder.tabs(go: Navigator, vm: MainViewModel, twoPane: Boolean, onAdd: () -> Unit, onOpenBizum: (String) -> Unit) {
    composable(Tab.HOME.route) {
        AboveDock {
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    HomeScreen(
                        vm = vm,
                        onOpenUncategorized = { go.open("expenses?filter=uncategorized") },
                        onOpenBizum = onOpenBizum,
                        onOpenCategory = go::category,
                        onOpenLimits = { go.open("limits") },
                        onOpenSettings = { go.open("settings") },
                        onOpenRecurring = { go.open("recurring") },
                        onAdd = onAdd,
                        onOpenMovements = { go.go(Tab.EXPENSES.route) },
                        onOpenExpense = { id -> go.open("expenses?edit=$id") },
                        onOpenClosing = { go.open("closing/$it") },
                        onOpenChallenges = { go.open("challenges") },
                        onOpenGoals = { go.open("goals") },
                        onOpenDebts = { go.open("debts") },
                        onOpenTrips = { go.open("trips") },
                        onOpenTrip = { id -> go.open("trip/$id") },
                        onOpenSearch = { go.open("search") },
                        onOpenCategoryMovements = go::categoryMovements,
                        onOpenProfiles = { go.open("profiles") },
                        onOpenShare = { go.open("share/${Profiles.current}") },
                    )
                }
                if (twoPane) Box(Modifier.weight(1f).fillMaxHeight()) {
                    ExpensesScreen(vm = vm, onOpenMerchant = go::merchant, initialFilter = null, onOpenSearch = { go.open("search") })
                }
            }
        }
    }
    composable(
        route = "expenses?filter={filter}&edit={edit}&add={add}&cat={cat}&n={n}",
        arguments = listOf(
            navArgument("filter") { type = NavType.StringType; nullable = true; defaultValue = null },
            navArgument("edit") { type = NavType.LongType; defaultValue = -1L },
            navArgument("add") { type = NavType.BoolType; defaultValue = false },
            navArgument("cat") { type = NavType.LongType; defaultValue = -1L },
            // Número de petición: distingue abrir lo mismo dos veces (el «+» del widget, por ejemplo)
            navArgument("n") { type = NavType.LongType; defaultValue = 0L },
        ),
    ) { entry ->
        AboveDock {
            ExpensesScreen(
                vm = vm,
                onOpenMerchant = go::merchant,
                initialFilter = entry.arguments?.getString("filter"),
                openExpenseId = entry.arguments?.getLong("edit")?.takeIf { it > 0 },
                openNewExpense = entry.arguments?.getBoolean("add") == true,
                newExpenseCategory = entry.arguments?.getLong("cat")?.takeIf { it > 0 },
                request = entry.arguments?.getLong("n") ?: 0L,
                onOpenSearch = { go.open("search") },
            )
        }
    }
    composable(Tab.STATS.route) {
        AboveDock { StatsScreen(vm = vm, onOpenCategory = go::category, onOpenMerchant = go::merchant, onOpenMerchants = { go.open("merchants") }, onOpenClosing = { go.open("closing/$it") }) }
    }
    composable(Tab.MORE.route) {
        AboveDock {
            MoreScreen(
                vm = vm,
                onOpenRecurring = { go.open("recurring") },
                onOpenLimits = { go.open("limits") },
                onOpenGoals = { go.open("goals") },
                onOpenTrips = { go.open("trips") },
                onOpenDebts = { go.open("debts") },
                onOpenRules = { go.open("rules") },
                onOpenImport = { go.open("import") },
                onOpenSearch = { go.open("search") },
                onOpenMerchants = { go.open("merchants") },
                onOpenCategories = { go.open("categories") },
                onOpenChallenges = { go.open("challenges") },
                onOpenPanel = { kind -> go.open("panel/${kind.name}") },
                onOpenVehicles = { go.open("vehicles") },
                onOpenHomes = { go.open("homes") },
                onOpenPolicies = { go.open("policies") },
                onOpenCompare = { go.open("compare") },
                onOpenPaymentMethods = { go.open("methods") },
                onOpenProfiles = { go.open("profiles") },
                // Si el perfil abierto ya se comparte, a lo suyo; si no, a elegir cuál o a unirse
                onOpenShare = { go.open(if (vm.prefs.shareCode != null) "share/${Profiles.current}" else "profiles") },
                onOpenSettings = { go.open("settings") },
                onOpenHelp = { go.open("help") },
            )
        }
    }
}

/** Planificar: límites, cargos fijos, metas, viajes, cuentas con amigos y retos. */
private fun NavGraphBuilder.plan(go: Navigator, vm: MainViewModel) {
    composable("limits") { LimitsScreen(vm = vm, onBack = go::back) }
    composable("recurring") { RecurringScreen(vm = vm, onBack = go::back) }
    composable("goals") { GoalsScreen(onBack = go::back) }
    composable("closing/{month}") { entry ->
        val month = remember(entry) { runCatching { YearMonth.parse(entry.arguments?.getString("month")) }.getOrNull() ?: currentPeriod().minusMonths(1) }
        ClosingScreen(
            vm = vm, month = month, onBack = go::back,
            onOpenGoals = { go.open("goals") }, onOpenRecurring = { go.open("recurring") }, onOpenLimits = { go.open("limits") }, onOpenStats = { go.go(Tab.STATS.route) },
        )
    }
    composable("trips") { TripsScreen(vm = vm, onBack = go::back, onOpenTrip = { id -> go.open("trip/$id") }) }
    composable("trip/{id}", arguments = idArgument) { TripDetailScreen(vm = vm, tripId = it.idArg, onBack = go::back, onOpenMerchant = go::merchant) }
    composable("debts") { DebtsScreen(onBack = go::back) }
    composable("challenges") { ChallengesScreen(vm = vm, onBack = go::back) }
}

/** Casa y coche: contadores, coches, viviendas y seguros. */
private fun NavGraphBuilder.homeAndCar(go: Navigator, vm: MainViewModel) {
    composable("panel/{kind}") { entry ->
        MeterScreen(kind = TrackerKind.of(entry.arguments?.getString("kind")) ?: TrackerKind.FUEL, vm = vm, onBack = go::back)
    }
    composable("vehicles") { VehiclesScreen(onBack = go::back, onOpenVehicle = { id -> go.open("vehicle/$id") }) }
    composable("vehicle/{id}", arguments = idArgument) { VehicleDetailScreen(vehicleId = it.idArg, vm = vm, onBack = go::back) }
    composable("homes") { HomesScreen(onBack = go::back, onOpenHome = { id -> go.open("home/$id") }) }
    composable("home/{id}", arguments = idArgument) { HomeDetailScreen(homeId = it.idArg, vm = vm, onBack = go::back) }
    composable("policies") { PoliciesScreen(onBack = go::back) }
}

/** Organizar y buscar: categorías, comercios, reglas, periodos, importar, perfiles, ajustes y ayuda. */
private fun NavGraphBuilder.organize(go: Navigator, vm: MainViewModel) {
    composable("search") { SearchScreen(vm = vm, onBack = go::back, onOpenMerchant = go::merchant) }
    composable("compare") { CompareScreen(onBack = go::back, onOpenCategory = go::category) }
    composable("categories") { CategoriesScreen(vm = vm, onBack = go::back) }
    composable("category/{id}", arguments = idArgument) {
        CategoryDetailScreen(vm = vm, categoryId = it.idArg, onBack = go::back, onOpenMerchant = go::merchant, onOpenMovements = go::categoryMovements)
    }
    composable("merchants") { MerchantsScreen(vm = vm, onBack = go::back, onOpenMerchant = go::merchant) }
    composable("merchant/{key}") { entry ->
        MerchantDetailScreen(
            vm = vm,
            merchantKey = entry.arguments?.getString("key").orEmpty(),
            onBack = go::back,
            onOpenCategory = go::category,
            onCreateRule = { name -> go.open("rules?pattern=${Uri.encode(name)}") },
        )
    }
    composable(
        "rules?pattern={pattern}",
        arguments = listOf(navArgument("pattern") { type = NavType.StringType; nullable = true; defaultValue = null }),
    ) { entry -> RulesScreen(vm = vm, onBack = go::back, initialPattern = entry.arguments?.getString("pattern")) }
    composable("import") { ImportScreen(onBack = go::back) }
    composable("methods") { PaymentMethodsScreen(onBack = go::back) }
    composable("profiles") { ProfilesScreen(onBack = go::back, onOpenShare = { id -> go.open("share/$id") }) }
    composable("share/{id}", arguments = idArgument) { ShareScreen(it.idArg.toInt(), onBack = go::back) }
    composable("settings") {
        SettingsScreen(
            vm = vm,
            onBack = go::back,
            onOpenHelp = { go.open("help") },
            onOpenPaymentMethods = { go.open("methods") },
            onOpenProfiles = { go.open("profiles") },
        )
    }
    composable("help") { HelpScreen(onBack = go::back) }
}

private val idArgument = listOf(navArgument("id") { type = NavType.LongType })

private val NavBackStackEntry.idArg: Long get() = arguments?.getLong("id") ?: 0L

/** Una pestaña: su lista termina por encima de la barra flotante, y lo que se enfoca con un teclado no se queda debajo. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AboveDock(content: @Composable () -> Unit) {
    val inset = LocalDockInset.current
    val covered = with(LocalDensity.current) { inset.toPx() }
    CompositionLocalProvider(
        LocalBottomInset provides inset,
        LocalBringIntoViewSpec provides remember(covered) {
            object : BringIntoViewSpec {
                override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) =
                    super.calculateScrollDistance(offset, size, maxOf(containerSize - covered, containerSize / 2))
            }
        },
        content = content,
    )
}

/** Lo que tapan por abajo la barra flotante y la del sistema. */
internal val LocalDockInset = compositionLocalOf { 0.dp }

private fun AnimatedContentTransitionScope<NavBackStackEntry>.betweenTabs(): Boolean {
    fun isTab(e: NavBackStackEntry) = Tab.entries.any { it.route == e.destination.route?.substringBefore("?") }
    return isTab(initialState) && isTab(targetState)
}
