package com.midinero.control.ui

import android.content.ComponentName
import android.provider.Settings
import com.midinero.control.data.Detection
import com.midinero.control.data.Expense
import com.midinero.control.data.ExpenseSource
import com.midinero.control.domain.DetectionStop
import com.midinero.control.service.PaymentNotificationListener
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DetectionStopFlowTest : FlowTest() {
    private fun permission(on: Boolean) = Settings.Secure.putString(
        app.contentResolver, "enabled_notification_listeners", if (on) ComponentName(app, PaymentNotificationListener::class.java).flattenToString() else "",
    )

    private fun pay(daysAgo: Int) = runBlocking {
        repo.addExpense(Expense(amountCents = 500 + daysAgo * 1L, merchant = "Bar $daysAgo", timestamp = System.currentTimeMillis() - daysAgo * DetectionStop.DAY, source = ExpenseSource.GOOGLE_PAY))
    }

    @Test
    fun enInicioSeDiceQueNoLleganPagosYSePuedeDarPorBueno() {
        permission(true)
        (8..20).forEach(::pay)
        see("¿Sigues pagando con el móvil?")
        tap("Está bien")
        gone("¿Sigues pagando con el móvil?")
        assertNull("Del mismo parón no se vuelve a decir", runBlocking { repo.detectionStop() }?.takeIf { it.key != Detection.dismissed(app) })
        // Otro gasto detectado y todo sigue bien
        pay(0)
        assertNull(runBlocking { repo.detectionStop() })
    }

    @Test
    fun siSePierdeElPermisoSeOfreceVolverADarlo() {
        permission(true)
        runBlocking { repo.detectionStop() }
        permission(false)
        pay(1)
        see("La detección de pagos está apagada")
        // Y no a la vez que la invitación a activarla por primera vez
        assertNull(if (shows("Activa la detección de Google Pay")) "las dos tarjetas" else null)
        tap("Volver a activar")
    }
}
