package com.midinero.control.ui

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceTheme
import androidx.glance.appwidget.ExperimentalGlanceRemoteViewsApi
import androidx.glance.appwidget.GlanceRemoteViews
import androidx.test.core.app.ApplicationProvider
import com.midinero.control.TestApp
import com.midinero.control.data.Category
import com.midinero.control.data.DefaultCategories
import com.midinero.control.domain.Lang
import com.midinero.control.domain.TodayTexts
import com.midinero.control.domain.formatCents
import com.midinero.control.domain.tr
import com.midinero.control.ui.theme.WidgetColors
import com.midinero.control.ui.theme.parseHexColor
import com.midinero.control.widget.CurveContent
import com.midinero.control.widget.QuickAddContent
import com.midinero.control.widget.SpendingContent
import com.midinero.control.widget.TodayContent
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Lo que se ve fuera de la app: los widgets y las imágenes para compartir. Comprueba que se pintan con cualquier dato
 * y, con SCREENSHOTS=1, guarda cómo quedan.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = TestApp::class, qualifiers = "w393dp-h851dp-xhdpi")
class OutsideAppTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val saving = System.getenv("SCREENSHOTS") == "1"

    private fun category(name: String): Category = DefaultCategories.all.first { it.name == name }
    private fun report(vararg spent: Pair<String, Long>) = spent.map { (name, cents) -> category(name).let { ReportCategory(it.name, it.emoji, parseHexColor(it.colorHex), cents) } }

    private val month = report(
        DefaultCategories.SUPERMERCADO to 412_35L, DefaultCategories.RESTAURANTES to 236_80L, DefaultCategories.HOGAR to 184_00L, DefaultCategories.TRANSPORTE to 96_45L,
        DefaultCategories.OCIO to 74_90L, DefaultCategories.SALUD to 38_20L, DefaultCategories.SUSCRIPCIONES to 31_97L, DefaultCategories.COMPRAS to 22_00L, DefaultCategories.GASOLINA to 12_00L,
    )

    private fun monthImage(total: Long = 1_108_67L, spent: List<ReportCategory> = month, income: Long = 1_850_00L) = MonthReportImage(
        "Diciembre 2026", total, 1_260_00L, "noviembre", income, 50_39L, List(22) { total * (it + 1) * (it + 6) / (22 * 27) }, 31, spent,
    )

    @Test
    fun imagenDelMes() {
        save("compartir_mes", ReportImage.render(context, monthImage()))
        // Sin nada que repartir, y con cifras que no caben a tamaño normal
        ReportImage.render(context, monthImage(total = 0, spent = emptyList(), income = 0))
        save("compartir_mes_grande", ReportImage.render(context, monthImage(total = 1_234_567_89L, spent = month.take(2), income = 9_999_999_99L)))
    }

    @Test
    fun imagenDelAno() {
        val byMonth = listOf(980_00L, 1_020_00L, 890_00L, 1_110_00L, 1_045_00L, 1_300_00L, 1_720_00L, 1_890_00L, 1_010_00L, 995_00L, 1_260_00L, 1_108_67L)
        val image = YearReportImage(2026, byMonth.sum(), 15_900_00L, true, 22_200_00L, byMonth.sum() / 12, byMonth, "agosto", "Mercadona" to 3_120_40L, month.map { it.copy(cents = it.cents * 11) })
        save("compartir_ano", ReportImage.renderYear(context, image))
        ReportImage.renderYear(context, image.copy(totalCents = 0, previousCents = 0, byMonth = List(12) { 0L }, maxMonthName = "", topMerchant = null, categories = emptyList()))
    }

    @Test
    fun widgets() {
        val quick = listOf(DefaultCategories.SUPERMERCADO, DefaultCategories.RESTAURANTES, DefaultCategories.TRANSPORTE).map(::category)
        val curve = List(22) { 1_108_67L * (it + 1) * (it + 6) / (22 * 27) }
        for (night in listOf(false, true)) {
            val mode = if (night) "noche" else "dia"
            widget("widget_mes_$mode", 250, 140, night) { SpendingContent("diciembre", 742_30L, 1_200_00L, hidden = false) }
            widget("widget_mes_pasado_$mode", 250, 140, night) { SpendingContent("diciembre", 1_342_30L, 1_200_00L, hidden = false) }
            widget("widget_mes_sin_$mode", 250, 140, night) { SpendingContent("diciembre", 742_30L, 0L, hidden = false) }
            widget("widget_mes_oculto_$mode", 250, 140, night) { SpendingContent("diciembre", 742_30L, 1_200_00L, hidden = true) }
            widget("widget_curva_$mode", 250, 160, night) { CurveContent("diciembre", curve, 31) }
            widget("widget_hoy_$mode", 160, 160, night) { TodayContent(TodayTexts("Hoy puedes gastar", "24,60 €", false, "Llevas 12,40 € hoy")) }
            widget("widget_hoy_pasado_$mode", 160, 160, night) { TodayContent(TodayTexts("Hoy puedes gastar", "0,00 €", true, "Te has pasado 8,20 € hoy")) }
            widget("widget_hoy_minimo_$mode", 110, 110, night) { TodayContent(TodayTexts("Hoy llevas", "12,40 €", false, "Pon un presupuesto para ver cuánto puedes gastar al día")) }
            widget("widget_rapido_$mode", 340, 84, night) { QuickAddContent(quick) }
            widget("widget_rapido_bajo_$mode", 300, 52, night) { QuickAddContent(quick) }
        }
        widget("widget_rapido_vacio", 340, 84, night = false) { QuickAddContent(emptyList()) }
    }

    /** Las imágenes que enseña el selector de widgets del lanzador (tools/brand/brand.py las lleva a res). */
    @Test
    fun vistasPrevias() {
        val quick = listOf(DefaultCategories.SUPERMERCADO, DefaultCategories.RESTAURANTES, DefaultCategories.OCIO).map(::category)
        val curve = List(23) { day -> (0..day).sumOf { listOf(38_20L, 12_50L, 64_90L, 9_80L, 21_30L)[it % 5] } }
        try {
            for (english in listOf(false, true)) for (night in listOf(false, true)) {
                Lang.english = english
                val names = if (english) mapOf(DefaultCategories.SUPERMERCADO to "Groceries", DefaultCategories.RESTAURANTES to "Restaurants", DefaultCategories.OCIO to "Leisure") else emptyMap()
                val month = tr("marzo", "March")
                val previews = mapOf(
                    "spending" to draw(250, 140, night) { SpendingContent(month, 742_30L, 1_200_00L, hidden = false) },
                    "curve" to draw(250, 160, night) { CurveContent(month, curve, 31) },
                    "today" to draw(150, 150, night) { TodayContent(TodayTexts(tr("Hoy puedes gastar", "You can spend today"), formatCents(24_60), false, tr("Llevas 12,40 € hoy", "€12.40 spent today"))) },
                    "quick" to draw(340, 84, night) { QuickAddContent(quick.map { it.copy(name = names[it.name] ?: it.name) }) },
                )
                val dir = File("build/widget_previews/drawable${if (english) "-en" else ""}${if (night) "-night" else ""}-nodpi")
                previews.forEach { (name, bitmap) ->
                    assertTrue(bitmap.width > 0)
                    if (saving) FileOutputStream(File(dir.apply { mkdirs() }, "widget_preview_$name.png")).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                }
            }
        } finally {
            Lang.english = false
        }
    }

    private fun widget(name: String, width: Int, height: Int, night: Boolean, content: @Composable () -> Unit) {
        val drawn = draw(width, height, night, content)
        val margin = 28
        val bitmap = Bitmap.createBitmap(drawn.width + 2 * margin, drawn.height + 2 * margin, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).apply {
            drawColor(if (night) 0xFF37424F.toInt() else 0xFFC9D6D2.toInt())
            drawBitmap(drawn, margin.toFloat(), margin.toFloat(), null)
        }
        save(name, bitmap)
    }

    /** Pinta el widget como lo haría el lanzador: a partir de sus RemoteViews. */
    @OptIn(ExperimentalGlanceRemoteViewsApi::class)
    private fun draw(width: Int, height: Int, night: Boolean, content: @Composable () -> Unit): Bitmap {
        val themed = context.createConfigurationContext(
            Configuration(context.resources.configuration).apply {
                uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or if (night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
            },
        )
        val views = runBlocking { GlanceRemoteViews().compose(themed, DpSize(width.dp, height.dp)) { GlanceTheme(WidgetColors) { content() } } }.remoteViews
        val density = themed.resources.displayMetrics.density
        val w = (width * density).toInt()
        val h = (height * density).toInt()
        val parent = FrameLayout(themed)
        parent.addView(views.apply(themed, parent), ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        parent.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY))
        parent.layout(0, 0, w, h)
        assertTrue("Se puede tocar", parent.any { it.isClickable })
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { parent.draw(Canvas(it)) }
    }

    private fun View.any(test: (View) -> Boolean): Boolean = test(this) || (this is ViewGroup && (0 until childCount).any { getChildAt(it).any(test) })

    private fun save(name: String, bitmap: Bitmap) {
        assertTrue("$name no está en blanco", bitmap.getPixel(bitmap.width / 2, bitmap.height / 2) != 0)
        if (saving) bitmap.savePng(name)
    }
}
