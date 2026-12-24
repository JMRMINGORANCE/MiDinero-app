package com.midinero.control.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.midinero.control.ui.theme.Motif
import com.midinero.control.ui.theme.TileInner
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
