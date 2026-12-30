package com.midinero.control.ui

import android.content.Intent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.printToString
import androidx.compose.ui.text.AnnotatedString
import androidx.test.platform.app.InstrumentationRegistry
import com.midinero.control.MiDineroApp
import com.midinero.control.TestApp
import com.midinero.control.service.AppNotifications
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.robolectric.annotation.Config

/** Base de los tests que usan la app tocando la pantalla: entra sin datos y tiene a mano lo de siempre (esperar, pulsar, escribir). */
@OptIn(ExperimentalTestApi::class)
@Config(sdk = [34], application = TestApp::class, qualifiers = "w411dp-h1600dp")
abstract class FlowTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    protected val app get() = compose.activity.application as MiDineroApp
    protected val repo get() = app.repository

    @Before
    fun entrar() {
        see(hasText("Saltar"))
        compose.onNodeWithText("Saltar").performClick()
        see(hasText("Gasto por categoría"))
    }

    /** Espera a que se vea; si no, el error lleva lo que había en pantalla. */
    protected fun see(matcher: SemanticsMatcher, timeoutMs: Long = 8_000) {
        try {
            compose.waitUntilAtLeastOneExists(matcher, timeoutMs)
        } catch (e: androidx.compose.ui.test.ComposeTimeoutException) {
            throw AssertionError("No aparece ${matcher.description}. Pantalla:\n" + compose.onAllNodes(isRoot()).printToString(maxDepth = 30), e)
        }
    }

    protected fun see(text: String, part: Boolean = false) = see(hasText(text, substring = part))
    protected fun gone(text: String) = compose.waitUntilDoesNotExist(hasText(text), 8_000)
    protected fun shows(text: String, part: Boolean = false) = compose.onAllNodes(hasText(text, substring = part)).fetchSemanticsNodes().isNotEmpty()

    /** Baja (o sube) la lista hasta que se vea. */
    protected fun find(matcher: SemanticsMatcher) {
        runCatching { compose.waitUntilAtLeastOneExists(matcher, 1_000) }.onFailure {
            val lists = compose.onAllNodes(hasScrollToNodeAction())
            lists.fetchSemanticsNodes().indices.any { runCatching { lists[it].performScrollToNode(matcher) }.isSuccess }
        }
        see(matcher)
    }

    /** Pulsa lo que tenga ese texto, bajando hasta ello si hace falta. Con una hoja abierta, lo último que lo tenga es lo de la hoja. */
    protected fun tap(label: String, part: Boolean = false, last: Boolean = true) {
        val matcher = hasText(label, substring = part) and hasClickAction()
        find(matcher)
        compose.onAllNodes(matcher).let { if (last) it.onLast() else it.onFirst() }.performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
    }

    /** Sin poner el cursor en el campo: parpadeando, Robolectric no llega nunca a reposo. */
    protected fun type(field: String, text: String) {
        see(hasText(field) and hasSetTextAction())
        compose.onAllNodes(hasText(field) and hasSetTextAction()).onFirst().performSemanticsAction(SemanticsActions.SetText) { it(AnnotatedString(text)) }
        compose.waitForIdle()
    }

    /** Como al tocar un aviso con la app ya abierta. */
    protected fun open(route: String) {
        compose.runOnUiThread {
            InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(compose.activity, Intent(compose.activity.intent).putExtra(AppNotifications.EXTRA_OPEN, route))
        }
        compose.waitForIdle()
    }

    protected fun waitFor(what: String, condition: suspend () -> Boolean) = compose.waitUntil(what, 8_000) { runBlocking { condition() } }
}
