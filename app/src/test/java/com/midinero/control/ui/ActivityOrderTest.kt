package com.midinero.control.ui

import com.midinero.control.data.Expense
import com.midinero.control.domain.formatCents
import com.midinero.control.ui.screens.ActivitySort
import com.midinero.control.ui.screens.signedTotals
import com.midinero.control.ui.screens.sortActivity
import org.junit.Assert.assertEquals
import org.junit.Test

class ActivityOrderTest {
    private fun e(id: Long, at: Long, cents: Long = 1_000, of: Long? = null, income: Boolean = false) =
        Expense(id = id, amountCents = cents, merchant = "x", timestamp = at, refundOf = of, isIncome = income)

    /** La cena y, debajo, lo que devolvió cada uno; no al revés. */
    @Test
    fun loDevueltoVaDetrasDeSuGasto() {
        val list = listOf(e(9, 50, -100, of = 3), e(5, 50), e(8, 50, -100, of = 3), e(3, 50), e(6, 70), e(1, 20))
        assertEquals(listOf(6L, 5L, 3L, 8L, 9L, 1L), sortActivity(list, ActivitySort.NEWEST).map { it.id })
        assertEquals(listOf(1L, 3L, 8L, 9L, 5L, 6L), sortActivity(list, ActivitySort.OLDEST).map { it.id })
    }

    @Test
    fun elTotalDeUnDiaEnQueSoloTeDevuelvenAlgo() {
        assertEquals("+" + formatCents(3_000), signedTotals(listOf(e(1, 1, -3_000))))
        assertEquals("-" + formatCents(7_000), signedTotals(listOf(e(1, 1, 10_000), e(2, 1, -3_000, of = 1))))
        assertEquals("-" + formatCents(0), signedTotals(emptyList()))
        assertEquals("+" + formatCents(500), signedTotals(listOf(e(1, 1, 500, income = true))))
    }
}
