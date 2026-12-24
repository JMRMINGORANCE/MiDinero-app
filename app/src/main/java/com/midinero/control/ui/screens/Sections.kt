package com.midinero.control.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.midinero.control.ui.theme.HeroMoneyStyle
import com.midinero.control.ui.theme.MoneyStyle
import com.midinero.control.ui.theme.Motif
import com.midinero.control.ui.theme.TileInner
import com.midinero.control.ui.theme.Tone
import com.midinero.control.ui.theme.motifFor
import com.midinero.control.ui.theme.tileMotif
import com.midinero.control.ui.theme.toneOf

/** Color de cada sección, el mismo en Más, en Inicio y en sus pantallas. Solo cuenta su matiz: los tonos los pone [toneOf]. */
object SectionColors {
    val recurring = Color(0xFF7C67F5)
    val limits = Color(0xFFF08C2E)
    val goals = Color(0xFF1FA971)
    val trips = Color(0xFF2B8BE8)
    val debts = Color(0xFFE64980)
    val rules = Color(0xFF0E9A86)
    val import = Color(0xFF5C7CFA)
    val merchants = Color(0xFFF0604A)
    val settings = Color(0xFF6A6F8F)
    val help = Color(0xFF12A5C4)
    val categories = Color(0xFFB04AD0)
    val fuel = Color(0xFF2B8BE8)
    val cars = Color(0xFF6A6F8F)
    val electricity = Color(0xFFE0A100)
    val gas = Color(0xFFF0702E)
    val water = Color(0xFF12A5C4)
    val insurance = Color(0xFF3BA55A)
    val homes = Color(0xFFB04AD0)
    val compare = Color(0xFF6A5AE8)

    /** Tramos de la luz: punta, llano y valle. */
    val peak = Color(0xFFE8590C)
    val flat = Color(0xFFF2B705)
    val valley = Color(0xFF2B7BC4)
}

/** Tesela grande de una sección: su color y su dibujo de azulejo, el icono arriba y el nombre con su estado abajo. */
@Composable
internal fun SectionTile(
    icon: ImageVector,
    color: Color,
    motif: Motif,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    minHeight: Dp = 148.dp,
) {
    val tone = toneOf(color)
    val source = remember { MutableInteractionSource() }
    Column(
        modifier
            .pressScale(source, 0.97f)
            .clip(RoundedCornerShape(TileInner))
            .background(tone.container)
            .tileMotif(motif, tone.motif, share = 0.72f, max = 128.dp)
            .clickable(interactionSource = source, indication = ripple(color = tone.content), role = Role.Button, onClick = onClick)
            .heightIn(min = minHeight)
            .padding(16.dp),
    ) {
        Icon(icon, contentDescription = null, tint = tone.content, modifier = Modifier.size(26.dp))
        Spacer(Modifier.weight(1f).heightIn(min = 26.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, color = tone.content, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = tone.content, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** Tesela ancha que abre un bloque: icono, título y su cifra (o una frase si aún no hay nada). Debajo van sus filas. */
@Composable
internal fun SectionBanner(
    icon: ImageVector,
    color: Color,
    motif: Motif,
    title: String,
    onClick: () -> Unit,
    value: String? = null,
    text: String? = null,
) {
    val tone = toneOf(color)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(TileInner))
            .background(tone.container)
            .tileMotif(motif, tone.motif, share = 1f, max = 120.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = tone.content, modifier = Modifier.size(26.dp).align(Alignment.Top))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f).padding(end = if (text != null) 40.dp else 0.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = tone.content)
            if (value != null) FitText(value, MaterialTheme.typography.headlineSmall, color = tone.content)
            if (text != null) Text(text, style = MaterialTheme.typography.bodySmall, color = tone.content)
        }
    }
}

/** Colores para lo que no trae el suyo (metas, viajes): cada uno se queda siempre con el mismo. */
private val itemColors = with(SectionColors) { listOf(trips, limits, goals, categories, water, debts, electricity, recurring) }

/** Color de un viaje según su id (empiezan por el azul de la sección). */
internal fun itemColor(id: Long): Color = itemColors[Math.floorMod(id - 1, itemColors.size.toLong()).toInt()]

/** Color de una meta según su id (empiezan por el verde de la sección). */
internal fun goalColor(id: Long): Color = itemColor(id + 2)

/**
 * Tesela grande de algo que se va llenando (una meta, un viaje con presupuesto): su color, su dibujo de azulejo y, de
 * izquierda a derecha, lo que lleva. Con [fraction] null no hay nada que llenar.
 */
@Composable
internal fun FillTile(
    color: Color,
    motif: Motif,
    fraction: Float?,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    shape: Shape = MaterialTheme.shapes.large,
    content: @Composable ColumnScope.(Tone) -> Unit,
) {
    val tone = toneOf(color)
    val source = remember { MutableInteractionSource() }
    val shown = animatedRatio((fraction ?: 0f).coerceIn(0f, 1f), delayMillis = 120)
    Column(
        modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.pressScale(source, 0.98f) else Modifier)
            .clip(shape)
            .background(tone.container)
            .drawBehind {
                if (shown > 0f) drawRoundRect(tone.motif, size = Size(maxOf(size.width * shown, 14.dp.toPx()), size.height), cornerRadius = CornerRadius(9.dp.toPx()))
            }
            .tileMotif(motif, tone.content.copy(alpha = 0.09f), share = 0.8f, max = 168.dp)
            .then(
                if (onClick != null) Modifier.clickable(interactionSource = source, indication = ripple(color = tone.content), role = Role.Button, onClickLabel = onClickLabel, onClick = onClick)
                else Modifier,
            )
            .padding(18.dp),
    ) {
        CompositionLocalProvider(LocalContentColor provides tone.content, LocalOnTile provides true) { content(tone) }
    }
}

/** Tesela protagonista de una pantalla con color propio (un viaje, una categoría, un coche…): su distintivo y su cifra. */
@Composable
internal fun LeadTile(
    color: Color,
    motif: Motif,
    label: String,
    cents: Long,
    fraction: Float? = null,
    badge: @Composable () -> Unit,
    note: @Composable ColumnScope.() -> Unit = {},
) = FillTile(color, motif, fraction, shape = RoundedCornerShape(TileInner)) {
    badge()
    Spacer(Modifier.height(24.dp))
    Text(label, style = MaterialTheme.typography.labelLarge)
    AnimatedMoney(cents, MaterialTheme.typography.displaySmall.merge(HeroMoneyStyle))
    note()
}

/** Un viaje, un coche, una vivienda… como una postal: su emoji, su nombre y lo que lleva gastado. */
@Composable
internal fun PostcardTile(
    color: Color,
    emoji: String,
    title: String,
    detail: String?,
    amount: String,
    amountDetail: String?,
    onClick: () -> Unit,
    fraction: Float? = null,
    note: String? = null,
) = FillTile(color, motifFor(emoji), fraction, onClick = onClick) {
    Text(emoji, fontSize = 32.sp)
    Spacer(Modifier.height(30.dp))
    Row(verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (detail != null) Text(detail, style = MaterialTheme.typography.labelMedium)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(amount, style = MaterialTheme.typography.titleLarge.merge(MoneyStyle), maxLines = 1)
            if (amountDetail != null) Text(amountDetail, style = MaterialTheme.typography.labelMedium)
        }
    }
    if (note != null) Text(note, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
}

/** Botón dentro de una tesela de color: de la tinta de la propia tesela. */
@Composable
internal fun TileButton(tone: Tone, onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    val source = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        modifier = modifier.pressScale(source).heightIn(min = 48.dp),
        shape = MaterialTheme.shapes.medium,
        colors = ButtonDefaults.buttonColors(containerColor = tone.content, contentColor = tone.container),
        elevation = null,
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
        interactionSource = source,
    ) { ProvideTextStyle(MaterialTheme.typography.titleSmall) { content() } }
}
