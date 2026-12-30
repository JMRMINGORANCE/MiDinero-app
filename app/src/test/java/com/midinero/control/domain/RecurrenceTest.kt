package com.midinero.control.domain

import com.midinero.control.data.Frequency
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class RecurrenceTest {

    @Test
    fun `mensual respeta el dia 31 en meses cortos`() {
        val jan31 = LocalDate.of(2025, 1, 31)
        val feb = Recurrence.next(jan31, Frequency.MONTHLY, 31)
        assertEquals(LocalDate.of(2025, 2, 28), feb)
        assertEquals(LocalDate.of(2025, 3, 31), Recurrence.next(feb, Frequency.MONTHLY, 31))
    }

    @Test
    fun `anual en bisiesto`() {
        val d = LocalDate.of(2024, 2, 29)
        assertEquals(LocalDate.of(2025, 2, 28), Recurrence.next(d, Frequency.YEARLY, 29))
    }

    @Test
    fun `primer cargo desde hoy al reactivar`() {
        val start = LocalDate.of(2025, 1, 5)
        val today = LocalDate.of(2025, 4, 10)
        assertEquals(LocalDate.of(2025, 5, 5), Recurrence.firstOnOrAfter(start, today, Frequency.MONTHLY, 5))
        assertEquals(LocalDate.of(2025, 4, 10), Recurrence.firstOnOrAfter(LocalDate.of(2025, 3, 10), today, Frequency.MONTHLY, 10))
    }

    @Test
    fun `semanal y trimestral`() {
        val d = LocalDate.of(2025, 1, 30)
        assertEquals(LocalDate.of(2025, 2, 6), Recurrence.next(d, Frequency.WEEKLY, 30))
        assertEquals(LocalDate.of(2025, 4, 30), Recurrence.next(d, Frequency.QUARTERLY, 30))
        assertEquals(LocalDate.of(2025, 5, 31), Recurrence.next(LocalDate.of(2025, 2, 28), Frequency.QUARTERLY, 31))
    }

    @Test
    fun `equivalente mensual y anual`() {
        assertEquals(1000L * 52 / 12, Recurrence.monthlyEquivalentCents(1000, Frequency.WEEKLY))
        assertEquals(1000L, Recurrence.monthlyEquivalentCents(3000, Frequency.QUARTERLY))
        assertEquals(100L, Recurrence.monthlyEquivalentCents(1200, Frequency.YEARLY))
    }

    @Test
    fun loQueQueda() {
        assertEquals(listOf("quedan 5 pagos", "queda 1 pago", "último pago"), listOf(5, 1, 0).map { Recurrence.leftLabel(it) })
        assertEquals(listOf("quedan 5 cobros", "queda 1 cobro", "último cobro"), listOf(5, 1, 0).map { Recurrence.leftLabel(it, isIncome = true) })
        assertEquals(
            listOf("Después de este quedan 5 pagos.", "Después de este queda 1 pago.", "Es el último pago."),
            listOf(5, 1, 0).map { Recurrence.leftSentence(it) },
        )
    }

    @Test
    fun cargosHastaUnaFechaDeFin() {
        val first = LocalDate.of(2026, 12, 7)
        // Del 7 de diciembre al 7 de marzo: diciembre, enero, febrero y marzo
        assertEquals(4, Recurrence.chargesUntil(first, LocalDate.of(2027, 3, 7), Frequency.MONTHLY, 7))
        // Si acaba el 6 de marzo, el de marzo ya no entra
        assertEquals(3, Recurrence.chargesUntil(first, LocalDate.of(2027, 3, 6), Frequency.MONTHLY, 7))
        assertEquals(1, Recurrence.chargesUntil(first, first, Frequency.MONTHLY, 7))
        assertEquals(0, Recurrence.chargesUntil(first, first.minusDays(1), Frequency.MONTHLY, 7))
        // Día 31 en meses cortos
        assertEquals(3, Recurrence.chargesUntil(LocalDate.of(2027, 1, 31), LocalDate.of(2027, 3, 31), Frequency.MONTHLY, 31))
        assertEquals(LocalDate.of(2027, 3, 7), Recurrence.lastCharge(first, 4, Frequency.MONTHLY, 7))
        assertEquals(LocalDate.of(2027, 2, 28), Recurrence.lastCharge(LocalDate.of(2027, 1, 31), 2, Frequency.MONTHLY, 31))
        // Semanal lunes y jueves del lunes 7 al domingo 13 de diciembre: 2 cargos
        val weekdays = Recurrence.bit(java.time.DayOfWeek.MONDAY) or Recurrence.bit(java.time.DayOfWeek.THURSDAY)
        assertEquals(2, Recurrence.chargesUntil(first, LocalDate.of(2026, 12, 13), Frequency.WEEKLY, 7, weekdays))
        assertEquals(LocalDate.of(2026, 12, 10), Recurrence.lastCharge(first, 2, Frequency.WEEKLY, 7, weekdays))
        // Trimestral y anual
        assertEquals(2, Recurrence.chargesUntil(first, LocalDate.of(2027, 3, 7), Frequency.QUARTERLY, 7))
        assertEquals(2, Recurrence.chargesUntil(first, LocalDate.of(2027, 12, 7), Frequency.YEARLY, 7))
    }
}
