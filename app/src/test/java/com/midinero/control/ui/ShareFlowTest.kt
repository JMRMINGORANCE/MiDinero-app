package com.midinero.control.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.printToString
import androidx.compose.ui.text.AnnotatedString
import androidx.test.platform.app.InstrumentationRegistry
import com.midinero.control.MiDineroApp
import com.midinero.control.TestApp
import com.midinero.control.data.Profiles
import com.midinero.control.domain.formatCents
import com.midinero.control.service.AppNotifications
import com.midinero.control.share.FakeShareServer
import com.midinero.control.share.Partner
import com.midinero.control.share.ShareApi
import com.midinero.control.share.ShareSync
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Compartir un perfil tocando la pantalla, contra un servidor de mentira y con el móvil de Ana al otro lado. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = TestApp::class, qualifiers = "w411dp-h1600dp")
class ShareFlowTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private val server = FakeShareServer()
    private val app get() = compose.activity.application as MiDineroApp
    private val ana by lazy { Partner(app) }

    @Before
    fun setUp() {
        ShareApi.base = server.url
        see(hasText("Bienvenido a MiDinero"))
        compose.onNodeWithText("Saltar").performClick()
        see(hasText("Gasto por categoría"))
    }

    @After
    fun tearDown() { server.close(); ShareApi.base = "" }

    private fun see(matcher: SemanticsMatcher, timeoutMs: Long = 8_000) {
        try {
            compose.waitUntilAtLeastOneExists(matcher, timeoutMs)
        } catch (e: androidx.compose.ui.test.ComposeTimeoutException) {
            throw AssertionError("No aparece ${matcher.description}. Pantalla:\n" + compose.onAllNodes(isRoot()).printToString(maxDepth = 30), e)
        }
    }

    private fun open(route: String) {
        compose.runOnUiThread {
            InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(compose.activity, Intent(compose.activity.intent).putExtra(AppNotifications.EXTRA_OPEN, route))
        }
        compose.waitForIdle()
    }

    /** Pulsa lo que tenga ese texto; con [part], basta con que lo contenga, y con [last] es lo último que lo tenga (lo de la hoja abierta). */
    private fun tap(label: String, part: Boolean = false, last: Boolean = false) {
        val matcher = hasText(label, substring = part) and hasClickAction()
        if (compose.onAllNodes(matcher).fetchSemanticsNodes().isEmpty()) {
            val lists = compose.onAllNodes(hasScrollToNodeAction())
            lists.fetchSemanticsNodes().indices.any { runCatching { lists[it].performScrollToNode(matcher) }.isSuccess }
        }
        see(matcher)
        compose.onAllNodes(matcher).let { if (last) it.onLast() else it.onFirst() }.performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
    }

    /** Sin poner el cursor en el campo: parpadeando, Robolectric no llega nunca a reposo. */
    private fun type(field: String, text: String) {
        see(hasText(field) and hasSetTextAction())
        compose.onAllNodes(hasText(field) and hasSetTextAction()).onFirst().performSemanticsAction(SemanticsActions.SetText) { it(AnnotatedString(text)) }
        compose.waitForIdle()
    }

    @Test
    fun creaUnPerfilParaLosDosYVeEntrarALaOtraPersona() {
        open("profiles")
        tap("Compartir un perfil")
        tap("Un perfil nuevo")
        tap("Crear")
        see(hasText("👫 Casa"))
        tap("Compartir este perfil")
        type("Tu nombre", "Luis")
        tap("Compartir")
        see(hasText("Falta que entre la otra persona"))
        see(hasContentDescription("Código QR para entrar en el perfil"))
        val casa = Profiles.list(app).single { it.name == "Casa" }

        // Ana entra con el código; en esta pantalla se ve sola, sin tocar nada
        runBlocking {
            ana.join(ShareSync.prefsOf(app, casa.id).shareCode!!)
            ana.add("Mercadona", 6_480, "Supermercado")
            ana.sync()
        }
        see(hasText("Ana"))
        see(hasText(formatCents(6_480)))
        see(hasText("Invitar a alguien más"))
        // Lo de casa no se ha mezclado con lo personal
        assertEquals(emptyList<String>(), runBlocking { app.repository.exportBackup() }.expenses.map { it.merchant })

        tap("Dejar de compartir")
        see(hasText("¿Dejar de compartir «Casa»?"))
        compose.onAllNodes(hasText("Dejar de compartir") and hasClickAction()).let { it[it.fetchSemanticsNodes().lastIndex] }.performSemanticsAction(SemanticsActions.OnClick)
        see(hasText("Va cifrado"))
        assertNull(ShareSync.prefsOf(app, casa.id).shareCode)
    }

    /** Las cuentas están apagadas hasta que alguien las enciende; entonces las ven los dos, y se saldan. */
    @Test
    fun lasCuentasSeEnciendenSeVenEnLosDosMovilesYSeSaldan() {
        runBlocking {
            ana.join(ShareSync.create(app, Profiles.MAIN, "Luis", "👨"))
            ana.add("Mercadona", 10_000, "Supermercado")
            ana.sync()
            ShareSync.sync(app, Profiles.MAIN)
        }
        // Sin encenderlas, la ficha solo dice quién lo apuntó
        val id = runBlocking { app.repository.exportBackup() }.expenses.single { it.merchant == "Mercadona" }.id
        open("expenses?edit=$id")
        see(hasText("Lo apuntó") and hasText("Ana"))
        assertTrue(compose.onAllNodes(hasText("Cuentas entre vosotros")).fetchSemanticsNodes().isEmpty())

        open("share/0")
        tap("Llevar las cuentas")
        tap("Todo lo compartido")
        tap("Llevar las cuentas", last = true)
        see(hasText("Le debes ${formatCents(5_000)} a Ana"))
        // Le llega a Ana sin que haga nada
        runBlocking { ShareSync.sync(app, Profiles.MAIN); ana.sync() }
        assertEquals(listOf(5_000L), runBlocking { ana.repo.books.first() }.owed.map { it.cents })

        // La compra era solo para él: se dice en su ficha y las cuentas cambian
        open("expenses?edit=$id")
        tap("Cuentas entre vosotros")
        see(hasText("Lo ha pagado Ana, para los dos"))
        tap("👨 Tú", last = true)
        see(hasText("Lo ha pagado Ana, solo para ti"))
        open("share/0")
        see(hasText("Le debes ${formatCents(10_000)} a Ana"))

        tap("Saldar")
        see(hasText("Le has pagado a Ana"))
        tap("Saldar", last = true)
        see(hasText("Estáis en paz"))
        runBlocking { ShareSync.sync(app, Profiles.MAIN); ana.sync() }
        assertEquals(emptyList<Long>(), runBlocking { ana.repo.books.first() }.owed.map { it.cents })
        // Saldar no es un gasto
        assertEquals(1, runBlocking { app.repository.exportBackup() }.expenses.size)

        // Y se apagan para los dos sin perder nada
        tap("Llevar las cuentas")
        tap("Dejar de llevarlas")
        see(hasText("Si queréis: reparte lo gastado entre vosotros", substring = true))
        runBlocking { ShareSync.sync(app, Profiles.MAIN); ana.sync() }
        assertFalse(runBlocking { ana.repo.books.first() }.rules.on)
    }

    @Test
    fun seUneConElCodigoQueLeHanEnviado() {
        val code = runBlocking { ana.create().also { ana.add("Ikea", 12_900); ana.sync() } }
        val clipboard = app.getSystemService(ClipboardManager::class.java)
        open("profiles")
        tap("Unirme al de otra persona")

        // Sin haber copiado el código se dice qué hacer
        clipboard.setPrimaryClip(ClipData.newPlainText("", "la lista de la compra"))
        tap("Pegar el código")
        see(hasText("Ahí no hay ningún código de MiDinero", substring = true))

        clipboard.setPrimaryClip(ClipData.newPlainText("", "Para llevar juntos «Casa» en MiDinero, copia este código:\n\n$code"))
        tap("Pegar el código")
        see(hasText("Código leído", substring = true))
        type("Tu nombre", "Luis")
        tap("Unirme")
        see(hasText("¿Abrir «Casa»?"))
        val casa = Profiles.list(app).single { it.name == "Casa" }
        assertEquals("👫", casa.emoji)
        runBlocking { ana.sync() }
        assertEquals(listOf("Ana", "Luis"), runBlocking { ana.shared.people() }.map { it.name }.sorted())

        // Queda en la lista y su pantalla dice quién está y ofrece abrirlo
        tap("Ahora no")
        tap("Quién está, invitar o dejar de compartir")
        see(hasText("Luis (tú)"))
        see(hasText(formatCents(12_900)))
        see(hasText("Abrir «Casa»"))
    }

    @Test
    fun sinConexionSeDiceYNoSeQuedaNadaAMedias() {
        server.close()
        open("share/0")
        tap("Compartir este perfil")
        type("Tu nombre", "Luis")
        tap("Compartir")
        see(hasText("No hay conexión", substring = true))
        assertTrue(ShareSync.sharedProfiles(app).isEmpty())
    }

    @Test
    fun siNoHayServidorConfiguradoNoSeOfreceCompartir() {
        ShareApi.base = ""
        open("profiles")
        see(hasContentDescription("Nuevo perfil"))
        assertTrue(compose.onAllNodes(hasText("Compartir un perfil")).fetchSemanticsNodes().isEmpty())
    }
}
