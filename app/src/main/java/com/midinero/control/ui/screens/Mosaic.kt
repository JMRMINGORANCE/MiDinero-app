package com.midinero.control.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.midinero.control.data.Category
import com.midinero.control.domain.MosaicPiece
import com.midinero.control.domain.Treemap
import com.midinero.control.domain.formatCents
import com.midinero.control.domain.roundMoney
import com.midinero.control.domain.tr
import com.midinero.control.ui.theme.BrandWall
import com.midinero.control.ui.theme.Grout
import com.midinero.control.ui.theme.MoneyStyle
import com.midinero.control.ui.theme.TileInner
import com.midinero.control.ui.theme.TileOuter
import com.midinero.control.ui.theme.drawBrandMark
import com.midinero.control.ui.theme.drawWallTile
import com.midinero.control.ui.theme.motifFor
import com.midinero.control.ui.theme.tileMotif
import com.midinero.control.ui.theme.toneOf

// El mosaico: el dinero del mes repartido en teselas, y el mural de la marca.

/** Lo que se pinta en el mosaico: una categoría con lo gastado y, si lo tiene, su límite. */
data class MosaicItem(val category: Category?, val name: String, val cents: Long, val limitCents: Long? = null)

/**
 * El mes en teselas: cada categoría ocupa un área proporcional a lo gastado en ella. Las que serían demasiado
 * pequeñas se juntan en una de «y otras». Nombre, emoji y dibujo identifican la categoría además del color.
 */
@Composable
fun CategoryMosaic(
    items: List<MosaicItem>,
    height: Dp,
    onOpen: (Category?) -> Unit,
    onOpenRest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val total = items.sumOf { it.cents.coerceAtLeast(0) }.coerceAtLeast(1)
    val font = LocalDensity.current.fontScale
    BoxWithConstraints(modifier.fillMaxWidth().height(height)) {
        val gap = Grout.value + 0.5f
        val w = maxWidth.value
        val h = maxHeight.value
        val pieces = remember(items, w, h) {
            Treemap.mosaic(items.map { it.cents }, w + gap, h + gap, minSide = 52f, maxPieces = if (w > 520) 14 else 9)
        }
        val laid = remember { Animatable(0f) }
        LaunchedEffect(pieces.isNotEmpty()) { laid.animateTo(1f, tween(780, easing = LinearOutSlowInEasing)) }
        pieces.forEachIndexed { order, piece ->
            val r = piece.rect
            val tw = r.width - gap
            val th = r.height - gap
            fun corner(atX: Boolean, atY: Boolean) = if (atX && atY) TileOuter else TileInner
            val left = r.x < 1f
            val top = r.y < 1f
            val right = r.right > w + gap - 1f
            val bottom = r.bottom > h + gap - 1f
            MosaicTile(
                piece = piece,
                item = piece.index?.let { items[it] },
                restCount = items.count { it.cents > 0 } - pieces.count { it.index != null },
                share = (piece.value * 100 / total).toInt(),
                width = tw / font,
                height = th / font,
                shape = RoundedCornerShape(
                    topStart = corner(left, top), topEnd = corner(right, top),
                    bottomEnd = corner(right, bottom), bottomStart = corner(left, bottom),
                ),
                onClick = { if (piece.index == null) onOpenRest() else onOpen(items[piece.index].category) },
                modifier = Modifier
                    .absoluteOffset(r.x.dp, r.y.dp)
                    .size(tw.dp, th.dp)
                    .graphicsLayer {
                        // Cada tesela se coloca un poco después que la anterior, de la mayor a la menor
                        val t = ((laid.value * (1f + 0.09f * pieces.size)) - order * 0.09f).coerceIn(0f, 1f)
                        alpha = t
                        scaleX = 0.8f + 0.2f * t
                        scaleY = 0.8f + 0.2f * t
                    },
            )
        }
    }
}

/** [width] y [height] en dp ya divididos por la escala de letra: deciden cuánto texto cabe. */
@Composable
private fun MosaicTile(
    piece: MosaicPiece,
    item: MosaicItem?,
    restCount: Int,
    share: Int,
    width: Float,
    height: Float,
    shape: RoundedCornerShape,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val tone = toneOf(item?.category)
    val name = item?.name ?: tr("y $restCount más", "and $restCount more")
    val emoji = item?.let { it.category?.emoji ?: "❔" }
    val limit = item?.limitCents
    val source = remember { MutableInteractionSource() }
    val spoken = listOfNotNull(
        name,
        formatCents(piece.value),
        tr("$share % del gasto", "$share% of spending"),
        limit?.let { l ->
            if (piece.value > l) tr("te has pasado ${formatCents(piece.value - l)} del límite", "${formatCents(piece.value - l)} over the limit")
            else tr("quedan ${formatCents(l - piece.value)} del límite", "${formatCents(l - piece.value)} left of the limit")
        },
    ).joinToString(", ")
    Box(
        modifier
            .pressScale(source, 0.95f)
            .clip(shape)
            .background(tone.container)
            .tileMotif(motifFor(item?.category), tone.motif)
            .clickable(interactionSource = source, indication = ripple(color = tone.content), onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = spoken
                role = Role.Button
                onClick(label = tr("Ver detalle", "See details")) { onClick(); true }
            },
    ) {
        val type = MaterialTheme.typography
        val ink = tone.content
        when {
            // Grande: emoji arriba, nombre e importe abajo y, si cabe, cómo va el límite
            width >= 124 && height >= 122 -> Column(Modifier.fillMaxSize().padding(14.dp)) {
                if (emoji != null) Text(emoji, fontSize = 26.sp)
                Spacer(Modifier.weight(1f))
                Text(name, style = type.labelLarge, color = ink, maxLines = if (height >= 160) 2 else 1, overflow = TextOverflow.Ellipsis)
                FitText(formatCents(piece.value), type.headlineSmall.merge(MoneyStyle).copy(fontWeight = FontWeight.ExtraBold), color = ink)
                if (limit != null && limit > 0 && height >= 136) LimitLine(piece.value.toFloat() / limit, ink, Modifier.padding(top = 7.dp))
            }
            // Mediana: lo mismo, en pequeño
            width >= 78 && height >= 90 -> Column(Modifier.fillMaxSize().padding(horizontal = 11.dp, vertical = 10.dp)) {
                if (emoji != null) Text(emoji, fontSize = 20.sp)
                Spacer(Modifier.weight(1f))
                Text(name, style = type.labelMedium, color = ink, maxLines = if (emoji == null) 2 else 1, overflow = TextOverflow.Ellipsis)
                FitText(formatCents(piece.value), type.titleMedium.merge(MoneyStyle), color = ink)
            }
            // Baja y ancha: todo en una fila
            width >= 122 -> Row(Modifier.fillMaxSize().padding(horizontal = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                if (emoji != null) Text(emoji, fontSize = 20.sp, modifier = Modifier.padding(end = 9.dp))
                Column(Modifier.weight(1f)) {
                    Text(name, style = type.labelMedium, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    FitText(formatCents(piece.value), type.titleMedium.merge(MoneyStyle), color = ink)
                }
            }
            // Pequeña: solo cabe el emoji (o «+5») y el importe redondeado
            else -> Column(Modifier.fillMaxSize().padding(horizontal = 6.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                Text(emoji ?: "+$restCount", fontSize = if (emoji != null) 18.sp else 14.sp, lineHeight = 22.sp, color = ink, fontWeight = FontWeight.Bold, maxLines = 1)
                FitText(roundMoney(piece.value), type.labelMedium.merge(MoneyStyle), color = ink)
            }
        }
    }
}

/** Límite dentro de una tesela: cuánto llevas; al pasarte, la barra se llena y aparece una muesca donde estaba el límite. */
@Composable
private fun LimitLine(ratio: Float, color: Color, modifier: Modifier = Modifier) {
    Spacer(
        modifier.fillMaxWidth().height(7.dp).drawBehind {
            val radius = CornerRadius(size.height / 2)
            drawRoundRect(color.copy(alpha = 0.2f), cornerRadius = radius)
            drawRoundRect(color, size = size.copy(width = (size.width * ratio.coerceIn(0f, 1f)).coerceAtLeast(size.height)), cornerRadius = radius)
            if (ratio > 1f) {
                val x = size.width / ratio
                drawRect(Color.White, Offset(x - 1.dp.toPx(), 0f), size.copy(width = 2.dp.toPx()))
            }
        },
    )
}

/** Mosaico vacío: la forma de lo que vendrá, sin color. */
@Composable
fun GhostMosaic(height: Dp, modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.surfaceContainerLowest
    val rects = remember { listOf(9.0, 6.0, 5.0, 3.0, 2.0, 1.6) }
    Canvas(modifier.fillMaxWidth().height(height).clip(MaterialTheme.shapes.large)) {
        val gap = Grout.toPx()
        Treemap.squarify(rects, size.width + gap, size.height + gap).forEach {
            drawRoundRect(color, Offset(it.x, it.y), androidx.compose.ui.geometry.Size(it.width - gap, it.height - gap), CornerRadius(TileInner.toPx()))
        }
    }
}

/** Junta entre los azulejos del mural de la marca. */
internal val MuralGap = 4.dp

/**
 * Mural de la marca: [rows] filas de piezas de azulejo que se colocan una a una. Es decorativo.
 * [columns] se ajustan al ancho para que las piezas sean cuadradas.
 */
@Composable
fun BrandMural(rows: Int, columns: Int, modifier: Modifier = Modifier, seed: Int = 0, gap: Dp = MuralGap, radius: Dp = 12.dp) {
    val laid = remember { Animatable(0f) }
    LaunchedEffect(Unit) { laid.animateTo(1f, tween(1100, easing = LinearOutSlowInEasing)) }
    Canvas(modifier.clearAndSetSemantics { }) {
        val g = gap.toPx()
        val side = (size.width - g * (columns - 1)) / columns
        for (row in 0 until rows) for (col in 0 until columns) {
            val order = (row * 3 + col * 2) / (rows * 3f + columns * 2f)
            val t = ((laid.value - order * 0.6f) / 0.4f).coerceIn(0f, 1f)
            if (t <= 0f) continue
            val shrink = side * (1f - t) * 0.5f
            val big = Math.floorMod(row * 7 + col * 3 + seed, 5) == 0
            drawWallTile(
                BrandWall.at(row + seed, col),
                Offset(col * (side + g) + shrink, row * (side + g) + shrink),
                side - shrink * 2,
                if (big) side * 0.3f else radius.toPx(),
            )
        }
    }
}

/** Trozo de mural con un emoji en el centro, para los estados vacíos. */
@Composable
fun MosaicArt(emoji: String, modifier: Modifier = Modifier) {
    Box(modifier.size(width = 172.dp, height = 113.dp).clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
        BrandMural(rows = 2, columns = 3, Modifier.fillMaxSize().clip(RoundedCornerShape(26.dp)), seed = Math.floorMod(emoji.hashCode(), 7), radius = 8.dp)
        Box(
            Modifier.size(78.dp).background(MaterialTheme.colorScheme.background, RoundedCornerShape(26.dp)).padding(5.dp)
                .background(MaterialTheme.colorScheme.surfaceContainerLowest, RoundedCornerShape(21.dp)),
            contentAlignment = Alignment.Center,
        ) { Text(emoji, fontSize = 34.sp) }
    }
}

/** La marca de la app (la del icono), para cabeceras, el bloqueo y «Acerca de». Decorativa. */
@Composable
fun BrandMark(size: Dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size).clearAndSetSemantics { }) { drawBrandMark(Offset.Zero, this.size.minDimension) }
}
