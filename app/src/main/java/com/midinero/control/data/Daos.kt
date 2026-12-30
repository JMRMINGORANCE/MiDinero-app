package com.midinero.control.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories ORDER BY sortOrder, name COLLATE NOCASE")
    fun observeAll(): Flow<List<Category>>

    @Query("SELECT * FROM categories")
    suspend fun getAll(): List<Category>

    @Query("SELECT * FROM categories WHERE id = :id")
    suspend fun getById(id: Long): Category?

    @Query("SELECT * FROM categories WHERE name = :name COLLATE NOCASE LIMIT 1")
    suspend fun getByName(name: String): Category?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(category: Category): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(categories: List<Category>)

    @Update
    suspend fun update(category: Category)

    @Delete
    suspend fun delete(category: Category)

    @Query("SELECT COALESCE(MAX(sortOrder), 0) FROM categories")
    suspend fun maxSortOrder(): Int

    @Query("UPDATE categories SET sortOrder = :sortOrder WHERE id = :id")
    suspend fun setSortOrder(id: Long, sortOrder: Int)

    // Lo que usa una categoría, para poder deshacer su borrado
    @Query("SELECT id FROM expenses WHERE categoryId = :id")
    suspend fun expenseIdsIn(id: Long): List<Long>

    @Query("SELECT id FROM recurring_expenses WHERE categoryId = :id")
    suspend fun recurringIdsIn(id: Long): List<Long>

    @Query("SELECT id FROM custom_rules WHERE categoryId = :id")
    suspend fun customRuleIdsIn(id: Long): List<Long>

    @Query("SELECT * FROM merchant_rules WHERE categoryId = :id")
    suspend fun merchantRulesIn(id: Long): List<MerchantRule>

    @Query("UPDATE expenses SET categoryId = :categoryId WHERE id IN (:ids)")
    suspend fun setExpensesCategory(ids: List<Long>, categoryId: Long)

    @Query("UPDATE recurring_expenses SET categoryId = :categoryId WHERE id IN (:ids)")
    suspend fun setRecurringCategory(ids: List<Long>, categoryId: Long)

    @Query("UPDATE custom_rules SET categoryId = :categoryId WHERE id IN (:ids)")
    suspend fun setCustomRulesCategory(ids: List<Long>, categoryId: Long)

    // Al borrar una categoría, lo que la usaba puede pasar a otra
    @Query("UPDATE expenses SET categoryId = :to WHERE categoryId = :from")
    suspend fun moveExpenses(from: Long, to: Long)

    @Query("UPDATE recurring_expenses SET categoryId = :to WHERE categoryId = :from")
    suspend fun moveRecurring(from: Long, to: Long)

    @Query("UPDATE custom_rules SET categoryId = :to WHERE categoryId = :from")
    suspend fun moveCustomRules(from: Long, to: Long)

    @Query("UPDATE merchant_rules SET categoryId = :to WHERE categoryId = :from")
    suspend fun moveMerchantRules(from: Long, to: Long)

    @Query("SELECT COUNT(*) FROM categories")
    suspend fun count(): Int

    @Query("SELECT COUNT(*) FROM categories WHERE isIncome = 1")
    suspend fun countIncome(): Int

    @Query("DELETE FROM categories")
    suspend fun deleteAll()
}

@Dao
interface ExpenseDao {
    @Query("SELECT * FROM expenses WHERE source = 'GOOGLE_PAY' AND timestamp BETWEEN :from AND :to")
    suspend fun detectedBetween(from: Long, to: Long): List<Expense>

    @Query("SELECT * FROM expenses WHERE timestamp >= :from AND timestamp < :to ORDER BY timestamp DESC")
    fun observeBetween(from: Long, to: Long): Flow<List<Expense>>

    @Query(
        "SELECT categoryId, SUM(amountCents) AS totalCents FROM expenses " +
            "WHERE isIncome = 0 AND timestamp >= :from AND timestamp < :to GROUP BY categoryId"
    )
    fun observeTotalsBetween(from: Long, to: Long): Flow<List<CategoryTotal>>

    @Query(
        "SELECT COALESCE(SUM(amountCents), 0) FROM expenses " +
            "WHERE isIncome = 0 AND categoryId = :categoryId AND timestamp >= :from AND timestamp < :to"
    )
    suspend fun totalForCategory(categoryId: Long, from: Long, to: Long): Long

    @Query("SELECT COALESCE(SUM(amountCents), 0) FROM expenses WHERE isIncome = 0 AND timestamp >= :from AND timestamp < :to")
    suspend fun totalSpent(from: Long, to: Long): Long

    @Query("SELECT COALESCE(SUM(amountCents), 0) FROM expenses WHERE isIncome = 1 AND timestamp >= :from AND timestamp < :to")
    suspend fun totalIncome(from: Long, to: Long): Long

    @Query("SELECT COALESCE(SUM(amountCents), 0) FROM expenses WHERE isIncome = 0 AND timestamp >= :from AND timestamp < :to")
    fun observeTotalSpent(from: Long, to: Long): Flow<Long>

    /** Comercios más usados. Al haber un solo MAX(), SQLite toma categoryId de la fila más reciente. */
    @Query(
        "SELECT merchant, categoryId, COUNT(*) AS uses, MAX(timestamp) AS lastUsed FROM expenses " +
            "GROUP BY merchant COLLATE NOCASE ORDER BY uses DESC, lastUsed DESC LIMIT 300"
    )
    fun observeMerchants(): Flow<List<MerchantSuggestion>>

    @Insert
    suspend fun insert(expense: Expense): Long

    @Query("SELECT * FROM expenses ORDER BY timestamp")
    suspend fun getAll(): List<Expense>

    // Consultas acotadas, para no leer todo el historial cuando solo hace falta una parte
    @Query("SELECT * FROM expenses WHERE timestamp >= :from AND timestamp < :to")
    suspend fun getBetween(from: Long, to: Long): List<Expense>

    @Query("SELECT * FROM expenses WHERE isIncome = 0")
    suspend fun getSpending(): List<Expense>

    @Query("SELECT * FROM expenses WHERE isIncome = 0 AND categoryId IS NULL AND merchant != ''")
    suspend fun getUncategorizedSpending(): List<Expense>

    @Query("SELECT * FROM expenses WHERE source = 'GOOGLE_PAY' AND LOWER(merchant) LIKE '%revolut%'")
    suspend fun getDetectedRevolut(): List<Expense>

    @Query("DELETE FROM expenses WHERE rawText = :rawText")
    suspend fun deleteByRawText(rawText: String)

    @Query("SELECT * FROM expenses ORDER BY timestamp DESC")
    fun observeAll(): Flow<List<Expense>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(expenses: List<Expense>)

    @Query("DELETE FROM expenses")
    suspend fun deleteAll()

    @Update
    suspend fun update(expense: Expense)

    @Delete
    suspend fun delete(expense: Expense)

    /** Pagos de Google Pay con el mismo importe (Wallet y Play Services pueden avisar del mismo pago). */
    @Query(
        "SELECT COUNT(*) FROM expenses WHERE amountCents = :amountCents AND source = 'GOOGLE_PAY' " +
            "AND timestamp >= :since"
    )
    suspend fun countRecentWalletPayments(amountCents: Long, since: Long): Int

    @Query("SELECT COUNT(*) AS count, COALESCE(SUM(amountCents), 0) AS totalCents FROM expenses WHERE recurringId = :id")
    suspend fun recurringHistory(id: Long): RecurringHistory

    /**
     * De cada pago de un cargo fijo con fin, cuántos quedaban después: los que faltan por apuntar y los apuntados más tarde.
     * Las copias hechas con «Duplicar» conservan el cargo, pero no son pagos suyos (su origen no es RECURRING).
     */
    @Query(
        "SELECT e.id AS expenseId, r.remainingCharges + (" +
            "SELECT COUNT(*) FROM expenses later WHERE later.recurringId = e.recurringId AND later.source = 'RECURRING' " +
            "AND (later.timestamp > e.timestamp OR (later.timestamp = e.timestamp AND later.id > e.id))" +
            ") AS remaining FROM expenses e JOIN recurring_expenses r ON r.id = e.recurringId " +
            "WHERE e.source = 'RECURRING' AND r.remainingCharges IS NOT NULL"
    )
    fun observePaymentsLeft(): Flow<List<PaymentsLeft>>

    @Query("SELECT * FROM expenses WHERE id = :id")
    suspend fun getById(id: Long): Expense?

    @Query("DELETE FROM expenses WHERE id = :id")
    suspend fun deleteById(id: Long)

    /** Compras (gastos en positivo) entre dos instantes, de la más reciente a la más antigua. */
    @Query("SELECT * FROM expenses WHERE isIncome = 0 AND amountCents > 0 AND timestamp >= :from AND timestamp <= :to ORDER BY timestamp DESC")
    suspend fun purchasesBetween(from: Long, to: Long): List<Expense>

    /** Categorías más usadas desde [since], para ofrecerlas como acción rápida. */
    @Query(
        "SELECT categoryId FROM expenses WHERE categoryId IS NOT NULL AND isIncome = 0 AND timestamp >= :since " +
            "GROUP BY categoryId ORDER BY COUNT(*) DESC LIMIT :limit"
    )
    suspend fun topCategoryIds(since: Long, limit: Int): List<Long>

    @Query("SELECT * FROM expenses WHERE categoryId IS NULL")
    suspend fun getUncategorized(): List<Expense>

    /** También a lo que te devolvieron de esos gastos, que resta en la misma categoría. */
    @Query("UPDATE expenses SET categoryId = :categoryId WHERE id IN (:ids) OR refundOf IN (:ids)")
    suspend fun setCategory(ids: List<Long>, categoryId: Long)

    /** Lo que te han devuelto de un gasto. */
    @Query("SELECT * FROM expenses WHERE refundOf = :id ORDER BY timestamp, id")
    suspend fun refundsOf(id: Long): List<Expense>

    @Query("SELECT * FROM expenses WHERE refundOf = :id ORDER BY timestamp, id")
    fun observeRefundsOf(id: Long): Flow<List<Expense>>

    /** Borra lo devuelto de gastos que ya no existen. */
    @Query("DELETE FROM expenses WHERE refundOf IS NOT NULL AND refundOf NOT IN (SELECT id FROM expenses)")
    suspend fun deleteRefundsOfNothing()

    /** Lo que te devolvieron los amigos en esas fechas, sea del gasto que sea. */
    @Query("SELECT * FROM expenses WHERE paidBackAt >= :from AND paidBackAt < :to")
    suspend fun paidBackBetween(from: Long, to: Long): List<Expense>

    /** Cuánto te han devuelto de cada gasto. */
    @Query("SELECT refundOf AS expenseId, -SUM(amountCents) AS cents FROM expenses WHERE refundOf IS NOT NULL GROUP BY refundOf")
    fun observeRefunded(): Flow<List<Refunded>>

    @Query("SELECT * FROM expenses WHERE tripId = :tripId ORDER BY timestamp DESC")
    fun observeByTrip(tripId: Long): Flow<List<Expense>>

    /** Gasto (sin ingresos) de cada viaje. */
    @Query("SELECT tripId, COALESCE(SUM(amountCents), 0) AS totalCents FROM expenses WHERE tripId IS NOT NULL AND isIncome = 0 GROUP BY tripId")
    fun observeTripTotals(): Flow<List<TripTotal>>

    /** Asigna al viaje los gastos entre esas fechas que aún no tienen viaje. Devuelve cuántos. */
    @Query("UPDATE expenses SET tripId = :tripId WHERE tripId IS NULL AND isIncome = 0 AND timestamp >= :from AND timestamp < :to")
    suspend fun assignTripBetween(tripId: Long, from: Long, to: Long): Int

    @Query("SELECT receipt FROM expenses WHERE receipt IS NOT NULL")
    suspend fun receiptNames(): List<String>

    @Query("SELECT COALESCE(SUM(amountCents), 0) FROM expenses WHERE tripId = :tripId AND isIncome = 0")
    suspend fun tripTotal(tripId: Long): Long

    @Query("UPDATE expenses SET tripId = NULL WHERE tripId = :tripId")
    suspend fun clearTrip(tripId: Long)
}

@Dao
interface MerchantRuleDao {
    @Query("SELECT * FROM merchant_rules WHERE merchantKey = :key LIMIT 1")
    suspend fun get(key: String): MerchantRule?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(rule: MerchantRule)

    @Query("SELECT COUNT(*) FROM merchant_rules")
    fun observeCount(): Flow<Int>

    @Query("DELETE FROM merchant_rules")
    suspend fun clear()

    @Query("SELECT * FROM merchant_rules ORDER BY merchantKey")
    fun observeAll(): Flow<List<MerchantRule>>

    @Query("SELECT * FROM merchant_rules")
    suspend fun getAll(): List<MerchantRule>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(rules: List<MerchantRule>)

    @Delete
    suspend fun delete(rule: MerchantRule)
}

@Dao
interface RecurringDao {
    @Query("SELECT * FROM recurring_expenses ORDER BY active DESC, name COLLATE NOCASE")
    fun observeAll(): Flow<List<RecurringExpense>>

    @Query("SELECT * FROM recurring_expenses WHERE id = :id")
    suspend fun getById(id: Long): RecurringExpense?

    @Query("SELECT * FROM recurring_expenses WHERE active = 1 AND nextDueEpochDay <= :today")
    suspend fun getDue(today: Long): List<RecurringExpense>

    @Insert
    suspend fun insert(recurring: RecurringExpense): Long

    @Query("SELECT * FROM recurring_expenses")
    suspend fun getAll(): List<RecurringExpense>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(recurring: List<RecurringExpense>)

    @Query("DELETE FROM recurring_expenses")
    suspend fun deleteAll()

    @Update
    suspend fun update(recurring: RecurringExpense)

    @Delete
    suspend fun delete(recurring: RecurringExpense)
}

@Dao
interface GoalDao {
    @Query("SELECT * FROM savings_goals ORDER BY archived, createdAt")
    fun observeGoals(): Flow<List<SavingsGoal>>

    @Query("SELECT * FROM goal_contributions ORDER BY timestamp DESC")
    fun observeContributions(): Flow<List<GoalContribution>>

    @Query("SELECT * FROM savings_goals")
    suspend fun getGoals(): List<SavingsGoal>

    @Query("SELECT * FROM goal_contributions")
    suspend fun getContributions(): List<GoalContribution>

    @Insert
    suspend fun insert(goal: SavingsGoal): Long

    @Update
    suspend fun update(goal: SavingsGoal)

    @Delete
    suspend fun delete(goal: SavingsGoal)

    @Insert
    suspend fun insert(contribution: GoalContribution): Long

    @Delete
    suspend fun delete(contribution: GoalContribution)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGoals(goals: List<SavingsGoal>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertContributions(contributions: List<GoalContribution>)

    @Query("DELETE FROM savings_goals")
    suspend fun deleteAllGoals()
}

@Dao
interface RuleDao {
    @Query("SELECT * FROM custom_rules ORDER BY priority DESC, pattern COLLATE NOCASE")
    fun observeAll(): Flow<List<CustomRule>>

    @Query("SELECT * FROM custom_rules")
    suspend fun getAll(): List<CustomRule>

    @Insert
    suspend fun insert(rule: CustomRule): Long

    @Update
    suspend fun update(rule: CustomRule)

    @Delete
    suspend fun delete(rule: CustomRule)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(rules: List<CustomRule>)

    @Query("DELETE FROM custom_rules")
    suspend fun deleteAll()
}

@Dao
interface CustomMerchantDao {
    @Query("SELECT * FROM custom_merchants ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<CustomMerchant>>

    @Query("SELECT * FROM custom_merchants")
    suspend fun getAll(): List<CustomMerchant>

    @Insert
    suspend fun insert(merchant: CustomMerchant): Long

    @Update
    suspend fun update(merchant: CustomMerchant)

    @Delete
    suspend fun delete(merchant: CustomMerchant)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(merchants: List<CustomMerchant>)

    @Query("DELETE FROM custom_merchants")
    suspend fun deleteAll()
}

@Dao
interface AccountDao {
    @Query("SELECT * FROM accounts ORDER BY archived, sortOrder, name COLLATE NOCASE")
    fun observeAll(): Flow<List<Account>>

    @Query("SELECT * FROM accounts")
    suspend fun getAll(): List<Account>

    @Insert
    suspend fun insert(account: Account): Long

    @Update
    suspend fun update(account: Account)

    @Delete
    suspend fun delete(account: Account)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(accounts: List<Account>)

    @Query("DELETE FROM accounts")
    suspend fun deleteAll()

    @Query("SELECT * FROM transfers ORDER BY timestamp DESC")
    fun observeTransfers(): Flow<List<Transfer>>

    @Query("SELECT * FROM transfers")
    suspend fun getTransfers(): List<Transfer>

    @Insert
    suspend fun insertTransfer(transfer: Transfer): Long

    @Delete
    suspend fun deleteTransfer(transfer: Transfer)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTransfers(transfers: List<Transfer>)

    @Query("DELETE FROM transfers")
    suspend fun deleteTransfers()

    /** Al borrar una cuenta, sus movimientos se quedan sin cuenta. */
    @Query("UPDATE expenses SET accountId = NULL WHERE accountId = :accountId")
    suspend fun detachExpenses(accountId: Long)
}

@Dao
interface DebtDao {
    @Query("SELECT * FROM debts ORDER BY settledAt IS NOT NULL, createdAt DESC")
    fun observeAll(): Flow<List<Debt>>

    @Query("SELECT * FROM debts")
    suspend fun getAll(): List<Debt>

    @Insert
    suspend fun insert(debt: Debt): Long

    @Insert
    suspend fun insertAll(debts: List<Debt>)

    @Update
    suspend fun update(debt: Debt)

    @Delete
    suspend fun delete(debt: Debt)

    @Query("UPDATE debts SET settledAt = :at WHERE settledAt IS NULL AND LOWER(TRIM(person)) = LOWER(TRIM(:person))")
    suspend fun settlePerson(person: String, at: Long)

    @Query("DELETE FROM debts")
    suspend fun deleteAll()
}

@Dao
interface TripDao {
    @Query("SELECT * FROM trips ORDER BY startDay DESC")
    fun observeAll(): Flow<List<Trip>>

    @Query("SELECT * FROM trips")
    suspend fun getAll(): List<Trip>

    @Query("SELECT * FROM trips WHERE id = :id")
    suspend fun getById(id: Long): Trip?

    /** Viaje que recoge solo los gastos de ese día (el más reciente si se solapan). */
    @Query(
        "SELECT * FROM trips WHERE autoAssign = 1 AND startDay <= :day AND (endDay IS NULL OR endDay >= :day) " +
            "ORDER BY startDay DESC LIMIT 1"
    )
    suspend fun activeOn(day: Long): Trip?

    @Insert
    suspend fun insert(trip: Trip): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(trips: List<Trip>)

    @Update
    suspend fun update(trip: Trip)

    @Delete
    suspend fun delete(trip: Trip)

    @Query("DELETE FROM trips")
    suspend fun deleteAll()
}


/** Coches, seguros y precios de los seguros (paneles de casa y coche). */
@Dao
interface HouseholdDao {
    @Query("SELECT * FROM vehicles ORDER BY archived, name COLLATE NOCASE")
    fun observeVehicles(): Flow<List<Vehicle>>

    @Query("SELECT * FROM vehicles")
    suspend fun getVehicles(): List<Vehicle>

    @Insert
    suspend fun insertVehicle(vehicle: Vehicle): Long

    @Update
    suspend fun updateVehicle(vehicle: Vehicle)

    @Delete
    suspend fun deleteVehicle(vehicle: Vehicle)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVehicles(vehicles: List<Vehicle>)

    @Query("DELETE FROM vehicles")
    suspend fun deleteVehicles()

    @Query("SELECT * FROM policies ORDER BY archived, renewalEpochDay")
    fun observePolicies(): Flow<List<Policy>>

    @Query("SELECT * FROM policies")
    suspend fun getPolicies(): List<Policy>

    @Insert
    suspend fun insertPolicy(policy: Policy): Long

    @Update
    suspend fun updatePolicy(policy: Policy)

    @Delete
    suspend fun deletePolicy(policy: Policy)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPolicies(policies: List<Policy>)

    @Query("DELETE FROM policies")
    suspend fun deletePolicies()

    @Query("SELECT * FROM policy_prices ORDER BY startEpochDay")
    fun observePolicyPrices(): Flow<List<PolicyPrice>>

    @Query("SELECT * FROM policy_prices")
    suspend fun getPolicyPrices(): List<PolicyPrice>

    @Insert
    suspend fun insertPolicyPrice(price: PolicyPrice): Long

    @Update
    suspend fun updatePolicyPrice(price: PolicyPrice)

    @Delete
    suspend fun deletePolicyPrice(price: PolicyPrice)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPolicyPrices(prices: List<PolicyPrice>)

    @Query("DELETE FROM policy_prices")
    suspend fun deletePolicyPrices()

    /** Al borrar un coche, sus repostajes y mantenimientos se quedan (sin coche). */
    @Query("UPDATE expenses SET details = :details WHERE id = :id")
    suspend fun setDetails(id: Long, details: String?)

    @Query("UPDATE categories SET kind = :kind WHERE id = :id")
    suspend fun setCategoryKind(id: Long, kind: String?)
}
