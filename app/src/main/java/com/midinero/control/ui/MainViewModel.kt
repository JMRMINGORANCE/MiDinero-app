package com.midinero.control.ui

import android.app.Application
import androidx.compose.material3.SnackbarHostState
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.midinero.control.MiDineroApp
import com.midinero.control.data.Category
import com.midinero.control.data.CategoryTotal
import com.midinero.control.data.CustomRule
import com.midinero.control.data.DefaultCategories
import com.midinero.control.data.Detection
import com.midinero.control.data.Expense
import com.midinero.control.data.ExpenseSource
import com.midinero.control.data.MerchantRule
import com.midinero.control.data.MerchantSuggestion
import com.midinero.control.data.RecurringExpense
import com.midinero.control.data.RecurringHistory
import com.midinero.control.data.SharedAuthor
import com.midinero.control.data.Trip
import com.midinero.control.domain.Budgets
import com.midinero.control.domain.CategoryInsight
import com.midinero.control.domain.DailyCurve
import com.midinero.control.domain.DetectionStop
import com.midinero.control.domain.Insights
import com.midinero.control.domain.Lang
import com.midinero.control.domain.MerchantInsight
import com.midinero.control.domain.MonthClosing
import com.midinero.control.domain.MonthReport
import com.midinero.control.domain.MonthStats
import com.midinero.control.domain.Period
import com.midinero.control.domain.QuickEntry
import com.midinero.control.domain.QuickEntryParser
import com.midinero.control.domain.Rollover
import com.midinero.control.domain.SearchQuery
import com.midinero.control.domain.SharedBooks
import com.midinero.control.domain.SpendingCalendar
import com.midinero.control.domain.Stats
import com.midinero.control.domain.SubscriptionCandidate
import com.midinero.control.domain.SubscriptionDetector
import com.midinero.control.domain.Tip
import com.midinero.control.domain.Tips
import com.midinero.control.domain.Usual
import com.midinero.control.domain.YearSummary
import com.midinero.control.domain.currentPeriod
import com.midinero.control.domain.dayIndex
import com.midinero.control.domain.label
import com.midinero.control.domain.lengthInDays
import com.midinero.control.domain.monthOf
import com.midinero.control.domain.rangeLabel
import com.midinero.control.domain.tr
import com.midinero.control.domain.zone
import com.midinero.control.share.SharedPerson
import com.midinero.control.share.SharedWho
import com.midinero.control.ui.screens.ExpenseDraft
import com.midinero.control.ui.theme.NoCategory
import com.midinero.control.ui.theme.parseHexColor
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Cuántos días se ofrece en Inicio el cierre del mes anterior. */
private const val CLOSING_DAYS = 7

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = (app as MiDineroApp).repository
    val prefs = (app as MiDineroApp).prefs

    private val _month = MutableStateFlow(currentPeriod())
    val month: StateFlow<YearMonth> = _month.asStateFlow()

    /** Lo que falta por leer la primera vez para pintar Inicio entero. */
    private val unread = MutableStateFlow(setOf("categories", "expenses", "totals", "stats", "recurring"))
    /** Apunta [read] como leído cuando su valor ya se ha entregado, no antes: así nada se pinta a medias. */
    private fun <T> Flow<T>.marking(read: String): Flow<T> = transform { value -> emit(value); unread.update { it - read } }

    /** Si ya se han leído los datos. Antes, las listas están vacías porque aún no han llegado, no porque no haya gastos. */
    val loaded: StateFlow<Boolean> = unread.map { it.isEmpty() }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val categories: StateFlow<List<Category>> =
        repo.categories.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Categorías de gasto (sin las de ingresos), para selectores y límites. */
    val expenseCategories: StateFlow<List<Category>> = repo.categories.map { list -> list.filter { !it.isIncome } }
        .marking("categories")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val incomeCategories: StateFlow<List<Category>> = repo.categories.map { list -> list.filter { it.isIncome } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val expenses: StateFlow<List<Expense>> = _month
        .flatMapLatest { repo.expensesIn(it) }
        .marking("expenses")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _activityRange = MutableStateFlow<com.midinero.control.domain.DateRange?>(null)
    /** Periodo elegido en Actividad (un año, un rango…); null = el mes de siempre. */
    val activityRange: StateFlow<com.midinero.control.domain.DateRange?> = _activityRange.asStateFlow()
    fun setActivityRange(range: com.midinero.control.domain.DateRange?) { _activityRange.value = range }

    /** Movimientos del periodo de [activityRange]. */
    val rangeExpenses: StateFlow<List<Expense>> = _activityRange
        .flatMapLatest { r -> if (r == null) kotlinx.coroutines.flow.flowOf(emptyList()) else repo.expensesBetweenDates(r.start, r.end) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** En un perfil compartido, quién apuntó cada movimiento (por su id), quién lo ha pagado y para quién es. */
    val who: StateFlow<Map<Long, SharedWho>> = whoIs(repo.authors)

    /** Lo mismo de cada cargo fijo: vale para sus próximos pagos. */
    val chargeWho: StateFlow<Map<Long, SharedWho>> = whoIs(repo.chargeAuthors)

    private fun whoIs(authors: Flow<Map<Long, SharedAuthor>>): StateFlow<Map<Long, SharedWho>> = combine(authors, repo.people) { list, people ->
        val byId = people.associateBy { it.id }
        list.mapNotNull { (id, a) ->
            val payer = byId[a.payer ?: a.author] ?: return@mapNotNull null
            id to SharedWho(byId[a.author] ?: payer, payer, a.forWhom?.let { byId[it] }, prefs.shareDevice)
        }.toMap()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** Las personas del perfil compartido, tú primero; vacío si no se comparte. */
    val people: StateFlow<List<SharedPerson>> = repo.people.map { list -> list.sortedBy { if (it.id == prefs.shareDevice) "" else it.name.lowercase() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Quién debe a quién; null si no se llevan las cuentas. */
    val books: StateFlow<SharedBooks?> = repo.books.map { b -> b.takeIf { it.rules.on } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Lo que ha pagado cada persona del perfil compartido en el mes que se ve, tú primero. Vacío si no se comparte. */
    val split: StateFlow<List<Pair<SharedPerson, Long>>> = combine(repo.people, _month.flatMapLatest { repo.spentByPerson(it) }) { people, spent ->
        people.map { it to (spent[it.id] ?: 0L) }.filter { (p, cents) -> !p.left || cents > 0 }
            .sortedBy { (p, _) -> if (p.id == prefs.shareDevice) "" else p.name.lowercase() }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val totals: StateFlow<List<CategoryTotal>> = _month
        .flatMapLatest { repo.totalsIn(it) }
        .marking("totals")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Estadísticas del mes visto, con los 6 meses anteriores para la tendencia. */
    val stats: StateFlow<MonthStats?> = _month
        .flatMapLatest { m ->
            combine(repo.expensesBetween(m.minusMonths(Usual.MONTHS.toLong()), m), repo.recurring) { list, charges ->
                Stats.compute(m, list, recurringCharges = charges)
            }
        }
        .flowOn(Dispatchers.Default)
        .marking("stats")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Gastos de los 6 meses anteriores al visto, para sugerir límites y ver cuántos se cumplieron. */
    private val history: StateFlow<List<Expense>> = _month
        .flatMapLatest { m -> repo.expensesBetween(m.minusMonths(6), m.minusMonths(1)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * Lo que se suma a cada límite si está activado arrastrar lo que sobra: la clave null es el presupuesto total.
     */
    val rollover: StateFlow<Map<Long?, Long>> = combine(_month, history, repo.categories, prefs.changes) { m, hist, cats, _ ->
        if (!prefs.rolloverEnabled) return@combine emptyMap()
        val prev = m.minusMonths(1)
        val prevSpending = hist.filter { !it.isIncome && monthOf(it.timestamp) == prev }
        val active = prevSpending.isNotEmpty()
        val byCategory = prevSpending.groupBy { it.categoryId }.mapValues { (_, l) -> l.sumOf { it.amountCents } }
        buildMap {
            cats.filter { !it.isIncome && (it.monthlyLimitCents ?: 0L) > 0 }.forEach { c ->
                put(c.id, Rollover.bonus(c.monthlyLimitCents!!, byCategory[c.id] ?: 0L, active))
            }
            val budget = prefs.monthlyBudgetCents
            if (budget > 0) put(null, Rollover.bonus(budget, prevSpending.sumOf { it.amountCents }, active))
        }.filterValues { it > 0 }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** Lo que sueles gastar al mes en cada categoría. */
    val usual: StateFlow<Map<Long?, Long>> = combine(_month, history) { m, list -> Usual.before(m, list).byCategory.filterValues { it > 0 } }
        .flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** Meses cumplidos / meses con datos, por categoría con límite. */
    val compliance: StateFlow<Map<Long, Pair<Int, Int>>> = combine(_month, history, repo.categories) { m, list, cats ->
        val limits = cats.mapNotNull { c -> c.monthlyLimitCents?.takeIf { it > 0 }?.let { c.id to it } }.toMap()
        Budgets.compliance(list, limits, m)
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    private val _year = MutableStateFlow(currentPeriod().year)
    val year: StateFlow<Int> = _year.asStateFlow()

    val yearSummary: StateFlow<YearSummary?> = _year
        .flatMapLatest { y -> repo.expensesBetween(YearMonth.of(y - 1, 1), YearMonth.of(y, 12)).map { SpendingCalendar.year(y, it) } }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun previousYear() { _year.value -= 1 }
    fun nextYear() { if (_year.value < currentPeriod().year) _year.value += 1 }

    // ---------- Sugerencias ----------

    /** Pagos que parecen suscripciones y aún no están en Cargos fijos. */
    val subscriptionCandidates: StateFlow<List<SubscriptionCandidate>> =
        // Basta con el último año: una suscripción viva tiene pagos recientes.
        combine(repo.expensesBetween(currentPeriod().minusMonths(12), currentPeriod()), repo.recurring, prefs.changes) { expenses, recurring, _ ->
            val ignored = prefs.ignoredSubscriptions
            SubscriptionDetector.detect(expenses, recurring).filter { it.merchantKey !in ignored }
        }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun addSubscription(c: SubscriptionCandidate) {
        saveRecurring(
            RecurringExpense(
                name = c.merchant,
                amountCents = c.amountCents,
                categoryId = c.categoryId,
                dayOfMonth = c.dayOfMonth,
                nextDueEpochDay = c.nextDate.toEpochDay(),
            )
        )
    }

    fun ignoreSubscription(c: SubscriptionCandidate) {
        prefs.ignoredSubscriptions = prefs.ignoredSubscriptions + c.merchantKey
    }

    /** El cierre del mes anterior, los primeros días de este y mientras no se haya visto ni descartado; se ofrece en Inicio. */
    val pendingClosing: StateFlow<MonthClosing?> = prefs.changes
        .map { currentPeriod().takeIf { it.dayIndex(java.time.LocalDate.now()) <= CLOSING_DAYS }?.minusMonths(1)?.takeIf { m -> prefs.closingSeen.let { it == null || it < m } } }
        .distinctUntilChanged()
        .flatMapLatest { m -> if (m == null) flowOf(null) else repo.closing(m).map { c -> c.takeIf { it.spentCents > 0 } } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun dismissClosing(month: YearMonth) { prefs.closingSeen = month }

    /** Si la detección de pagos parece parada; se mira al volver a la app y cuando cambian los gastos. */
    private val _detectionStop = MutableStateFlow<DetectionStop?>(null)
    val detectionStop: StateFlow<DetectionStop?> = _detectionStop.asStateFlow()

    fun checkDetection() {
        viewModelScope.launch { _detectionStop.value = repo.detectionStop()?.takeIf { it.key != Detection.dismissed(getApplication()) } }
    }

    /** «Está bien»: no se vuelve a decir de este parón. */
    fun dismissDetectionStop(stop: DetectionStop) {
        Detection.setDismissed(getApplication(), stop.key)
        _detectionStop.value = null
    }

    /** Consejos del mes visto. */
    val tips: StateFlow<List<Tip>> = _month
        .flatMapLatest { m ->
            combine(repo.expensesBetween(m.minusMonths(Usual.MONTHS.toLong()), m), repo.categories, repo.recurring) { list, cats, rec ->
                Tips.generate(m, list, cats.associateBy { it.id }, rec)
            }
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    // ---------- Búsqueda en todo el historial ----------

    private val _search = MutableStateFlow("")
    val search: StateFlow<String> = _search.asStateFlow()

    fun setSearch(text: String) {
        _search.value = text.take(60)
    }

    /** Movimientos de cualquier mes que encajan con la búsqueda (hasta 300, los más recientes). */
    val searchResults: StateFlow<List<Expense>> =
        combine(repo.allExpenses, repo.categories, _search) { all, cats, text ->
            val q = SearchQuery.parse(text)
            if (q.isEmpty) emptyList()
            else {
                val byId = cats.associateBy { it.id }
                all.asSequence().filter { q.matches(it, it.categoryId?.let(byId::get)) }.take(300).toList()
            }
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun rememberSearch(text: String) {
        val t = text.trim()
        if (t.length >= 2) prefs.recentSearches = (listOf(t) + prefs.recentSearches.filter { !it.equals(t, true) }).take(6)
    }

    /** Texto con el resumen del periodo que se está viendo, para compartir. */
    suspend fun monthReport(): String = withContext(Dispatchers.Default) {
        val m = _month.value
        val list = repo.expensesIn(m).first()
        val previous = repo.expensesIn(m.minusMonths(1)).first()
        val cats = repo.categories.first().associateBy { it.id }
        val spent = list.filter { !it.isIncome }
        val top = spent.groupBy { it.categoryId }
            .map { (id, l) -> (id?.let { cats[it] }?.let { "${it.emoji} ${it.name}" } ?: tr("Sin categoría", "Uncategorised")) to l.sumOf { it.amountCents } }
            .sortedByDescending { it.second }
        MonthReport.text(
            periodLabel = m.rangeLabel() ?: m.label().lowercase(),
            spentCents = spent.sumOf { it.amountCents },
            incomeCents = list.filter { it.isIncome }.sumOf { it.amountCents },
            previousSpentCents = previous.filter { !it.isIncome }.sumOf { it.amountCents },
            topCategories = top,
            budgetCents = prefs.monthlyBudgetCents.takeIf { it > 0 },
        )
    }

    // ---------- Viajes y eventos ----------

    val trips: StateFlow<List<Trip>> = repo.trips.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val tripTotals: StateFlow<Map<Long, Long>> = repo.tripTotals.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    fun tripExpenses(tripId: Long): Flow<List<Expense>> = repo.tripExpenses(tripId)

    /** Guarda un viaje; [onDone] recibe cuántos gastos ya apuntados se han recogido en él. */
    fun saveTrip(trip: Trip, collectExisting: Boolean, onDone: (Int) -> Unit = {}) {
        viewModelScope.launch { onDone(repo.saveTrip(trip, collectExisting).second) }
    }

    fun deleteTrip(trip: Trip) = viewModelScope.launch { repo.deleteTrip(trip) }

    // ---------- Reglas personalizadas ----------

    val customRules: StateFlow<List<CustomRule>> =
        repo.customRules.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun saveCustomRule(rule: CustomRule, applyToHistory: Boolean, onDone: (Int) -> Unit = {}) {
        viewModelScope.launch {
            repo.saveCustomRule(rule)
            onDone(if (applyToHistory) repo.applyRuleToHistory(rule) else 0)
        }
    }

    fun deleteCustomRule(rule: CustomRule) = viewModelScope.launch { repo.deleteCustomRule(rule) }

    // ---------- Tus comercios ----------

    val customMerchants: StateFlow<List<com.midinero.control.data.CustomMerchant>> =
        repo.customMerchants.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** [onResult] recibe false si ya hay otro comercio tuyo con ese nombre. */
    fun saveCustomMerchant(merchant: com.midinero.control.data.CustomMerchant, onResult: (Boolean) -> Unit = {}) {
        viewModelScope.launch { onResult(repo.saveCustomMerchant(merchant)) }
    }

    fun deleteCustomMerchant(merchant: com.midinero.control.data.CustomMerchant) =
        viewModelScope.launch { repo.deleteCustomMerchant(merchant) }

    fun categoryInsight(categoryId: Long): Flow<CategoryInsight> = _month
        .flatMapLatest { m -> combine(repo.expensesBetween(m.minusMonths(Usual.MONTHS.toLong()), m), repo.recurring) { list, charges -> Insights.category(categoryId, m, list, charges) } }
        .flowOn(Dispatchers.Default)

    /** Ranking de comercios de los últimos [days] días (0 = todo el historial). */
    fun merchantRanking(days: Int): Flow<List<com.midinero.control.domain.MerchantStat>> = repo.allExpenses
        .map { all ->
            val today = java.time.LocalDate.now()
            val from = if (days <= 0) java.time.LocalDate.of(1970, 1, 1) else today.minusDays(days.toLong() - 1)
            com.midinero.control.domain.MerchantRanking.rank(all, from, today)
        }
        .flowOn(Dispatchers.Default)

    // ---------- Retos de ahorro ----------

    val challengeProgress: StateFlow<List<com.midinero.control.domain.ChallengeProgress>> =
        combine(repo.allExpenses, prefs.changes) { all, _ -> com.midinero.control.domain.Challenges.evaluateAll(prefs.challenges, all) }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun addChallenge(type: com.midinero.control.domain.ChallengeType, target: Long, categoryId: Long?) {
        prefs.challenges = prefs.challenges + com.midinero.control.domain.Challenge(java.util.UUID.randomUUID().toString(), type, target, categoryId)
    }

    fun deleteChallenge(id: String) {
        prefs.challenges = prefs.challenges.filterNot { it.id == id }
    }

    /** Gasto por etiqueta (#cumpleaños…) en todo el historial. */
    val tagTotals: Flow<List<com.midinero.control.domain.Tags.TagTotal>> = repo.allExpenses
        .map { com.midinero.control.domain.Tags.totals(it) }
        .flowOn(Dispatchers.Default)

    /** Movimientos con la etiqueta [key], del más reciente al más antiguo. */
    fun taggedExpenses(key: String): Flow<List<Expense>> = repo.allExpenses
        .map { all -> all.filter { key in com.midinero.control.domain.Tags.of(it.note) }.sortedByDescending { it.timestamp } }
        .flowOn(Dispatchers.Default)

    fun merchantInsight(merchantKey: String): Flow<MerchantInsight> = repo.allExpenses
        .map { Insights.merchant(merchantKey, it) }
        .flowOn(Dispatchers.Default)

    fun recategorizeMerchant(merchantKey: String, categoryId: Long) {
        viewModelScope.launch { repo.recategorizeMerchant(merchantKey, categoryId) }
    }

    val learnedRules: StateFlow<Int> =
        repo.learnedRulesCount.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    val recurring: StateFlow<List<RecurringExpense>> =
        repo.recurring.marking("recurring").stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** De cada pago (por su id) de un cargo fijo con fin, cuántos quedaban después de él. */
    val paymentsLeft: StateFlow<Map<Long, Int>> =
        repo.paymentsLeft.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** [payer] y [forWhom]: quién lo paga y para quién es, en un perfil que lleva las cuentas. */
    fun saveRecurring(recurring: RecurringExpense, payer: String? = null, forWhom: String? = null) {
        viewModelScope.launch {
            val withCategory = if (recurring.categoryId == null && !recurring.isIncome) {
                recurring.copy(categoryId = repo.categorize(recurring.name))
            } else recurring
            repo.saveRecurring(withCategory, payer, forWhom)
        }
    }

    fun deleteRecurring(recurring: RecurringExpense) {
        viewModelScope.launch { repo.deleteRecurring(recurring) }
    }

    fun skipNextCharge(recurring: RecurringExpense) {
        viewModelScope.launch { repo.skipNextCharge(recurring) }
    }

    fun chargeNow(recurring: RecurringExpense) {
        viewModelScope.launch { repo.chargeNow(recurring) }
    }

    suspend fun recurringHistory(id: Long): RecurringHistory = repo.recurringHistory(id)

    fun setRecurringActive(recurring: RecurringExpense, active: Boolean) {
        viewModelScope.launch { repo.setRecurringActive(recurring, active) }
    }

    val merchants: StateFlow<List<MerchantSuggestion>> =
        repo.merchants.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun setMonth(month: YearMonth) {
        if (month <= currentPeriod()) _month.value = month
    }

    /** Cambia el día de inicio del mes y vuelve al periodo actual. */
    fun setPeriodStartDay(day: Int) {
        prefs.periodStartDay = day
        Period.startDay = day
        _month.value = currentPeriod()
    }

    fun goToCurrentMonth() { _month.value = currentPeriod() }

    fun previousMonth() { _month.value = _month.value.minusMonths(1) }
    fun nextMonth() {
        if (_month.value < currentPeriod()) _month.value = _month.value.plusMonths(1)
    }

    /**
     * Añade un gasto (o ingreso) manual. Si no se elige categoría, un gasto se intenta categorizar
     * automáticamente y un ingreso va a "Otros ingresos".
     */
    /** Guarda lo que devuelve el editor; si es en otra moneda recuerda el cambio para la próxima vez. */
    fun addExpense(d: ExpenseDraft) {
        d.rate?.let { r -> d.originalCurrency?.let { prefs.setRate(it, r) } }
        addExpense(
            d.amountCents, d.merchant, d.note, d.categoryId, d.timestamp, d.isIncome, d.originalCurrency, d.originalAmountCents,
            tripId = d.tripId, autoTrip = false, receipt = d.receipt, details = d.details, accountId = d.accountId, payer = d.payer, forWhom = d.forWhom,
        )
        val prevId = d.previousFuelId
        val prevKm = d.previousFuelKm
        if (prevId != null && prevKm != null) viewModelScope.launch { repo.setFuelTripKm(prevId, prevKm) }
    }

    fun addExpense(
        amountCents: Long,
        merchant: String,
        note: String,
        categoryId: Long?,
        timestamp: Long,
        isIncome: Boolean = false,
        originalCurrency: String? = null,
        originalAmountCents: Long? = null,
        tripId: Long? = null,
        autoTrip: Boolean = true,
        receipt: String? = null,
        details: String? = null,
        accountId: Long? = null,
        /** En un perfil que lleva las cuentas, quién lo ha pagado (null = tú) y para quién es (null = para todos). */
        payer: String? = null,
        forWhom: String? = null,
    ) {
        viewModelScope.launch {
            val trip = tripId ?: if (autoTrip && !isIncome) repo.autoTripFor(timestamp) else null
            val finalCategory = categoryId ?: if (isIncome) {
                repo.categoryIdByName(DefaultCategories.OTROS_INGRESOS)
            } else repo.categorize(merchant)
            val id = repo.addExpense(
                Expense(
                    amountCents = amountCents,
                    merchant = merchant.trim(),
                    note = note.trim(),
                    categoryId = finalCategory,
                    timestamp = timestamp,
                    source = ExpenseSource.MANUAL,
                    isIncome = isIncome,
                    originalCurrency = originalCurrency,
                    originalAmountCents = originalAmountCents,
                    tripId = trip,
                    receipt = receipt,
                    details = details,
                    accountId = accountId,
                )
            )
            if (payer != null) repo.setPayer(id, payer, forWhom)
        }
    }

    fun setPayer(expense: Expense, payer: String, forWhom: String?) {
        viewModelScope.launch { repo.setPayer(expense.id, payer, forWhom) }
    }

    /** Apunta una frase rápida ("12,50 café ayer"). Devuelve lo entendido o null si no hay importe. */
    fun quickAdd(text: String): QuickEntry? {
        val entry = QuickEntryParser.parse(text) ?: return null
        val time = if (entry.date == LocalDate.now()) java.time.LocalTime.now() else java.time.LocalTime.NOON
        addExpense(
            entry.amountCents, entry.merchant, "", null,
            entry.date.atTime(time).atZone(zone).toInstant().toEpochMilli(), entry.isIncome,
        )
        return entry
    }

    fun updateExpense(old: Expense, new: Expense, learnMerchant: Boolean) {
        viewModelScope.launch { repo.updateExpense(old, new, learnMerchant) }
    }

    /** Guarda en un movimiento ya apuntado lo que se ha cambiado en el editor. */
    fun updateExpense(old: Expense, d: ExpenseDraft) {
        d.rate?.let { r -> d.originalCurrency?.let { prefs.setRate(it, r) } }
        updateExpense(
            old,
            old.copy(
                amountCents = d.amountCents, merchant = d.merchant, note = d.note, categoryId = d.categoryId,
                timestamp = d.timestamp, isIncome = d.isIncome,
                originalCurrency = d.originalCurrency, originalAmountCents = d.originalAmountCents,
                tripId = d.tripId, receipt = d.receipt, details = d.details, accountId = d.accountId,
            ),
            d.learn,
        )
    }

    /** Pasa el movimiento a otro perfil; [onDone] recibe el perfil, o null si falló. */
    fun moveToProfile(expense: Expense, target: com.midinero.control.data.Profile, onDone: (Boolean) -> Unit) {
        viewModelScope.launch { onDone(runCatching { repo.moveToProfile(expense, target) }.isSuccess) }
    }

    /** Datos para la imagen del resumen del mes visto. */
    fun monthReportData(): MonthReportImage? {
        val m = _month.value
        val s = stats.value?.takeIf { it.month == m } ?: return null
        return MonthReportImage(
            monthLabel = m.label(),
            totalCents = s.totalCents,
            previousTotalCents = s.previousTotalCents,
            previousMonthName = m.minusMonths(1).format(Lang.dateFormat("LLLL")),
            incomeCents = s.incomeCents,
            dailyAverageCents = s.dailyAverageCents,
            cumulative = DailyCurve.cumulative(m, expenses.value),
            days = m.lengthInDays(),
            categories = reportCategories(s.byCategory),
        )
    }

    /** Datos de la imagen del resumen del año que se está viendo en Análisis. */
    fun yearReportData(): YearReportImage? {
        val s = yearSummary.value?.takeIf { it.count > 0 } ?: return null
        return YearReportImage(
            year = s.year,
            totalCents = s.totalCents,
            previousCents = s.previousCents,
            partial = s.year == LocalDate.now().year,
            incomeCents = s.incomeCents,
            monthlyAverageCents = s.monthlyAverageCents,
            byMonth = s.byMonth.map { it.second },
            maxMonthName = s.maxMonth?.format(Lang.dateFormat("LLLL")).orEmpty(),
            topMerchant = s.topMerchants.firstOrNull(),
            categories = reportCategories(s.byCategory),
        )
    }

    private fun reportCategories(byCategory: List<Pair<Long?, Long>>): List<ReportCategory> {
        val known = categories.value.associateBy { it.id }
        return byCategory.map { (id, cents) ->
            val c = id?.let { known[it] }
            ReportCategory(c?.name ?: tr("Sin categoría", "Uncategorised"), c?.emoji ?: "❔", c?.let { parseHexColor(it.colorHex) } ?: NoCategory, cents)
        }
    }

    fun deleteExpense(expense: Expense) = deleteExpenses(listOf(expense))

    /**
     * Borra movimientos y, con cada gasto, lo que te devolvieron de él. Con [snackbar] lo dice ([message]) y deja deshacerlo:
     * vuelve todo lo que se borró.
     */
    fun deleteExpenses(list: List<Expense>, message: String = "", snackbar: SnackbarHostState? = null) {
        viewModelScope.launch {
            val deleted = list.flatMap { repo.deleteExpense(it) }.distinctBy { it.id }
            snackbar?.showUndo(message) { viewModelScope.launch { deleted.forEach { repo.restoreExpense(it) } } }
        }
    }

    /** Borra un movimiento desde su ficha o deslizándolo, y deja deshacerlo. */
    fun deleteMovement(expense: Expense, snackbar: SnackbarHostState) {
        val deleted = when {
            expense.isIncome -> tr("Ingreso eliminado", "Income deleted")
            expense.isRefund -> tr("Devolución eliminada", "Refund deleted")
            else -> tr("Gasto eliminado", "Expense deleted")
        }
        deleteExpenses(listOf(expense), "$deleted: ${expense.merchant}", snackbar)
    }

    /** Un aviso breve que sigue aunque se cierre la hoja desde la que se pide. */
    fun say(message: String, snackbar: SnackbarHostState) {
        viewModelScope.launch { snackbar.showSnackbar(message) }
    }

    /** Cambia la categoría de un movimiento desde su ficha; con [always], vale también para los próximos pagos en ese comercio. */
    fun setCategory(expense: Expense, categoryId: Long, always: Boolean) = updateExpense(expense, expense.copy(categoryId = categoryId), learnMerchant = always)

    /** Selección múltiple: pone la misma categoría a varios movimientos. */
    fun setCategory(ids: List<Long>, categoryId: Long) {
        viewModelScope.launch { repo.setCategory(ids, categoryId) }
    }

    /** Marca movimientos como «no son duplicados» para no volver a avisar de ellos. */
    fun markNotDuplicates(ids: Collection<Long>) {
        prefs.notDuplicates = prefs.notDuplicates + ids
    }

    /** Copia un gasto con fecha de ahora (útil para gastos que se repiten a mano). */
    fun duplicateExpense(expense: Expense) {
        viewModelScope.launch {
            repo.addExpense(
                expense.copy(id = 0, timestamp = System.currentTimeMillis(), source = ExpenseSource.MANUAL, rawText = "", receipt = null, refundOf = null, paidBackAt = null)
            )
        }
    }

    fun setLimit(category: Category, limitCents: Long?) {
        viewModelScope.launch { repo.setLimit(category, limitCents) }
    }

    /** [onResult] recibe false si el nombre ya lo usa otra categoría. */
    fun saveCategory(category: Category, onResult: (Boolean) -> Unit = {}) {
        viewModelScope.launch { onResult(repo.saveCategory(category)) }
    }

    /** Crea una categoría desde un editor. [onResult] recibe su id, o null si el nombre ya existe. */
    fun createCategory(category: Category, onResult: (Long?) -> Unit) {
        viewModelScope.launch { onResult(repo.createCategory(category)) }
    }

    /** Borra [category]; con [moveTo], lo que la usaba pasa a esa otra categoría. */
    fun deleteCategory(category: Category, moveTo: Long? = null, snackbar: SnackbarHostState? = null) {
        // En el ámbito del ViewModel: el aviso con «Deshacer» sigue aunque se cierre la pantalla de la categoría
        viewModelScope.launch {
            val deleted = repo.deleteCategory(category, moveTo)
            snackbar?.showUndo(tr("Categoría «${category.name}» eliminada", "Category “${category.name}” deleted")) {
                viewModelScope.launch { repo.restoreCategory(deleted) }
            }
        }
    }

    fun reorderCategories(ids: List<Long>) {
        viewModelScope.launch { repo.reorderCategories(ids) }
    }

    fun forgetLearnedRules() {
        viewModelScope.launch { repo.forgetLearnedRules() }
    }

    // ---------- Tus datos ----------

    val rules: StateFlow<List<MerchantRule>> =
        repo.rules.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun deleteRule(rule: MerchantRule) {
        viewModelScope.launch { repo.deleteRule(rule) }
    }

    fun loadDemo(onDone: () -> Unit = {}) {
        viewModelScope.launch { repo.loadDemo(); goToCurrentMonth(); onDone() }
    }

    fun clearDemo(onDone: () -> Unit = {}) {
        viewModelScope.launch { repo.clearDemo(); onDone() }
    }
}
