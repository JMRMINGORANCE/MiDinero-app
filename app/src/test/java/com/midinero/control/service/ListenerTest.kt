package com.midinero.control.service

import android.app.Notification
import android.os.Process
import android.service.notification.StatusBarNotification
import androidx.test.core.app.ApplicationProvider
import com.midinero.control.MiDineroApp
import com.midinero.control.TestApp
import com.midinero.control.data.Detection
import com.midinero.control.domain.PaymentApps
import com.midinero.control.domain.TaughtKind
import com.midinero.control.domain.TaughtNotice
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

    /** Un banco que no está en la lista: se añade, se le enseña un aviso y los siguientes se apuntan solos. */
    @Test
    fun loQueSeLeEnsenaSeApuntaSolo() {
        val mine = "com.banco.pueblo"
        Detection.addApp(app, mine, "Banco del Pueblo")
        app.prefs.setPaymentAppEnabled(mine, true)
        val text = "Tarjeta *1234: anotados 12,50 EUR a favor de CAFÉ LUNA con fecha 12/05"
        notice("Límite de tu tarjeta", text, from = mine)
        until("sin saber leerlo, a la lista") { app.prefs.unrecognized.singleOrNull()?.packageName == mine }

        val words = TaughtNotice.words("Límite de tu tarjeta", text)
        val amount = words.indexOfFirst { it.text == "12,50" }
        val merchant = words.indexOfFirst { it.text == "CAFÉ" }
        Detection.teach(app, TaughtNotice("1", mine, "Banco del Pueblo", "Límite de tu tarjeta", text, TaughtKind.EXPENSE, amount, merchant..merchant + 1))
        notice("Límite de tu tarjeta", "Tarjeta *1234: anotados 1.045,00 EUR a favor de IKEA con fecha 3/06", from = mine)
        until("el siguiente") { expenses().singleOrNull()?.let { it.amountCents == 104_500L && it.merchant.equals("Ikea", ignoreCase = true) } == true }
        // Otra app con las mismas palabras no es la que se le ha enseñado
        notice("Límite de tu tarjeta", "Tarjeta *1234: anotados 8,00 EUR a favor de ZARA con fecha 3/06")
        until("de otra app") { app.prefs.unrecognized.size == 2 }

        // Los que no son un pago dejan de salir
        Detection.teach(app, TaughtNotice("2", mine, "Banco del Pueblo", "Aviso", "Tu recibo de VODAFONE de 35,00 € se cargará el 12/05", TaughtKind.IGNORE))
        notice("Aviso", "Tu recibo de ENDESA de 60,10 € se cargará el 3/06", from = mine)
        notice("Aviso", "Operación pendiente de confirmar: 9,00 €", from = mine)
        until("solo el otro") { app.prefs.unrecognized.size == 3 }
        assertTrue(app.prefs.unrecognized.none { "ENDESA" in it.text })

        // Al quitar la app se olvida lo suyo y deja de leerse, aunque siguiera marcada en otro perfil
        Detection.removeApp(app, mine)
        assertEquals(emptyList<TaughtNotice>(), Detection.taught.value)
        notice("Límite de tu tarjeta", "Tarjeta *1234: anotados 9,00 EUR a favor de ALDI con fecha 3/06", from = mine)
        assertTrue(app.prefs.unrecognized.none { "ALDI" in it.text })
    }

    @Test
    fun borrarTodosLosDatosSeLlevaLoEnsenado() {
        Detection.addApp(app, "com.banco.pueblo", "Banco del Pueblo")
        app.prefs.setPaymentAppEnabled("com.banco.pueblo", true)
        Detection.teach(app, TaughtNotice("1", "com.banco.pueblo", "Banco del Pueblo", "", "Pago de 5,00 € en LIDL", TaughtKind.EXPENSE, 2, 5..5))
        runBlocking { app.repository.deleteAllData() }
        assertEquals(0 to 0, Detection.taught.value.size to Detection.apps.value.size)
        assertEquals(setOf(bank) + PaymentApps.defaultEnabled, app.prefs.enabledPaymentApps)
    }

    @Test
    fun unIngresoEnsenadoSeApuntaComoIngreso() {
        val text = "Abono de nómina: 1.850,00 EUR de EMPRESA SL"
        val words = TaughtNotice.words("BBVA", text)
        Detection.teach(app, TaughtNotice("1", bank, "BBVA", "BBVA", text, TaughtKind.INCOME, words.indexOfFirst { "1.850" in it.text }, words.indexOfFirst { it.text == "EMPRESA" }..words.lastIndex))
        notice("BBVA", "Abono de nómina: 1.900,00 EUR de EMPRESA SL")
        until("la nómina") { expenses().size == 1 }
        runBlocking { app.repository.exportBackup() }.let { data ->
            val salary = data.expenses.single()
            assertEquals(listOf(true, 190_000L, "EMPRESA SL"), listOf(salary.isIncome, salary.amountCents, salary.merchant))
            assertEquals("Nómina", data.categories.single { it.id == salary.categoryId }.name)
        }
    }

    @Test
    fun soloSeLeenLasAppsActivadas() {
        notice("ING", "Compra de 9,00 € en LIDL", from = "www.ingdirect.nativeframe")
        notice("BBVA", "Compra de 12,50 € en MERCADONA")
        until("la compra") { expenses().isNotEmpty() }
        assertEquals(listOf(1_250L), runBlocking { expenses() }.map { it.amountCents })
    }
}
