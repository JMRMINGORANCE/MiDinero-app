package com.midinero.control.domain

import com.midinero.control.domain.DetectionStop.Companion.DAY
import com.midinero.control.domain.DetectionTrouble.NO_PAYMENTS
import com.midinero.control.domain.DetectionTrouble.NO_PERMISSION
import com.midinero.control.domain.DetectionTrouble.SILENT
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DetectionWatchTest {
    private val now = 1_800_000_000_000L
    private val hour = 3_600_000L

    private fun check(
        payments: List<Double> = emptyList(), permission: Boolean = true, wasOn: Boolean = true, silentHours: Long? = 0, uptimeHours: Long = 500,
    ) = DetectionWatch.check(now, permission, wasOn, silentHours?.let { now - it * hour } ?: 0, uptimeHours * hour, payments.map { now - (it * DAY).toLong() })

    /** Un pago cada [every] días hasta hace [last]. */
    private fun payments(every: Double, last: Double, count: Int = 20) = List(count) { last + it * every }

    @Test
    fun siHayPagosDeSobraNoDiceNada() {
        assertNull(check(payments(every = 1.0, last = 0.5)))
        assertNull(check(payments(every = 1.0, last = 3.5)))
    }

    @Test
    fun avisaCuandoPasaMasDeLoNormalEnEsaPersona() {
        val daily = check(payments(every = 1.0, last = 5.0))!!
        assertEquals(NO_PAYMENTS, daily.kind)
        assertEquals(1 to 5, daily.usualDays to daily.days(now))
        // Quien paga una vez por semana no tiene por qué alarmarse a los 9 días
        assertNull(check(payments(every = 6.0, last = 8.5, count = 12)))
        assertEquals(NO_PAYMENTS, check(payments(every = 6.0, last = 10.0, count = 12))!!.kind)
        // Unas vacaciones sin pagar cuentan como hueco normal
        assertNull(check(payments(every = 1.0, last = 7.0) + payments(every = 1.0, last = 35.0)))
    }

    @Test
    fun conPocosPagosNoSabeQueEsLoNormal() {
        assertNull(check(payments(every = 1.0, last = 20.0, count = 9)))
        // Y los de hace meses no cuentan
        assertNull(check(payments(every = 1.0, last = 85.0)))
    }

    @Test
    fun sinNingunAvisoEnDiaYMedioElLectorEstaParado() {
        assertNull(check(silentHours = 30))
        assertEquals(SILENT, check(silentHours = 40)!!.kind)
        assertNull("El móvil ha estado apagado", check(silentHours = 60, uptimeHours = 2))
        assertNull("Aún no se sabe: acaba de instalarse", check(silentHours = null))
    }

    @Test
    fun sinPermisoSoloAvisaSiAntesLoTenia() {
        assertEquals(NO_PERMISSION, check(permission = false)!!.kind)
        assertNull(check(permission = false, wasOn = false))
    }

    /** Cada parón se dice una vez: el mismo no cambia de clave y el siguiente sí. */
    @Test
    fun cadaParonTieneSuClave() {
        val list = payments(every = 1.0, last = 5.0)
        val first = check(list)!!
        assertEquals(first.key, DetectionWatch.check(now + DAY, true, true, now + DAY, 500 * hour, list.map { now - (it * DAY).toLong() })!!.key)
        assertNotEquals(first.key, check(payments(every = 1.0, last = 6.0))!!.key)
        assertTrue("5 días" in first.explanation(now) && "más de 1 sin pagar" in first.explanation(now))
    }
}
