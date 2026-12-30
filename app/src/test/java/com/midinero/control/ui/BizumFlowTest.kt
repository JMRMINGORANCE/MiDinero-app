package com.midinero.control.ui

import android.content.Intent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.printToString
import androidx.compose.ui.text.AnnotatedString
import androidx.test.platform.app.InstrumentationRegistry
import com.midinero.control.MiDineroApp
import com.midinero.control.TestApp
import com.midinero.control.data.DefaultCategories
import com.midinero.control.data.Expense
import com.midinero.control.domain.PendingBizum
import com.midinero.control.domain.formatCents
import com.midinero.control.domain.shortMoney
import com.midinero.control.service.AppNotifications
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** De un Bizum recibido (o de un ingreso, o del propio gasto) a que el gasto cuente solo lo que te ha costado. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = TestApp::class, qualifiers = "w411dp-h1600dp")
class BizumFlowTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private val app get() = compose.activity.application as MiDineroApp
    private val repo get() = app.repository
    private lateinit var dinner: Expense

    @Before
    fun entrar() {
        compose.onNodeWithText("Saltar").performClick()
        see(hasText("Gasto por categoría"))
        dinner = runBlocking {
            Expense(amountCents = 10_000, merchant = "Pizzería Roma", categoryId = repo.categoryIdByName(DefaultCategories.RESTAURANTES), timestamp = System.currentTimeMillis() - 3_600_000)
                .let { it.copy(id = repo.addExpense(it)) }
        }
    }

    private fun see(matcher: SemanticsMatcher) {
        try {
            compose.waitUntilAtLeastOneExists(matcher, 8_000)
        } catch (e: androidx.compose.ui.test.ComposeTimeoutException) {
            throw AssertionError("No aparece ${matcher.description}. Pantalla:\n" + compose.onAllNodes(isRoot()).printToString(maxDepth = 30), e)
        }
    }

    /** Pulsa lo último que tenga ese texto: con una hoja abierta, lo de la hoja. */
    private fun tap(text: String) {
        val matcher = hasText(text) and hasClickAction()
        see(matcher)
        compose.onAllNodes(matcher).onLast().performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
    }

    /** Como al tocar un aviso con la app ya abierta. */
    private fun open(route: String) {
        compose.runOnUiThread {
            InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(compose.activity, Intent(compose.activity.intent).putExtra(AppNotifications.EXTRA_OPEN, route))
        }
        compose.waitForIdle()
    }

    private fun waitFor(what: String, condition: suspend () -> Boolean) = compose.waitUntil(what, 8_000) { runBlocking { condition() } }
    private suspend fun cost() = dinner.amountCents - (repo.refunded.first()[dinner.id] ?: 0)

    @Test
    fun desdeInicioSeRestaDelGastoYSePuedeDeshacer() {
        runBlocking { repo.addReceivedBizum(PendingBizum("b1", 2_500, "Ana", "Cena", System.currentTimeMillis())) }
        tap("Bizum de Ana")
        see(hasText("¿De qué gasto es?"))
        tap("Pizzería Roma")
        waitFor("restado") { cost() == 7_500L }
        see(hasText("Pizzería Roma: te ha costado ${formatCents(7_500)}"))
        assertEquals(emptyList<PendingBizum>(), app.prefs.pendingBizums)
        tap("Deshacer")
        waitFor("deshecho") { cost() == 10_000L && app.prefs.pendingBizums.size == 1 }
        see(hasText("Bizum de Ana") and hasClickAction())
    }

    @Test
    fun elAvisoAbreSuHojaYSePuedeApuntarComoIngreso() {
        runBlocking { repo.addReceivedBizum(PendingBizum("b1", 2_500, "Ana", "", System.currentTimeMillis())) }
        open(AppNotifications.OPEN_BIZUM + "b1")
        see(hasText("¿No es de ningún gasto?"))
        tap("Apuntarlo como ingreso")
        waitFor("ingreso") { repo.exportBackup().expenses.any { it.isIncome && it.merchant == "Bizum de Ana" } }
        // Un aviso ya resuelto no abre nada
        open(AppNotifications.OPEN_BIZUM + "b1")
        compose.onNodeWithText("¿No es de ningún gasto?").assertDoesNotExist()
    }

    @Test
    fun desdeElGastoSeApuntaLoQueTeDevuelven() {
        open("expenses?edit=${dinner.id}")
        tap("Me han devuelto")
        tap("A medias: ${shortMoney(5_000)}")
        tap("Apuntar")
        waitFor("devuelto") { cost() == 5_000L }
        // La ficha sigue abierta y lo enseña
        see(hasText("Te ha costado"))
        see(hasText("Devuelto"))
    }

    @Test
    fun unIngresoSePuedeRestarDeSuGasto() {
        val income = runBlocking { Expense(amountCents = 3_000, merchant = "BIZUM DE LUIS PEREZ", timestamp = System.currentTimeMillis(), isIncome = true).let { it.copy(id = repo.addExpense(it)) } }
        open("expenses?edit=${income.id}")
        tap("Restar de un gasto")
        see(hasText("¿De qué gasto es?"))
        tap("Pizzería Roma")
        waitFor("restado") { cost() == 7_000L }
        assertTrue(runBlocking { repo.exportBackup().expenses.none { it.isIncome } })
    }

    /** La ficha de un movimiento: su categoría se cambia sin abrir el formulario, y el resto, en «Editar», del que se vuelve a ella. */
    @Test
    fun laFichaCambiaLaCategoriaYLlevaAlEditor() {
        val ocio = runBlocking { repo.categoryIdByName(DefaultCategories.OCIO) }
        open("expenses?edit=${dinner.id}")
        see(hasText("Categoría") and hasText(DefaultCategories.RESTAURANTES) and hasClickAction())
        assertTrue("La ficha no es el formulario", compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isEmpty())
        tap("Categoría")
        see(hasText("Usar siempre esta categoría para «Pizzería Roma»"))
        tap(DefaultCategories.OCIO)
        waitFor("categoría") { repo.expenseById(dinner.id)?.categoryId == ocio }
        see(hasText("Categoría") and hasText(DefaultCategories.OCIO) and hasClickAction())

        tap("Editar")
        see(hasText("Editar gasto"))
        val note = hasSetTextAction() and hasText("Nota (opcional)")
        see(note)
        compose.onAllNodes(note).onLast().performSemanticsAction(SemanticsActions.SetText) { it(AnnotatedString("Cumple de Ana")) }
        tap("Guardar")
        compose.waitUntilDoesNotExist(hasText("Editar gasto"), 8_000)
        see(hasText("Nota") and hasText("Cumple de Ana"))
    }

    @Test
    fun desdeLaFichaSeBorraYSePuedeDeshacer() {
        open("expenses?edit=${dinner.id}")
        tap("Eliminar")
        waitFor("borrado") { repo.expenseById(dinner.id) == null }
        compose.waitUntilDoesNotExist(hasText("Editar") and hasClickAction(), 8_000)
        tap("Deshacer")
        waitFor("deshecho") { repo.expenseById(dinner.id)?.amountCents == 10_000L }
    }

    /** Con Actividad ya abierta, tocar el aviso de un pago tiene que abrir ese gasto. */
    @Test
    fun elAvisoDeUnPagoAbreSuGastoAunqueActividadYaEsteAbierta() {
        open("expenses")
        see(hasText("Pizzería Roma"))
        val sheet = hasText("Editar") and hasClickAction()
        repeat(2) {
            open("expenses?edit=${dinner.id}")
            see(sheet)
            compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
            compose.waitUntilDoesNotExist(sheet, 8_000)
        }
        // Lo mismo con el «+» del widget
        open("expenses?add=true")
        see(hasText("¿Dónde o en qué?"))
    }
}
