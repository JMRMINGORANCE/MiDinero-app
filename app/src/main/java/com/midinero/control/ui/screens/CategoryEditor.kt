package com.midinero.control.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.midinero.control.data.Category
import com.midinero.control.domain.Currencies
import com.midinero.control.domain.centsToInput
import com.midinero.control.domain.formatCents
import com.midinero.control.domain.parseUserAmount
import com.midinero.control.domain.tr
import com.midinero.control.ui.theme.AppIcons
import com.midinero.control.ui.theme.TileInner
import com.midinero.control.ui.theme.TileOuter
import com.midinero.control.ui.theme.motifFor
import com.midinero.control.ui.theme.parseHexColor
import com.midinero.control.ui.theme.tileMotif
import com.midinero.control.ui.theme.toneOf

/** Iconos habituales para elegir con un toque (también se puede escribir cualquier emoji). */
private val quickEmojis = listOf(
    "🛒", "🍽️", "☕", "🛵", "⛽", "🚗", "🚇", "✈️", "🏠", "💡", "📱", "📺",
    "🎉", "🏋️", "💊", "🐶", "👶", "🎓", "🎁", "👕", "💄", "🔧", "💶", "📦",
)

/** Colores que se ofrecen para categorías nuevas, ordenados por matiz. */
val categoryPalette = listOf(
    "#C2255C", "#D6336C", "#E8590C", "#E67700", "#F59F00",
    "#74B816", "#2F9E44", "#099268", "#0C8599", "#3BC9DB",
    "#1971C2", "#5F3DC4", "#7048E8", "#AE3EC9", "#495057",
)

/** Hoja para crear o editar una categoría: arriba se ve cómo quedará su tesela mientras se cambia. */
@Composable
fun CategoryDialog(
    category: Category?,
    onDismiss: () -> Unit,
    onSave: (Category) -> Unit,
    /** Recibe la categoría a la que pasan sus movimientos, o null para dejarlos sin categoría. */
    onDelete: ((Long?) -> Unit)?,
    suggestionCents: Long? = null,
    /** Categoría de ingresos: sin límite mensual. */
    isIncome: Boolean = category?.isIncome ?: false,
    /** Categorías a las que se pueden pasar los movimientos al borrarla. */
    moveTargets: List<Category> = emptyList(),
) {
    var name by rememberSaveable { mutableStateOf(category?.name ?: "") }
    var emoji by rememberSaveable { mutableStateOf(category?.emoji ?: "💶") }
    var color by rememberSaveable { mutableStateOf(category?.colorHex ?: "#E8590C") }
    var limitText by rememberSaveable { mutableStateOf(category?.monthlyLimitCents?.let { centsToInput(it) } ?: "") }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var hidden by rememberSaveable { mutableStateOf(category?.hidden ?: false) }
    var pickingEmoji by rememberSaveable { mutableStateOf(false) }
    var moveTo by rememberSaveable { mutableStateOf<Long?>(null) }
    val limit = parseUserAmount(limitText)
    val limitValid = limitText.isBlank() || limit != null
    val kind = if (isIncome) tr("Categoría de ingresos", "Income category") else tr("Categoría de gastos", "Expense category")

    EditorSheet(
        title = when {
            category == null && isIncome -> tr("Nueva categoría de ingresos", "New income category")
            category == null -> tr("Nueva categoría", "New category")
            else -> tr("Editar categoría", "Edit category")
        },
        onDismiss = onDismiss,
        primaryText = tr("Guardar", "Save"),
        primaryEnabled = name.isNotBlank() && limitValid,
        onPrimary = {
            val base = category ?: Category(name = "", emoji = "", colorHex = color, isIncome = isIncome)
            onSave(
                base.copy(
                    name = name.trim(),
                    emoji = emoji.trim().ifEmpty { "💶" },
                    colorHex = color,
                    monthlyLimitCents = if (isIncome || limitText.isBlank()) null else limit,
                    hidden = hidden,
                ),
            )
        },
    ) {
        TileGroup {
            CategoryPreview(name.trim(), emoji.trim().ifEmpty { "💶" }, color, if (limit != null && !isIncome) tr("Hasta ${formatCents(limit)} al mes", "Up to ${formatCents(limit)} a month") else kind)
            Row(horizontalArrangement = Arrangement.spacedBy(com.midinero.control.ui.theme.Grout)) {
                AppField(
                    value = emoji,
                    // Cualquier emoji del teclado (los compuestos, como 👨‍👩‍👧, ocupan varios caracteres)
                    onValueChange = { if (it.length <= 16) emoji = it },
                    label = { Text(tr("Icono", "Icon")) },
                    singleLine = true,
                    shape = RoundedCornerShape(topStart = TileInner, topEnd = TileInner, bottomEnd = TileInner, bottomStart = TileOuter),
                    modifier = Modifier.width(92.dp),
                )
                AppField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(tr("Nombre", "Name")) },
                    singleLine = true,
                    shape = RoundedCornerShape(topStart = TileInner, topEnd = TileInner, bottomStart = TileInner, bottomEnd = TileOuter),
                    modifier = Modifier.weight(1f),
                )
            }
        }

        FieldLabel(tr("Icono", "Icon"))
        TileGrid(count = quickEmojis.size, columns = 6) { i, tile ->
            val e = quickEmojis[i]
            Tile(
                tile.semantics { selected = e == emoji },
                onClick = { emoji = e },
                color = if (e == emoji) toneOf(parseHexColor(color)).container else MaterialTheme.controlSurface,
            ) {
                Box(Modifier.fillMaxWidth().height(48.dp), contentAlignment = Alignment.Center) { Text(e, fontSize = 22.sp) }
            }
        }
        QuietButton(onClick = { pickingEmoji = true }) { Text(tr("Ver todos los iconos…", "See all icons…")) }
        FieldHint(tr("O toca «Icono» y escribe cualquier emoji con el teclado.", "Or tap “Icon” and type any emoji with the keyboard."))
        if (pickingEmoji) EmojiPickerSheet(onDismiss = { pickingEmoji = false }, onPick = { emoji = it; pickingEmoji = false })

        FieldLabel(tr("Color", "Colour"))
        TileGrid(count = categoryPalette.size, columns = 5) { i, tile ->
            val hex = categoryPalette[i]
            val chosen = hex.equals(color, ignoreCase = true)
            val tone = toneOf(parseHexColor(hex))
            Tile(
                tile.semantics {
                    selected = chosen
                    contentDescription = tr("Color ${i + 1}", "Colour ${i + 1}") + if (chosen) tr(", elegido", ", selected") else ""
                },
                onClick = { color = hex },
                color = tone.container,
            ) {
                Box(Modifier.fillMaxWidth().height(48.dp), contentAlignment = Alignment.Center) {
                    if (chosen) Icon(AppIcons.Check, contentDescription = null, tint = tone.content, modifier = Modifier.size(24.dp))
                }
            }
        }

        if (!isIncome) {
            Spacer(Modifier.height(18.dp))
            AppField(
                value = limitText,
                onValueChange = { limitText = it.filter { c -> c.isDigit() || c == ',' || c == '.' } },
                label = { Text(tr("Límite mensual (${Currencies.symbol()})", "Monthly limit (${Currencies.symbol()})")) },
                supportingText = { Text(tr("Déjalo vacío si no quieres límite", "Leave empty for no limit")) },
                isError = !limitValid,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(),
            )
            if (suggestionCents != null) {
                HintChip(
                    onClick = { limitText = centsToInput(suggestionCents) },
                    label = { Text(tr("Sugerido: ${formatCents(suggestionCents)} (lo que sueles gastar)", "Suggested: ${formatCents(suggestionCents)} (what you usually spend)")) },
                )
            }
        }
        if (category != null) {
            Spacer(Modifier.height(18.dp))
            TileGroup {
                SwitchRow(
                    tr("Ocultar", "Hide"),
                    tr("No se ofrece al apuntar ni para clasificar sola; su historial se conserva.", "It isn't offered when logging or used for automatic sorting; its history is kept."),
                    checked = hidden,
                    color = MaterialTheme.controlSurface,
                ) { hidden = it }
            }
        }
        if (onDelete != null) {
            QuietButton(onClick = { confirmDelete = true }, modifier = Modifier.padding(top = 8.dp)) {
                Icon(AppIcons.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(tr("Eliminar categoría", "Delete category"), color = MaterialTheme.colorScheme.error)
            }
        }
    }

    if (confirmDelete && onDelete != null) {
        AppDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(tr("¿Eliminar «${category?.name}»?", "Delete “${category?.name}”?")) },
            text = {
                val targets = moveTargets.filter { it.id != category?.id && it.isIncome == isIncome }
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    Text(
                        when {
                            targets.isEmpty() && isIncome -> tr("Los ingresos de esta categoría quedarán sin categoría.", "Income in this category will be left uncategorised.")
                            targets.isEmpty() -> tr("Los gastos de esta categoría quedarán sin categoría.", "Expenses in this category will be left uncategorised.")
                            else -> tr(
                                "¿A qué categoría pasan sus movimientos, cargos fijos y reglas? Si no eliges ninguna, los movimientos quedarán sin categoría.",
                                "Which category should its transactions, recurring charges and rules move to? If you don't pick one, the transactions will be left uncategorised.",
                            )
                        },
                    )
                    if (targets.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        CategoryPicker(targets, moveTo) { moveTo = it }
                    }
                }
            },
            confirmButton = {
                QuietButton(onClick = { confirmDelete = false; onDelete(moveTo) }) {
                    Text(tr("Eliminar", "Delete"), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { QuietButton(onClick = { confirmDelete = false }) { Text(tr("Cancelar", "Cancel")) } },
        )
    }
}

/** Cómo quedará la tesela de la categoría en el mosaico: su color, el dibujo que le toca a su emoji y su nombre. */
@Composable
private fun CategoryPreview(name: String, emoji: String, colorHex: String, detail: String) {
    val tone = toneOf(parseHexColor(colorHex))
    val container by animateColorAsState(tone.container, label = "previewContainer")
    val figure by animateColorAsState(tone.motif, label = "previewMotif")
    Box(
        Modifier
            .fillMaxWidth()
            .height(132.dp)
            .clip(RoundedCornerShape(TileInner))
            .background(container)
            .tileMotif(remember(emoji) { motifFor(emoji) }, figure, share = 1f)
            .padding(18.dp),
    ) {
        Text(emoji, fontSize = 32.sp, modifier = Modifier.align(Alignment.TopStart))
        Column(Modifier.align(Alignment.BottomStart).padding(end = 96.dp)) {
            Text(
                name.ifEmpty { tr("Sin nombre", "No name") },
                style = MaterialTheme.typography.titleLarge,
                color = tone.content.copy(alpha = if (name.isEmpty()) 0.7f else 1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(detail, style = MaterialTheme.typography.bodySmall, color = tone.content, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
