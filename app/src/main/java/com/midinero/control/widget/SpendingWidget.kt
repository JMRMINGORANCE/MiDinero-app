package com.midinero.control.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import com.midinero.control.MiDineroApp
import com.midinero.control.R
import com.midinero.control.domain.Currencies
import com.midinero.control.domain.HIDDEN_AMOUNT
import com.midinero.control.domain.Lang
import com.midinero.control.domain.PrivateShare
import com.midinero.control.domain.currentPeriod
import com.midinero.control.domain.endMillis
import com.midinero.control.domain.startMillis
import com.midinero.control.domain.tr
import com.midinero.control.ui.theme.WidgetColors
import java.text.NumberFormat
import java.util.Currency

/** Widget de la pantalla de inicio: lo gastado este mes, lo que queda del presupuesto y un botón para añadir. */
class SpendingWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = context.applicationContext as MiDineroApp
        val initialMonth = currentPeriod()
        val initial = app.repository.spentBetween(initialMonth.startMillis(), initialMonth.endMillis())
        provideContent {
            // El mes, en cada redibujado: al cambiar de mes el widget pasa solo al nuevo
            val month = currentPeriod()
            val spent by remember(month) { app.repository.observeSpent(month) }.collectAsState(initial = if (month == initialMonth) initial else 0L)
            // Leer la versión de ajustes hace que el widget se redibuje si cambia el presupuesto u "ocultar importes".
            app.prefs.changes.collectAsState().value
            GlanceTheme(WidgetColors) {
                SpendingContent(month.format(Lang.dateFormat("LLLL")), spent, app.prefs.monthlyBudgetCents, app.prefs.hideAmounts)
            }
        }
    }

    companion object {
        /** Pide redibujar todos los widgets (tras cambiar datos o ajustes). */
        suspend fun refresh(context: Context) {
            runCatching { SpendingWidget().updateAll(context) }
            refreshInsightWidgets(context)
        }
    }
}

/** El importe en la moneda principal. No usa `formatCents` porque aquí «ocultar importes» lo decide el ajuste, no la app abierta. */
private fun money(cents: Long, hidden: Boolean): String = if (hidden) HIDDEN_AMOUNT else
    NumberFormat.getCurrencyInstance(Lang.locale).apply {
        currency = Currency.getInstance(Currencies.base)
        minimumFractionDigits = 2
        maximumFractionDigits = 2
    }.format(cents / 100.0)

/** Alto de la fila de abajo y ancho del «+». */
private val Bottom = 58.dp
private val Joint = 3.dp

/** Tres teselas: lo gastado, lo que queda del presupuesto (que se va llenando) y el «+». */
@Composable
internal fun SpendingContent(monthName: String, spent: Long, budget: Long, hidden: Boolean) {
    val context = LocalContext.current
    // Con los importes ocultos, el porcentaje del presupuesto en lugar de puntos
    val share = if (hidden) PrivateShare.label(spent, budget) else null
    val add = openApp(context, "expenses?add=true")
    Column(GlanceModifier.fillMaxSize()) {
        WidgetTile(
            R.drawable.widget_tile_top,
            GlanceTheme.colors.surface,
            GlanceModifier.fillMaxWidth().defaultWeight().clickable(openApp(context, "home")),
            Alignment.CenterStart,
        ) {
            Column(GlanceModifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                WidgetText(
                    if (share != null) tr("Del presupuesto de $monthName", "Of $monthName's budget") else tr("Gastado en $monthName", "Spent in $monthName"),
                    13.sp,
                    GlanceTheme.colors.onSurfaceVariant,
                )
                WidgetMoney(share ?: money(spent, hidden), 34, GlanceTheme.colors.onSurface, GlanceModifier.padding(top = 4.dp))
            }
        }
        Spacer(GlanceModifier.height(Joint))
        Row(GlanceModifier.fillMaxWidth().height(Bottom)) {
            if (budget > 0) {
                BudgetTile(spent, budget, hidden, GlanceModifier.defaultWeight().fillMaxHeight().clickable(openApp(context, "limits")))
                Spacer(GlanceModifier.width(Joint))
                WidgetTile(R.drawable.widget_tile_bottom_end, WidgetInk.action, GlanceModifier.width(Bottom).fillMaxHeight().clickable(add), Alignment.Center) { Plus(tr("Añadir gasto", "Add expense")) }
            } else {
                WidgetTile(R.drawable.widget_tile_bottom, WidgetInk.action, GlanceModifier.fillMaxSize().clickable(add), Alignment.Center) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Plus(null)
                        WidgetText(tr("Añadir gasto", "Add expense"), 15.sp, WidgetInk.onAction, GlanceModifier.padding(start = 8.dp), FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
internal fun Plus(description: String?) =
    Image(ImageProvider(R.drawable.widget_plus), description, GlanceModifier.size(24.dp), colorFilter = ColorFilter.tint(WidgetInk.onAction))

/** Lo que queda del presupuesto: la tesela se llena según lo gastado, y en rojo aguado al pasarse. */
@Composable
private fun BudgetTile(spent: Long, budget: Long, hidden: Boolean, modifier: GlanceModifier) {
    val ratio = spent.toFloat() / budget
    val size = DpSize((LocalSize.current.width - Bottom - Joint).coerceAtLeast(40.dp), Bottom)
    WidgetTile(R.drawable.widget_tile_bottom_start, GlanceTheme.colors.surface, modifier) {
        if (ratio > 0f) Image(
            ImageProvider(fillBitmap(LocalContext.current, size, corners = listOf(7, 7, 7, 24), ratio = ratio)),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            colorFilter = ColorFilter.tint(if (ratio > 1f) WidgetInk.overWash else if (ratio >= 0.8f) WidgetInk.warningWash else WidgetInk.wash),
            modifier = GlanceModifier.fillMaxSize(),
        )
        Box(GlanceModifier.fillMaxSize().padding(horizontal = 16.dp), Alignment.CenterStart) {
            Column {
                val left = budget - spent
                WidgetText(
                    when {
                        hidden && left < 0 -> tr("Te has pasado", "Over budget")
                        hidden -> tr("Presupuesto", "Budget")
                        left < 0 -> tr("Te has pasado ${money(-left, false)}", "${money(-left, false)} over")
                        else -> tr("Quedan ${money(left, false)}", "${money(left, false)} left")
                    },
                    14.sp,
                    GlanceTheme.colors.onSurface,
                    weight = FontWeight.Bold,
                )
                if (!hidden) WidgetText(tr("de ${money(budget, false)}", "of ${money(budget, false)}"), 12.sp, GlanceTheme.colors.onSurface)
            }
        }
    }
}

class SpendingWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = SpendingWidget()
}
