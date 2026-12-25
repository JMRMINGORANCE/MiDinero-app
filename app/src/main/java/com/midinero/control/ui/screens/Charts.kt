package com.midinero.control.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.midinero.control.domain.TileScale
import com.midinero.control.domain.amountsHidden
import com.midinero.control.domain.percentLabel
import com.midinero.control.domain.shortMoney
import com.midinero.control.domain.tr
import com.midinero.control.ui.theme.Grout
import com.midinero.control.ui.theme.MoneyStyle
import com.midinero.control.ui.theme.app
import com.midinero.control.ui.theme.toneOf

/**
 * Columnas hechas de teselas: cada tesela vale lo mismo (lo dice la nota de debajo) y la última se llena en
 * proporción. Una sola serie, un solo tono: la columna [selected] va en el color macizo y su valor se lee arriba.
 * Toda la columna es zona táctil, no solo las teselas.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BarChart(
    values: List<Long>,
    labels: List<String>,
    selected: Int?,
    valueLabel: (Long) -> String,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    barAreaHeight: Int = 124,
    /** Nombre completo de cada columna («diciembre» en vez de «D»), para la cifra de arriba y para TalkBack. */
    names: List<String> = labels,
    /** Media de la serie: una línea discontinua, con su nombre debajo. */
    average: Long? = null,
    /** Color de lo que se cuenta (una categoría…); sin él, cobalto. */
    color: Color? = null,
    /** Cómo se escribe lo que vale cada tesela; null para no poner la nota. */
    unitLabel: ((Long) -> String)? = ::shortMoney,
    /** Lo mismo en otro momento: una raya en cada columna, con [referenceName] («Un año antes») en la nota. */
    reference: List<Long>? = null,
    referenceName: String = "",
) {
    val max = maxOf(values.maxOrNull() ?: 0L, reference?.maxOrNull() ?: 0L, 1L)
    val scale = TileScale.of(max)
    val tone = color?.let { toneOf(it) }
    val strong = tone?.vivid ?: MaterialTheme.app.action
    val soft = tone?.let { it.vivid.copy(alpha = 0.3f) } ?: MaterialTheme.app.wash
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val ink = MaterialTheme.colorScheme.onSurface
    val surface = MaterialTheme.colorScheme.surfaceContainerLowest
    val grow = animatedRatio(1f)
    /** «diciembre · Un año antes: 120,00 €». */
    fun described(i: Int) = listOfNotNull(names[i], reference?.getOrNull(i)?.let { "$referenceName: ${valueLabel(it)}" }).joinToString(" · ")
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.heightIn(min = 30.dp).clearAndSetSemantics { }, verticalAlignment = Alignment.CenterVertically) {
            val i = selected?.takeIf { it in values.indices }
            if (i != null) {
                Text(valueLabel(values[i]), style = MaterialTheme.typography.titleLarge.merge(MoneyStyle), maxLines = 1)
                Text(described(i), style = MaterialTheme.typography.bodySmall, color = quiet, maxLines = 2, modifier = Modifier.padding(start = 8.dp, top = 3.dp))
            } else {
                Text(tr("Toca una columna para ver su valor", "Tap a column to see its value"), style = MaterialTheme.typography.bodySmall, color = quiet)
            }
        }
        Row(
            Modifier.padding(top = 10.dp).drawWithContent {
                drawContent()
                if (average != null && average > 0) {
                    val area = barAreaHeight.dp.toPx()
                    val y = area - columnHeight(average.toFloat() / scale.unit, scale.tiles, area)
                    drawLine(quiet, Offset(0f, y), Offset(size.width, y), 1.5.dp.toPx(), pathEffect = dashes())
                }
            },
            horizontalArrangement = Arrangement.spacedBy(when { values.size > 14 -> 2.dp; values.size > 8 -> 3.dp; else -> 5.dp }),
        ) {
            values.forEachIndexed { i, v ->
                val isSelected = i == selected
                Column(
                    Modifier
                        .weight(1f)
                        .clip(MaterialTheme.shapes.extraSmall)
                        .clickable { onSelect(i) }
                        .semantics {
                            contentDescription = "${names[i]}: ${valueLabel(v)}" + (reference?.getOrNull(i)?.let { ". $referenceName: ${valueLabel(it)}" } ?: "")
                            this.selected = isSelected
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Spacer(
                        Modifier.fillMaxWidth().height(barAreaHeight.dp)
                            .drawBehind {
                                tileColumn(v * grow / scale.unit, scale.tiles, if (isSelected || selected == null) strong else soft)
                                reference?.getOrNull(i)?.takeIf { it > 0 }?.let { referenceMark(it.toFloat() / scale.unit, scale.tiles, ink, surface) }
                            },
                    )
                    Text(
                        labels[i],
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isSelected) MaterialTheme.colorScheme.onSurface else quiet,
                        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp).clearAndSetSemantics { },
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
        val unit = unitLabel?.takeIf { !amountsHidden() }
        if (unit != null || average != null || reference != null) {
            FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (unit != null) ChartNote(tr("Cada tesela son ${unit(scale.unit)}", "Each tile is ${unit(scale.unit)}")) {
                    Spacer(Modifier.size(width = 12.dp, height = 8.dp).background(strong, RoundedCornerShape(2.5.dp)))
                }
                if (average != null && average > 0) ChartNote(tr("Media: ${valueLabel(average)}", "Average: ${valueLabel(average)}")) {
                    Spacer(Modifier.size(width = 18.dp, height = 2.dp).drawBehind { drawLine(quiet, Offset(0f, center.y), Offset(size.width, center.y), 1.5.dp.toPx(), pathEffect = dashes()) })
                }
                if (reference != null) ChartNote(referenceName) { Spacer(Modifier.size(width = 14.dp, height = 3.dp).background(ink, RoundedCornerShape(1.5.dp))) }
            }
        }
    }
}

/** Nota de un gráfico: qué significa su marca. */
@Composable
internal fun ChartNote(text: String, mark: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        mark()
        Text(text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun DrawScope.dashes() = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))

/** Altura de una columna de [filled] teselas de un máximo de [tiles] en [area] píxeles, contando las juntas. */
private fun DrawScope.columnHeight(filled: Float, tiles: Int, area: Float): Float {
    val gap = Grout.toPx()
    val h = (area - gap * (tiles - 1)) / tiles
    val whole = filled.toInt()
    return whole * (h + gap) + (filled - whole) * h
}

/** Raya a la altura de [filled] teselas, un poco más ancha que la columna y con un borde del color del fondo. */
private fun DrawScope.referenceMark(filled: Float, tiles: Int, ink: Color, surface: Color) {
    val h = 3.dp.toPx()
    val gap = 1.5.dp.toPx()
    val w = minOf(size.width, 56.dp.toPx())
    val x = (size.width - w) / 2
    val y = (size.height - columnHeight(filled, tiles, size.height) - h / 2).coerceIn(0f, size.height - h)
    drawRect(surface, Offset(x, y - gap), Size(w, h + gap * 2))
    drawRoundRect(ink, Offset(x, y), Size(w, h), CornerRadius(h / 2))
}

/** Pinta [filled] teselas (la última, en proporción) de un máximo de [tiles], de abajo arriba. */
private fun DrawScope.tileColumn(filled: Float, tiles: Int, color: Color) {
    if (filled <= 0f) return
    val gap = Grout.toPx()
    val h = (size.height - gap * (tiles - 1)) / tiles
    val w = minOf(size.width, 52.dp.toPx())
    val x = (size.width - w) / 2
    val radius = CornerRadius(minOf(h, w) * 0.28f)
    var k = 0
    while (k < filled) {
        val part = (filled - k).coerceAtMost(1f)
        val y = size.height - (k + 1) * h - k * gap
        // La tesela a medias conserva su forma y se corta por arriba
        val visible = maxOf(h * part, 2.dp.toPx())
        clipRect(top = y + h - visible, bottom = y + h) { drawRoundRect(color, Offset(x, y), Size(w, h), radius) }
        k++
    }
}

/** Un segmento de la barra de reparto. */
data class ShareSegment(val label: String, val value: Long, val color: Color)

/**
 * Barra apilada horizontal para ver el reparto de un total (parte del todo).
 * Las teselas van separadas por la junta; la identidad la da la leyenda con nombre, nunca solo el color.
 */
@Composable
fun ShareBar(segments: List<ShareSegment>, modifier: Modifier = Modifier, height: Dp = 26.dp) {
    val total = segments.sumOf { it.value }.coerceAtLeast(1L)
    Row(
        modifier
            .fillMaxWidth()
            .height(height)
            .clip(MaterialTheme.shapes.extraSmall)
            .semantics { contentDescription = segments.joinToString { "${it.label} ${percentLabel(it.value * 100 / total)}" } },
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        segments.filter { it.value > 0 }.forEach { seg ->
            Box(
                Modifier
                    .weight(seg.value.toFloat() / total)
                    .fillMaxHeight()
                    .background(toneOf(seg.color).vivid, RoundedCornerShape(3.dp)),
            )
        }
    }
}

/** Muestra de color para la leyenda de una [ShareBar], en el mismo tono que su segmento. */
@Composable
fun ShareSwatch(color: Color, modifier: Modifier = Modifier) = Swatch(toneOf(color).vivid, modifier)

/** Barra de progreso del color de una categoría o de una sección, en el tono que se ve bien sobre las teselas. */
@Composable
fun RankBar(fraction: Float, color: Color, modifier: Modifier = Modifier, height: Int = 8) = BudgetBar(fraction, toneOf(color).vivid, modifier, height)

/**
 * Barra con una muesca en lo habitual: lo lleno es lo de ahora y la muesca, lo de siempre. [value] y [notch] van de
 * 0 a 1 sobre la misma escala.
 */
@Composable
fun NotchBar(value: Float, notch: Float?, color: Color, modifier: Modifier = Modifier) {
    val fill = toneOf(color).vivid
    val ink = MaterialTheme.colorScheme.onSurface
    val surface = MaterialTheme.colorScheme.surfaceContainerLowest
    val shown = animatedRatio(value.coerceIn(0f, 1f))
    Spacer(
        modifier.fillMaxWidth().height(18.dp).drawBehind {
            val h = 10.dp.toPx()
            val y = (size.height - h) / 2
            val radius = CornerRadius(h / 2)
            drawRoundRect(fill.copy(alpha = 0.16f), Offset(0f, y), Size(size.width, h), radius)
            if (shown > 0f) drawRoundRect(fill, Offset(0f, y), Size((size.width * shown).coerceAtLeast(h), h), radius)
            if (notch != null) {
                val w = 3.dp.toPx()
                val gap = 2.dp.toPx()
                val x = (size.width * notch.coerceIn(0f, 1f) - w / 2).coerceIn(gap, size.width - w - gap)
                drawRect(surface, Offset(x - gap, y), Size(w + gap * 2, h))
                drawRoundRect(ink, Offset(x, 0f), Size(w, size.height), CornerRadius(w / 2))
            }
        },
    )
}

/**
 * Fila de ranking: la propia tesela se rellena de su color en proporción. El texto se lee igual sobre la parte
 * llena que sobre la vacía.
 */
@Composable
fun RankRow(fraction: Float, color: Color, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable RowScope.() -> Unit) {
    val fill = toneOf(color).soft
    val ratio = animatedRatio(fraction.coerceIn(0f, 1f))
    Tile(modifier.fillMaxWidth(), onClick = onClick) {
        Row(
            Modifier
                .fillMaxWidth()
                .drawBehind {
                    if (ratio > 0f) drawRoundRect(fill, size = Size(maxOf(size.width * ratio, 10.dp.toPx()), size.height), cornerRadius = CornerRadius(7.dp.toPx()))
                }
                .heightIn(min = 56.dp)
                .padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            content = content,
        )
    }
}

/** Tesela con una cifra destacada. Suele ir en una [TileGrid]. */
@Composable
fun StatTile(title: String, value: String, detail: String?, modifier: Modifier = Modifier, color: Color = Color.Unspecified, container: Color? = null) {
    Tile(modifier, color = container ?: MaterialTheme.colorScheme.surfaceContainerLowest) {
        Column(Modifier.padding(horizontal = 15.dp, vertical = 13.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = if (container != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(2.dp))
            FitText(value, MaterialTheme.typography.headlineSmall.merge(MoneyStyle), color = color)
            if (detail != null) {
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
