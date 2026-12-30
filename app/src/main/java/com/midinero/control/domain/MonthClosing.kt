package com.midinero.control.domain

import com.midinero.control.data.Category
import com.midinero.control.data.Expense
import com.midinero.control.data.GoalContribution
import java.time.LocalDateTime
import java.time.YearMonth

/** Cómo acabó un mes: lo gastado frente a lo normal, los límites y lo que ha sobrado, para apartarlo. En céntimos. */
data class MonthClosing(
    val month: YearMonth,
    val spentCents: Long,
    val incomeCents: Long,
    /** Presupuesto de ese mes, con lo que se arrastraba del anterior; 0 si no hay. */
    val budgetCents: Long,
    /** Lo que ya se ha apartado ese mes para metas. */
    val savedCents: Long,
    /** El mes entero frente a lo que sueles gastar; null si aún no se sabe qué es lo normal. */
    val vsUsual: CategoryComparison?,
    /** Las categorías que más se han salido de lo normal. */
    val standouts: List<CategoryComparison>,
    /** Cuántas categorías tienen límite y las que se pasaron, con cuánto. */
    val limits: Int,
    val over: List<Pair<Category, Long>>,
) {
    /** Lo que ha sobrado de los ingresos (o del presupuesto, si no hay ingresos) y no se ha apartado; null si no se puede saber. */
    val leftCents: Long?
        get() = when {
            incomeCents > 0 -> incomeCents - spentCents - savedCents
            budgetCents > 0 -> budgetCents - spentCents - savedCents
            else -> null
        }

    /** Lo gastado, en una frase: «Gastaste 1.061 €, 139 € menos de lo normal.» */
    fun spentLine(): String = tr("Gastaste ${formatCents(spentCents)}", "You spent ${formatCents(spentCents)}") + vsUsual?.let { ", ${it.label()}" }.orEmpty() + "."

    /** Lo que ha sobrado (o faltado), en una frase; null si no se sabe. */
    fun leftLine(): String? {
        val left = leftCents ?: return null
        return when {
            left > 0 -> tr("Te han sobrado ${formatCents(left)}.", "You have ${formatCents(left)} left over.")
            savedCents > 0 && left == 0L -> tr("Has apartado todo lo que te sobró.", "You've put aside everything that was left.")
            left == 0L -> tr("Ni te ha sobrado ni te ha faltado.", "You broke even.")
            incomeCents > 0 -> tr("Salieron ${formatCents(-left)} más de los que entraron.", "${formatCents(-left)} more went out than came in.")
            else -> tr("Te pasaste ${formatCents(-left)} del presupuesto.", "You went over budget by ${formatCents(-left)}.")
        }
    }

    companion object {
        /** El aviso llega los primeros días del mes; más tarde ya no viene a cuento (por ejemplo, tras instalar la app a mediados). */
        private const val NOTICE_DAYS = 3
        private const val NOTICE_HOUR = 9

        /** [expenses]: los de [month] y los [Usual.MONTHS] meses anteriores. [rollover]: si lo que sobra de un límite pasa al mes siguiente. */
        fun of(
            month: YearMonth, expenses: List<Expense>, categories: List<Category>, contributions: List<GoalContribution>, budgetCents: Long, rollover: Boolean,
        ): MonthClosing {
            fun spentIn(m: YearMonth) = expenses.filter { !it.isIncome && monthOf(it.timestamp) == m }
            val spending = spentIn(month)
            val before = if (rollover) spentIn(month.minusMonths(1)) else emptyList()
            fun limit(cents: Long, previous: List<Expense>) = cents + Rollover.bonus(cents, previous.sumOf { it.amountCents }, before.isNotEmpty())
            val spent = spending.sumOf { it.amountCents }
            val usual = Usual.before(month, expenses)
            val limited = categories.filter { !it.isIncome && (it.monthlyLimitCents ?: 0L) > 0 }
            return MonthClosing(
                month = month,
                spentCents = spent,
                incomeCents = expenses.filter { it.isIncome && monthOf(it.timestamp) == month }.sumOf { it.amountCents },
                budgetCents = if (budgetCents > 0) limit(budgetCents, before) else 0L,
                savedCents = contributions.filter { monthOf(it.timestamp) == month }.sumOf { it.amountCents },
                vsUsual = CategoryComparison(null, spent, spent, usual.totalCents).takeIf { usual.months.size >= 2 },
                standouts = if (usual.months.size < 2) emptyList()
                else usual.compare(month, spending, emptyList(), month.endDateExclusive()).filter { it.notable && it.categoryId != null }.take(4),
                limits = limited.size,
                over = limited.mapNotNull { c ->
                    val over = spending.filter { it.categoryId == c.id }.sumOf { it.amountCents } - limit(c.monthlyLimitCents!!, before.filter { it.categoryId == c.id })
                    (c to over).takeIf { over > 0 }
                }.sortedByDescending { it.second },
            )
        }

        /** El mes del que toca avisar ahora, o null. [last]: el último del que ya se avisó o que ya se ha visto. */
        fun due(now: LocalDateTime, last: YearMonth?): YearMonth? {
            val current = currentPeriod(now.toLocalDate())
            val closed = current.minusMonths(1)
            return closed.takeIf { now.hour >= NOTICE_HOUR && current.dayIndex(now.toLocalDate()) <= NOTICE_DAYS && (last == null || last < closed) }
        }
    }
}
