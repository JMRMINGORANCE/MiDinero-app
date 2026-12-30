package com.midinero.control.service

import android.app.Notification
import android.os.Process
import android.service.notification.StatusBarNotification
import androidx.test.core.app.ApplicationProvider
import com.midinero.control.MiDineroApp
import com.midinero.control.TestApp
import com.midinero.control.domain.PaymentApps
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Lo que pasa cuando llega un aviso de una app de pago, desde el servicio que los escucha. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = TestApp::class)
class ListenerTest {
    private val app = ApplicationProvider.getApplicationContext<MiDineroApp>()
    private val listener = Robolectric.setupService(PaymentNotificationListener::class.java)
    private val bank = "com.bbva.bbvacontigo"
    private var number = 0

    @Before
    fun setUp() {
        app.prefs.setPaymentAppEnabled(bank, true)
        runBlocking { app.repository.ensureDefaults() }
    }

    @Suppress("DEPRECATION")
    private fun notice(title: String, text: String, from: String = bank) {
        val at = System.currentTimeMillis() + ++number
        val n = Notification.Builder(app, "x").setContentTitle(title).setContentText(text).setWhen(at).build()
        listener.onNotificationPosted(StatusBarNotification(from, from, number, null, 10_000, 0, 0, n, Process.myUserHandle(), at))
    }

    /** Lo apuntan por detrás: se espera a que termine. */
    private fun until(what: String, condition: suspend () -> Boolean) = runBlocking {
        runCatching { withTimeout(5_000) { while (!condition()) delay(20) } }.onFailure { throw AssertionError(what, it) }
        Unit
    }

    private suspend fun expenses() = app.repository.exportBackup().expenses

    @Test
    fun unBizumRecibidoEsperaAQueDigasDeQueGastoEs() {
        notice("BBVA", "Has recibido un Bizum de 25,00 € de ANA GARCIA LOPEZ. Concepto: Cena")
        until("queda a la espera") { app.prefs.pendingBizums.size == 1 }
        app.prefs.pendingBizums.single().let { assertEquals(listOf(2_500L, "Ana Garcia", "Cena"), listOf(it.amountCents, it.from, it.concept)) }
        // La app de Bizum avisa de lo mismo sin repetir su nombre
        app.prefs.setPaymentAppEnabled(PaymentApps.BIZUM, true)
        notice("Bizum Pay", "Has recibido 25 € de Ana", from = PaymentApps.BIZUM)
        notice("BBVA", "Has recibido un Bizum de 25,00 € de LUIS PEREZ RUIZ")
        until("el de Luis, a la vez y por lo mismo") { app.prefs.pendingBizums.size == 2 }
        notice("BBVA", "Compra de 12,50 € en MERCADONA")
        until("la compra") { expenses().size == 1 }
        assertEquals("los Bizums no se apuntan solos ni se repiten", 2 to 0, app.prefs.pendingBizums.size to runBlocking { expenses() }.count { it.isIncome || it.isRefund })
        assertEquals(emptyList<Any>(), app.prefs.unrecognized)
    }

    @Test
    fun autorizarUnaCompraNoEsPagarla() {
        notice("BBVA", "Tu código es 123456 para la compra de 45,90 € en AMAZON")
        notice("BBVA", "Autoriza la compra de 45,90 € en AMAZON")
        notice("BBVA", "Autoriza la compra de 8,00 € en ZARA")
        assertEquals("el del código no se guarda", 2, app.prefs.unrecognized.size)
        notice("BBVA", "Compra de 45,90 € en AMAZON")
        until("la compra") { expenses().size == 1 && app.prefs.unrecognized.size == 1 }
        assertTrue("la que no se ha pagado sigue a la vista", "ZARA" in app.prefs.unrecognized.single().text)
    }

    @Test
    fun soloSeLeenLasAppsActivadas() {
        notice("ING", "Compra de 9,00 € en LIDL", from = "www.ingdirect.nativeframe")
        notice("BBVA", "Compra de 12,50 € en MERCADONA")
        until("la compra") { expenses().isNotEmpty() }
        assertEquals(listOf(1_250L), runBlocking { expenses() }.map { it.amountCents })
    }
}
