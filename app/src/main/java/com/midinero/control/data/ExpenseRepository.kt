package com.midinero.control.data

import android.os.SystemClock
import android.content.Context
import androidx.core.content.edit
import androidx.room.withTransaction
import com.midinero.control.domain.Bizum
import com.midinero.control.domain.Categorizer
import com.midinero.control.domain.CategoryNames
import com.midinero.control.domain.Currencies
import com.midinero.control.domain.CustomMerchants
import com.midinero.control.domain.DetectionStop
import com.midinero.control.domain.DetectionWatch
import com.midinero.control.domain.HomeLayout
import com.midinero.control.domain.ImportedRow
import com.midinero.control.domain.Lang
import com.midinero.control.domain.MerchantCatalog
import com.midinero.control.domain.MonthClosing
import com.midinero.control.domain.ParsedPayment
import com.midinero.control.domain.PaymentParser
import com.midinero.control.domain.PendingBizum
import com.midinero.control.domain.Period
import com.midinero.control.domain.PersonBalance
import com.midinero.control.domain.Recurrence
import com.midinero.control.domain.RuleMatcher
import com.midinero.control.domain.SharedAccounts
import com.midinero.control.domain.SharedBooks
import com.midinero.control.domain.Split
import com.midinero.control.domain.TripStats
import com.midinero.control.domain.Usual
import com.midinero.control.domain.currentPeriod
import com.midinero.control.domain.dateOf
import com.midinero.control.domain.endMillis
import com.midinero.control.domain.formatCents
import com.midinero.control.domain.monthName
import com.midinero.control.domain.monthOf
import com.midinero.control.domain.shortLabel
import com.midinero.control.domain.startMillis
import com.midinero.control.domain.tr
import com.midinero.control.domain.zone
import com.midinero.control.service.AppNotifications
import com.midinero.control.service.PaymentNotificationListener
import com.midinero.control.share.ShareSync
import com.midinero.control.share.ShareWorker
import com.midinero.control.share.SharedData
import com.midinero.control.share.SharedPerson
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Marca de los gastos de ejemplo (en rawText) para poder borrarlos sin tocar los reales. */
const val DEMO_MARKER = "__demo__"

class ExpenseRepository(
    private val db: AppDatabase,
    private val context: Context,
    private val prefs: AppPrefs = AppPrefs(context),
) {
    private val categoryDao = db.categoryDao()
    private val expenseDao = db.expenseDao()
    private val ruleDao = db.merchantRuleDao()
    private val recurringDao = db.recurringDao()
    private val goalDao = db.goalDao()
    private val customRuleDao = db.ruleDao()
    private val debtDao = db.debtDao()
    private val tripDao = db.tripDao()
    private val customMerchantDao = db.customMerchantDao()
    private val accountDao = db.accountDao()
    private val householdDao = db.householdDao()
    val receipts = ReceiptStore(context)
    private val detectionLock = Mutex()
    private val recurringLock = Mutex()

    /** Lo que comparte este perfil con otros móviles; [device] es este móvil dentro del grupo. */
    fun shared(device: String) = SharedData(db, prefs, device)

    /** Deja de compartir este perfil. Aquí se queda todo como está; a los demás se les dice en cuanto haya conexión. */
    suspend fun stopSharing(profile: Int = Profiles.current) {
        val code = prefs.shareCode ?: return
        val shared = shared(prefs.shareDevice)
        val me = shared.people().firstOrNull { it.id == prefs.shareDevice }
        shared.stop()
        val box = ShareSync.Mailbox(context, profile)
        box.id?.let { ShareWorker.sayGoodbye(context, code, it, me) }
        box.forget()
        prefs.clearShare()
    }

    /** Las personas del perfil compartido, también las que ya no están; vacío si no se comparte. */
    val people: Flow<List<SharedPerson>> = db.sharedDao().observePeople().map(SharedData::peopleOf)

    /** Quién apuntó cada movimiento, quién lo ha pagado y para quién es. */
    val authors: Flow<Map<Long, SharedAuthor>> = db.sharedDao().observeAuthors().map { list -> list.associateBy { it.expenseId } }

    /** Lo mismo de cada cargo fijo. */
    val chargeAuthors: Flow<Map<Long, SharedAuthor>> = db.sharedDao().observeChargeAuthors().map { list -> list.associateBy { it.expenseId } }

    /** Quién debe a quién en un perfil compartido; con las cuentas apagadas, solo cómo se repartía. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val books: Flow<SharedBooks> = db.sharedDao().observeBooks().flatMapLatest { rows ->
        val rules = SharedData.rulesOf(rows)
        val settlements = SharedData.settlementsOf(rows)
        if (!rules.on) flowOf(SharedAccounts.books(rules, emptyList(), settlements))
        else db.sharedDao().observeSharedExpenses().map { SharedAccounts.books(rules, it, settlements) }
    }

    /** Lo que ha pagado cada persona (por su id) en [month]. */
    fun spentByPerson(month: YearMonth): Flow<Map<String, Long>> =
        db.sharedDao().observeSpentByAuthor(month.startMillis(), month.endMillis()).map { list -> list.associate { it.author to it.cents } }

    /** Quién ha pagado un gasto y para quién es (null = para todos). */
    suspend fun setPayer(expenseId: Long, payer: String, forWhom: String?) = shared(prefs.shareDevice).setPayer(expenseId, payer, forWhom)

    /** Lo mismo para los pagos de un cargo fijo, desde ahora. */
    suspend fun setChargePayer(chargeId: Long, payer: String, forWhom: String?) = shared(prefs.shareDevice).setChargePayer(chargeId, payer, forWhom)

    /** Cuántos cambios faltan por contar a los demás (siempre 0 si no se comparte). */
    val unsent: Flow<Int> = db.sharedDao().observeUnsent()

    val categories: Flow<List<Category>> = categoryDao.observeAll()
    val learnedRulesCount: Flow<Int> = ruleDao.observeCount()
    val recurring: Flow<List<RecurringExpense>> = recurringDao.observeAll()

    /** De cada pago (por su id) de un cargo fijo con fin, cuántos quedaban después de él. */
    val paymentsLeft: Flow<Map<Long, Int>> = expenseDao.observePaymentsLeft().map { list -> list.associate { it.expenseId to it.remaining } }
    val merchants: Flow<List<MerchantSuggestion>> = expenseDao.observeMerchants()

    fun expensesIn(month: YearMonth): Flow<List<Expense>> =
        expenseDao.observeBetween(month.startMillis(), month.endMillis())

    /** Movimientos de [start] a [end], los dos días incluidos. */
    fun expensesBetweenDates(start: java.time.LocalDate, end: java.time.LocalDate): Flow<List<Expense>> {
        val zone = java.time.ZoneId.systemDefault()
        return expenseDao.observeBetween(start.atStartOfDay(zone).toInstant().toEpochMilli(), end.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli())
    }

    fun expensesBetween(from: YearMonth, to: YearMonth): Flow<List<Expense>> =
        expenseDao.observeBetween(from.startMillis(), to.endMillis())

    fun totalsIn(month: YearMonth): Flow<List<CategoryTotal>> =
        expenseDao.observeTotalsBetween(month.startMillis(), month.endMillis())

    suspend fun ensureDefaults() {
        if (categoryDao.count() == 0) categoryDao.insertAll(DefaultCategories.all)
        if (categoryDao.countIncome() == 0) categoryDao.insertAll(DefaultCategories.income)
    }

    /** Busca la categoría para un comercio: tus reglas, luego lo aprendido y luego palabras clave. */
    suspend fun categorize(merchant: String): Long? = categorize(merchant, customRuleDao.getAll())

    /** Igual, con tus reglas ya leídas (para clasificar muchos movimientos seguidos sin releerlas cada vez). */
    private suspend fun categorize(merchant: String, rules: List<CustomRule>): Long? {
        RuleMatcher.find(rules, merchant)?.categoryId?.let { return it }
        CustomMerchants.find(customMerchantDao.getAll(), merchant)?.categoryId?.let { return it }
        // Lo aprendido se guarda con el nombre que ves: el limpio del catálogo o el texto original.
        for (name in listOfNotNull(MerchantCatalog.find(merchant)?.name, merchant).distinct()) {
            val key = Categorizer.merchantKey(name)
            if (key.isNotBlank()) ruleDao.get(key)?.let { return it.categoryId }
        }
        val name = Categorizer.suggestCategoryName(merchant) ?: return null
        // Una categoría oculta no se usa para adivinar: mejor preguntar que esconder el gasto ahí
        return defaultCategory(name)?.takeIf { !it.hidden }?.id
    }

    val allExpenses: Flow<List<Expense>> = expenseDao.observeAll()

    /**
     * Pone categoría a los gastos que no la tienen usando tus reglas, lo aprendido y el catálogo de comercios.
     * Se usa una vez al estrenar el catálogo, para que los pagos ya guardados queden clasificados.
     * Devuelve cuántos gastos ha clasificado.
     */
    suspend fun categorizeUncategorized(): Int {
        ensureDefaults()
        val rules = customRuleDao.getAll()
        val byCategory = expenseDao.getUncategorizedSpending()
            .filter { it.merchant.isNotBlank() }
            .mapNotNull { e -> categorize(e.merchant, rules)?.let { it to e.id } }
            .groupBy({ it.first }, { it.second })
        byCategory.forEach { (categoryId, ids) -> expenseDao.setCategory(ids, categoryId) }
        return byCategory.values.sumOf { it.size }
    }

    /** Cambia la categoría de todos los gastos de un comercio (pasados y futuros). */
    suspend fun recategorizeMerchant(merchantKey: String, categoryId: Long) {
        if (merchantKey.isBlank()) return
        ruleDao.upsert(MerchantRule(merchantKey, categoryId))
        val ids = expenseDao.getSpending()
            .filter { Categorizer.merchantKey(it.merchant) == merchantKey }
            .map { it.id }
        if (ids.isNotEmpty()) expenseDao.setCategory(ids, categoryId)
    }

    suspend fun categoryIdByName(name: String): Long? = defaultCategory(name)?.id

    /** Categoría por defecto por su nombre en español, aunque se creara en inglés. */
    private suspend fun defaultCategory(spanish: String): Category? =
        categoryDao.getByName(spanish) ?: CategoryNames.english[spanish]?.let { categoryDao.getByName(it) }

    suspend fun addExpense(expense: Expense): Long {
        val id = expenseDao.insert(expense)
        if (!expense.isIncome) {
            checkBudget(expense.categoryId, expense.timestamp)
            checkTripBudget(expense.tripId)
        }
        return id
    }

    /**
     * Guarda cambios de un gasto. Si [learnMerchant] es true y la categoría ha cambiado,
     * la app recuerda la categoría para ese comercio y la aplica a sus gastos sin categorizar.
     */
    suspend fun updateExpense(old: Expense, new: Expense, learnMerchant: Boolean) {
        db.withTransaction {
            // Si deja de ser un gasto, lo que te devolvieron ya no es de nada; si deja de ser una devolución, tampoco es de un gasto
            val purchase = !new.isIncome && new.amountCents > 0
            expenseDao.update(if (new.isRefund) new else new.copy(refundOf = null, paidBackAt = null))
            for (r in expenseDao.refundsOf(old.id)) {
                if (purchase) expenseDao.update(followed(r, old, new)) else expenseDao.update(r.copy(refundOf = null, paidBackAt = null))
            }
        }
        val catId = new.categoryId
        if (learnMerchant && catId != null && old.categoryId != catId) {
            learn(new.merchant, catId)
        }
        if (!new.isIncome) {
            checkBudget(catId, new.timestamp)
            if (new.tripId != old.tripId || new.amountCents != old.amountCents) checkTripBudget(new.tripId)
        }
    }

    suspend fun learn(merchant: String, categoryId: Long) {
        val key = Categorizer.merchantKey(merchant)
        if (key.isBlank()) return
        ruleDao.upsert(MerchantRule(key, categoryId))
        // Aplica la regla a los gastos sin categoría del mismo comercio ("MERCADONA 1234" = "Mercadona 5678").
        val ids = expenseDao.getUncategorized()
            .filter { Categorizer.merchantKey(it.merchant) == key }
            .map { it.id }
        if (ids.isNotEmpty()) expenseDao.setCategory(ids, categoryId)
    }

    /** Lo que te devolvieron de un gasto lo sigue en todo: comercio, categoría, viaje y, si restaba en su misma fecha, también en ella. */
    private fun followed(refund: Expense, old: Expense, new: Expense): Expense = refund.copy(
        merchant = new.merchant, categoryId = new.categoryId, tripId = new.tripId,
        timestamp = if (dateOf(refund.timestamp) == dateOf(old.timestamp)) refund.timestamp + (new.timestamp - old.timestamp) else refund.timestamp,
    )

    /** Borra un movimiento y, si es un gasto, también lo que te devolvieron de él. Devuelve todo lo borrado, para poder deshacerlo. */
    suspend fun deleteExpense(expense: Expense): List<Expense> = db.withTransaction {
        val refunds = expenseDao.refundsOf(expense.id)
        (refunds + expense).onEach { expenseDao.delete(it) }
    }

    suspend fun setCategory(ids: List<Long>, categoryId: Long) {
        if (ids.isNotEmpty()) expenseDao.setCategory(ids, categoryId)
    }

    /**
     * Pasa un movimiento de este perfil (el abierto) a [target]: allí se guarda con la categoría y el método de pago
     * que se llamen igual (si no hay, sin ellos) y aquí se borra. Devuelve el movimiento tal como quedó allí.
     */
    suspend fun moveToProfile(expense: Expense, target: Profile): Expense {
        val category = expense.categoryId?.let { categoryDao.getById(it) }
        val account = expense.accountId?.let { id -> paymentMethods.first().firstOrNull { it.id == id } }
        val moved = AllProfilesBackup.withProfile(context, target.id) { other ->
            val categoryId = category?.let { c ->
                other.categories.first().firstOrNull { it.isIncome == c.isIncome && Categorizer.normalize(it.name) == Categorizer.normalize(c.name) }?.id
            }
            val accountId = account?.let { a -> other.paymentMethods.first().firstOrNull { Categorizer.normalize(it.name) == Categorizer.normalize(a.name) }?.id }
            // La foto del ticket se copia a la carpeta del otro perfil
            val receipt = expense.receipt?.let { name ->
                ReceiptStore(context).file(name)?.let { src ->
                    runCatching { src.copyTo(java.io.File(context.filesDir, Profiles.receiptsDir(target.id) + "/" + name).apply { parentFile?.mkdirs() }, overwrite = true) }.getOrNull()?.name
                }
            }
            // El viaje y el cargo fijo son de este perfil: allí su número sería el de otro
            val copy = expense.copy(id = 0, categoryId = categoryId, accountId = accountId, tripId = null, recurringId = null, receipt = receipt, refundOf = null)
            val saved = copy.copy(id = other.addExpense(copy))
            // Lo que te devolvieron de un gasto va con él
            expenseDao.refundsOf(expense.id).forEach {
                other.addExpense(it.copy(id = 0, categoryId = categoryId, accountId = null, tripId = null, refundOf = saved.id))
            }
            saved
        }
        deleteExpense(expense)
        return moved
    }

    /** Vuelve a guardar un gasto borrado (deshacer), con su mismo id. */
    suspend fun restoreExpense(expense: Expense) {
        expenseDao.insert(expense)
    }

    /** Registra un pago detectado en una notificación. Devuelve null si es un duplicado. */
    suspend fun addDetectedPayment(
        payment: ParsedPayment,
        rawText: String,
        timestamp: Long,
        eventId: String? = null,
        /** App de la que viene el aviso, para ponerle su método de pago. */
        sourcePackage: String? = null,
        /** Perfil (no abierto) en el que se apunta, cuando el comercio está asignado a otro perfil. */
        otherProfile: Profile? = null,
    ): Pair<Expense, Category?>? = if (payment.income) addDetectedIncome(payment, rawText, timestamp, eventId, otherProfile) else
        detectionLock.withLock {
            val result = db.withTransaction {
            if (eventId != null && db.ingestionDao().contains(eventId)) return@withTransaction null
            ensureDefaults()
            // Google Wallet a veces actualiza la misma notificación: ignorar repetidos en 3 minutos.
            // Pagos en otra moneda se guardan en euros al último cambio usado (o uno aproximado)
            val foreign = payment.currency != Currencies.base
            val rate = if (foreign) prefs.rateFor(payment.currency) ?: Currencies.approxRate(payment.currency) else 1.0
            val eurCents = if (foreign) Currencies.toBaseCents(payment.amountCents, rate) else payment.amountCents
            val customName = RuleMatcher.displayName(customRuleDao.getAll(), payment.merchant)
            // Tus reglas de nombre mandan; luego tus comercios y, si no, la marca conocida («MERCADONA 4432 VALENCIA» → «Mercadona»).
            val merchantName = if (customName != payment.merchant) customName
                else CustomMerchants.find(customMerchantDao.getAll(), payment.merchant)?.name ?: MerchantCatalog.displayName(payment.merchant)
            // Una devolución se guarda en negativo: resta del gasto de su categoría y su mes
            val sign = if (payment.refund) -1 else 1
            val duplicate = expenseDao.detectedBetween(timestamp - 90_000, timestamp + 90_000).any { e ->
                (e.originalCurrency ?: Currencies.base) == payment.currency &&
                    (e.originalAmountCents ?: e.amountCents) == sign * payment.amountCents &&
                    com.midinero.control.domain.DetectedDuplicates.sameMerchant(e.merchant, merchantName)
            } || (!payment.refund && merchantName.equals(tr("Pago con Google Pay", "Google Pay payment"), ignoreCase = true) &&
                expenseDao.countRecentWalletPayments(eurCents, timestamp - 90_000) > 0)
            if (eventId != null) db.ingestionDao().insert(IngestionReceipt(eventId))
            if (duplicate) return@withTransaction null
            val original = if (payment.refund) refundedPurchase(merchantName, eurCents, timestamp) else null
            val categoryId = original?.categoryId ?: categorize(payment.merchant)
            val rateNote = if (foreign) tr("Cambio aproximado", "Approximate rate") + ": 1 ${payment.currency} = ${"%.4f".format(Lang.locale, rate).trimEnd('0').trimEnd('.', ',')} ${Currencies.symbol()}" else ""
            val expense = Expense(
                tripId = original?.tripId ?: autoTripFor(timestamp),
                amountCents = sign * eurCents,
                originalCurrency = if (foreign) payment.currency else null,
                originalAmountCents = if (foreign) sign * payment.amountCents else null,
                note = if (payment.refund) listOf(refundNote(original), rateNote).filter { it.isNotBlank() }.joinToString(" · ") else rateNote,
                merchant = original?.merchant ?: merchantName,
                categoryId = categoryId,
                timestamp = timestamp,
                source = ExpenseSource.GOOGLE_PAY,
                rawText = rawText.take(500),
                refundOf = original?.id,
                accountId = if (Profiles.features.value.paymentMethods) {
                    com.midinero.control.domain.PaymentMethods.forDetected(sourcePackage, prefs.paymentMethodApps, prefs.defaultPaymentMethod, accountDao.getAll())
                } else null,
            )
            val id = expenseDao.insert(expense)
            val saved = expense.copy(id = id)
            val category = categoryId?.let { categoryDao.getById(it) }
            // Devolución sin la compra original: la categoría es solo una suposición
            Triple(saved, category, payment.refund && original == null)
            } ?: return@withLock null
            val (saved, category, unmatchedRefund) = result
            val categoryId = saved.categoryId
            val ask = category == null || unmatchedRefund
            // Los botones de categoría actúan sobre el perfil abierto: en otro perfil se elige al abrirlo
            val quick = if (ask && otherProfile == null) quickCategories() else emptyList()
            // Sin categoría (o devolución sin compra) se avisa siempre, para poder elegirla desde la notificación.
            if (prefs.notifyDetected || ask) AppNotifications.paymentDetected(context, saved, category, quick, askCategory = unmatchedRefund, otherProfile = otherProfile)
            checkBudget(categoryId, timestamp)
            checkTripBudget(saved.tripId)
            saved to category
        }

    /** Si parece que la detección se ha parado (ver DetectionWatch), y de qué manera; null si va bien o nunca se ha usado. */
    suspend fun detectionStop(now: Long = System.currentTimeMillis()): DetectionStop? {
        val permission = PaymentNotificationListener.isEnabled(context)
        if (permission) Detection.setOn(context)
        val found = expenseDao.detectedBetween(now - DetectionWatch.HISTORY, now).filter { it.rawText != DEMO_MARKER }.map { it.timestamp }
        // Lo apuntado en otro perfil no está aquí, pero cuenta: se sabe cuándo fue el último
        return DetectionWatch.check(now, permission, Detection.wasOn(context), Detection.lastNoticeAt, SystemClock.elapsedRealtime(), found + listOfNotNull(prefs.lastDetectionAt.takeIf { it > 0 && it > (found.maxOrNull() ?: 0L) }))
    }

    /** Un ingreso (la nómina, una transferencia) de un aviso que se ha enseñado a leer. */
    private suspend fun addDetectedIncome(payment: ParsedPayment, rawText: String, timestamp: Long, eventId: String?, otherProfile: Profile?): Pair<Expense, Category?>? =
        detectionLock.withLock {
            val (saved, category) = db.withTransaction {
                if (eventId != null && db.ingestionDao().contains(eventId)) return@withTransaction null
                ensureDefaults()
                if (eventId != null) db.ingestionDao().insert(IngestionReceipt(eventId))
                val foreign = payment.currency != Currencies.base
                val kind = if (Regex("""n[oó]mina|salary|payroll""", RegexOption.IGNORE_CASE).containsMatchIn(rawText)) DefaultCategories.NOMINA else DefaultCategories.OTROS_INGRESOS
                val category = categoryDao.getAll().firstOrNull { it.isIncome && CategoryNames.matches(it.name, kind) }
                val income = Expense(
                    amountCents = if (foreign) Currencies.toBaseCents(payment.amountCents, prefs.rateFor(payment.currency) ?: Currencies.approxRate(payment.currency)) else payment.amountCents,
                    originalCurrency = payment.currency.takeIf { foreign }, originalAmountCents = payment.amountCents.takeIf { foreign },
                    merchant = payment.merchant, categoryId = category?.id, timestamp = timestamp, source = ExpenseSource.GOOGLE_PAY, rawText = rawText.take(500), isIncome = true,
                )
                income.copy(id = expenseDao.insert(income)) to category
            } ?: return@withLock null
            if (prefs.notifyDetected) AppNotifications.paymentDetected(context, saved, category, otherProfile = otherProfile)
            saved to category
        }

    /**
     * Compra que se devuelve: la más reciente del mismo comercio en los últimos 6 meses por al menos ese importe
     * (o, si no hay, la más reciente de ese comercio). Así la devolución resta de la misma categoría y el mismo viaje.
     */
    private suspend fun refundedPurchase(merchant: String, cents: Long, timestamp: Long): Expense? {
        val key = Categorizer.merchantKey(merchant)
        if (key.isBlank()) return null
        val sameMerchant = expenseDao.purchasesBetween(timestamp - 183L * 24 * 3600 * 1000, timestamp)
            .filter { Categorizer.merchantKey(it.merchant) == key }
        return sameMerchant.firstOrNull { it.amountCents >= cents } ?: sameMerchant.firstOrNull()
    }

    private fun refundNote(original: Expense?): String =
        if (original == null) tr("Devolución", "Refund")
        else tr("Devolución de la compra del ${dateOf(original.timestamp).shortLabel()}", "Refund of the purchase on ${dateOf(original.timestamp).shortLabel()}")

    /**
     * Apunta a mano la devolución de [original] por [cents] (en positivo, como mucho su importe) con la fecha de hoy.
     * Queda en su misma categoría y viaje, restando de su gasto.
     */
    suspend fun addRefund(original: Expense, cents: Long, timestamp: Long = System.currentTimeMillis()): Expense {
        require(!original.isIncome && original.amountCents > 0 && cents > 0)
        val amount = cents.coerceAtMost(original.amountCents)
        val refund = Expense(
            amountCents = -amount,
            merchant = original.merchant,
            note = refundNote(original),
            categoryId = original.categoryId,
            timestamp = timestamp,
            tripId = original.tripId,
            source = ExpenseSource.MANUAL,
            refundOf = original.id,
        )
        return refund.copy(id = expenseDao.insert(refund))
    }

    // ---------- Lo que te devuelven los amigos ----------

    /** Cuánto te han devuelto de cada gasto (por su id). */
    val refunded: Flow<Map<Long, Long>> = expenseDao.observeRefunded().map { list -> list.associate { it.expenseId to it.cents } }

    fun observeRefundsOf(expenseId: Long): Flow<List<Expense>> = expenseDao.observeRefundsOf(expenseId)

    /** Gastos de los últimos meses de los que te pueden estar devolviendo algo, del más reciente al más antiguo. */
    suspend fun recentPurchases(until: Long = System.currentTimeMillis()): List<Expense> =
        expenseDao.purchasesBetween(until - Bizum.WINDOW_DAYS * 24 * 3600 * 1000, until + 24 * 3600 * 1000)

    /**
     * Resta de [purchase] lo que te ha devuelto alguien. Cuenta en la fecha del gasto, no en la que llega el dinero: así, el mes
     * de la cena enseña lo que te costó a ti. Como mucho, lo que quede por devolver.
     */
    suspend fun payBack(purchase: Expense, cents: Long, from: String, receivedAt: Long = System.currentTimeMillis(), bizum: Boolean = true): Expense? = db.withTransaction {
        require(cents > 0)
        // Como está ahora: puede haber cambiado (o haberse borrado) desde que se eligió
        val now = expenseDao.getById(purchase.id)?.takeIf { !it.isIncome && it.amountCents > 0 } ?: return@withTransaction null
        val left = now.amountCents + expenseDao.refundsOf(now.id).sumOf { it.amountCents }
        if (left <= 0) return@withTransaction null
        val refund = Expense(
            amountCents = -cents.coerceAtMost(left), merchant = now.merchant, note = Bizum.note(from, dateOf(receivedAt), bizum),
            categoryId = now.categoryId, timestamp = now.timestamp, tripId = now.tripId, source = ExpenseSource.MANUAL, refundOf = now.id, paidBackAt = receivedAt,
        )
        refund.copy(id = expenseDao.insert(refund))
    }

    /** Un ingreso que en realidad era alguien pagándote su parte: deja de ser un ingreso y se resta del gasto. */
    suspend fun payBackWithIncome(income: Expense, purchase: Expense): Expense? = db.withTransaction {
        val refund = payBack(purchase, income.amountCents, Bizum.personIn(income.merchant), income.timestamp, Bizum.isBizum("${income.merchant} ${income.note} ${income.rawText}"))
            ?: return@withTransaction null
        expenseDao.delete(income)
        refund.copy(rawText = income.rawText, source = income.source).also { expenseDao.update(it) }
    }

    /** Deshace [payBackWithIncome]: vuelve a ser un ingreso. */
    suspend fun undoPayBack(refund: Expense, income: Expense) = db.withTransaction {
        expenseDao.delete(refund)
        expenseDao.insert(income)
    }

    /**
     * Guarda un Bizum recibido a la espera de que digas de qué gasto es, y te lo pregunta en un aviso. El mismo Bizum lo pueden
     * contar dos apps (la del banco y la de Bizum): se juntan en uno, con el nombre y el concepto que dé cualquiera de las dos.
     */
    suspend fun addReceivedBizum(bizum: PendingBizum): Boolean = detectionLock.withLock {
        val eventId = "bizum:${bizum.id}"
        val list = prefs.pendingBizums
        if (db.ingestionDao().contains(eventId)) return@withLock false
        db.ingestionDao().insert(IngestionReceipt(eventId))
        // De alguien del perfil compartido: el dinero pasa de un bolsillo a otro, y lo gastado entre los dos es lo mismo. Solo
        // importa si lleváis las cuentas y te lo debía
        if (sharerOf(bizum) != null && sharedDebtor(bizum) == null) return@withLock false
        list.firstOrNull { Bizum.isSame(it, bizum) }?.let { known ->
            val both = known.copy(from = known.from.ifBlank { bizum.from }, concept = known.concept.ifBlank { bizum.concept }, apps = known.apps + bizum.apps)
            prefs.pendingBizums = list.map { if (it.id == known.id) both else it }
            // Ahora se sabe quién lo envía: el aviso también lo dice
            if (both.from != known.from) askAboutBizum(both)
            return@withLock false
        }
        // Ya se había dicho de qué era cuando lo cuenta la otra app
        if (expenseDao.paidBackBetween(bizum.time - Bizum.SAME_MILLIS, bizum.time + Bizum.SAME_MILLIS)
                .any { -it.amountCents == bizum.amountCents && Bizum.sameName(Bizum.personIn(it.note.substringBefore(" (")), bizum.from) }
        ) return@withLock false
        prefs.pendingBizums = list + bizum
        askAboutBizum(bizum)
        true
    }

    /** Quien envía el Bizum, si comparte contigo este perfil. */
    private suspend fun sharerOf(bizum: PendingBizum): SharedPerson? =
        people.first().firstOrNull { it.id != prefs.shareDevice && !it.left && Bizum.sameName(it.name, bizum.from) }

    private suspend fun sharedDebtor(bizum: PendingBizum): PersonBalance? {
        val person = sharerOf(bizum) ?: return null
        val owed = books.first().owed.firstOrNull { it.from == person.id && it.to == prefs.shareDevice } ?: return null
        return PersonBalance(person.name, owed.cents, 1, sharedId = person.id)
    }

    /** Si quien envía el Bizum te debía dinero, cuánto: en las cuentas del perfil compartido o en Cuentas con amigos. */
    suspend fun debtorOf(bizum: PendingBizum): PersonBalance? = sharedDebtor(bizum) ?: Bizum.debtor(bizum, debtDao.getAll())

    private suspend fun askAboutBizum(bizum: PendingBizum) {
        val debtor = debtorOf(bizum)
        AppNotifications.bizumReceived(context, bizum, debtor, if (debtor != null) emptyList() else bizumCandidates(bizum).take(2))
    }

    suspend fun expenseById(id: Long): Expense? = expenseDao.getById(id)

    /**
     * Los gastos de los que puede ser un Bizum, el más probable primero. Con [all], al final van también los que ya casi están
     * devueltos o costaron menos que el Bizum, por si es uno de ellos.
     */
    suspend fun bizumCandidates(bizum: PendingBizum, all: Boolean = false): List<Expense> {
        val purchases = recentPurchases(bizum.time)
        val back = refunded.first()
        val best = Bizum.candidates(bizum, purchases, back, categoryDao.getAll().associateBy { it.id })
        if (!all) return best
        val known = best.map { it.id }.toSet()
        return best + purchases.filter { it.id !in known && it.amountCents > (back[it.id] ?: 0) }
    }

    fun removePendingBizum(id: String) { prefs.pendingBizums = prefs.pendingBizums.filterNot { it.id == id } }

    /** Resta un Bizum pendiente de [purchase]. Devuelve lo apuntado, o null si de ese gasto ya no queda nada por devolver. */
    suspend fun assignBizum(bizum: PendingBizum, purchase: Expense): Expense? =
        payBack(purchase, bizum.amountCents, bizum.from, bizum.time, bizum.bizum)?.also { removePendingBizum(bizum.id) }

    /** El Bizum es de alguien que te debía dinero: salda lo suyo o, si no llega (o se pasa), lo que cubra. Devuelve cómo deshacerlo. */
    suspend fun settleWithBizum(bizum: PendingBizum, debtor: PersonBalance): suspend () -> Unit {
        removePendingBizum(bizum.id)
        debtor.sharedId?.let { person ->
            val shared = shared(prefs.shareDevice)
            val paid = shared.settle(person, prefs.shareDevice, bizum.amountCents, bizum.time)
            return { shared.removeSettlement(paid.id); keepPendingBizum(bizum) }
        }
        if (bizum.amountCents == debtor.balanceCents) {
            val pending = debtDao.getAll().filter { it.settledAt == null && it.person.trim().equals(debtor.person.trim(), ignoreCase = true) }
            settlePerson(debtor.person)
            return { pending.forEach { debtDao.update(it) }; keepPendingBizum(bizum) }
        }
        val part = Debt(person = debtor.person, amountCents = -bizum.amountCents, note = bizum.title())
        val id = debtDao.insert(part)
        return { debtDao.delete(part.copy(id = id)); keepPendingBizum(bizum) }
    }

    /** Vuelve a dejar un Bizum a la espera (deshacer). */
    fun keepPendingBizum(bizum: PendingBizum) { prefs.pendingBizums = prefs.pendingBizums.filterNot { it.id == bizum.id } + bizum }

    /** Un Bizum que no es de ningún gasto: se apunta como ingreso. */
    suspend fun logBizumAsIncome(bizum: PendingBizum): Expense {
        val income = Expense(
            amountCents = bizum.amountCents, merchant = bizum.title(), note = bizum.concept, timestamp = bizum.time, source = ExpenseSource.GOOGLE_PAY, isIncome = true,
            categoryId = categoryDao.getAll().firstOrNull { it.isIncome && CategoryNames.matches(it.name, DefaultCategories.OTROS_INGRESOS) }?.id,
        )
        return income.copy(id = expenseDao.insert(income)).also { removePendingBizum(bizum.id) }
    }

    /**
     * Gasto apuntado en el reloj. [eventId] es único por apunte: si el reloj lo reenvía (sin conexión, reinicios)
     * no se guarda dos veces. Devuelve false si ya estaba.
     */
    suspend fun addFromWatch(eventId: String, amountCents: Long, categoryId: Long?, note: String, timestamp: Long): Boolean {
        val saved = detectionLock.withLock {
            db.withTransaction {
                if (db.ingestionDao().contains(eventId)) return@withTransaction null
                ensureDefaults()
                val category = categoryId?.let { categoryDao.getById(it) }
                val merchant = note.trim().ifBlank { category?.name ?: tr("Gasto desde el reloj", "Expense from watch") }.take(60)
                val expense = Expense(
                    amountCents = amountCents,
                    merchant = merchant,
                    categoryId = category?.id ?: categorize(merchant),
                    timestamp = timestamp,
                    tripId = autoTripFor(timestamp),
                    source = ExpenseSource.MANUAL,
                )
                db.ingestionDao().insert(IngestionReceipt(eventId))
                expense.copy(id = expenseDao.insert(expense))
            }
        } ?: return false
        checkBudget(saved.categoryId, saved.timestamp)
        checkTripBudget(saved.tripId)
        return true
    }

    /** Lo que se suma este [month] al presupuesto total por arrastre del mes anterior (0 si no está activado). */
    suspend fun totalRolloverBonus(limit: Long, month: YearMonth): Long = rolloverBonus(limit, null, month)

    /**
     * Borra las recargas de Revolut que se apuntaron solas antes de que la app las ignorara
     * (pagos detectados cuyo comercio menciona Revolut). Los apuntados a mano no se tocan.
     */
    suspend fun removeDetectedTopUps(): Int = db.withTransaction {
        val topUps = expenseDao.getDetectedRevolut().filter { PaymentParser.isTopUp(it.merchant) }
        topUps.forEach { expenseDao.delete(it) }
        topUps.size
    }

    /** Las 3 categorías más usadas, para el widget de añadir rápido. */
    suspend fun quickCategoriesForWidget(): List<Category> = quickCategories()

    /** Hasta 3 categorías para asignar desde la notificación: las más usadas, o unas habituales. */
    private suspend fun quickCategories(): List<Category> {
        val since = System.currentTimeMillis() - 90L * 24 * 3600 * 1000
        val used = expenseDao.topCategoryIds(since, 6).mapNotNull { categoryDao.getById(it) }.filter { !it.hidden }.take(3)
        if (used.size >= 3) return used
        val fallback = listOf(DefaultCategories.SUPERMERCADO, DefaultCategories.RESTAURANTES, DefaultCategories.COMPRAS)
            .mapNotNull { defaultCategory(it) }.filter { !it.hidden }
        return (used + fallback).distinctBy { it.id }.take(3)
    }

    /** Asigna una categoría a un gasto (desde la notificación) y la recuerda para ese comercio. */
    suspend fun assignCategory(expenseId: Long, categoryId: Long): Boolean {
        val old = expenseDao.getById(expenseId) ?: return false
        if (categoryDao.getById(categoryId) == null) return false
        updateExpense(old, old.copy(categoryId = categoryId), learnMerchant = true)
        return true
    }

    suspend fun setLimit(category: Category, limitCents: Long?) {
        categoryDao.update(category.copy(monthlyLimitCents = limitCents))
    }

    /** Devuelve false si ya existe otra categoría con ese nombre. */
    suspend fun saveCategory(category: Category): Boolean {
        val sameName = categoryDao.getByName(category.name.trim())
        if (sameName != null && sameName.id != category.id) return false
        return if (category.id == 0L) {
            categoryDao.insert(category.withNextSortOrder()) > 0
        } else {
            categoryDao.update(category); true
        }
    }

    /** Crea una categoría nueva y devuelve su id, o null si ya hay otra con ese nombre. */
    suspend fun createCategory(category: Category): Long? {
        val named = category.copy(id = 0, name = category.name.trim())
        if (named.name.isEmpty() || categoryDao.getByName(named.name) != null) return null
        return categoryDao.insert(named.withNextSortOrder()).takeIf { it > 0 }
    }

    /** Si ya has ordenado tus categorías, una nueva va al final en lugar de colarse arriba. */
    private suspend fun Category.withNextSortOrder(): Category =
        categoryDao.maxSortOrder().let { max -> if (max > 0) copy(sortOrder = max + 1) else this }

    /**
     * Borra una categoría. Con [moveTo], sus movimientos, cargos fijos, reglas y lo aprendido pasan a esa otra
     * categoría; sin ella, los movimientos quedan sin categoría y lo aprendido se olvida.
     */
    suspend fun deleteCategory(category: Category, moveTo: Long? = null): DeletedCategory = db.withTransaction {
        // Foto de lo que la usaba, para poder deshacerlo
        val deleted = DeletedCategory(
            category = categoryDao.getById(category.id) ?: category,
            expenseIds = categoryDao.expenseIdsIn(category.id),
            recurringIds = categoryDao.recurringIdsIn(category.id),
            customRuleIds = categoryDao.customRuleIdsIn(category.id),
            merchantRules = categoryDao.merchantRulesIn(category.id),
        )
        if (moveTo != null && moveTo != category.id && categoryDao.getById(moveTo) != null) {
            categoryDao.moveExpenses(category.id, moveTo)
            categoryDao.moveRecurring(category.id, moveTo)
            categoryDao.moveCustomRules(category.id, moveTo)
            categoryDao.moveMerchantRules(category.id, moveTo)
        }
        categoryDao.delete(category)
        deleted
    }

    /** Deshace [deleteCategory]: vuelve la categoría (con su id) y todo lo que la usaba vuelve a ella. */
    suspend fun restoreCategory(deleted: DeletedCategory) = db.withTransaction {
        val id = deleted.category.id
        if (categoryDao.getById(id) != null) return@withTransaction
        // Si mientras tanto se creó otra con el mismo nombre, la restaurada se distingue
        val name = deleted.category.name
        val free = if (categoryDao.getByName(name) == null) name else "$name (2)"
        categoryDao.insert(deleted.category.copy(name = free))
        // Por tandas, para no pasar del límite de variables de SQLite
        deleted.expenseIds.chunked(500).forEach { categoryDao.setExpensesCategory(it, id) }
        deleted.recurringIds.chunked(500).forEach { categoryDao.setRecurringCategory(it, id) }
        deleted.customRuleIds.chunked(500).forEach { categoryDao.setCustomRulesCategory(it, id) }
        deleted.merchantRules.forEach { ruleDao.upsert(it) }
    }

    /** Lo necesario para deshacer el borrado de una categoría. */
    data class DeletedCategory(
        val category: Category,
        val expenseIds: List<Long>,
        val recurringIds: List<Long>,
        val customRuleIds: List<Long>,
        val merchantRules: List<MerchantRule>,
    )

    /** Guarda el orden de las categorías: [ids] de la primera a la última. */
    suspend fun reorderCategories(ids: List<Long>) = db.withTransaction {
        ids.forEachIndexed { i, id -> categoryDao.setSortOrder(id, i + 1) }
    }

    suspend fun forgetLearnedRules() = ruleDao.clear()

    val rules: Flow<List<MerchantRule>> = ruleDao.observeAll()

    suspend fun deleteRule(rule: MerchantRule) = ruleDao.delete(rule)

    // ---------- Tickets ----------

    /** Borra las fotos de tickets de gastos que ya no existen. */
    suspend fun cleanReceipts(): Int = receipts.cleanOrphans(expenseDao.receiptNames().toSet())

    // ---------- Viajes y eventos ----------

    val trips: Flow<List<Trip>> = tripDao.observeAll()

    val tripTotals: Flow<Map<Long, Long>> = expenseDao.observeTripTotals().map { list -> list.associate { it.tripId to it.totalCents } }

    fun tripExpenses(tripId: Long): Flow<List<Expense>> = expenseDao.observeByTrip(tripId)

    suspend fun trip(id: Long): Trip? = tripDao.getById(id)

    /** Viaje activo que recoge solos los gastos de ese momento, si hay alguno. */
    suspend fun autoTripFor(timestamp: Long): Long? = tripDao.activeOn(dateOf(timestamp).toEpochDay())?.id

    /** Crea o guarda un viaje. Si es nuevo, recoge los gastos ya apuntados en sus fechas. Devuelve su id y cuántos recogió. */
    suspend fun saveTrip(trip: Trip, collectExisting: Boolean): Pair<Long, Int> = db.withTransaction {
        val id = if (trip.id == 0L) tripDao.insert(trip) else trip.id.also { tripDao.update(trip) }
        val collected = if (collectExisting) {
            val from = LocalDate.ofEpochDay(trip.startDay).atStartOfDay(zone).toInstant().toEpochMilli()
            val endDay = trip.endDay ?: LocalDate.now().toEpochDay()
            val to = LocalDate.ofEpochDay(endDay + 1).atStartOfDay(zone).toInstant().toEpochMilli()
            expenseDao.assignTripBetween(id, from, to)
        } else 0
        id to collected
    }

    /** Borra el viaje; sus gastos se quedan, solo pierden la etiqueta. */
    suspend fun deleteTrip(trip: Trip) = db.withTransaction {
        expenseDao.clearTrip(trip.id)
        tripDao.delete(trip)
    }

    /** Aviso al llegar al 80 % y al 100 % del presupuesto de un viaje (una vez cada uno). */
    private suspend fun checkTripBudget(tripId: Long?) {
        val trip = tripId?.let { tripDao.getById(it) } ?: return
        val budget = trip.budgetCents?.takeIf { it > 0 } ?: return
        val spent = expenseDao.tripTotal(trip.id)
        val lvl = TripStats.alertLevel(spent, budget) ?: return
        val alerts = context.getSharedPreferences("budget_alerts" + Profiles.suffix(Profiles.current), Context.MODE_PRIVATE)
        val key = "alert_trip_${trip.id}_$lvl"
        if (alerts.getBoolean(key, false)) return
        alerts.edit { putBoolean(key, true) }
        AppNotifications.tripBudgetAlert(context, trip, spent, budget)
    }

    // ---------- Cuentas con amigos ----------

    val debts: Flow<List<Debt>> = debtDao.observeAll()

    /** Apunta una deuda nueva o guarda los cambios de una existente. */
    suspend fun saveDebt(debt: Debt) { if (debt.id == 0L) debtDao.insert(debt) else debtDao.update(debt) }

    suspend fun deleteDebt(debt: Debt) = debtDao.delete(debt)

    /** Deshacer el borrado: vuelve con su mismo id. */
    suspend fun restoreDebt(debt: Debt) { debtDao.insert(debt) }

    suspend fun settlePerson(person: String) = debtDao.settlePerson(person, System.currentTimeMillis())

    /**
     * Comparte un gasto a partes iguales: el gasto se queda con tu parte y se apunta
     * lo que te debe cada persona.
     */
    suspend fun shareExpense(expense: Expense, people: List<String>) {
        if (people.isEmpty() || expense.isIncome) return
        db.withTransaction {
            // Si ya te han devuelto algo, se reparte lo que queda
            val back = expenseDao.refundsOf(expense.id).sumOf { it.amountCents }
            if (expense.amountCents + back <= 0) return@withTransaction
            val (mine, others) = Split.equal(expense.amountCents + back, people)
            val names = people.joinToString(", ")
            val note = listOf(expense.note, tr("Compartido con $names (total ${formatCents(expense.amountCents)})", "Shared with $names (total ${formatCents(expense.amountCents)})")).filter { it.isNotBlank() }.joinToString(" · ")
            expenseDao.update(expense.copy(amountCents = mine - back, note = note.take(300)))
            others.forEach { (person, cents) ->
                debtDao.insert(Debt(person = person, amountCents = cents, note = expense.merchant, expenseId = expense.id))
            }
        }
    }

    // ---------- Datos de ejemplo ----------

    /** Carga unos meses de gastos, fijos y metas de ejemplo para enseñar la app. */
    suspend fun loadDemo() {
        ensureDefaults()
        val rnd = kotlin.random.Random(7)
        val today = LocalDate.now()
        val samples = listOf(
            "Mercadona" to (2500L..9000L), "Lidl" to (1500L..5000L), "Glovo" to (1500L..3500L),
            "Repsol" to (4000L..7000L), "Bar Casa Pepe" to (300L..2500L), "Cinesa" to (800L..2000L),
            "Zara" to (2000L..6000L), "Farmacia Sol" to (500L..2500L), "Renfe" to (500L..3000L),
            "Starbucks" to (350L..700L), "Ikea" to (1500L..12000L),
        )
        val ids = mutableSetOf<String>()
        db.withTransaction {
            for (daysAgo in 0L..110L) {
                val day = today.minusDays(daysAgo)
                repeat(rnd.nextInt(0, 3)) {
                    val (name, range) = samples[rnd.nextInt(samples.size)]
                    expenseDao.insert(
                        Expense(
                            amountCents = rnd.nextLong(range.first, range.last),
                            merchant = name,
                            categoryId = categorize(name),
                            timestamp = day.atTime(rnd.nextInt(9, 22), rnd.nextInt(0, 59)).atZone(zone).toInstant().toEpochMilli(),
                            source = if (rnd.nextBoolean()) ExpenseSource.GOOGLE_PAY else ExpenseSource.MANUAL,
                            rawText = DEMO_MARKER,
                        )
                    )
                }
            }
            val nomina = defaultCategory(DefaultCategories.NOMINA)?.id
            for (m in 0L..3L) {
                val d = today.minusMonths(m).withDayOfMonth(1)
                if (d <= today) {
                    expenseDao.insert(
                        Expense(
                            amountCents = 185000, merchant = tr("Nómina (ejemplo)", "Salary (sample)"), categoryId = nomina, isIncome = true,
                            timestamp = d.atTime(9, 0).atZone(zone).toInstant().toEpochMilli(), rawText = DEMO_MARKER,
                        )
                    )
                }
            }
            val next = today.plusDays(5)
            listOf("Netflix" to 1299L, "Spotify" to 1099L, tr("Alquiler cochera", "Parking rent") to 6000L).forEach { (name, cents) ->
                ids += "r" + recurringDao.insert(
                    RecurringExpense(
                        name = name, amountCents = cents, categoryId = categorize(name),
                        dayOfMonth = next.dayOfMonth, nextDueEpochDay = next.toEpochDay(),
                    )
                )
            }
            val goal = goalDao.insert(SavingsGoal(name = tr("Viaje (ejemplo)", "Trip (sample)"), emoji = "✈️", targetCents = 150000, deadlineEpochDay = today.plusMonths(8).toEpochDay()))
            goalDao.insert(GoalContribution(goalId = goal, amountCents = 30000, timestamp = System.currentTimeMillis()))
            ids += "g$goal"
            // Una escapada del mes pasado, con gastos en libras, para enseñar viajes y monedas
            val tripStart = today.minusDays(40)
            val trip = tripDao.insert(
                Trip(name = tr("Londres (ejemplo)", "London (sample)"), emoji = "🇬🇧", budgetCents = 60000, startDay = tripStart.toEpochDay(),
                    endDay = tripStart.plusDays(3).toEpochDay(), autoAssign = false)
            )
            ids += "t$trip"
            listOf("Pret A Manger" to 1250L, "Transport for London" to 2400L, "Hotel Camden" to 32000L, "Dishoom" to 5600L)
                .forEachIndexed { i, (name, pence) ->
                    val rate = Currencies.approxRate("GBP")
                    expenseDao.insert(
                        Expense(
                            amountCents = Currencies.toBaseCents(pence, rate), merchant = name, categoryId = categorize(name),
                            timestamp = tripStart.plusDays(i.toLong()).atTime(13, 0).atZone(zone).toInstant().toEpochMilli(),
                            rawText = DEMO_MARKER, originalCurrency = "GBP", originalAmountCents = pence, tripId = trip,
                        )
                    )
                }
        }
        defaultCategory(DefaultCategories.COMIDA_DOMICILIO)?.let { if (it.monthlyLimitCents == null) categoryDao.update(it.copy(monthlyLimitCents = 6000)) }
        prefs.demoIds = ids
    }

    /** Borra solo los datos de ejemplo; lo que haya apuntado el usuario se queda. */
    suspend fun clearDemo() {
        db.withTransaction {
            expenseDao.deleteByRawText(DEMO_MARKER)
            // Y lo que se restó de ellos probando la app
            expenseDao.deleteRefundsOfNothing()
            val ids = prefs.demoIds
            recurringDao.getAll().filter { "r${it.id}" in ids }.forEach { recurringDao.delete(it) }
            goalDao.getGoals().filter { "g${it.id}" in ids }.forEach { goalDao.delete(it) }
            tripDao.getAll().filter { "t${it.id}" in ids }.forEach { tripDao.delete(it) }
        }
        prefs.demoIds = emptySet()
    }

    // ---------- Importar del banco ----------

    /** Resultado de importar: cuántos se han añadido y cuántos ya estaban. */
    data class ImportResult(val added: Int, val duplicates: Int, val skippedIncome: Int)

    /**
     * Añade los movimientos de un CSV del banco. Los importes negativos son gastos y los positivos ingresos
     * (solo si [includeIncome]). No duplica lo que ya existe (mismo día, importe y comercio).
     */
    suspend fun importRows(rows: List<ImportedRow>, includeIncome: Boolean): ImportResult = db.withTransaction {
        // Lo que ya hay en la app. Cada movimiento existente solo «tapa» una fila del CSV: dos cafés iguales el mismo
        // día en el fichero son dos gastos. Un pago detectado del móvil («Mercadona») cuenta como la misma compra que
        // la fila del banco («COMPRA TARJ. 5234XXXX MERCADONA VALENCIA») si coincide el importe y el día (±1).
        class Seen(val date: java.time.LocalDate, val cents: Long, val key: String, val imported: Boolean)
        // Solo los movimientos de las fechas del fichero (±2 días), no todo el historial
        val dates = rows.map { it.date }
        val pool = (if (dates.isEmpty()) emptyList() else expenseDao.getBetween(
            dates.min().minusDays(2).atStartOfDay(zone).toInstant().toEpochMilli(),
            dates.max().plusDays(3).atStartOfDay(zone).toInstant().toEpochMilli(),
        ))
            .map { Seen(dateOf(it.timestamp), it.amountCents, Categorizer.merchantKey(it.merchant), it.source == ExpenseSource.IMPORTED) }
            .toMutableList()
        fun takeExisting(date: java.time.LocalDate, cents: Long, keys: List<String>): Boolean {
            val i = pool.indexOfFirst { e ->
                e.cents == cents && (
                    (e.date == date && e.key in keys) ||
                        (!e.imported && kotlin.math.abs(java.time.temporal.ChronoUnit.DAYS.between(e.date, date)) <= 1 &&
                            keys.any { k -> k.length >= 3 && e.key.length >= 3 && (k.contains(e.key) || e.key.contains(k)) })
                    )
            }
            if (i < 0) return false
            pool.removeAt(i)
            return true
        }
        // Lo que ya se restó de un gasto (o espera a que digas de cuál es) sale en el fichero como un ingreso del día en que
        // llegó: no se vuelve a apuntar
        class Back(val date: java.time.LocalDate, val cents: Long, val raw: String)
        val back = if (dates.isEmpty()) mutableListOf() else (
            expenseDao.paidBackBetween(
                dates.min().minusDays(2).atStartOfDay(zone).toInstant().toEpochMilli(),
                dates.max().plusDays(3).atStartOfDay(zone).toInstant().toEpochMilli(),
            ).map { Back(dateOf(it.paidBackAt!!), -it.amountCents, it.rawText) } +
                prefs.pendingBizums.map { Back(dateOf(it.time), it.amountCents, "") }
            ).toMutableList()
        fun takePaidBack(row: ImportedRow): Boolean {
            fun same(b: Back) = b.cents == row.amountCents && kotlin.math.abs(java.time.temporal.ChronoUnit.DAYS.between(b.date, row.date)) <= 1
            // El mismo texto del banco o, si es un Bizum, otro del que no se sabe el texto (llegó por un aviso o se apuntó a mano)
            val i = back.indexOfFirst { same(it) && it.raw == row.description }.takeIf { it >= 0 }
                ?: if (Bizum.isBizum(row.description)) back.indexOfFirst { same(it) && it.raw.isEmpty() } else -1
            return i >= 0 && back.removeAt(i).let { true }
        }
        val rules = customRuleDao.getAll()
        val otherIncome = defaultCategory(DefaultCategories.OTROS_INGRESOS)?.id
        var added = 0; var dupes = 0; var skipped = 0
        // Columnas de MiDinero (categoría, coche, método de pago): por nombre, creando lo que falte
        val categoriesByName = categoryDao.getAll().associateBy { Categorizer.normalize(it.name) }.toMutableMap()
        val vehiclesByName = householdDao.getVehicles().associateBy { Categorizer.normalize(it.name) }.toMutableMap()
        val methodsByName = accountDao.getAll().associateBy { Categorizer.normalize(it.name) }.toMutableMap()
        suspend fun categoryFor(row: ImportedRow, income: Boolean): Long? {
            val name = row.category ?: return null
            val key = Categorizer.normalize(name)
            val found = categoriesByName[key]?.takeIf { it.isIncome == income }
            val cat = found ?: if (!row.createCategory || key.isEmpty()) return null else {
                val palette = listOf("#E8590C", "#D6336C", "#2F9E44", "#1971C2", "#7048E8", "#0C8599", "#AE3EC9", "#F59F00")
                val new = Category(
                    name = name.trim().take(40), emoji = if (income) "💰" else (row.details.impliedKind?.emoji ?: "📦"),
                    colorHex = palette[(categoriesByName.size) % palette.size], isIncome = income,
                ).withNextSortOrder()
                new.copy(id = categoryDao.insert(new)).also { categoriesByName[key] = it }
            }
            // Una categoría sin panel con litros, kWh o m³ pasa al panel que toque
            val kind = row.details.impliedKind
            if (!income && cat.kind == null && kind != null) {
                householdDao.setCategoryKind(cat.id, kind.name)
                categoriesByName[key] = cat.copy(kind = kind.name)
            }
            return cat.id
        }
        suspend fun vehicleFor(name: String?, home: Boolean): Long? {
            val key = name?.let { Categorizer.normalize(it) }?.takeIf { it.isNotEmpty() } ?: return null
            vehiclesByName[key]?.let { return it.id }
            // Con recibos de luz, agua o gas (o de una categoría de la casa) es una vivienda; si no, un coche
            val v = if (home) Vehicle(name = name.trim().take(40), emoji = "🏠", kind = Vehicle.KIND_HOME, oilReminderMonths = null)
                else Vehicle(name = name.trim().take(40))
            return householdDao.insertVehicle(v).also { vehiclesByName[key] = v.copy(id = it) }
        }
        suspend fun methodFor(name: String?): Long? {
            val key = name?.let { Categorizer.normalize(it) }?.takeIf { it.isNotEmpty() } ?: return null
            methodsByName[key]?.let { return it.id }
            val m = Account(name = name.trim().take(40), emoji = "💳")
            return accountDao.insert(m).also { methodsByName[key] = m.copy(id = it) }
        }
        for (row in rows) {
            // Un abono que es la devolución de una compra resta del gasto (no es un ingreso)
            val refund = row.refund || row.amountCents > 0 && PaymentParser.isRefundText(row.description)
            val income = row.amountCents > 0 && !refund
            if (income && !includeIncome) { skipped++; continue }
            if (income && takePaidBack(row)) { dupes++; continue }
            val abs = kotlin.math.abs(row.amountCents)
            val cents = if (refund) -abs else abs
            val name = RuleMatcher.displayName(rules, row.description)
            if (takeExisting(row.date, cents, listOf(Categorizer.merchantKey(name), Categorizer.merchantKey(row.description)))) { dupes++; continue }
            val timestamp = row.date.atTime(row.time ?: java.time.LocalTime.NOON).atZone(zone).toInstant().toEpochMilli()
            val original = if (refund && row.category == null) refundedPurchase(name, abs, timestamp) else null
            val categoryId = categoryFor(row, income) ?: when {
                income -> otherIncome
                original != null -> original.categoryId
                else -> categorize(row.description, rules)
            }
            val kind = com.midinero.control.domain.TrackerKind.of(categoriesByName.values.firstOrNull { it.id == categoryId }?.kind) ?: row.details.impliedKind
            val home = kind in com.midinero.control.domain.Garage.homeKinds
            val details = row.details.copy(vehicleId = vehicleFor(row.vehicle, home) ?: row.details.vehicleId)
            expenseDao.insert(
                Expense(
                    amountCents = cents,
                    merchant = original?.merchant ?: name,
                    categoryId = categoryId,
                    timestamp = timestamp,
                    source = ExpenseSource.IMPORTED,
                    isIncome = income,
                    rawText = row.description,
                    note = listOf(row.note, if (refund && !row.refund) refundNote(original) else "").filter { it.isNotBlank() }.joinToString(" · "),
                    tripId = original?.tripId,
                    details = details.encode(),
                    accountId = methodFor(row.method),
                )
            )
            added++
        }
        ImportResult(added, dupes, skipped)
    }

    // ---------- Reglas personalizadas ----------

    val customRules: Flow<List<CustomRule>> = customRuleDao.observeAll()

    // ---------- Retos de ahorro ----------

    /** Avisa de los retos cumplidos que aún no se habían avisado. */
    suspend fun checkChallenges() {
        val list = prefs.challenges
        if (list.isEmpty()) return
        val expenses = expenseDao.getAll()
        val categories = categoryDao.getAll().associateBy { it.id }
        val notified = prefs.notifiedAchievements
        val fresh = com.midinero.control.domain.Challenges.evaluateAll(list, expenses).filter { it.achievementKey != null && it.achievementKey !in notified }
        if (fresh.isEmpty()) return
        fresh.forEach { p ->
            val title = com.midinero.control.domain.Challenges.title(p.challenge, p.challenge.categoryId?.let { categories[it]?.name })
            com.midinero.control.service.AppNotifications.challengeAchieved(context, p.achievementKey!!, title)
        }
        prefs.notifiedAchievements = notified + fresh.mapNotNull { it.achievementKey }
    }

    // ---------- Métodos de pago ----------

    val paymentMethods: Flow<List<Account>> = accountDao.observeAll()

    suspend fun savePaymentMethod(method: Account): Long {
        val clean = method.copy(name = method.name.trim())
        if (clean.id != 0L) {
            accountDao.update(clean)
            return clean.id
        }
        val order = (accountDao.getAll().maxOfOrNull { it.sortOrder } ?: 0) + 1
        return accountDao.insert(clean.copy(sortOrder = order))
    }

    /** Borra un método de pago: sus gastos se quedan sin método (no se borran). */
    suspend fun deletePaymentMethod(method: Account) = db.withTransaction {
        accountDao.detachExpenses(method.id)
        accountDao.delete(method)
        if (prefs.defaultPaymentMethod == method.id) prefs.defaultPaymentMethod = null
        prefs.paymentMethodApps = prefs.paymentMethodApps.filterValues { it != method.id }
    }

    // ---------- Casa y coche ----------

    val vehicles: Flow<List<Vehicle>> = householdDao.observeVehicles()
    val policies: Flow<List<Policy>> = householdDao.observePolicies()
    val policyPrices: Flow<List<PolicyPrice>> = householdDao.observePolicyPrices()

    suspend fun saveVehicle(vehicle: Vehicle): Long {
        val clean = vehicle.copy(name = vehicle.name.trim(), plate = vehicle.plate.trim().uppercase())
        return if (clean.id == 0L) householdDao.insertVehicle(clean) else clean.id.also { householdDao.updateVehicle(clean) }
    }

    suspend fun deleteVehicle(vehicle: Vehicle) = householdDao.deleteVehicle(vehicle)

    /** Anota en un repostaje los km que le duró (se apunta al hacer el siguiente). */
    suspend fun setFuelTripKm(expenseId: Long, km: Double) {
        val e = expenseDao.getById(expenseId) ?: return
        val d = com.midinero.control.domain.ExpenseDetails.parse(e.details).copy(tripKm = km)
        householdDao.setDetails(expenseId, d.encode())
    }

    /** Guarda un seguro; si es nuevo y trae precio, ese precio es el del periodo que acaba en su vencimiento. */
    suspend fun savePolicy(policy: Policy, currentPriceCents: Long? = null): Long {
        val clean = policy.copy(name = policy.name.trim(), company = policy.company.trim())
        if (clean.id != 0L) {
            householdDao.updatePolicy(clean)
            return clean.id
        }
        val id = householdDao.insertPolicy(clean)
        if (currentPriceCents != null && currentPriceCents > 0) {
            val start = java.time.LocalDate.ofEpochDay(clean.renewalEpochDay).minusYears(1).toEpochDay()
            householdDao.insertPolicyPrice(PolicyPrice(policyId = id, startEpochDay = start, amountCents = currentPriceCents))
        }
        return id
    }

    suspend fun deletePolicy(policy: Policy) = householdDao.deletePolicy(policy)

    /** Renueva un seguro: apunta el precio nuevo desde el vencimiento y pasa el vencimiento al año siguiente. */
    suspend fun renewPolicy(policy: Policy, newPriceCents: Long, note: String = "") = db.withTransaction {
        householdDao.insertPolicyPrice(PolicyPrice(policyId = policy.id, startEpochDay = policy.renewalEpochDay, amountCents = newPriceCents, note = note.trim()))
        householdDao.updatePolicy(policy.copy(renewalEpochDay = java.time.LocalDate.ofEpochDay(policy.renewalEpochDay).plusYears(1).toEpochDay()))
    }

    suspend fun savePolicyPrice(price: PolicyPrice) {
        if (price.id == 0L) householdDao.insertPolicyPrice(price) else householdDao.updatePolicyPrice(price)
    }

    suspend fun deletePolicyPrice(price: PolicyPrice) = householdDao.deletePolicyPrice(price)

    suspend fun setCategoryKind(categoryId: Long, kind: com.midinero.control.domain.TrackerKind?) =
        householdDao.setCategoryKind(categoryId, kind?.name)

    /** Categoría para un panel: la que ya se llame así (y se le asigna el panel) o una nueva. Devuelve su id. */
    suspend fun createKindCategory(kind: com.midinero.control.domain.TrackerKind): Long {
        val name = kind.categoryName
        categoryDao.getByName(name)?.let { existing ->
            householdDao.setCategoryKind(existing.id, kind.name)
            return existing.id
        }
        val color = when (kind) {
            com.midinero.control.domain.TrackerKind.FUEL -> "#1971C2"
            com.midinero.control.domain.TrackerKind.ELECTRICITY -> "#F08C00"
            com.midinero.control.domain.TrackerKind.GAS -> "#E8590C"
            com.midinero.control.domain.TrackerKind.WATER -> "#1098AD"
            com.midinero.control.domain.TrackerKind.CAR -> "#495057"
            com.midinero.control.domain.TrackerKind.HOME -> "#AE3EC9"
        }
        val emoji = kind.emoji
        return categoryDao.insert(Category(name = name, emoji = emoji, colorHex = color, kind = kind.name).withNextSortOrder())
    }

    /** Avisa (una vez) de los seguros que renuevan, las ITV y los cambios de aceite que tocan. */
    suspend fun checkReminders(today: java.time.LocalDate = java.time.LocalDate.now()) {
        val vehicles = householdDao.getVehicles()
        val policies = householdDao.getPolicies()
        if (vehicles.isEmpty() && policies.isEmpty()) return
        val categories = categoryDao.getAll()
        val carEntries = com.midinero.control.domain.Meters.entries(com.midinero.control.domain.TrackerKind.CAR, categories, expenseDao.getSpending())
        val notified = prefs.notifiedReminders
        // Solo los que acaban de empezar a avisar: lo muy vencido no se notifica al instalar o restaurar una copia
        val fresh = com.midinero.control.domain.Garage.reminders(vehicles, carEntries, policies)
            .filter { it.isActive(today) && it.key !in notified && it.daysLeft(today) >= -7 }
        if (fresh.isEmpty()) return
        fresh.forEach { r ->
            val title = when (r.kind) {
                com.midinero.control.domain.ReminderKind.POLICY -> "🛡️ " + r.title
                else -> r.title
            }
            val open = when (r.kind) {
                com.midinero.control.domain.ReminderKind.POLICY -> "policies"
                else -> "vehicles"
            }
            AppNotifications.dueReminder(context, r.key, title, r.message(today), open)
        }
        prefs.notifiedReminders = notified + fresh.map { it.key }
    }

    // ---------- Tus comercios ----------

    val customMerchants: Flow<List<CustomMerchant>> = customMerchantDao.observeAll()

    /** Guarda un comercio tuyo. Devuelve false si ya hay otro con ese nombre. */
    suspend fun saveCustomMerchant(merchant: CustomMerchant): Boolean {
        val name = merchant.name.trim()
        if (name.isBlank()) return false
        val clash = customMerchantDao.getAll().any { it.id != merchant.id && it.name.equals(name, ignoreCase = true) }
        if (clash) return false
        val clean = merchant.copy(name = name, aliases = CustomMerchants.cleanAliases(merchant.aliases))
        if (clean.id == 0L) customMerchantDao.insert(clean) else customMerchantDao.update(clean)
        // Con categoría, los gastos suyos que aún no tenían ninguna la toman (los que ya clasificaste no se tocan)
        clean.categoryId?.let { categoryId ->
            val ids = expenseDao.getUncategorizedSpending()
                .filter { CustomMerchants.find(listOf(clean), it.merchant) != null }
                .map { it.id }
            if (ids.isNotEmpty()) expenseDao.setCategory(ids, categoryId)
        }
        return true
    }

    suspend fun deleteCustomMerchant(merchant: CustomMerchant) = customMerchantDao.delete(merchant)

    suspend fun saveCustomRule(rule: CustomRule) {
        if (rule.id == 0L) customRuleDao.insert(rule) else customRuleDao.update(rule)
    }

    suspend fun deleteCustomRule(rule: CustomRule) = customRuleDao.delete(rule)

    /** Aplica una regla a los gastos ya guardados. Devuelve cuántos ha cambiado. */
    suspend fun applyRuleToHistory(rule: CustomRule): Int = db.withTransaction {
        var changed = 0
        expenseDao.getSpending().filter { RuleMatcher.matches(rule, it.merchant) }.forEach { e ->
            val updated = e.copy(
                categoryId = rule.categoryId ?: e.categoryId,
                merchant = rule.renameTo?.takeIf { it.isNotBlank() } ?: e.merchant,
            )
            if (updated != e) {
                expenseDao.update(updated)
                changed++
            }
        }
        changed
    }

    // ---------- Metas de ahorro ----------

    val goals: Flow<List<SavingsGoal>> = goalDao.observeGoals()
    val contributions: Flow<List<GoalContribution>> = goalDao.observeContributions()

    suspend fun saveGoal(goal: SavingsGoal) {
        if (goal.id == 0L) goalDao.insert(goal) else goalDao.update(goal)
    }

    suspend fun deleteGoal(goal: SavingsGoal) = goalDao.delete(goal)

    suspend fun contribute(goalId: Long, amountCents: Long, note: String = "", at: Long = System.currentTimeMillis()): GoalContribution =
        GoalContribution(goalId = goalId, amountCents = amountCents, timestamp = at, note = note).let { it.copy(id = goalDao.insert(it)) }

    /** Cómo acabó un mes ya pasado. */
    fun closing(month: YearMonth): Flow<MonthClosing> =
        combine(expensesBetween(month.minusMonths(Usual.MONTHS.toLong()), month), categories, contributions, prefs.changes) { expenses, categories, contributions, _ ->
            MonthClosing.of(month, expenses, categories, contributions, prefs.monthlyBudgetCents, prefs.rolloverEnabled)
        }.flowOn(Dispatchers.Default)

    /**
     * Aparta para una meta lo que sobró en [month]. Lleva la fecha de su último día: es dinero de ese mes, y con la de hoy se
     * descontaría de lo que sobre en este.
     */
    suspend fun saveLeftover(month: YearMonth, goalId: Long, cents: Long): GoalContribution {
        return contribute(goalId, cents, tr("Lo que sobró en ${month.monthName()}", "Left over from ${month.monthName()}"), at = month.endMillis() - 60_000)
    }

    suspend fun deleteContribution(c: GoalContribution) = goalDao.delete(c)

    // ---------- Copias de seguridad ----------

    suspend fun exportBackup(): BackupData = db.withTransaction {
        BackupData(
            categories = categoryDao.getAll(),
            expenses = expenseDao.getAll(),
            rules = ruleDao.getAll(),
            recurring = recurringDao.getAll(),
            customRules = customRuleDao.getAll(),
            debts = debtDao.getAll(),
            trips = tripDao.getAll(),
            customMerchants = customMerchantDao.getAll(),
            accounts = accountDao.getAll(),
            transfers = accountDao.getTransfers(),
            vehicles = householdDao.getVehicles(),
            policies = householdDao.getPolicies(),
            policyPrices = householdDao.getPolicyPrices(),
            goals = goalDao.getGoals(),
            contributions = goalDao.getContributions(),
            settings = BackupSettings(
                monthlyBudgetCents = prefs.monthlyBudgetCents,
                alertThreshold = prefs.alertThreshold,
                periodStartDay = prefs.periodStartDay,
                weeklySummary = prefs.weeklySummary,
                monthClosing = prefs.monthClosing,
                enabledPaymentApps = prefs.enabledPaymentApps,
                challengesJson = AppPrefs.challengesToJson(prefs.challenges),
                mainCurrency = prefs.mainCurrency,
                defaultPaymentMethod = prefs.defaultPaymentMethod,
                paymentMethodApps = prefs.paymentMethodApps,
                homeLayout = prefs.homeLayout.takeIf { it != HomeLayout.DEFAULT }?.encode(),
                detectionJson = Detection.toJson(),
            ),
        )
    }

    /** Sustituye todos los datos por los de la copia. */
    suspend fun restoreBackup(data: BackupData) {
        // Lo que se sustituye aquí no tiene que cambiarles nada a los demás
        stopSharing()
        db.withTransaction {
            wipe()
            categoryDao.insertAll(data.categories)
            expenseDao.insertAll(data.expenses)
            ruleDao.insertAll(data.rules)
            recurringDao.insertAll(data.recurring)
            customRuleDao.insertAll(data.customRules)
            debtDao.insertAll(data.debts)
            tripDao.insertAll(data.trips)
            customMerchantDao.insertAll(data.customMerchants)
            accountDao.insertAll(data.accounts)
            accountDao.insertTransfers(data.transfers)
            householdDao.insertVehicles(data.vehicles)
            householdDao.insertPolicies(data.policies)
            householdDao.insertPolicyPrices(data.policyPrices)
            // Copias de antes de los paneles: la Gasolina de serie va al panel de combustible, como al actualizar
            if (data.categories.none { it.kind != null }) {
                data.categories.firstOrNull { it.isDefault && !it.isIncome && it.emoji == "⛽" }?.let { householdDao.setCategoryKind(it.id, "FUEL") }
            }
            goalDao.insertGoals(data.goals)
            goalDao.insertContributions(data.contributions)
        }
        data.settings?.let { st ->
            prefs.monthlyBudgetCents = st.monthlyBudgetCents
            prefs.alertThreshold = st.alertThreshold
            prefs.periodStartDay = st.periodStartDay
            Period.startDay = st.periodStartDay
            prefs.weeklySummary = st.weeklySummary
            prefs.monthClosing = st.monthClosing
            prefs.enabledPaymentApps = st.enabledPaymentApps
            st.challengesJson?.let { json -> runCatching { prefs.challenges = AppPrefs.challengesFromJson(json) } }
            st.mainCurrency?.let { prefs.mainCurrency = it }
            val methodIds = data.accounts.map { it.id }.toSet()
            prefs.defaultPaymentMethod = st.defaultPaymentMethod?.takeIf { it in methodIds }
            prefs.paymentMethodApps = st.paymentMethodApps.filterValues { it in methodIds }
            prefs.homeLayout = HomeLayout.parse(st.homeLayout)
            st.detectionJson?.let { Detection.merge(context, it) }
        }
        ensureDefaults()
    }

    /** Borra todos los gastos, recurrentes y reglas, y restaura las categorías por defecto. */
    suspend fun deleteAllData() {
        stopSharing()
        db.withTransaction { wipe() }
        receipts.deleteAll()
        context.getSharedPreferences("budget_alerts" + Profiles.suffix(Profiles.current), Context.MODE_PRIVATE).edit { clear() }
        prefs.monthlyBudgetCents = 0
        prefs.lastDetectionAt = 0
        prefs.clearUnrecognized()
        // Lo que se le ha enseñado a la detección es de todos los perfiles: si hay más, les sigue haciendo falta
        if (Profiles.list(context).size <= 1) {
            prefs.enabledPaymentApps -= Detection.apps.value.map { it.packageName }.toSet()
            Detection.clear(context)
        }
        ensureDefaults()
    }

    private suspend fun wipe() {
        householdDao.deletePolicyPrices()
        householdDao.deletePolicies()
        householdDao.deleteVehicles()
        accountDao.deleteTransfers()
        accountDao.deleteAll()
        customMerchantDao.deleteAll()
        goalDao.deleteAllGoals()
        customRuleDao.deleteAll()
        debtDao.deleteAll()
        tripDao.deleteAll()
        expenseDao.deleteAll()
        ruleDao.clear()
        recurringDao.deleteAll()
        categoryDao.deleteAll()
    }

    /**
     * Avisa al llegar al umbral elegido (80 % por defecto) y al superar el límite mensual de la categoría
     * y del presupuesto global. Una vez por umbral y mes.
     */
    /** Lo que sobró del [limit] el mes anterior, si está activado arrastrarlo ([categoryId] null = presupuesto total). */
    private suspend fun rolloverBonus(limit: Long, categoryId: Long?, month: java.time.YearMonth): Long {
        if (!prefs.rolloverEnabled) return 0L
        val prev = month.minusMonths(1)
        val active = expenseDao.totalSpent(prev.startMillis(), prev.endMillis()) > 0
        val spent = if (categoryId == null) expenseDao.totalSpent(prev.startMillis(), prev.endMillis())
        else expenseDao.totalForCategory(categoryId, prev.startMillis(), prev.endMillis())
        return com.midinero.control.domain.Rollover.bonus(limit, spent, active)
    }

    /** Avisa si con [expenses], apuntados en otro móvil, se llega a algún límite del perfil abierto. */
    suspend fun checkBudgets(expenses: List<Expense>) =
        expenses.filter { !it.isIncome }.distinctBy { it.categoryId to monthOf(it.timestamp) }.forEach { checkBudget(it.categoryId, it.timestamp) }

    private suspend fun checkBudget(categoryId: Long?, timestamp: Long) {
        val month = monthOf(timestamp)
        if (month != currentPeriod()) return
        val threshold = prefs.alertThreshold
        val alerts = context.getSharedPreferences("budget_alerts" + Profiles.suffix(Profiles.current), Context.MODE_PRIVATE)
        fun level(spent: Long, limit: Long): Int? = when {
            spent >= limit -> 100
            threshold in 1..99 && spent * 100 >= limit * threshold -> threshold
            else -> null
        }
        fun firstTime(key: String): Boolean {
            if (alerts.getBoolean(key, false)) return false
            alerts.edit { putBoolean(key, true) }
            return true
        }

        val category = categoryId?.let { categoryDao.getById(it) }
        val baseLimit = category?.monthlyLimitCents
        val limit = baseLimit?.let { it + rolloverBonus(it, category!!.id, month) }
        if (category != null && !category.isIncome && limit != null && limit > 0) {
            val spent = expenseDao.totalForCategory(category.id, month.startMillis(), month.endMillis())
            level(spent, limit)?.let { lvl ->
                if (firstTime("alert_${category.id}_${month}_$lvl")) AppNotifications.budgetAlert(context, category, spent, limit)
            }
        }

        val budget = prefs.monthlyBudgetCents.let { if (it > 0) it + rolloverBonus(it, null, month) else it }
        if (budget > 0) {
            val spent = expenseDao.totalSpent(month.startMillis(), month.endMillis())
            level(spent, budget)?.let { lvl ->
                if (firstTime("alert_global_${month}_$lvl")) AppNotifications.globalBudgetAlert(context, spent, budget)
            }
        }
    }

    /** Total gastado en un periodo, observable (para el widget). */
    fun observeSpent(month: YearMonth): Flow<Long> = expenseDao.observeTotalSpent(month.startMillis(), month.endMillis())

    /** Gastos entre dos instantes (para el resumen semanal). */
    suspend fun spentBetween(from: Long, to: Long): Long = expenseDao.totalSpent(from, to)

    /** Gastado (ya restadas las devoluciones) e ingresado en [month]. */
    suspend fun monthTotals(month: YearMonth): Pair<Long, Long> =
        expenseDao.totalSpent(month.startMillis(), month.endMillis()) to expenseDao.totalIncome(month.startMillis(), month.endMillis())

    // ---------- Gastos recurrentes ----------

    /**
     * Crea o actualiza un recurrente y apunta los cargos que ya tocaban. En un perfil que lleva las cuentas, [payer] es quien lo paga
     * y [forWhom] para quién es (null = para todos).
     */
    suspend fun saveRecurring(recurring: RecurringExpense, payer: String? = null, forWhom: String? = null) {
        val id = if (recurring.id == 0L) recurringDao.insert(recurring) else recurring.id.also { recurringDao.update(recurring) }
        if (payer != null) setChargePayer(id, payer, forWhom)
        generateDueRecurring()
    }

    suspend fun deleteRecurring(recurring: RecurringExpense) = recurringDao.delete(recurring)

    /** Pausa o reactiva. Al reactivar no se apuntan los meses en pausa: salta al próximo cargo. */
    suspend fun setRecurringActive(recurring: RecurringExpense, active: Boolean) {
        val updated = if (active) {
            val today = LocalDate.now()
            val next = Recurrence.firstOnOrAfter(
                LocalDate.ofEpochDay(recurring.nextDueEpochDay), today, recurring.frequency, recurring.dayOfMonth, recurring.weekdays
            )
            recurring.copy(active = true, nextDueEpochDay = next.toEpochDay())
        } else {
            recurring.copy(active = false)
        }
        recurringDao.update(updated)
        if (active) generateDueRecurring()
    }

    /**
     * Apunta como gasto cada cargo recurrente cuya fecha ya ha llegado.
     * Se llama al abrir la app y periódicamente en segundo plano. Devuelve cuántos ha apuntado.
     * Cada recurrente se procesa en una transacción: o se apuntan sus cargos y avanza la fecha, o nada.
     */
    suspend fun generateDueRecurring(): Int = recurringLock.withLock {
        ensureDefaults()
        val today = LocalDate.now()
        var created = 0
        for (r in recurringDao.getDue(today.toEpochDay())) {
            val charged = mutableListOf<Expense>()
            val updated = db.withTransaction {
                var next = LocalDate.ofEpochDay(r.nextDueEpochDay)
                var remaining = r.remainingCharges
                var guard = 0
                while (next <= today && guard < 120 && (remaining == null || remaining > 0)) {
                    val ts = next.atTime(Recurrence.CHARGE_TIME).atZone(zone).toInstant().toEpochMilli()
                    val expense = Expense(
                        amountCents = r.amountCents,
                        merchant = r.name,
                        note = r.note,
                        categoryId = r.categoryId,
                        timestamp = ts,
                        source = ExpenseSource.RECURRING,
                        isIncome = r.isIncome,
                        recurringId = r.id,
                    )
                    // En un perfil compartido puede que ya lo haya apuntado otro móvil
                    if (!db.sharedDao().alreadyLogged(r.id, next)) charged += expense.copy(id = expenseDao.insert(expense))
                    next = Recurrence.next(next, r.frequency, r.dayOfMonth, r.weekdays)
                    remaining = remaining?.minus(1)
                    guard++
                }
                val u = r.copy(
                    nextDueEpochDay = next.toEpochDay(),
                    remainingCharges = remaining,
                    // Al terminar las cuotas, el recurrente se pausa solo.
                    active = remaining == null || remaining > 0,
                )
                recurringDao.update(u)
                u
            }
            created += charged.size
            val category = r.categoryId?.let { categoryDao.getById(it) }
            charged.lastOrNull()?.let { last ->
                if (dateOf(last.timestamp) == today) AppNotifications.recurringCharged(context, updated, category)
            }
            if (!r.isIncome && charged.isNotEmpty()) checkBudget(r.categoryId, System.currentTimeMillis())
        }
        created
    }

    /** Salta el próximo cargo sin apuntarlo (p. ej. un mes que no se paga). */
    suspend fun skipNextCharge(r: RecurringExpense) {
        val next = Recurrence.next(LocalDate.ofEpochDay(r.nextDueEpochDay), r.frequency, r.dayOfMonth, r.weekdays)
        recurringDao.update(r.copy(nextDueEpochDay = next.toEpochDay()))
    }

    /** Apunta ya el próximo cargo (con fecha de hoy) y avanza la fecha al siguiente. */
    suspend fun chargeNow(r: RecurringExpense) {
        val today = LocalDate.now()
        val due = LocalDate.ofEpochDay(r.nextDueEpochDay)
        db.withTransaction {
            expenseDao.insert(
                Expense(
                    amountCents = r.amountCents, merchant = r.name, note = r.note, categoryId = r.categoryId,
                    timestamp = System.currentTimeMillis(), source = ExpenseSource.RECURRING,
                    isIncome = r.isIncome, recurringId = r.id,
                )
            )
            val remaining = r.remainingCharges?.minus(1)
            val next = if (due > today) Recurrence.next(due, r.frequency, r.dayOfMonth, r.weekdays) else Recurrence.next(today, r.frequency, r.dayOfMonth, r.weekdays)
            recurringDao.update(
                r.copy(nextDueEpochDay = next.toEpochDay(), remainingCharges = remaining, active = remaining == null || remaining > 0)
            )
        }
        if (!r.isIncome) checkBudget(r.categoryId, System.currentTimeMillis())
    }

    suspend fun recurringHistory(id: Long): RecurringHistory = expenseDao.recurringHistory(id)

    /** Avisa el día antes de los cargos que lo tienen activado (una vez por cargo). */
    suspend fun remindUpcoming() {
        val tomorrow = LocalDate.now().plusDays(1).toEpochDay()
        val prefs = context.getSharedPreferences("recurring_reminders" + Profiles.suffix(Profiles.current), Context.MODE_PRIVATE)
        // Renovaciones anuales: aviso una semana antes, para poder darse de baja a tiempo
        com.midinero.control.domain.Renewals.dueIn(recurringDao.getAll(), 7).forEach { r ->
            val key = "renewal_${r.id}_${r.nextDueEpochDay}"
            if (!prefs.getBoolean(key, false)) {
                prefs.edit { putBoolean(key, true) }
                AppNotifications.renewalReminder(context, r)
            }
        }
        recurringDao.getAll()
            .filter { it.active && it.remindDayBefore && it.nextDueEpochDay == tomorrow }
            .forEach { r ->
                val key = "remind_${r.id}_${r.nextDueEpochDay}"
                if (!prefs.getBoolean(key, false)) {
                    prefs.edit { putBoolean(key, true) }
                    AppNotifications.recurringReminder(context, r)
                }
            }
    }
}

