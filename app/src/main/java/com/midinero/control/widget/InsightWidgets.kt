package com.midinero.control.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.createBitmap
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import com.midinero.control.MiDineroApp
import com.midinero.control.R
import com.midinero.control.domain.Budgets
import com.midinero.control.domain.DailyCurve
import com.midinero.control.domain.Lang
import com.midinero.control.domain.TodayTexts
import com.midinero.control.domain.currentPeriod
import com.midinero.control.domain.dateOf
import com.midinero.control.domain.formatCents
import com.midinero.control.domain.lengthInDays
import com.midinero.control.domain.todayTexts
import com.midinero.control.domain.tr
import com.midinero.control.ui.ReportImage
import com.midinero.control.ui.theme.WidgetColors
import java.time.LocalDate

/** Widget con lo gastado este mes y su curva día a día. */
class CurveWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = context.applicationContext as MiDineroApp
        provideContent {
            app.prefs.changes.collectAsState().value
            // El mes, en cada redibujado: al cambiar de mes el widget pasa solo al nuevo
            val month = currentPeriod()
            val expenses by remember(month) { app.repository.expensesIn(month) }.collectAsState(initial = emptyList())
            GlanceTheme(WidgetColors) {
                CurveContent(month.format(Lang.dateFormat("LLLL")), DailyCurve.cumulative(month, expenses), month.lengthInDays())
            }
        }
    }
}

@Composable
internal fun CurveContent(monthName: String, curve: List<Long>, days: Int) {
    val context = LocalContext.current
    // Lo que queda para la curva: el alto del widget menos los bordes, el mes y la cifra
    val width = (LocalSize.current.width - 32.dp).value.coerceAtLeast(80f)
    val height = (LocalSize.current.height - 96.dp).value.coerceAtLeast(30f)
    WidgetTile(R.drawable.widget_tile, GlanceTheme.colors.surface, GlanceModifier.fillMaxSize().clickable(openApp(context, "stats"))) {
        Column(GlanceModifier.fillMaxSize().padding(16.dp)) {
            WidgetText(monthName.replaceFirstChar { it.uppercase() }, 13.sp, GlanceTheme.colors.onSurfaceVariant)
            WidgetMoney(formatCents(curve.lastOrNull() ?: 0L), 30, GlanceTheme.colors.onSurface, GlanceModifier.padding(top = 4.dp))
            Spacer(GlanceModifier.height(10.dp))
            Image(
                ImageProvider(curveBitmap(context, width, height, curve, days)),
                contentDescription = tr("Curva del gasto del mes", "This month's spending curve"),
                contentScale = ContentScale.FillBounds,
                colorFilter = ColorFilter.tint(GlanceTheme.colors.primary),
                modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
            )
        }
    }
}

/** La curva en blanco, para teñirla, de [width] × [height] dp. */
private fun curveBitmap(context: Context, width: Float, height: Float, curve: List<Long>, days: Int): Bitmap {
    val density = context.resources.displayMetrics.density
    return createBitmap((width * density).toInt(), (height * density).toInt()).also {
        ReportImage.drawCurve(Canvas(it), RectF(0f, 0f, it.width.toFloat(), it.height.toFloat()), curve, days, Color.White.toArgb(), strokeWidth = 3f * density)
    }
}

class CurveWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = CurveWidget()
}

/** Widget «Hoy puedes gastar»: lo que puedes gastar hoy según el presupuesto del mes. */
class TodayWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = context.applicationContext as MiDineroApp
        provideContent {
            app.prefs.changes.collectAsState().value
            // El mes y el día se calculan en cada redibujado (el widget se actualiza cada 30 min y con cada
            // movimiento): si se fijaran al crear el widget, al cambiar de mes se quedaría en «Hoy llevas»
            val today = LocalDate.now()
            val month = currentPeriod()
            val expenses by remember(month) { app.repository.expensesIn(month) }.collectAsState(initial = emptyList())
            val base = app.prefs.monthlyBudgetCents
            // Con «arrastrar lo que sobra» entre meses, el presupuesto incluye lo del mes pasado (como en Inicio)
            val bonus by produceState(0L, month, base) { value = if (base > 0) app.repository.totalRolloverBonus(base, month) else 0L }
            val budget = if (base > 0) base + bonus else 0L
            val spending = expenses.filter { !it.isIncome }
            val spent = spending.sumOf { it.amountCents }
            val spentToday = spending.filter { dateOf(it.timestamp) == today }.sumOf { it.amountCents }
            val daily = Budgets.today(month, spent - spentToday, spentToday, budget, app.prefs.fixedDailyBudget, today)
            val texts = todayTexts(daily, spentToday, budget, spent, Budgets.pace(month, spent, budget, today).daysLeft)
            // «Te has pasado» es del día: sin presupuesto para hoy solo se dice lo gastado
            TodayContent(if (daily == null) texts.copy(over = false) else texts)
        }
    }
}

/** Una sola tesela: cobalto mientras quede algo para hoy y coral al pasarse (y lo dice la nota). */
@Composable
internal fun TodayContent(texts: TodayTexts) {
    val ink = if (texts.over) WidgetInk.onOver else WidgetInk.onAction
    val quiet = if (texts.over) WidgetInk.onOver else WidgetInk.onActionQuiet
    val short = LocalSize.current.height < 132.dp
    // En el tamaño mínimo, si la etiqueta ocupa dos líneas la nota solo tiene una
    val noteLines = if (!short) 3 else if (texts.label.length <= 12) 2 else 1
    WidgetTile(
        R.drawable.widget_tile,
        if (texts.over) WidgetInk.over else WidgetInk.action,
        GlanceModifier.fillMaxSize().clickable(openApp(LocalContext.current, "home")),
    ) {
        Box(GlanceModifier.fillMaxSize(), Alignment.TopEnd) {
            Image(
                ImageProvider(R.drawable.widget_waves),
                contentDescription = null,
                colorFilter = ColorFilter.tint(if (texts.over) WidgetInk.overWaves else WidgetInk.waves),
                modifier = GlanceModifier.size(if (short) 84.dp else 108.dp),
            )
        }
        Column(GlanceModifier.fillMaxSize().padding(if (short) 12.dp else 16.dp)) {
            WidgetText(texts.label, if (short) 13.sp else 14.sp, ink, maxLines = 2)
            Spacer(GlanceModifier.defaultWeight())
            WidgetMoney(texts.value, if (short) 28 else 36, ink)
            if (texts.note.isNotEmpty()) WidgetText(texts.note, 12.sp, quiet, GlanceModifier.padding(top = 4.dp), maxLines = noteLines)
        }
    }
}

class TodayWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TodayWidget()
}

/** Pide redibujar los widgets de curva y de hoy. */
suspend fun refreshInsightWidgets(context: Context) {
    runCatching { CurveWidget().updateAll(context) }
    runCatching { TodayWidget().updateAll(context) }
}
