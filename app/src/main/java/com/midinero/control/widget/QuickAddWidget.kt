package com.midinero.control.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import com.midinero.control.MiDineroApp
import com.midinero.control.R
import com.midinero.control.data.Category
import com.midinero.control.domain.tr
import com.midinero.control.ui.theme.parseHexColor
import com.midinero.control.ui.theme.toneOf

/** Widget 4x1: botón "+" y tus 3 categorías más usadas para apuntar un gasto con un toque. */
class QuickAddWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = context.applicationContext as MiDineroApp
        val categories = app.repository.quickCategoriesForWidget()
        provideContent { QuickAddContent(categories) }
    }
}

/** Ancho del «+». */
private val Add = 60.dp

/** Una fila de teselas unidas: el «+» y las categorías, cada una con su color. */
@Composable
internal fun QuickAddContent(categories: List<Category>) {
    val context = LocalContext.current
    val size = LocalSize.current
    val tall = size.height >= 66.dp
    // Si el widget es bajo y estrecho no cabe el nombre: quedan el emoji y el color (y el nombre para TalkBack)
    val named = categories.isEmpty() || (size.width - Add) / categories.size >= 112.dp
    Row(GlanceModifier.fillMaxSize()) {
        WidgetTile(
            if (categories.isEmpty()) R.drawable.widget_tile else R.drawable.widget_tile_start,
            WidgetInk.action,
            (if (categories.isEmpty()) GlanceModifier.fillMaxSize() else GlanceModifier.width(Add).fillMaxHeight()).clickable(openApp(context, "expenses?add=true")),
            Alignment.Center,
        ) { Plus(tr("Añadir gasto", "Add expense")) }
        categories.forEachIndexed { i, category ->
            val color = parseHexColor(category.colorHex)
            val day = toneOf(color, dark = false)
            val night = toneOf(color, dark = true)
            val ink = ColorProvider(day.content, night.content)
            Spacer(GlanceModifier.width(3.dp))
            WidgetTile(
                if (i == categories.lastIndex) R.drawable.widget_tile_end else R.drawable.widget_tile_middle,
                ColorProvider(day.container, night.container),
                GlanceModifier.defaultWeight().fillMaxHeight()
                    .semantics { contentDescription = tr("Añadir gasto en ${category.name}", "Add expense in ${category.name}") }
                    .clickable(openApp(context, "expenses?add=true&cat=${category.id}")),
                Alignment.Center,
            ) {
                if (tall) {
                    Column(GlanceModifier.padding(horizontal = 3.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        WidgetText(category.emoji, 20.sp, ink)
                        WidgetText(category.name, 12.sp, ink, GlanceModifier.padding(top = 2.dp))
                    }
                } else WidgetText(if (named) "${category.emoji} ${category.name}" else category.emoji, if (named) 13.sp else 20.sp, ink, GlanceModifier.padding(horizontal = 6.dp))
            }
        }
    }
}

class QuickAddWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = QuickAddWidget()
}
