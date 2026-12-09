package com.midinero.control.domain

import com.midinero.control.data.Expense
import java.time.LocalDate
import java.time.YearMonth

/** Situación de un presupuesto (global o de una categoría) en un mes. */
data class BudgetPace(
    val spentCents: Long,
    val limitCents: Long,
    /** Parte del mes transcurrida (0..1). 1 si el mes ya terminó. */
    val monthFraction: Float,
    /** Días que quedan incluyendo hoy (0 si el mes terminó). */
    val daysLeft: Int,
) {
    val ratio: Float get() = if (limitCents <= 0) 0f else spentCents.toFloat() / limitCents
    val remainingCents: Long get() = limitCents - spentCents

    /** Lo que se puede gastar cada día que queda sin pasarse. */
    val dailyAllowanceCents: Long? get() = if (daysLeft > 0 && remainingCents > 0) remainingCents / daysLeft else null

    /** true si se gasta más rápido de lo que permitiría repartir el límite por igual en el mes (con margen del 10 %). */
    val aheadOfPace: Boolean get() = monthFraction < 1f && ratio > monthFraction + 0.10f && ratio < 1f
}

/**
 * Lo que se puede gastar hoy. [allowanceCents] es lo que tocaba hoy antes de gastar nada; [availableCents], lo que
 * queda (negativo si te has pasado). Con el reparto fijo, [carriedCents] es lo que arrastras de días anteriores
 * (lo que sobró, o en negativo lo que te pasaste).
 */
data class DailyBudget(
    val allowanceCents: Long,
    val spentTodayCents: Long,
    val carriedCents: Long?,
) {
    val availableCents: Long get() = allowanceCents - spentTodayCents
}

object Budgets {
    /**
     * Gasto de hoy con presupuesto [budgetCents] en el mes [month] (solo si es el mes en curso).
     * - Sin [fixedDaily]: lo que quedaba al empezar el día, repartido entre los días que faltan.
     * - Con [fixedDaily]: el presupuesto a partes iguales por día; lo que sobra (o te pasas) un día pasa al siguiente.
     */
    fun today(
        month: YearMonth,
        spentBeforeTodayCents: Long,
        spentTodayCents: Long,
        budgetCents: Long,
        fixedDaily: Boolean,
        today: LocalDate = LocalDate.now(),
    ): DailyBudget? {
        if (budgetCents <= 0 || month != periodOf(today)) return null
        val length = month.lengthInDays()
        val index = month.dayIndex(today).coerceIn(1, length)
        return if (fixedDaily) {
            // Lo acumulado hasta ayer y hasta hoy (así el último día cuadra con el presupuesto exacto)
            val untilYesterday = budgetCents * (index - 1) / length
            val untilToday = budgetCents * index / length
            val carried = untilYesterday - spentBeforeTodayCents
            DailyBudget(untilToday - untilYesterday + carried, spentTodayCents, carried)
        } else {
            val left = budgetCents - spentBeforeTodayCents
            val daysLeft = length - index + 1
            DailyBudget(if (left > 0) left / daysLeft else 0L, spentTodayCents, null)
        }
    }


    fun pace(month: YearMonth, spentCents: Long, limitCents: Long, today: LocalDate = LocalDate.now()): BudgetPace {
        val current = periodOf(today)
        val length = month.lengthInDays()
        val (fraction, daysLeft) = when {
            month == current -> month.dayIndex(today).toFloat() / length to (length - month.dayIndex(today) + 1)
            month.isBefore(current) -> 1f to 0
            else -> 0f to length
        }
        return BudgetPace(spentCents, limitCents, fraction, daysLeft)
    }

    /**
     * Gasto medio mensual por categoría en los [months] meses anteriores a [before]
     * (solo gastos, sin ingresos). Sirve para sugerir límites.
     */
    fun monthlyAverageByCategory(expenses: List<Expense>, before: YearMonth, months: Int = 3): Map<Long, Long> {
        val from = before.minusMonths(months.toLong())
        val inWindow = expenses.filter { !it.isIncome }.filter { val m = monthOf(it.timestamp); !m.isBefore(from) && m.isBefore(before) }
        // Solo cuentan los meses con algún gasto: quien empieza con un mes de datos no recibe un límite a un tercio
        val activeMonths = inWindow.map { monthOf(it.timestamp) }.distinct().size.coerceIn(1, months)
        return inWindow
            .filter { it.categoryId != null }
            .groupBy { it.categoryId!! }
            .mapValues { (_, list) -> list.sumOf { it.amountCents } / activeMonths }
    }

    /**
     * Cuántos de los [months] meses anteriores a [before] se quedó cada categoría dentro de [limits].
     * Solo cuenta meses con algún movimiento en la app (para no premiar meses sin datos).
     */
    fun compliance(
        expenses: List<Expense>,
        limits: Map<Long, Long>,
        before: YearMonth,
        months: Int = 6,
    ): Map<Long, Pair<Int, Int>> {
        val spending = expenses.filter { !it.isIncome }
        val activeMonths = spending.map { monthOf(it.timestamp) }.toSet()
        val monthsToCheck = (1..months).map { before.minusMonths(it.toLong()) }.filter { it in activeMonths }
        val totals = spending.filter { it.categoryId != null }
            .groupBy { it.categoryId!! to monthOf(it.timestamp) }
            .mapValues { (_, list) -> list.sumOf { it.amountCents } }
        return limits.mapValues { (cat, limit) ->
            val ok = monthsToCheck.count { (totals[cat to it] ?: 0L) <= limit }
            ok to monthsToCheck.size
        }
    }

    /** Redondea una sugerencia hacia arriba a 5 € (o a 10 € por encima de 100 €) para que sea "redonda". */
    fun roundSuggestion(cents: Long): Long {
        val step = if (cents >= 10_000) 1_000 else 500
        return ((cents + step - 1) / step) * step
    }
}

/** Textos de «Hoy puedes gastar» para el widget y el reloj. */
data class TodayTexts(val label: String, val value: String, val over: Boolean, val note: String)

fun todayTexts(daily: DailyBudget?, spentTodayCents: Long, budgetCents: Long, monthSpentCents: Long, daysLeft: Int): TodayTexts {
    if (daily == null) {
        return TodayTexts(
            tr("Hoy llevas", "Spent today"),
            formatCents(spentTodayCents),
            budgetCents in 1..monthSpentCents,
            when {
                budgetCents <= 0 -> tr("Pon un presupuesto para ver cuánto puedes gastar al día", "Set a budget to see how much you can spend per day")
                daysLeft > 0 -> tr("Quedan $daysLeft días del mes", "$daysLeft days left this month")
                else -> ""
            },
        )
    }
    val left = daily.availableCents
    val carried = daily.carriedCents
    val note = when {
        left < 0 -> tr("Te has pasado ${formatCents(-left)} hoy", "${formatCents(-left)} over today")
        carried != null && carried > 0 -> tr("Incluye ${formatCents(carried)} que te sobraron", "Includes ${formatCents(carried)} left over")
        carried != null && carried < 0 -> tr("Ya restados ${formatCents(-carried)} de días anteriores", "${formatCents(-carried)} from earlier days taken off")
        daily.allowanceCents == 0L -> tr("Presupuesto del mes agotado", "Monthly budget used up")
        else -> tr("Llevas ${formatCents(spentTodayCents)} hoy", "${formatCents(spentTodayCents)} spent today")
    }
    return TodayTexts(tr("Hoy puedes gastar", "You can spend today"), formatCents(left.coerceAtLeast(0)), left < 0, note)
}
