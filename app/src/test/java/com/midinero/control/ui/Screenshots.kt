package com.midinero.control.ui

import android.content.Intent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.platform.app.InstrumentationRegistry
import com.midinero.control.MiDineroApp
import com.midinero.control.TestApp
import com.midinero.control.data.Account
import com.midinero.control.data.CustomRule
import com.midinero.control.data.Debt
import com.midinero.control.data.DefaultCategories
import com.midinero.control.data.Expense
import com.midinero.control.data.Features
import com.midinero.control.data.Policy
import com.midinero.control.data.Profiles
import com.midinero.control.data.Vehicle
import com.midinero.control.domain.Challenge
import com.midinero.control.domain.ChallengeType
import com.midinero.control.domain.ExpenseDetails
import com.midinero.control.domain.ServiceType
import com.midinero.control.domain.TrackerKind
import com.midinero.control.service.AppNotifications
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.util.zip.CRC32
import java.util.zip.DeflaterOutputStream
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Base de las capturas de pantalla para revisar el diseño: arranca la app con datos de ejemplo, abre pantallas y las pinta.
 * Solo se ejecutan con SCREENSHOTS=1 (el CI lo activa fuera de main y sube las imágenes a la rama «screenshots»).
 */
@OptIn(ExperimentalTestApi::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = TestApp::class, qualifiers = "w393dp-h851dp-xhdpi")
abstract class Screenshots {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private val dir = File("build/screenshots").apply { mkdirs() }

    protected val app: MiDineroApp get() = compose.activity.application as MiDineroApp

    protected fun shot(name: String) {
        compose.mainClock.advanceTimeBy(2_000)
        compose.waitForIdle()
        runCatching {
            // Se pinta la ventana a mano: captureToImage espera un fotograma que Robolectric no llega a dar.
            // Se pintan todas las ventanas (la de la app y, encima, hojas y diálogos abiertos).
            val main = compose.activity.window.decorView
            val bitmap = android.graphics.Bitmap.createBitmap(main.width, main.height, android.graphics.Bitmap.Config.ARGB_8888)
            compose.runOnUiThread {
                val canvas = android.graphics.Canvas(bitmap)
                val roots = runCatching {
                    val global = Class.forName("android.view.WindowManagerGlobal")
                    val instance = global.getMethod("getInstance").invoke(null)
                    val field = global.getDeclaredField("mViews").apply { isAccessible = true }
                    @Suppress("UNCHECKED_CAST")
                    (field.get(instance) as List<android.view.View>).toList()
                }.getOrDefault(listOf(main))
                roots.filter { it.isShown && it.width > 0 }.ifEmpty { listOf(main) }.forEach { v ->
                    val location = IntArray(2)
                    v.getLocationOnScreen(location)
                    canvas.save()
                    canvas.translate(location[0].toFloat(), location[1].toFloat())
                    v.draw(canvas)
                    canvas.restore()
                }
            }
            val pixels = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            File(dir, "$name.png").writeBytes(png(bitmap.width, bitmap.height, pixels))
        }.onFailure { File(dir, "errores.txt").appendText("$name: ${it.stackTraceToString().take(3000)}\n\n") }
    }

    /** PNG mínimo (RGB de 8 bits) a partir de píxeles ARGB. */
    private fun png(width: Int, height: Int, argb: IntArray): ByteArray {
        val raw = ByteArrayOutputStream()
        DeflaterOutputStream(raw).use { z ->
            val row = ByteArray(1 + width * 3)
            for (y in 0 until height) {
                row[0] = 0
                for (x in 0 until width) {
                    val c = argb[y * width + x]
                    row[1 + x * 3] = (c shr 16).toByte()
                    row[2 + x * 3] = (c shr 8).toByte()
                    row[3 + x * 3] = c.toByte()
                }
                z.write(row)
            }
        }
        val out = ByteArrayOutputStream()
        val data = DataOutputStream(out)
        data.write(byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 13, 10, 26, 10))
        fun chunk(type: String, body: ByteArray) {
            data.writeInt(body.size)
            val typeBytes = type.toByteArray(Charsets.US_ASCII)
            data.write(typeBytes)
            data.write(body)
            val crc = CRC32().apply { update(typeBytes); update(body) }
            data.writeInt(crc.value.toInt())
        }
        val header = ByteArrayOutputStream().also { h ->
            DataOutputStream(h).apply { writeInt(width); writeInt(height); write(byteArrayOf(8, 2, 0, 0, 0)) }
        }.toByteArray()
        chunk("IHDR", header)
        chunk("IDAT", raw.toByteArray())
        chunk("IEND", ByteArray(0))
        return out.toByteArray()
    }

    /**
     * Pulsa lo primero que tenga ese texto (o esa descripción), si existe; si no se ve, desplaza la lista hasta que se vea.
     * Con [prefix] basta con que lo contenga, aunque se prefiere el que coincida entero.
     */
    protected fun tap(label: String, prefix: Boolean = false): Boolean {
        fun matching(substring: Boolean) = (hasText(label, substring = substring) or hasContentDescription(label, substring = substring)) and hasClickAction()
        val options = if (prefix) listOf(matching(false), matching(true)) else listOf(matching(false))
        runCatching { compose.waitUntilAtLeastOneExists(options.last(), 1_500) }
        fun press(): Boolean = options.any { matcher ->
            val visible = compose.onAllNodes(matcher).fetchSemanticsNodes().indexOfFirst { it.boundsInRoot.height > 1f }
            // La acción y no un toque: tras desplazar, el botón puede quedar bajo la barra de pestañas
            if (visible >= 0) compose.onAllNodes(matcher)[visible].performSemanticsAction(SemanticsActions.OnClick)
            visible >= 0
        }
        val done = press() || (options.any(::scrollTo) && press())
        compose.waitForIdle()
        return done
    }

    /** Desplaza lo que se pueda desplazar hasta que aparezca lo que se busca. */
    private fun scrollTo(matcher: SemanticsMatcher): Boolean {
        val lists = compose.onAllNodes(hasScrollToNodeAction())
        return lists.fetchSemanticsNodes().indices.any { runCatching { lists[it].performScrollToNode(matcher) }.isSuccess }
    }

    protected fun back() = compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }

    /** SHOTS=30,51 limita las capturas a las que lleven esos números, para repetir solo lo que se está cambiando. */
    protected fun wanted(name: String): Boolean =
        System.getenv("SHOTS").let { only -> only.isNullOrBlank() || only.split(",").any { "_${it}_" in name } }

    /** Abre una pantalla por su ruta, como hace un aviso o un acceso directo, y la fotografía. [then] toca algo antes. */
    protected fun screen(route: String, name: String, then: () -> Unit = {}) {
        if (!wanted(name)) return
        compose.runOnUiThread {
            // Una copia del intent con el que se abrió: si no, el test no reconoce la actividad al cerrarla
            InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(compose.activity, Intent(compose.activity.intent).putExtra(AppNotifications.EXTRA_OPEN, route))
        }
        compose.waitForIdle()
        Thread.sleep(400)
        then()
        shot(name)
    }

    /** Comprueba que toca hacer capturas y espera a la bienvenida. */
    protected fun start() {
        assumeTrue(System.getenv("SCREENSHOTS") == "1")
        compose.waitUntilAtLeastOneExists(hasText("Bienvenido a MiDinero") or hasText("Welcome to MiDinero"), 10_000)
    }

    /** Entra con los datos de ejemplo de la app y, con [full], con algo en todas las pantallas. */
    protected fun enter(full: Boolean = true) {
        if (full) runBlocking { seed() }
        if (!tap("Probar con datos de ejemplo")) tap("Try it with sample data")
        // Se espera a la cabecera de Inicio y a que termine de guardarse lo de ejemplo
        compose.waitUntilAtLeastOneExists(hasContentDescription("Ajustes") or hasContentDescription("Settings"), 15_000)
        Thread.sleep(2_000)
    }

    private fun millis(day: LocalDate, hour: Int = 12) = day.atTime(hour, 30).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    /** Límites, coche, casa, seguros, deudas, retos, reglas, métodos de pago y otro perfil. */
    private suspend fun seed() {
        val repo = app.repository
        val today = LocalDate.now()
        repo.ensureDefaults()
        app.prefs.monthlyBudgetCents = 120_000
        listOf(DefaultCategories.SUPERMERCADO to 30_000L, DefaultCategories.OCIO to 4_000L, DefaultCategories.TRANSPORTE to 9_000L).forEach { (name, limit) ->
            repo.categoryIdByName(name)?.let { id -> repo.categories.first().firstOrNull { it.id == id }?.let { repo.setLimit(it, limit) } }
        }
        val card = repo.savePaymentMethod(Account(name = "Tarjeta BBVA", emoji = "💳"))
        repo.savePaymentMethod(Account(name = "Efectivo", emoji = "💶"))
        app.prefs.defaultPaymentMethod = card
        Profiles.setFeatures(app, Features(paymentMethods = true, profiles = true))
        Profiles.create(app, "Autónomo", "💼")

        val car = repo.saveVehicle(Vehicle(name = "Seat León", plate = "1234 KLM", itvDueEpochDay = today.plusDays(20).toEpochDay()))
        val home = repo.saveVehicle(Vehicle(name = "Piso del centro", emoji = "🏠", kind = Vehicle.KIND_HOME))
        val fuel = repo.categoryIdByName(DefaultCategories.GASOLINA)
        val light = repo.createKindCategory(TrackerKind.ELECTRICITY)
        val water = repo.createKindCategory(TrackerKind.WATER)
        val service = repo.createKindCategory(TrackerKind.CAR)
        repeat(9) { i ->
            val liters = 38.0 + (i * 7) % 6
            repo.addExpense(
                Expense(
                    amountCents = (liters * (152 + (i * 5) % 9)).toLong(), merchant = "Repsol", categoryId = fuel, timestamp = millis(today.minusDays(12L + i * 21)), accountId = card,
                    details = ExpenseDetails(liters = liters, tripKm = 610.0 + (i * 13) % 50, odometerKm = 84_000L - i * 640, vehicleId = car).encode(),
                )
            )
        }
        repeat(8) { i ->
            repo.addExpense(
                Expense(
                    amountCents = 5_200L + (i * 730) % 2_900, merchant = "Iberdrola", categoryId = light, timestamp = millis(today.minusMonths(i.toLong()).withDayOfMonth(1)),
                    details = ExpenseDetails(kwhPeak = 70.0 + (i * 9) % 25, kwhFlat = 58.0 + (i * 5) % 20, kwhValley = 96.0 + (i * 11) % 30, vehicleId = home).encode(),
                )
            )
        }
        repeat(4) { i ->
            repo.addExpense(Expense(amountCents = 3_100L + i * 240, merchant = "Aguas de Valencia", categoryId = water, timestamp = millis(today.minusMonths(i * 2L).withDayOfMonth(1), 10), details = ExpenseDetails(m3 = 14.0 + i, vehicleId = home).encode()))
        }
        repo.addExpense(Expense(amountCents = 14_900, merchant = "Taller Norte", categoryId = service, timestamp = millis(today.minusDays(130)), details = ExpenseDetails(services = setOf(ServiceType.OIL), odometerKm = 80_200, vehicleId = car).encode()))
        repo.savePolicy(Policy(name = "Seguro del coche", company = "Mapfre", vehicleId = car, renewalEpochDay = today.plusDays(38).toEpochDay()), 41_200)
        repo.savePolicy(Policy(name = "Hogar", type = "HOME", company = "Línea Directa", vehicleId = home, renewalEpochDay = today.plusDays(190).toEpochDay()), 18_600)

        repo.saveDebt(Debt(person = "Ana", amountCents = 2_450, note = "Cena del viernes"))
        repo.saveDebt(Debt(person = "Ana", amountCents = 900, note = "Entradas del cine"))
        repo.saveDebt(Debt(person = "Luis", amountCents = -1_500, note = "Gasolina"))
        repo.saveDebt(Debt(person = "Marta", amountCents = 3_200, note = "Regalo", settledAt = System.currentTimeMillis()))
        app.prefs.challenges = listOf(
            Challenge("a", ChallengeType.NO_SPEND_DAYS, 10),
            Challenge("b", ChallengeType.CATEGORY_CAP, 8_000, repo.categoryIdByName(DefaultCategories.RESTAURANTES)),
        )
        repo.saveCustomRule(CustomRule(pattern = "Bizum", categoryId = repo.categoryIdByName(DefaultCategories.OCIO)))
        // Un pago sin categoría, una devolución y un movimiento con nota
        val shoes = Expense(amountCents = 8_990, merchant = "Zalando", categoryId = repo.categoryIdByName(DefaultCategories.COMPRAS), timestamp = millis(today.minusDays(3)), note = "Zapatillas #ropa")
        repo.addRefund(shoes.copy(id = repo.addExpense(shoes)), 3_000)
        repo.addExpense(Expense(amountCents = 1_850, merchant = "SumUp *Kiosko 24", timestamp = millis(today.minusDays(1), 18)))
    }
}
