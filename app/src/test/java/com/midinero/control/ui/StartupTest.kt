package com.midinero.control.ui

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.midinero.control.TestApp
import com.midinero.control.data.Expense
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Abrir la app cuando ya se usa: mira lo que se ve fotograma a fotograma mientras se leen los datos. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = TestApp::class, qualifiers = "w411dp-h1600dp")
class StartupTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private fun sees(text: String) = compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()

    /** Con gastos guardados no se ve, ni un fotograma, la tarjeta de quien empieza de cero ni el mes sin gastos. */
    @Test
    fun conGastosNuncaPareceVacia() {
        val app = ApplicationProvider.getApplicationContext<TestApp>()
        app.prefs.onboardingDone = true
        runBlocking { app.repository.addExpense(Expense(amountCents = 1_250, merchant = "Café", timestamp = System.currentTimeMillis())) }
        compose.mainClock.autoAdvance = false
        ActivityScenario.launch(MainActivity::class.java).use {
            var frames = 0
            while (true) {
                assertFalse("Sale «Empieza aquí» en el fotograma $frames", sees("Empieza aquí"))
                assertFalse("Sale el mes sin gastos en el fotograma $frames", sees("Con tu primer gasto"))
                if (sees("12,50")) break
                check(frames++ < 3_000) { "No llegan los datos" }
                compose.mainClock.advanceTimeByFrame()
            }
        }
    }

    /** Y sin gastos, la tarjeta sí sale. */
    @Test
    fun sinGastosInvitaAEmpezar() {
        ApplicationProvider.getApplicationContext<TestApp>().prefs.onboardingDone = true
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitUntil(5_000) { sees("Empieza aquí") }
        }
    }
}
