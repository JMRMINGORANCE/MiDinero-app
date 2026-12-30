package com.midinero.control.domain

import com.midinero.control.data.Category
import com.midinero.control.data.Expense
import com.midinero.control.data.ExpenseSource
import com.midinero.control.data.RecurringExpense
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UsualTest {
    private val sept = YearMonth.of(2025, 9)
    private val closed = LocalDate.of(2025, 10, 2)

    private fun exp(month: Int, day: Int, cents: Long, cat: Long? = 1, income: Boolean = false, fixed: Boolean = false) = Expense(
        amountCents = cents, merchant = "X", categoryId = cat, isIncome = income, source = if (fixed) ExpenseSource.RECURRING else ExpenseSource.MANUAL,
        timestamp = LocalDate.of(2025, month, day).atTime(12, 0).atZone(zone).toInstant().toEpochMilli(),
    )

    private fun compare(list: List<Expense>, today: LocalDate, charges: List<RecurringExpense> = emptyList()) =
        Usual.before(sept, list).compare(sept, list.filter { monthOf(it.timestamp) == sept && !it.isIncome }, charges, today)

    @Test
    fun soloCuentanLosMesesAnterioresConGasto() {
        val usual = Usual.before(sept, listOf(
            exp(2, 5, 99_999), // demasiado antiguo
            exp(6, 5, 9_000),
            exp(8, 5, 3_000), exp(8, 6, 1_000, cat = 2),
            exp(8, 7, 50_000, income = true),
            exp(9, 5, 99_999), // el mes que se mira
        ))
        assertEquals(listOf(YearMonth.of(2025, 8), YearMonth.of(2025, 6)), usual.months)
        assertEquals(6_000L, usual[1])
        assertEquals(500L, usual[2])
        assertEquals(0L, usual[3])
        assertEquals(6_500L, usual.totalCents)
    }

    /** Empezar con la app un día 20 deja un mes a medias, que haría parecer caro todo lo que viene después. */
    @Test
    fun elPrimerMesAMediasNoCuentaSiHayOtro() {
        assertEquals(30_000L, Usual.before(sept, listOf(exp(7, 20, 4_000), exp(8, 1, 30_000)))[1])
        assertEquals(17_000L, Usual.before(sept, listOf(exp(7, 3, 4_000), exp(8, 1, 30_000)))[1])
        assertEquals(4_000L, Usual.before(sept, listOf(exp(8, 20, 4_000)))[1])
    }

    @Test
    fun enUnMesCerradoSeComparaLoGastado() {
        val c = compare(listOf(exp(7, 5, 10_000), exp(8, 5, 20_000), exp(9, 5, 32_000), exp(8, 6, 6_000, cat = 2)), closed)
        assertEquals(listOf<Long?>(1L, 2L), c.map { it.categoryId })
        assertEquals("${roundMoney(17_000)} más de lo normal", c[0].label())
        assertEquals(17_000L, c[0].deltaCents)
        // 30 € menos en la otra: se nota
        assertEquals("${roundMoney(3_000)} menos de lo normal", c[1].label())
    }

    @Test
    fun unaDiferenciaPequenaEsLoNormal() {
        fun c(now: Long, usual: Long) = CategoryComparison(1, now, now, usual)
        assertFalse(c(11_900, 10_000).notable) // 19 €
        assertFalse(c(120_000, 100_000).notable) // 200 €, pero un 20 %
        assertTrue(c(130_000, 100_000).notable)
        assertEquals("lo normal", c(10_500, 10_000).label())
    }

    /** La compra grande de principios de mes no se multiplica por los días que quedan. */
    @Test
    fun losPrimerosDiasNoSeDisparaLaPrevision() {
        val before = (3..8).map { exp(it, 5, 15_000) }
        val c = compare(before + exp(9, 2, 12_000), LocalDate.of(2025, 9, 2)).single()
        // A 60 € al día serían 1.800 €
        assertTrue("${c.projectedCents}", c.projectedCents in 25_000..40_000)
        // Y al acabar el mes ya es lo gastado
        assertEquals(12_000L, compare(before + exp(9, 2, 12_000), LocalDate.of(2025, 9, 30)).single().projectedCents)
    }

    /** El alquiler del día 1 cuenta una vez, y el recibo que falta por llegar también. */
    @Test
    fun loFijoNoVaConElRitmo() {
        val before = (3..8).flatMap { listOf(exp(it, 1, 70_000, fixed = true), exp(it, 20, 4_000, fixed = true)) }
        val gas = RecurringExpense(name = "Gas", amountCents = 4_000, categoryId = 1, dayOfMonth = 20, nextDueEpochDay = LocalDate.of(2025, 9, 20).toEpochDay())
        val c = compare(before + exp(9, 1, 70_000, fixed = true), LocalDate.of(2025, 9, 3), listOf(gas)).single()
        assertEquals(74_000L, c.projectedCents)
        assertEquals("lo normal", c.label())
    }

    /** Todas las pantallas dicen lo mismo: Análisis, la categoría, los consejos y la previsión del mes. */
    @Test
    fun todasLasPantallasDicenLoMismo() {
        val list = (3..8).flatMap { listOf(exp(it, 4, 10_000), exp(it, 9, 7_000, cat = 2), exp(it, 15, 2_500, cat = null)) } + listOf(exp(9, 3, 30_000), exp(9, 8, 2_000, cat = 2))
        val today = LocalDate.of(2025, 9, 10)
        val stats = Stats.compute(sept, list, today)
        val analysis = stats.vsUsual.first { it.categoryId == 1L }
        val category = Insights.category(1, sept, list, today = today)
        assertEquals(analysis, category.vsUsual)
        assertEquals(analysis.usualCents, category.usualCents)
        val tip = Tips.generate(sept, list, mapOf(1L to Category(1, "Compras", "🛍️", "#000000")), emptyList(), today).first { it.categoryId == 1L }
        assertEquals("A este ritmo gastarás ${analysis.label()} en Compras", tip.text)
        assertTrue(abs(stats.projectionCents!! - stats.vsUsual.sumOf { it.projectedCents }) <= stats.vsUsual.size)
    }
}
