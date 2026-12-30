package com.midinero.control.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.midinero.control.BuildConfig
import com.midinero.control.data.Profiles
import com.midinero.control.domain.DateRange
import com.midinero.control.domain.Garage
import com.midinero.control.domain.MerchantCatalog
import com.midinero.control.domain.Meters
import com.midinero.control.domain.Recurrence
import com.midinero.control.domain.Split
import com.midinero.control.domain.HouseholdArea
import com.midinero.control.domain.TrackerKind
import com.midinero.control.domain.TripStats
import com.midinero.control.domain.TripStatus
import com.midinero.control.domain.formatCents
import com.midinero.control.domain.formatQuantity
import com.midinero.control.domain.tr
import com.midinero.control.ui.DebtsViewModel
import com.midinero.control.ui.GoalsViewModel
import com.midinero.control.ui.HouseholdViewModel
import com.midinero.control.share.ShareApi
import com.midinero.control.ui.MainViewModel
import com.midinero.control.ui.theme.AppIcons
import com.midinero.control.ui.theme.Grout
import com.midinero.control.ui.theme.Motif
import java.time.LocalDate

/** Todo lo que no cabe en la barra de abajo: lo que más se usa, en teselas grandes de color con su estado al día. */
@Composable
fun MoreScreen(
    vm: MainViewModel,
    onOpenRecurring: () -> Unit,
    onOpenLimits: () -> Unit,
    onOpenGoals: () -> Unit,
    onOpenTrips: () -> Unit,
    onOpenDebts: () -> Unit,
    onOpenRules: () -> Unit,
    onOpenImport: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenMerchants: () -> Unit = {},
    onOpenCategories: () -> Unit = {},
    onOpenChallenges: () -> Unit = {},
    onOpenPanel: (TrackerKind) -> Unit = {},
    onOpenVehicles: () -> Unit = {},
    onOpenHomes: () -> Unit = {},
    onOpenPolicies: () -> Unit = {},
    onOpenCompare: () -> Unit = {},
    onOpenPaymentMethods: () -> Unit = {},
    onOpenProfiles: () -> Unit = {},
    onOpenShare: () -> Unit = {},
    onOpenSettings: () -> Unit,
    onOpenHelp: () -> Unit,
    goalsVm: GoalsViewModel = viewModel(),
    debtsVm: DebtsViewModel = viewModel(),
    householdVm: HouseholdViewModel = viewModel(),
) {
    val recurring by vm.recurring.collectAsStateWithLifecycle()
    val categories by vm.expenseCategories.collectAsStateWithLifecycle()
    val goals by goalsVm.goals.collectAsStateWithLifecycle()
    val trips by vm.trips.collectAsStateWithLifecycle()
    val debts by debtsVm.debts.collectAsStateWithLifecycle()
    val rules by vm.customRules.collectAsStateWithLifecycle()
    val prefsVersion by vm.prefs.changes.collectAsStateWithLifecycle()
    val split by vm.split.collectAsStateWithLifecycle()
    val features by Profiles.features.collectAsStateWithLifecycle()
    val budget = remember(prefsVersion) { vm.prefs.monthlyBudgetCents }
    var showMerchants by rememberSaveable { mutableStateOf(false) }
    var showTags by rememberSaveable { mutableStateOf(false) }
    val entrance = rememberEntrance()

    val activeRecurring = recurring.filter { it.active && !it.isIncome }
    val limits = categories.count { (it.monthlyLimitCents ?: 0L) > 0 }
    val activeGoals = goals.filter { !it.goal.archived }
    val today = LocalDate.now()
    val liveTrips = trips.count { TripStats.status(it, today) != TripStatus.FINISHED }
    val balances = remember(debts) { Split.balances(debts) }
    val owed = balances.filter { it.balanceCents > 0 }.sumOf { it.balanceCents }
    val owe = -balances.filter { it.balanceCents < 0 }.sumOf { it.balanceCents }

    val gridState = rememberLazyStaggeredGridState()
    ScrollToTopOnReselect("more", gridState)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        LazyVerticalStaggeredGrid(
            // En pantallas anchas, las secciones se reparten en dos columnas
            columns = StaggeredGridCells.Fixed(if (maxWidth >= 680.dp) 2 else 1),
            state = gridState,
            contentPadding = screenPadding(),
            verticalItemSpacing = 14.dp,
            horizontalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            item(key = "header", span = StaggeredGridItemSpan.FullLine) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ScreenHeader(tr("Más", "More"))
                    if (features.profiles) ProfileSwitcherCard(onManage = onOpenProfiles)
                    // Buscador de acceso rápido
                    Row(
                        Modifier
                            .entrance(entrance, 0)
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.medium)
                            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                            .clickable(role = Role.Button, onClick = onOpenSearch)
                            .heightIn(min = 54.dp)
                            .padding(horizontal = 18.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(AppIcons.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(21.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(
                            tr("Buscar en todos tus movimientos", "Search all your transactions"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }
            }

            item(key = "plan") {
                Column(Modifier.entrance(entrance, 1)) {
                    GroupTitle(tr("Planifica", "Plan"))
                    TileGroup {
                        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(Grout)) {
                            SectionTile(
                                AppIcons.Repeat, SectionColors.recurring, Motif.SAIL, tr("Cargos fijos", "Recurring"),
                                if (activeRecurring.isEmpty()) tr("Alquiler, suscripciones…", "Rent, subscriptions…")
                                else "${activeRecurring.size} · " + formatCents(activeRecurring.sumOf { Recurrence.monthlyEquivalentCents(it) }) + tr("/mes", "/month"),
                                onOpenRecurring, Modifier.weight(1f).fillMaxHeight(),
                            )
                            SectionTile(
                                AppIcons.Gauge, SectionColors.limits, Motif.RING, tr("Límites", "Limits"),
                                when {
                                    budget > 0 -> tr("Presupuesto ${formatCents(budget)}", "Budget ${formatCents(budget)}")
                                    limits > 0 -> if (limits == 1) tr("1 categoría", "1 category") else tr("$limits categorías", "$limits categories")
                                    else -> tr("Pon un tope al mes", "Set a monthly cap")
                                },
                                onOpenLimits, Modifier.weight(1f).fillMaxHeight(),
                            )
                        }
                        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(Grout)) {
                            SectionTile(
                                AppIcons.Trophy, SectionColors.goals, Motif.FLOWER, tr("Metas de ahorro", "Savings goals"),
                                if (activeGoals.isEmpty()) tr("Aparta para algo", "Save for something")
                                else tr("${formatCents(activeGoals.sumOf { it.progress.savedCents })} ahorrado", "${formatCents(activeGoals.sumOf { it.progress.savedCents })} saved"),
                                onOpenGoals, Modifier.weight(1f).fillMaxHeight(),
                            )
                            SectionTile(
                                AppIcons.Plane, SectionColors.trips, Motif.PINWHEEL, tr("Viajes y eventos", "Trips and events"),
                                if (liveTrips == 0) tr("Con su presupuesto", "With their own budget")
                                else if (liveTrips == 1) tr("1 en marcha", "1 active") else tr("$liveTrips en marcha", "$liveTrips active"),
                                onOpenTrips, Modifier.weight(1f).fillMaxHeight(),
                            )
                        }
                        MenuRow(
                            AppIcons.People, SectionColors.debts, tr("Cuentas con amigos", "Split with friends"),
                            when {
                                owed > 0 && owe > 0 -> tr("Te deben ${formatCents(owed)} · debes ${formatCents(owe)}", "You're owed ${formatCents(owed)} · you owe ${formatCents(owe)}")
                                owed > 0 -> tr("Te deben ${formatCents(owed)}", "You're owed ${formatCents(owed)}")
                                owe > 0 -> tr("Debes ${formatCents(owe)}", "You owe ${formatCents(owe)}")
                                else -> tr("Gastos compartidos y quién debe qué", "Shared expenses and who owes what")
                            },
                            onClick = onOpenDebts,
                        )
                        if (ShareApi.available) {
                            val others = split.map { it.first }.filter { it.id != vm.prefs.shareDevice && !it.left }
                            MenuRow(
                                AppIcons.Heart, SectionColors.merchants, tr("Compartir en pareja", "Share with your partner"),
                                when {
                                    others.isNotEmpty() -> tr("Con ", "With ") + others.joinToString(", ") { it.name }
                                    split.isNotEmpty() -> tr("Falta que entre la otra persona", "Waiting for the other person to join")
                                    else -> tr("Las mismas cuentas, cada uno en su móvil", "The same accounts, each on your own phone")
                                },
                                onClick = onOpenShare,
                            )
                        }
                    }
                }
            }

            item(key = "household") {
                Column(Modifier.entrance(entrance, 3)) {
                    HouseholdSection(householdVm, onOpenPanel, onOpenVehicles, onOpenHomes, onOpenPolicies)
                }
            }

            item(key = "organise") {
                Column(Modifier.entrance(entrance, 5)) {
                    GroupTitle(tr("Organiza", "Organise"))
                    TileGroup {
                        MenuRow(
                            AppIcons.Shapes, SectionColors.categories, tr("Categorías", "Categories"),
                            tr("Crea las tuyas, ordénalas u oculta las que no uses", "Create your own, reorder them or hide the ones you don't use"),
                            onClick = onOpenCategories,
                        )
                        MenuRow(
                            AppIcons.Rule, SectionColors.rules, tr("Tus reglas", "Your rules"),
                            if (rules.isEmpty()) tr("«Si contiene… ponle esta categoría»", "“If it contains… use this category”")
                            else if (rules.size == 1) tr("1 regla", "1 rule") else tr("${rules.size} reglas", "${rules.size} rules"),
                            onClick = onOpenRules,
                        )
                        MenuRow(
                            AppIcons.Ranking, SectionColors.merchants, tr("Dónde gastas más", "Where you spend most"),
                            tr("Tus comercios por importe, cuántas veces vas y el ticket medio", "Your merchants by amount, how often you go and the average ticket"),
                            onClick = onOpenMerchants,
                        )
                        if (features.paymentMethods) MenuRow(
                            AppIcons.Wallet, SectionColors.import, tr("Métodos de pago", "Payment methods"),
                            tr("Tarjetas, efectivo, transferencias… y lo gastado con cada uno", "Cards, cash, transfers… and what you spent with each"),
                            onClick = onOpenPaymentMethods,
                        )
                        MenuRow(
                            AppIcons.Compare, SectionColors.compare, tr("Comparar periodos", "Compare periods"),
                            tr("Entre las fechas que quieras: la luz de 2025 frente a 2024…", "Between any dates: this year's electricity against last year's…"),
                            onClick = onOpenCompare,
                        )
                        MenuRow(
                            AppIcons.Trophy, SectionColors.goals, tr("Retos de ahorro", "Savings challenges"),
                            tr("Días sin gastos, gastar menos en algo, rachas…", "No-spend days, spend less on something, streaks…"),
                            onClick = onOpenChallenges,
                        )
                        MenuRow(
                            AppIcons.Hash, SectionColors.categories, tr("Etiquetas", "Tags"),
                            tr("Junta gastos con #etiquetas en la nota", "Group expenses with #tags in the note"),
                            onClick = { showTags = true },
                        )
                        MenuRow(
                            AppIcons.Store, SectionColors.merchants, tr("Comercios que ya conoce", "Merchants it already knows"),
                            tr("${MerchantCatalog.all.size} con su categoría · añade los tuyos con foto", "${MerchantCatalog.all.size} with their category · add yours with a photo"),
                            onClick = { showMerchants = true },
                        )
                        MenuRow(
                            AppIcons.Upload, SectionColors.import, tr("Importar del banco", "Import from your bank"),
                            tr("Movimientos desde un CSV", "Transactions from a CSV"),
                            onClick = onOpenImport,
                        )
                    }
                }
            }

            item(key = "app") {
                Column(Modifier.entrance(entrance, 7)) {
                    GroupTitle("MiDinero")
                    TileGroup {
                        MenuRow(
                            AppIcons.Settings, SectionColors.settings, tr("Ajustes", "Settings"),
                            tr("Detección, avisos, privacidad y copias", "Detection, alerts, privacy and backups"),
                            onClick = onOpenSettings,
                        )
                        MenuRow(
                            AppIcons.Help, SectionColors.help, tr("Ayuda", "Help"),
                            tr("Preguntas frecuentes", "Frequently asked questions"),
                            onClick = onOpenHelp,
                        )
                    }
                    Text(
                        "MiDinero ${BuildConfig.VERSION_NAME} · " +
                            if (split.isEmpty()) tr("tus datos, solo en tu móvil", "your data, only on your phone")
                            else tr("tus datos, solo en los móviles que comparten este perfil", "your data, only on the phones sharing this profile"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth().padding(top = 18.dp),
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }

    if (showMerchants) KnownMerchantsSheet(vm, onDismiss = { showMerchants = false })
    if (showTags) TagsSheet(vm, onDismiss = { showTags = false })
}

@Composable
private fun GroupTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 4.dp, top = 10.dp, bottom = 10.dp).asHeading())
}

/** Un apartado de Casa y coche. */
private data class Household(val area: HouseholdArea, val icon: ImageVector, val color: Color, val title: String, val line: String, val onClick: () -> Unit)

/**
 * Casa y coche: los apartados que usas, cada uno con su dato del año, y los demás plegados. Sin usar ninguno queda en una sola fila,
 * para no llenar la pantalla con lo que no te hace falta.
 */
@Composable
private fun HouseholdSection(
    hvm: HouseholdViewModel,
    onOpenPanel: (TrackerKind) -> Unit,
    onOpenVehicles: () -> Unit,
    onOpenHomes: () -> Unit,
    onOpenPolicies: () -> Unit,
) {
    val categories by hvm.categories.collectAsStateWithLifecycle()
    val expenses by hvm.expenses.collectAsStateWithLifecycle()
    val assets by hvm.vehicles.collectAsStateWithLifecycle()
    val vehicles = assets.filter { !it.isHome }
    val homes = assets.filter { it.isHome && !it.archived }
    val policies by hvm.policies.collectAsStateWithLifecycle()
    val inUse = hvm.inUse.collectAsStateWithLifecycle().value ?: return
    var showAll by rememberSaveable { mutableStateOf(false) }
    if (inUse.isEmpty() && !showAll) {
        TileGroup {
            MenuRow(
                AppIcons.Home, SectionColors.homes, tr("Casa y coche", "Home and car"),
                tr("Combustible, luz, gas, agua, coches y seguros", "Fuel, electricity, gas, water, cars and insurance"),
                onClick = { showAll = true },
            )
        }
        return
    }
    val year = DateRange.year(LocalDate.now().year)
    fun entries(kind: TrackerKind) =
        Meters.inRange(Meters.entries(kind, categories, expenses), year)
    val fuelLine = remember(categories, expenses) {
        val e = entries(TrackerKind.FUEL)
        if (e.isEmpty()) null else {
            val f = Meters.fuel(e)
            listOfNotNull(f.litersPer100?.let { formatQuantity(it) + " l/100 km" }, formatCents(f.totalCents) + tr(" este año", " this year")).joinToString(" · ")
        }
    }
    fun meterLine(kind: TrackerKind): String? {
        val e = entries(kind)
        if (e.isEmpty()) return null
        return formatCents(e.sumOf { it.cents }) + tr(" este año", " this year")
    }
    val lightLine = remember(categories, expenses) { meterLine(TrackerKind.ELECTRICITY) }
    val gasLine = remember(categories, expenses) { meterLine(TrackerKind.GAS) }
    val waterLine = remember(categories, expenses) { meterLine(TrackerKind.WATER) }
    val carLine = remember(vehicles, categories, expenses) {
        val car = Meters.entries(TrackerKind.CAR, categories, expenses)
        val today = LocalDate.now()
        val next = Garage.reminders(vehicles, car, emptyList()).firstOrNull { it.isActive(today) }
        when {
            next != null -> (vehicles.firstOrNull { it.id == next.refId }?.name ?: next.title) + ": " + next.message(today)
            vehicles.isEmpty() -> null
            vehicles.size == 1 -> vehicles[0].name
            else -> tr("${vehicles.size} coches", "${vehicles.size} cars")
        }
    }
    val policyLine = remember(policies) { nextPolicyLabel(policies.filter { !it.archived }) }
    val sections = listOf(
        Household(HouseholdArea.FUEL, TrackerKind.FUEL.icon, TrackerKind.FUEL.color, tr("Combustible", "Fuel"), fuelLine ?: tr("Litros, consumo y precio", "Litres, consumption and price")) { onOpenPanel(TrackerKind.FUEL) },
        Household(HouseholdArea.CARS, AppIcons.Car, SectionColors.cars, tr("Coches", "Cars"), carLine ?: tr("ITV, aceite y lo que te cuesta", "MOT, oil and what it costs"), onOpenVehicles),
        Household(HouseholdArea.ELECTRICITY, TrackerKind.ELECTRICITY.icon, TrackerKind.ELECTRICITY.color, tr("Luz", "Electricity"), lightLine ?: tr("kWh por tramos y excedentes", "kWh by period and exports")) { onOpenPanel(TrackerKind.ELECTRICITY) },
        Household(HouseholdArea.GAS, TrackerKind.GAS.icon, TrackerKind.GAS.color, tr("Gas", "Gas"), gasLine ?: tr("kWh y precio del kWh", "kWh and price per kWh")) { onOpenPanel(TrackerKind.GAS) },
        Household(HouseholdArea.WATER, TrackerKind.WATER.icon, TrackerKind.WATER.color, tr("Agua", "Water"), waterLine ?: tr("m³ de cada recibo", "m³ on each bill")) { onOpenPanel(TrackerKind.WATER) },
        Household(
            HouseholdArea.HOMES, AppIcons.Home, SectionColors.homes, tr("Viviendas", "Homes"),
            homes.takeIf { it.isNotEmpty() }?.let { h -> if (h.size == 1) h[0].name else tr("${h.size} viviendas", "${h.size} homes") }
                ?: tr("Gastos de cada casa", "Each home's costs"),
            onOpenHomes,
        ),
    )
    val shown = sections.filter { showAll || it.area in inUse }
    val insurance = showAll || HouseholdArea.INSURANCE in inUse
    GroupTitle(tr("Casa y coche", "Home and car"))
    TileGroup {
        TileRows(shown.size, columns = 2) { i, tile ->
            val s = shown[i]
            Tile(tile, onClick = s.onClick) {
                Column(Modifier.padding(14.dp)) {
                    IconBadge(s.icon, s.color, size = 42.dp)
                    Spacer(Modifier.height(12.dp))
                    Text(s.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(s.line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (insurance) MenuRow(AppIcons.Shield, SectionColors.insurance, tr("Seguros", "Insurance"), policyLine ?: tr("Aviso antes de que renueven", "A reminder before they renew"), onClick = onOpenPolicies)
        val rest = sections.filter { it.area !in inUse }.map { it.title } + listOfNotNull(tr("Seguros", "Insurance").takeIf { HouseholdArea.INSURANCE !in inUse })
        if (rest.isNotEmpty()) ListTile(
            title = if (showAll) tr("Ver menos", "Show less") else tr("Ver más", "Show more"),
            detail = if (showAll) tr("Deja solo lo que usas", "Keep only what you use") else rest.joinToString(", "),
            onClick = { showAll = !showAll },
            trailing = {
                Icon(if (showAll) AppIcons.Up else AppIcons.Down, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
            },
        )
    }
}
