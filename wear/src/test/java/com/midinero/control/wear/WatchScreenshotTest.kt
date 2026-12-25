package com.midinero.control.wear

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import androidx.wear.protolayout.DeviceParametersBuilders
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.tiles.renderer.TileRenderer
import com.midinero.control.link.WatchCategory
import com.midinero.control.link.WatchMovement
import com.midinero.control.link.WatchState
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

private const val ROUND = "small-notlong-round-watch-xhdpi"

/**
 * Pinta la app y las tarjetas del reloj con datos de ejemplo en una pantalla redonda de 225 dp: comprueba que se
 * dibujan en todos sus casos y, con SCREENSHOTS=1, las guarda junto a las del móvil (rama «screenshots»).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w225dp-h225dp-$ROUND")
class WatchScreenshotTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val sample = WatchState(
        updated = System.currentTimeMillis() - 4 * 60_000,
        english = false,
        monthLabel = "Octubre",
        spent = "642,30 €",
        budget = "1.000 €",
        budgetRatio = 0.64f,
        pace = 0.58f,
        todayLabel = "Hoy puedes gastar",
        todayValue = "24,60 €",
        todayNote = "Llevas 8,90 € hoy",
        versus = "12 % menos que en septiembre",
        curve = listOf(0L, 3200, 3200, 8900, 15600, 21000, 26800, 31000, 38800, 41200, 47600, 52300, 58900, 64230),
        recent = listOf(
            WatchMovement("Mercadona", "23,40 €", "🛒", 0xFF2FB36B.toInt(), "13:05", false),
            WatchMovement("Café Sol", "2,80 €", "☕", 0xFFFF9F43.toInt(), "09:12", false),
            WatchMovement("Nómina", "+1.850 €", "💼", 0xFF4D9DFF.toInt(), "Ayer", true),
            WatchMovement("Netflix", "13,99 €", "🎬", 0xFFE5484D.toInt(), "3 oct", false),
        ),
        categories = listOf(
            WatchCategory(1, "Supermercado", "🛒", 0xFF2FB36B.toInt(), "214,60 €", "300 €", 0.72f),
            WatchCategory(2, "Restaurantes", "🍽️", 0xFFFF9F43.toInt(), "158,00 €", "120 €", 1.32f),
            WatchCategory(3, "Transporte", "🚌", 0xFF4D9DFF.toInt(), "64,20 €"),
        ),
        quick = listOf(
            WatchCategory(1, "Supermercado", "🛒", 0xFF2FB36B.toInt()),
            WatchCategory(2, "Restaurantes", "🍽️", 0xFFFF9F43.toInt()),
            WatchCategory(3, "Transporte", "🚌", 0xFF4D9DFF.toInt()),
            WatchCategory(4, "Ocio", "🎟️", 0xFFB46BFF.toInt()),
            WatchCategory(5, "Cafés y desayunos", "☕", 0xFFE5484D.toInt()),
        ),
        weekLabel = "Te queda esta semana",
        weekValue = "86,20 €",
        weekRatio = 0.63f,
    )

    private val over = sample.copy(
        budgetRatio = 1.12f, spent = "1.124,30 €", todayValue = "0 €", todayOver = true, todayNote = "Te has pasado 12,40 € hoy", versus = "18 % más que en septiembre", versusUp = true,
        weekValue = "0 €", weekOver = true, weekRatio = 1.2f,
    )

    private val english = sample.copy(
        english = true, monthLabel = "October", spent = "€642.30", budget = "€1,000", todayLabel = "You can spend today", todayValue = "€24.60",
        todayNote = "Includes €12.40 left over", versus = "12% less than September", weekLabel = "Left this week", weekValue = "€86.20", symbolFirst = true,
        categories = listOf(
            sample.categories[0].copy(name = "Groceries", spent = "€214.60", limit = "€300"),
            sample.categories[1].copy(name = "Restaurants", spent = "€96.00", limit = "€120", ratio = 0.8f),
            sample.categories[2].copy(name = "Transport", spent = "€64.20"),
        ),
        quick = sample.quick.mapIndexed { i, c -> c.copy(name = listOf("Groceries", "Restaurants", "Transport", "Leisure", "Coffee & breakfast")[i]) },
    )

    @Before
    fun setUp() {
        WatchStore.init(compose.activity)
        use(sample)
    }

    /** Los textos y la moneda salen del último resumen recibido (el reloj descarta los más viejos que el que tiene). */
    private fun use(state: WatchState) = WatchStore.applyState(compose.activity, state.copy(updated = System.currentTimeMillis()).toJson())

    private fun show(fontScale: Float = 1f, content: @Composable () -> Unit) {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) { WatchTheme { content() } }
        }
        compose.mainClock.advanceTimeBy(2_000)
        compose.waitForIdle()
    }

    private fun home(state: WatchState = sample, pending: List<PendingEntry> = emptyList(), fontScale: Float = 1f) =
        show(fontScale) { HomeScreen(state, pending, System.currentTimeMillis(), {}, {}, {}, onVoice = {}) }

    private fun shot(name: String) {
        compose.mainClock.advanceTimeBy(1_500)
        compose.waitForIdle()
        save(name, picture())
    }

    private fun picture(): Bitmap {
        val view = compose.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(Canvas(bitmap)) }
        return bitmap
    }

    private val saving = System.getenv("SCREENSHOTS") == "1"

    /** La del selector de tarjetas del reloj, cuadrada y redonda (tools/brand/brand.py las lleva a res). */
    private fun preview(name: String, square: Bitmap) {
        val side = square.width.toFloat()
        val round = Bitmap.createBitmap(square.width, square.height, Bitmap.Config.ARGB_8888)
        Canvas(round).drawCircle(side / 2, side / 2, side / 2, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = BitmapShader(square, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) })
        mapOf("" to square, "-round" to round).forEach { (shape, image) ->
            val dir = File("build/tile_previews/drawable${if (name.endsWith("_en")) "-en" else ""}$shape-nodpi").apply { mkdirs() }
            FileOutputStream(File(dir, "tile_preview_${name.substringBefore("_en")}.png")).use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    /** Lo que queda fuera de la pantalla redonda, en gris (como el bisel). */
    private fun save(name: String, bitmap: Bitmap) {
        if (!saving) return
        val (w, h) = bitmap.width.toFloat() to bitmap.height.toFloat()
        val bezel = Path().apply { fillType = Path.FillType.EVEN_ODD; addRect(0f, 0f, w, h, Path.Direction.CW); addCircle(w / 2, h / 2, w / 2, Path.Direction.CW) }
        Canvas(bitmap).drawPath(bezel, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF3A3A40.toInt() })
        write("reloj_$name", bitmap)
    }

    private fun write(name: String, bitmap: Bitmap) {
        val dir = File("../app/build/screenshots").apply { mkdirs() }
        FileOutputStream(File(dir, "$name.png")).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** El borde redondo corta las teclas de las esquinas: se tocan por donde se ven. */
    private fun type(vararg keys: String) = keys.forEach { key ->
        compose.onNodeWithContentDescription(key).performTouchInput { click(Offset(width * (if (key.length > 1) 0.75f else 0.5f), height * 0.4f)) }
    }

    @Test
    fun inicio() {
        home()
        shot("1_esfera")
    }

    @Test
    fun movimientos() {
        home(pending = listOf(PendingEntry("x", 450, 2, "🍽️", "Restaurantes", 0xFFFF9F43.toInt(), 0)))
        listOf("2_lista", "2_lista_b", "2_lista_c", "2_lista_d").forEach {
            compose.onRoot().performTouchInput { swipeUp(startY = height * 0.85f, endY = height * 0.12f, durationMillis = 900) }
            shot(it)
        }
    }

    @Test
    fun teclado() {
        show { AmountScreen {} }
        shot("3_teclado_vacio")
        type("1", "2", "Coma", "5")
        shot("3_teclado")
    }

    @Test
    fun categoria() {
        show { CategoryScreen(1250, sample.quick, "Café") {} }
        shot("4_categoria")
        compose.onRoot().performTouchInput { swipeUp(durationMillis = 600) }
        shot("4_categoria_b")
    }

    @Test
    fun hecho() {
        show { DoneScreen(1250, "🍽️ Restaurantes") {} }
        shot("5_apuntado")
    }

    @Test
    fun ajustes() {
        show { SettingsScreen(sample, false, System.currentTimeMillis()) {} }
        shot("6_ajustes")
        compose.onRoot().performTouchInput { swipeUp(durationMillis = 600) }
        shot("6_ajustes_b")
    }

    @Test
    fun sinDatos() {
        home(WatchState())
        shot("7_sin_datos")
    }

    @Test
    fun pasado() {
        home(over)
        shot("8_pasado")
    }

    @Test
    fun sinPresupuesto() {
        home(sample.copy(budget = "", budgetRatio = -1f, todayLabel = "Hoy llevas", todayValue = "8,90 €", todayNote = "Pon un presupuesto para ver cuánto puedes gastar al día"))
        shot("8_sin_presupuesto")
    }

    @Test
    fun importesOcultos() {
        home(sample.copy(hidden = true, spent = "", budget = "", todayLabel = "Del presupuesto llevas", todayValue = "64 %", todayNote = ""))
        shot("8_ocultos")
    }

    @Test
    fun importesLargos() {
        home(sample.copy(spent = "12.642,30 €", budget = "15.000 €", todayValue = "1.224,60 €", todayNote = "Ya restados 1.112,30 € de días anteriores"))
        shot("8_largos")
    }

    @Test
    fun letraGrande() {
        home(fontScale = 1.24f)
        shot("8_letra_grande")
    }

    @Test
    fun ingles() {
        use(english)
        home(english)
        shot("8_ingles")
    }

    @Test
    @Config(qualifiers = "w192dp-h192dp-$ROUND")
    fun relojPequeno() {
        home()
        shot("9_pequeno_esfera")
    }

    @Test
    @Config(qualifiers = "w192dp-h192dp-$ROUND")
    fun tecladoPequeno() {
        show { AmountScreen {} }
        type("1", "2", "Coma", "5")
        shot("9_pequeno_teclado")
    }

    /** Las de la ficha de Google Play, que las pide cuadradas y sin marco (tools/brand/brand.py las lleva a su sitio). */
    private fun store(lang: String, state: WatchState, coffee: String) {
        use(state)
        var step by mutableIntStateOf(1)
        show {
            when (step) {
                1 -> HomeScreen(state, emptyList(), System.currentTimeMillis(), {}, {}, {}, onVoice = {})
                2 -> AmountScreen {}
                3 -> CategoryScreen(1250, state.quick, coffee) {}
                else -> DoneScreen(1250, state.quick[1].run { "$emoji $name" }) {}
            }
        }
        for (i in 1..4) {
            step = i
            compose.waitForIdle()
            if (i == 2) type("1", "2", tr("Coma", "Decimal point"), "5")
            compose.mainClock.advanceTimeBy(1_500)
            compose.waitForIdle()
            if (saving) write("tienda_reloj_${lang}_$i", picture())
        }
    }

    @Test
    fun ficha() = store("es", sample, "Café")

    @Test
    fun fichaEnIngles() = store("en", english, "Coffee")

    @Test
    fun tarjetas() {
        val tiles = mapOf("hoy" to SpendTileService(), "semana" to WeekTileService())
        tiles.forEach { (name, tile) ->
            // La del selector de tarjetas, sin nada pasado
            tile(name, tile, sample.copy(categories = sample.categories.map { if (it.ratio > 1f) it.copy(spent = "96,00 €", ratio = 0.8f) else it }))
            tile("${name}_pasado", tile, over)
            tile("${name}_vacia", tile, WatchState())
        }
        tile("semana_un_limite", WeekTileService(), sample.copy(categories = sample.categories.take(1)))
        tile("semana_sin_limites", WeekTileService(), sample.copy(categories = emptyList()))
    }

    @Test
    fun tarjetasEnIngles() {
        use(english)
        tile("hoy_en", SpendTileService(), english)
        tile("semana_en", WeekTileService(), english)
    }

    /** Pinta una tarjeta como lo haría el reloj, a partir de su descripción. */
    private fun tile(name: String, tile: MiDineroTile, state: WatchState) {
        val context: Context = compose.activity
        val config = context.resources.configuration
        val device = DeviceParametersBuilders.DeviceParameters.Builder()
            .setScreenWidthDp(config.screenWidthDp).setScreenHeightDp(config.screenHeightDp).setScreenDensity(context.resources.displayMetrics.density)
            .setScreenShape(DeviceParametersBuilders.SCREEN_SHAPE_ROUND).setDevicePlatform(DeviceParametersBuilders.DEVICE_PLATFORM_WEAR_OS).setFontScale(1f)
            .build()
        val layout = LayoutElementBuilders.Layout.fromLayoutElement(tile.draw(context, state, device))
        val side = (config.screenWidthDp * context.resources.displayMetrics.density).toInt()
        val parent = FrameLayout(context).apply { setBackgroundColor(0xFF000000.toInt()) }
        val drawn = compose.runOnUiThread { TileRenderer(context, { it.run() }) {}.inflateAsync(layout, MiDineroTile.resources(), parent) }
        compose.waitUntil(10_000) { drawn.isDone }
        assertNotNull(drawn.get(1, TimeUnit.SECONDS))
        compose.runOnUiThread {
            parent.layoutParams = ViewGroup.LayoutParams(side, side)
            parent.measure(MeasureSpec.makeMeasureSpec(side, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(side, MeasureSpec.EXACTLY))
            parent.layout(0, 0, side, side)
        }
        val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888).also { parent.draw(Canvas(it)) }
        if (saving && name.substringBefore("_en") in listOf("hoy", "semana")) preview(name, bitmap)
        save("tarjeta_$name", bitmap)
    }
}
