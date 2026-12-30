package com.midinero.control.domain

import com.midinero.control.data.Category
import com.midinero.control.data.Expense
import com.midinero.control.data.GoalContribution
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MonthClosingTest {
    private val nov = YearMonth.of(2026, 11)
    private val food = Category(1, "Comida", "🍎", "#00AA00", monthlyLimitCents = 20_000)
    private val fun_ = Category(2, "Ocio", "🎉", "#0000AA", monthlyLimitCents = 10_000)

    @After
    fun tearDown() { Period.startDay = 1 }

    private fun at(month: Int, day: Int) = LocalDate.of(2026, month, day).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
    private fun exp(month: Int, day: Int, cents: Long, cat: Long? = 1, income: Boolean = false) =
        Expense(amountCents = cents, merchant = "X", categoryId = cat, isIncome = income, timestamp = at(month, day))

    private fun closing(expenses: List<Expense>, saved: List<GoalContribution> = emptyList(), budget: Long = 0, rollover: Boolean = false) =
        MonthClosing.of(nov, expenses, listOf(food, fun_), saved, budget, rollover)

    @Test
    fun loQueSobraSaleDeLosIngresosYDescuentaLoYaApartado() {
        val list = listOf(exp(11, 1, 185_000, cat = null, income = true), exp(11, 4, 30_000), exp(12, 1, 99_999))
        assertEquals(155_000L, closing(list).leftCents)
        val saved = listOf(GoalContribution(goalId = 1, amountCents = 50_000, timestamp = at(11, 10)), GoalContribution(goalId = 1, amountCents = 7_000, timestamp = at(12, 2)))
        assertEquals(105_000L, closing(list, saved).leftCents)
        // Al apartar el resto con la fecha del último día, el mes queda cerrado
        val rest = GoalContribution(goalId = 1, amountCents = 105_000, timestamp = nov.endMillis() - 60_000)
        assertEquals("Has apartado todo lo que te sobró.", closing(list, saved + rest).leftLine())
    }

    @Test
    fun sinIngresosSaleDelPresupuestoYSinNadaNoSeSabe() {
        val list = listOf(exp(11, 4, 30_000))
        assertEquals(20_000L, closing(list, budget = 50_000).leftCents)
        assertEquals("Te pasaste ${formatCents(5_000)} del presupuesto.", closing(list, budget = 25_000).leftLine())
        assertNull(closing(list).leftCents)
        assertEquals("Salieron ${formatCents(20_000)} más de los que entraron.", closing(list + exp(11, 1, 10_000, income = true)).leftLine())
    }

    @Test
    fun comparaConLoNormalYDiceQueLimitesSePasaron() {
        val list = (8..10).flatMap { listOf(exp(it, 5, 20_000), exp(it, 6, 5_000, cat = 2)) } + listOf(exp(11, 5, 31_000), exp(11, 6, 5_500, cat = 2))
        val c = closing(list)
        assertEquals("Gastaste ${formatCents(36_500)}, ${roundMoney(11_500)} más de lo normal.", c.spentLine())
        assertEquals(listOf<Long?>(1L), c.standouts.map { it.categoryId })
        assertEquals(2, c.limits)
        assertEquals(listOf(food to 11_000L), c.over)
        // Con lo que sobró el mes anterior de Ocio, y nada de Comida, los límites de noviembre eran otros
        assertEquals(listOf(food to 11_000L), closing(list, rollover = true).over)
        assertEquals(listOf(food to 1_000L), closing(list.filterNot { monthOf(it.timestamp).monthValue == 10 && it.categoryId == 1L } + exp(10, 5, 10_000), rollover = true).over)
    }

    @Test
    fun conUnSoloMesAntesAunNoSeSabeQueEsLoNormal() {
        val c = closing(listOf(exp(10, 5, 5_000), exp(11, 5, 31_000)))
        assertNull(c.vsUsual)
        assertEquals("Gastaste ${formatCents(31_000)}.", c.spentLine())
    }

    @Test
    fun avisaLosPrimerosDiasUnaVezYNuncaTarde() {
        fun due(day: Int, hour: Int, last: YearMonth? = null) = MonthClosing.due(LocalDateTime.of(2026, 12, day, hour, 0), last)
        assertNull(due(1, 7))
        assertEquals(nov, due(1, 9))
        assertEquals(nov, due(3, 23, last = YearMonth.of(2026, 10)))
        assertNull(due(1, 12, last = nov))
        assertNull(due(4, 12))
        // Si el mes empieza el día 25, noviembre acaba el 24
        Period.startDay = 25
        assertEquals(nov, MonthClosing.due(LocalDateTime.of(2026, 11, 25, 10, 0), null))
        assertNull(due(1, 9))
    }
}
