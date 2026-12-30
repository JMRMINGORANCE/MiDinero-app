package com.midinero.control.ui

import com.midinero.control.data.Expense
import com.midinero.control.data.SavingsGoal
import com.midinero.control.domain.currentPeriod
import com.midinero.control.domain.formatCents
import com.midinero.control.domain.longName
import com.midinero.control.domain.roundMoney
import com.midinero.control.domain.startMillis
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ClosingFlowTest : FlowTest() {
    private val month = currentPeriod().minusMonths(1)
    private val day = month.startMillis() + 9 * 3_600_000

    /** Lo que sobró se pasa a una meta con un toque, se puede deshacer y cuenta en su mes y no en este. */
    @Test
    fun loQueSobraSePasaAUnaMetaConUnToque() {
        runBlocking {
            repo.addExpense(Expense(amountCents = 150_000, merchant = "Nómina", timestamp = day, isIncome = true))
            repo.addExpense(Expense(amountCents = 110_000, merchant = "Alquiler", timestamp = day))
            repo.saveGoal(SavingsGoal(name = "Viaje", emoji = "✈️", targetCents = 200_000))
        }
        open("closing/$month")
        see("Cierre de ${month.longName()}")
        see("Te han sobrado ${formatCents(40_000)}.")
        assertEquals("Verlo cuenta como visto", month, app.prefs.closingSeen)

        tap("Apartar ${roundMoney(40_000)}")
        waitFor("apartado") { repo.contributions.first().sumOf { it.amountCents } == 40_000L }
        see("Has apartado todo lo que te sobró.")
        assertFalse(shows("¿Para qué meta lo apartas?"))
        // Es dinero del mes cerrado: en el de ahora no se descuenta
        assertEquals(0L, runBlocking { repo.closing(currentPeriod()).first() }.savedCents)

        tap("Deshacer")
        waitFor("deshecho") { repo.contributions.first().isEmpty() }
        see("Te han sobrado ${formatCents(40_000)}.")
    }

    @Test
    fun sinIngresosNiPresupuestoDiceQueHaceFalta() {
        runBlocking { repo.addExpense(Expense(amountCents = 1_000, merchant = "Café", timestamp = day)) }
        open("closing/$month")
        see("Para saber cuánto te sobra", part = true)
        tap("Poner un presupuesto")
        see("Presupuesto total del mes")
    }
}
