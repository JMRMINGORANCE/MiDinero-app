package com.midinero.control.ui.screens

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.midinero.control.data.Category
import com.midinero.control.domain.Budgets
import com.midinero.control.domain.ChallengeState
import com.midinero.control.domain.DetectionTrouble
import com.midinero.control.domain.Forecast
import com.midinero.control.domain.HomeBlock
import com.midinero.control.domain.Split
import com.midinero.control.domain.Tip
import com.midinero.control.domain.currentPeriod
import com.midinero.control.domain.dateOf
import com.midinero.control.domain.monthName
import com.midinero.control.domain.tr
import com.midinero.control.service.PaymentNotificationListener
import com.midinero.control.ui.DebtsViewModel
import com.midinero.control.ui.GoalsViewModel
import com.midinero.control.ui.MainViewModel
import com.midinero.control.ui.PaidBackViewModel
import com.midinero.control.ui.ReportImage
import com.midinero.control.ui.theme.AppIcons
import com.midinero.control.ui.theme.BudgetColors
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Inicio: el total del mes, cómo va el presupuesto y en qué se ha ido (el mosaico); después, apuntar, los avisos que
 * haya, el ritmo del mes, lo último y el plan. En pantallas anchas las mismas piezas se reparten en dos columnas.
 */
@Composable
fun HomeScreen(
    vm: MainViewModel,
    onOpenUncategorized: () -> Unit,
    onOpenCategory: (Long) -> Unit,
    onOpenLimits: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenRecurring: () -> Unit,
    onOpenGoals: () -> Unit,
    onOpenDebts: () -> Unit = {},
    onOpenTrips: () -> Unit = {},
    onOpenTrip: (Long) -> Unit = {},
    onOpenSearch: () -> Unit = {},
    onOpenProfiles: () -> Unit = {},
    onOpenShare: () -> Unit = {},
    onOpenCategoryMovements: (Long) -> Unit = onOpenCategory,
    onAdd: () -> Unit = {},
    onOpenMovements: () -> Unit = {},
    onOpenExpense: (Long) -> Unit = {},
    onOpenChallenges: () -> Unit = {},
    onOpenBizum: (String) -> Unit = {},
    onOpenClosing: (YearMonth) -> Unit = {},
    goalsVm: GoalsViewModel = viewModel(),
    debtsVm: DebtsViewModel = viewModel(),
    paidBackVm: PaidBackViewModel = viewModel(),
) {
    val month by vm.month.collectAsStateWithLifecycle()
    // Como valor y no como estado («by»): la cuadrícula relee los estados al medirse y mezclaría lo de antes con lo de ahora
    val loaded = vm.loaded.collectAsStateWithLifecycle().value
    val split = vm.split.collectAsStateWithLifecycle().value
    val books = vm.books.collectAsStateWithLifecycle().value
    val closing = vm.pendingClosing.collectAsStateWithLifecycle().value
    val categories by vm.expenseCategories.collectAsStateWithLifecycle()
    val totals by vm.totals.collectAsStateWithLifecycle()
    val expenses by vm.expenses.collectAsStateWithLifecycle()
    val recurring by vm.recurring.collectAsStateWithLifecycle()
    val merchants by vm.merchants.collectAsStateWithLifecycle()
    val trips by vm.trips.collectAsStateWithLifecycle()
    val tripTotals by vm.tripTotals.collectAsStateWithLifecycle()
    val incomeCategories by vm.incomeCategories.collectAsStateWithLifecycle()
    val allStats by vm.stats.collectAsStateWithLifecycle()
    val stats = allStats?.takeIf { it.month == month }
    val challenges by vm.challengeProgress.collectAsStateWithLifecycle()
    val subscriptionCandidates by vm.subscriptionCandidates.collectAsStateWithLifecycle()
    val goals by goalsVm.goals.collectAsStateWithLifecycle()
    val tips by vm.tips.collectAsStateWithLifecycle()
    val debts by debtsVm.debts.collectAsStateWithLifecycle()
    val pendingBizums by paidBackVm.pending.collectAsStateWithLifecycle()
    val debtBalances = remember(debts) { Split.balances(debts) }
    val prefsVersion by vm.prefs.changes.collectAsStateWithLifecycle()
    val rollover by vm.rollover.collectAsStateWithLifecycle()
    val baseBudget = remember(prefsVersion) { vm.prefs.monthlyBudgetCents }
    // Con «arrastrar lo que sobra», los límites de este mes incluyen lo que no se gastó el anterior
    val monthlyBudget = if (baseBudget > 0) baseBudget + (rollover[null] ?: 0L) else 0L
    val lastBackup = remember(prefsVersion) { vm.prefs.lastBackupAt }
    val demoLoaded = remember(prefsVersion) { vm.prefs.demoIds.isNotEmpty() }
    val asList = remember(prefsVersion) { vm.prefs.categoriesAsList }
    val blocks = remember(prefsVersion) { vm.prefs.homeLayout.visible }
    val context = LocalContext.current
    val shareScope = rememberCoroutineScope()
    var detectionOn by remember { mutableStateOf(PaymentNotificationListener.isEnabled(context)) }
    var showShare by rememberSaveable { mutableStateOf(false) }
    var arranging by rememberSaveable { mutableStateOf(false) }

    val detectionStop = vm.detectionStop.collectAsStateWithLifecycle().value
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        detectionOn = PaymentNotificationListener.isEnabled(context)
        vm.checkDetection()
    }
    // Un pago recién detectado dice que ya funciona
    LaunchedEffect(expenses) { if (loaded) vm.checkDetection() }

    val totalByCategory = remember(totals) { totals.associate { it.categoryId to it.totalCents } }
    val monthTotal = remember(totals) { totals.sumOf { it.totalCents } }
    val uncategorized = remember(expenses) { expenses.count { it.isUncategorized } }
    // Vibra si, con la app abierta, una categoría pasa de su límite (por ejemplo, al apuntar un gasto)
    val haptics = rememberHaptics()
    val overLimit = remember(categories, totalByCategory, rollover) {
        categories.count { c ->
            val limit = c.monthlyLimitCents ?: 0L
            limit > 0 && (totalByCategory[c.id] ?: 0L) > limit + (rollover[c.id] ?: 0L)
        }
    }
    var lastOverLimit by remember { mutableIntStateOf(if (loaded) overLimit else -1) }
    LaunchedEffect(loaded, overLimit) {
        if (!loaded) return@LaunchedEffect
        if (lastOverLimit in 0 until overLimit) haptics.reject()
        lastOverLimit = overLimit
    }
    // Categorías del mes, de más a menos gasto; al final, las que tienen límite pero aún ningún gasto
    val spends: List<CategorySpend> = remember(categories, totalByCategory, rollover) {
        buildList {
            categories.forEach { c ->
                val spent = totalByCategory[c.id] ?: 0L
                if (spent > 0 || (c.monthlyLimitCents ?: 0L) > 0) add(CategorySpend(c, spent, c.monthlyLimitCents?.let { it + (rollover[c.id] ?: 0L) }))
            }
            val none = totalByCategory[null] ?: 0L
            if (none > 0) add(CategorySpend(null, none, null))
        }.sortedWith(compareByDescending<CategorySpend> { it.spentCents }.thenByDescending { it.limitCents ?: 0L })
    }
    fun openSpend(category: Category?) = if (category == null) onOpenUncategorized() else onOpenCategoryMovements(category.id)

    val entrance = rememberEntrance(loaded)
    val recent = remember(expenses) { expenses.sortedByDescending { it.timestamp }.take(5) }
    val categoryById = remember(categories, incomeCategories) { (categories + incomeCategories).associateBy { it.id } }
    val gridState = rememberLazyStaggeredGridState()
    ScrollToTopOnReselect("home", gridState)

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val columns = if (maxWidth >= 680.dp) 2 else 1
        LazyVerticalStaggeredGrid(
            columns = StaggeredGridCells.Fixed(columns),
            state = gridState,
            contentPadding = screenPadding(),
            verticalItemSpacing = 14.dp,
            horizontalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            item(key = "header", span = StaggeredGridItemSpan.FullLine) {
                HomeHeader({ vm.prefs.hideAmounts = it }, onOpenSearch, onOpenSettings, onOpenProfiles)
            }
            // Hasta leer los datos no se sabe si hay gastos: mientras tanto, ni ceros ni «Empieza aquí»
            if (!loaded) return@LazyVerticalStaggeredGrid

            item(key = "total") {
                Column(Modifier.entrance(entrance, 0), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    HomeHero(
                        month = month,
                        total = monthTotal,
                        stats = stats,
                        count = expenses.count { !it.isIncome && !it.isRefund },
                        budget = monthlyBudget,
                        onPrevious = vm::previousMonth,
                        onNext = vm::nextMonth,
                        onShare = { showShare = true },
                    )
                    if (monthlyBudget > 0) {
                        val today = LocalDate.now()
                        val daily = if (!vm.prefs.fixedDailyBudget) null else {
                            val spentToday = expenses.filter { !it.isIncome && dateOf(it.timestamp) == today }.sumOf { it.amountCents }
                            Budgets.today(month, monthTotal - spentToday, spentToday, monthlyBudget, fixedDaily = true, today = today)
                        }
                        BudgetStrip(Budgets.pace(month, monthTotal, monthlyBudget), daily, onClick = onOpenLimits)
                    }
                }
            }

            if (split.size > 1 && (books != null || split.any { it.second > 0 })) {
                item(key = "split") { PeopleSplit(split, vm.prefs.shareDevice, onOpenShare, Modifier.entrance(entrance, 1), books) }
            }

            if (pendingBizums.isNotEmpty()) item(key = "bizums") { PendingBizums(pendingBizums, onOpenBizum) }

            if (detectionStop != null) item(key = "detection_stop") {
                InfoCard(
                    title = detectionStop.title(),
                    text = detectionStop.explanation(),
                    button = if (detectionStop.kind == DetectionTrouble.NO_PERMISSION) tr("Volver a activar", "Turn it back on") else tr("Revisar", "Check"),
                    onClick = { if (detectionStop.kind == DetectionTrouble.NO_PERMISSION) openNotificationAccess(context) else onOpenSettings() },
                    secondary = tr("Está bien", "It's fine") to { vm.dismissDetectionStop(detectionStop) },
                    icon = AppIcons.Contactless,
                    color = SectionColors.limits,
                )
            }

            if (closing != null && month == currentPeriod()) item(key = "closing") {
                InfoCard(
                    title = tr("Así ha ido ${closing.month.monthName()}", "How ${closing.month.monthName()} went"),
                    text = listOfNotNull(closing.spentLine(), closing.leftLine()).joinToString(" "),
                    button = if ((closing.leftCents ?: 0) > 0) tr("Apartar lo que sobra", "Put it aside") else tr("Ver el cierre", "See how it closed"),
                    onClick = { onOpenClosing(closing.month) },
                    secondary = tr("Ahora no", "Not now") to { vm.dismissClosing(closing.month) },
                    icon = AppIcons.Piggy,
                    color = SectionColors.goals,
                )
            }

            if (expenses.isEmpty() && recurring.isEmpty()) {
                item(key = "start") {
                    InfoCard(
                        title = tr("Empieza aquí 👋", "Start here 👋"),
                        text = tr("Apunta tu primer gasto, o añade tus cargos fijos (alquiler, suscripciones, nómina…) ", "Log your first expense, or add your recurring charges (rent, subscriptions, salary…) ") +
                            tr("para ver desde hoy cuánto te queda cada mes.", "to see from today how much you have left each month."),
                        button = tr("Añadir gasto", "Add expense"),
                        onClick = onAdd,
                        secondary = tr("Cargos fijos", "Recurring") to onOpenRecurring,
                        modifier = Modifier.entrance(entrance, 1),
                    )
                }
            }

            // Tus bloques, en tu orden. Lo que hay que resolver va siempre: los gastos sin categoría, tras las categorías (o arriba, si no
            // se ven), y los avisos de la app, detrás de los tres primeros bloques
            val uncategorizedCard = {
                if (uncategorized > 0) {
                    item(key = "uncategorized") {
                        MenuGroup(null) {
                            MenuRow(
                                AppIcons.Shapes, BudgetColors.warning,
                                if (uncategorized == 1) tr("1 gasto sin categoría", "1 uncategorised expense") else tr("$uncategorized gastos sin categoría", "$uncategorized uncategorised expenses"),
                                if (uncategorized == 1) tr("Toca para asignarle una", "Tap to assign one") else tr("Toca para asignarles una", "Tap to assign them one"),
                                onClick = onOpenUncategorized,
                            )
                        }
                    }
                }
            }
            val notices = {
                if (demoLoaded) {
                    item(key = "demo") {
                        InfoCard(
                            title = tr("Estás viendo datos de ejemplo", "You're viewing sample data"),
                            text = tr("Explora la app con ellos. Cuando quieras empezar con tus datos, bórralos: lo que hayas apuntado tú se queda.", "Explore the app with it. When you want to start with your own data, delete it: anything you logged yourself stays."),
                            button = tr("Borrar ejemplos", "Delete samples"),
                            onClick = { vm.clearDemo() },
                            icon = AppIcons.Mosaic,
                        )
                    }
                }

                if (!detectionOn && detectionStop == null) {
                    item(key = "detection") {
                        TurnOnDetectionCard(onOpenSettings)
                    }
                }

                // Recordatorio de copia de seguridad si hay datos y hace más de un mes de la última
                if (merchants.sumOf { it.uses } >= 20 && System.currentTimeMillis() - lastBackup > 30L * 24 * 3600 * 1000) {
                    item(key = "backup") {
                        TipCard(
                            Tip("💾", if (lastBackup == 0L) tr("Aún no has guardado ninguna copia de seguridad. Actívala en Ajustes → Tus datos.", "You haven't saved a backup yet. Turn it on in Settings → Your data.")
                            else tr("Hace más de un mes de tu última copia de seguridad. Guárdala en Ajustes → Tus datos.", "Your last backup is more than a month old. Save one in Settings → Your data.")),
                            onClick = onOpenSettings,
                        )
                    }
                }
            }
            if (HomeBlock.CATEGORIES !in blocks) uncategorizedCard()
            blocks.forEachIndexed { position, block ->
                when (block) {
                    HomeBlock.CATEGORIES -> {
                        item(key = "categories") {
                            CategoriesBlock(month, spends, monthTotal, asList, { vm.prefs.categoriesAsList = it }, ::openSpend, Modifier.entrance(entrance, 1))
                        }
                        uncategorizedCard()
                    }

                    HomeBlock.QUICK -> item(key = "quick") { QuickEntryBar(vm, Modifier.entrance(entrance, 2)) }

                    HomeBlock.SHORTCUTS -> item(key = "actions") {
                        QuickActions(
                            modifier = Modifier.entrance(entrance, 3),
                            actions = listOf(
                                QuickAction(AppIcons.Repeat, tr("Fijos", "Recurring"), onOpenRecurring),
                                QuickAction(AppIcons.Gauge, tr("Límites", "Limits"), onOpenLimits),
                                QuickAction(AppIcons.Trophy, tr("Metas", "Goals"), onOpenGoals),
                                QuickAction(AppIcons.Plane, tr("Viajes", "Trips"), onOpenTrips),
                                QuickAction(AppIcons.People, tr("Amigos", "Friends"), onOpenDebts),
                            ),
                        )
                    }

                    HomeBlock.TIPS -> tips.take(2).forEachIndexed { i, tip ->
                        item(key = "tip_$i") { TipCard(tip, onClick = tip.categoryId?.let { id -> { onOpenCategory(id) } }) }
                    }

                    HomeBlock.RHYTHM -> if (expenses.isNotEmpty()) {
                        item(key = "rhythm") {
                            Column {
                                SectionHeader(tr("Ritmo del mes", "Month pace"))
                                MonthRhythm(month, expenses, monthlyBudget, stats, Modifier.padding(top = 6.dp))
                            }
                        }
                    }

                    HomeBlock.RECENT -> if (recent.isNotEmpty()) {
                        item(key = "recent") {
                            Column {
                                SectionHeader(title = tr("Últimos movimientos", "Latest activity"), action = tr("Ver todos", "See all"), onAction = onOpenMovements)
                                TileGroup(Modifier.padding(top = 6.dp)) {
                                    recent.forEach { e ->
                                        val category = e.categoryId?.let { categoryById[it] }
                                        MovementTile(e, category, listOfNotNull(relativeDay(dateOf(e.timestamp)), category?.name).joinToString(" · "), onClick = { onOpenExpense(e.id) })
                                    }
                                }
                            }
                        }
                    }

                    HomeBlock.PLAN -> {
                        item(key = "plan") { SectionHeader(title = tr("Tu plan", "Your plan")) }

                        // Previsión de fin de mes (solo en el mes actual y con algún gasto)
                        stats?.let { Forecast.of(it, monthlyBudget, recurring) }?.let { forecast ->
                            item(key = "forecast") { ForecastCard(forecast, onClick = onOpenLimits) }
                        }

                        // Pagos que se repiten cada mes y aún no están en Fijos: se ofrecen de uno en uno
                        subscriptionCandidates.firstOrNull()?.let { c ->
                            item(key = "subscription_${c.merchantKey}") {
                                SubscriptionSuggestionCard(
                                    candidate = c,
                                    category = c.categoryId?.let { categoryById[it] },
                                    more = subscriptionCandidates.size - 1,
                                    onAdd = {
                                        vm.addSubscription(c)
                                        Toast.makeText(context, tr("«${c.merchant}» añadido a Fijos", "“${c.merchant}” added to Recurring"), Toast.LENGTH_SHORT).show()
                                    },
                                    onIgnore = { vm.ignoreSubscription(c) },
                                    onSeeAll = onOpenRecurring,
                                )
                            }
                        }

                        // Retos de ahorro en marcha (los dos más avanzados)
                        challenges.filter { it.state != ChallengeState.FAILED }.sortedByDescending { it.ratio }.take(2).forEach { p ->
                            item(key = "challenge_${p.challenge.id}") { ChallengeCard(p, categories, onClick = onOpenChallenges) }
                        }

                        item(key = "plan_recurring") { RecurringPlanCard(recurring.filter { it.active && !it.isIncome }, categoryById, onOpenRecurring) }
                        item(key = "plan_goals") { GoalsPlanCard(goals, onOpenGoals) }
                        item(key = "plan_trips") { TripsPlanCard(trips, tripTotals, onOpenTrips, onOpenTrip) }
                        if (debtBalances.isNotEmpty()) item(key = "plan_debts") { DebtsPlanCard(debtBalances, onOpenDebts) }
                    }
                }
                if (position == 2) notices()
            }
            if (blocks.size < 3) notices()

            item(key = "arrange") {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    QuietButton(onClick = { arranging = true }) { Text(tr("Cambiar lo que se ve en Inicio", "Change what Home shows")) }
                }
            }
        }
    }

    if (arranging) HomeLayoutSheet(vm, onDismiss = { arranging = false })
    if (showShare) {
        ShareMonthSheet(
            onDismiss = { showShare = false },
            onImage = {
                showShare = false
                shareScope.launch {
                    val data = vm.monthReportData() ?: return@launch
                    val bitmap = withContext(Dispatchers.Default) { ReportImage.render(context, data) }
                    runCatching { ReportImage.share(context, bitmap) }
                }
            },
            onText = {
                showShare = false
                shareScope.launch {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, vm.monthReport())
                    runCatching { context.startActivity(Intent.createChooser(send, tr("Compartir resumen del mes", "Share month summary"))) }
                }
            },
        )
    }
}

/** Lo gastado en cada categoría, en mosaico o en lista. */
@Composable
private fun CategoriesBlock(
    month: YearMonth, spends: List<CategorySpend>, total: Long, asList: Boolean, onAsList: (Boolean) -> Unit, onOpen: (Category?) -> Unit, modifier: Modifier = Modifier,
) = Column(modifier) {
    val spent = spends.filter { it.spentCents > 0 }
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(tr("Gasto por categoría", "Spending by category"), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).asHeading())
        if (spent.isNotEmpty()) ActionCluster {
            RoundAction(
                if (asList) AppIcons.Mosaic else AppIcons.Rows,
                if (asList) tr("Ver en mosaico", "Show as mosaic") else tr("Ver en lista", "Show as list"),
                { onAsList(!asList) },
            )
        }
    }
    when {
        spent.isEmpty() -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
            GhostMosaic(148.dp)
            Text(
                if (month == currentPeriod()) tr("Con tu primer gasto se coloca la primera tesela.", "Your first expense lays the first tile.")
                else tr("No hay gastos apuntados en este mes.", "No expenses were logged this month."),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 12.dp),
            )
        }
        asList -> TileGroup {
            val top = spends.maxOf { it.spentCents }
            spends.forEach { s -> SpendRow(s, total, top, onClick = { onOpen(s.category) }) }
        }
        else -> {
            // Con pocas categorías basta un mosaico más bajo; con la letra grande, crece para que quepa
            val base = when (spent.size) { 1 -> 150; 2 -> 180; 3, 4 -> 240; else -> 304 }
            CategoryMosaic(
                items = spent.map { MosaicItem(it.category, it.category?.name ?: tr("Sin categoría", "Uncategorised"), it.spentCents, it.limitCents) },
                height = (base * LocalDensity.current.fontScale.coerceIn(1f, 1.5f)).dp,
                onOpen = onOpen,
                onOpenRest = { onAsList(true) },
            )
        }
    }
}

/** La app aún no puede leer los avisos de pago: se ofrece darle permiso. */
@Composable
private fun TurnOnDetectionCard(onMore: () -> Unit) {
    val context = LocalContext.current
    InfoCard(
        title = tr("Activa la detección de Google Pay", "Turn on Google Pay detection"),
        text = tr("Dale a MiDinero acceso a las notificaciones para registrar automáticamente lo que pagas con el móvil.", "Give MiDinero notification access to log what you pay with your phone automatically."),
        button = tr("Activar", "Turn on"),
        onClick = { openNotificationAccess(context) },
        secondary = tr("Más info", "Learn more") to onMore,
        icon = AppIcons.Contactless,
    )
}
