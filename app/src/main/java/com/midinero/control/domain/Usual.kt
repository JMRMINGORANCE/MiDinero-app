package com.midinero.control.domain

import com.midinero.control.data.Expense
import com.midinero.control.data.ExpenseSource
import com.midinero.control.data.RecurringExpense
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Lo que sueles gastar al mes: la única media de la app. De aquí salen Análisis, los consejos, la pantalla de cada categoría y los
 * límites que se proponen, para que todas las pantallas digan lo mismo. En céntimos.
 */
class Usual private constructor(
    /** Los meses que entran en la media, del más reciente al más antiguo. */
    val months: List<YearMonth>,
    val byCategory: Map<Long?, Long>,
    val totalCents: Long,
    /** Lo mismo sin los cargos fijos, que no van con el ritmo al que se gasta. */
    private val variableByCategory: Map<Long?, Long>,
    private val variableTotal: Long,
) {
    operator fun get(categoryId: Long?): Long = byCategory[categoryId] ?: 0L

    /**
     * Cómo acabará [month]: lo ya gastado ([fixed] de cargos fijos y [variable] de lo demás), los cargos fijos que faltan por llegar
     * ([pending]) y lo que se gastará en los días que quedan. Esto último se estima entre el ritmo de este mes y el de siempre, y
     * el de este mes va pesando más según avanza: si el día 2 haces una compra grande, no va a haber otra cada dos días.
     */
    private fun atMonthEnd(month: YearMonth, today: LocalDate, fixed: Long, variable: Long, pending: Long, usually: Long): Long {
        val length = month.lengthInDays()
        val day = month.dayIndex(today).coerceIn(1, length)
        val pace = variable.coerceAtLeast(0).toDouble() / day
        val weight = if (months.isEmpty()) 1.0 else day.toDouble() / length
        val perDay = weight * pace + (1 - weight) * usually.coerceAtLeast(0) / length
        return fixed + variable + pending + (perDay * (length - day)).roundToLong()
    }

    /** Lo que se habrá gastado en total al acabar [month], el mes en curso. [spending]: lo gastado en él; [charges]: tus cargos fijos. */
    fun projection(month: YearMonth, spending: List<Expense>, charges: List<RecurringExpense>, today: LocalDate): Long {
        val (fixed, variable) = spending.partition { it.source == ExpenseSource.RECURRING }
        val pending = Stats.pendingCharges(charges, today, month.endDateExclusive())
        return atMonthEnd(month, today, fixed.sumOf { it.amountCents }, variable.sumOf { it.amountCents }, pending, variableTotal)
    }

    /**
     * Cada categoría de [month] frente a lo que sueles gastar en ella, primero la que más se aparta. En el mes en curso cuenta lo que
     * se habrá gastado al acabar. Vacío si no hay meses anteriores con los que comparar.
     */
    fun compare(month: YearMonth, spending: List<Expense>, charges: List<RecurringExpense>, today: LocalDate): List<CategoryComparison> {
        if (months.isEmpty()) return emptyList()
        val isCurrent = month == periodOf(today)
        val now = spending.groupBy { it.categoryId }
        val pending = if (isCurrent) charges.groupBy { it.categoryId } else emptyMap()
        return (now.keys + byCategory.keys + pending.keys).map { id ->
            val (fixed, variable) = now[id].orEmpty().partition { it.source == ExpenseSource.RECURRING }.let { (f, v) -> f.sumOf { it.amountCents } to v.sumOf { it.amountCents } }
            val projected = if (!isCurrent) fixed + variable
            else atMonthEnd(month, today, fixed, variable, Stats.pendingCharges(pending[id].orEmpty(), today, month.endDateExclusive()), variableByCategory[id] ?: 0L)
            CategoryComparison(id, fixed + variable, projected, this[id])
        }
            .filter { it.usualCents >= WORTH_SEEING || it.projectedCents >= WORTH_SEEING }
            .sortedByDescending { abs(it.deltaCents) }
    }

    companion object {
        /** Hasta cuántos meses atrás mira. */
        const val MONTHS = 6

        /** Si el primer mes con la app se empezó después de este día, está a medias y no cuenta (salvo que no haya otro). */
        private const val STARTED_LATE = 10

        private const val WORTH_SEEING = 1_000L

        /** Lo que se gastaba al mes antes de [month]. [expenses] tiene que incluir los [MONTHS] meses anteriores; lo demás se ignora. */
        fun before(month: YearMonth, expenses: List<Expense>): Usual {
            val from = month.minusMonths(MONTHS.toLong())
            val byMonth = expenses.filter { !it.isIncome }.groupBy { monthOf(it.timestamp) }.filterKeys { it >= from && it < month }
            // Solo los meses con algún gasto: quien lleva dos con la app no gasta «un tercio» de lo que gastó en ellos
            var months = byMonth.keys.sortedDescending()
            if (months.size > 1) {
                val first = months.last()
                if (first.dayIndex(dateOf(byMonth.getValue(first).minOf { it.timestamp })) > STARTED_LATE) months = months.dropLast(1)
            }
            val spending = months.flatMap { byMonth.getValue(it) }
            fun average(list: List<Expense>) = if (months.isEmpty()) 0L else list.sumOf { it.amountCents } / months.size
            val variable = spending.filter { it.source != ExpenseSource.RECURRING }
            return Usual(
                months,
                spending.groupBy { it.categoryId }.mapValues { average(it.value) }, average(spending),
                variable.groupBy { it.categoryId }.mapValues { average(it.value) }, average(variable),
            )
        }
    }
}

/** Una categoría en un mes frente a lo que sueles gastar en ella. */
data class CategoryComparison(
    val categoryId: Long?,
    val currentCents: Long,
    /** Lo que se habrá gastado al acabar el mes (igual que [currentCents] en uno ya cerrado). */
    val projectedCents: Long,
    val usualCents: Long,
) {
    /** Lo que se gasta de más (> 0) o de menos (< 0). */
    val deltaCents: Long get() = projectedCents - usualCents

    /** Si se nota: al menos 20 € y un 30 % de diferencia. Por debajo es el vaivén de cualquier mes. */
    val notable: Boolean get() = abs(deltaCents) >= 2_000 && abs(deltaCents) * 100 >= usualCents * 30

    /** «170 € más de lo normal», «45 € menos de lo normal» o «lo normal». */
    fun label(): String = when {
        !notable -> tr("lo normal", "about as usual")
        deltaCents > 0 -> tr("${roundMoney(deltaCents)} más de lo normal", "${roundMoney(deltaCents)} more than usual")
        else -> tr("${roundMoney(-deltaCents)} menos de lo normal", "${roundMoney(-deltaCents)} less than usual")
    }
}
