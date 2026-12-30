package com.midinero.control.ui

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import androidx.compose.ui.test.hasText
import com.midinero.control.data.Detection
import com.midinero.control.data.Expense
import com.midinero.control.data.ExpenseSource
import com.midinero.control.data.UnrecognizedNotification
import com.midinero.control.domain.PaymentApps
import com.midinero.control.domain.formatCents
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** Enseñar a leer los avisos de un banco que no está en la lista, tocando la pantalla. */
@RunWith(RobolectricTestRunner::class)
class TeachFlowTest : FlowTest() {
    private val bank = "com.banco.pueblo"
    private fun waiting(text: String, minutesAgo: Int) =
        app.prefs.addUnrecognized(UnrecognizedNotification("Banco del Pueblo", "Tu tarjeta", text, System.currentTimeMillis() - minutesAgo * 60_000L, bank))

    @Suppress("DEPRECATION")
    @Test
    fun seAnadeUnaAppQueNoEstaEnLaLista() {
        val launcher = ComponentName(bank, "$bank.Main")
        shadowOf(app.packageManager).run {
            addOrUpdateActivity(ActivityInfo().apply {
                packageName = bank; name = launcher.className; nonLocalizedLabel = "Banco del Pueblo"
                applicationInfo = ApplicationInfo().apply { packageName = bank; nonLocalizedLabel = "Banco del Pueblo" }
            })
            addIntentFilterForActivity(launcher, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
        }
        open("settings")
        tap("¿No está la tuya? Añádela")
        tap("Banco del Pueblo")
        gone("Añadir otra app")
        assertTrue(bank in app.prefs.enabledPaymentApps)
        assertEquals("Banco del Pueblo", PaymentApps.nameOf(bank))
        find(hasText("Banco del Pueblo"))
    }

    @Test
    fun seMarcaElImporteYElComercioYLosDosSeApuntan() {
        Detection.addApp(app, bank, "Banco del Pueblo")
        app.prefs.setPaymentAppEnabled(bank, true)
        waiting("Tarjeta *1234: anotados 1.045,00 EUR a favor de IKEA con fecha 3/06", minutesAgo = 90)
        waiting("Tarjeta *1234: anotados 12,50 EUR a favor de CAFÉ DEL MAR con fecha 12/05", minutesAgo = 5)
        waiting("Tu límite de 600,00 EUR sube a 900,00 EUR", minutesAgo = 1)
        open("settings")
        // El último que ha llegado es el primero de la lista: se dice que ese no es un pago
        tap("Enseñar", last = false)
        tap("No es un pago")
        tap("No enseñarlo más")
        waitFor("el del límite ya no está") { app.prefs.unrecognized.size == 2 }

        tap("Enseñar", last = false)
        see("Enséñale este aviso")
        // El importe ya viene marcado; el comercio, de la primera a la última palabra
        tap("CAFÉ")
        tap("MAR")
        see("Se apuntará así: ${formatCents(1_250)} en CAFÉ DEL MAR. Y los siguientes, solos.")
        tap("Enseñar y apuntar")
        waitFor("apuntados los dos") { repo.exportBackup().expenses.map { it.amountCents }.toSet() == setOf(1_250L, 104_500L) }
        assertEquals(emptyList<UnrecognizedNotification>(), app.prefs.unrecognized)
        see("Lo que le has enseñado")
        tap("Lo que le has enseñado")
        see("Tarjeta *1234: anotados ___ EUR a favor de ___ con fecha 12/05", part = true)
    }

    /** El aviso se entendió, pero con el comercio que no era: se le enseña desde el movimiento y queda corregido. */
    @Test
    fun unComercioMalLeidoSeCorrigeYNoSeRepite() {
        val raw = "BBVA | Compra con tu tarjeta | Importe 8,40 € Ref. OPERACIÓN TPV FRUTERÍA SOL"
        val id = runBlocking { repo.addExpense(Expense(amountCents = 840, merchant = "Compra", timestamp = System.currentTimeMillis() - 60_000, source = ExpenseSource.GOOGLE_PAY, rawText = raw)) }
        open("expenses?edit=$id")
        tap("¿Ha leído mal el comercio? Enséñale")
        see("Enséñale este aviso")
        tap("FRUTERÍA")
        tap("SOL")
        tap("Enseñar y corregir")
        waitFor("aprendido") { Detection.taught.value.size == 1 }
        val saved = { runBlocking { repo.expenseById(id) }!!.merchant }
        runCatching { waitFor("corregido") { saved() == "FRUTERÍA SOL" } }.onFailure { throw AssertionError("Se llama «${saved()}»: ${Detection.taught.value}", it) }
        assertEquals("BBVA", Detection.taught.value.single().app)
    }
}
