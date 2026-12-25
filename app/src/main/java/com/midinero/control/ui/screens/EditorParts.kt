package com.midinero.control.ui.screens

import androidx.compose.runtime.remember
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.midinero.control.domain.Currencies
import com.midinero.control.domain.shortLabel
import com.midinero.control.domain.tr
import com.midinero.control.ui.theme.AppIcons
import com.midinero.control.ui.theme.app
import com.midinero.control.ui.theme.toneOf
import java.time.LocalDate

// Piezas de las hojas de crear y editar: campos que se eligen, importes, iconos, acciones y confirmaciones.

/** Campo que se elige en lugar de escribirse (una fecha, una hora…): la misma tesela que [AppField], con el icono de lo que abre. */
@Composable
fun PickerField(
    label: String,
    value: String?,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = tr("Elegir", "Choose"),
    /** Si se puede dejar vacío: aparece una cruz para quitar lo elegido. */
    onClear: (() -> Unit)? = null,
    shape: Shape = MaterialTheme.shapes.medium,
) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.controlSurface)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 58.dp)
            .padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = quiet)
            Text(
                value ?: placeholder,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (value != null) FontWeight.SemiBold else FontWeight.Normal,
                color = if (value != null) MaterialTheme.colorScheme.onSurface else quiet,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (value != null && onClear != null) {
            IconButton(onClick = onClear) { Icon(AppIcons.Close, contentDescription = tr("Quitar: $label", "Remove: $label"), tint = quiet, modifier = Modifier.size(18.dp)) }
        } else {
            Icon(icon, contentDescription = null, tint = quiet, modifier = Modifier.padding(horizontal = 14.dp).size(20.dp))
        }
    }
}

/** Campo que se elige de una lista corta: una columna, una categoría… */
@Composable
fun <T> MenuField(label: String, value: String?, options: List<T>, name: (T) -> String, modifier: Modifier = Modifier, shape: Shape = MaterialTheme.shapes.medium, onPick: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        PickerField(label, value, AppIcons.Down, { open = true }, shape = shape)
        AppMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { o -> DropdownMenuItem(text = { Text(name(o)) }, onClick = { open = false; onPick(o) }) }
        }
    }
}

/** Una fecha: al tocarla se abre el calendario por [initial]. */
@Composable
fun DateField(
    label: String,
    date: LocalDate?,
    onPick: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = tr("Elegir fecha", "Choose a date"),
    initial: LocalDate = date ?: LocalDate.now(),
    onClear: (() -> Unit)? = null,
    shape: Shape = MaterialTheme.shapes.medium,
) {
    var picking by rememberSaveable { mutableStateOf(false) }
    PickerField(label, date?.shortLabel(), AppIcons.CalendarBlank, { picking = true }, modifier, placeholder, onClear, shape)
    if (picking) DatePickerModal(initial = initial, onDismiss = { picking = false }, onPicked = { onPick(it); picking = false })
}

/** Deja en un texto solo lo que puede formar un importe. */
fun amountChars(text: String): String = text.filter { it.isDigit() || it == ',' || it == '.' }.take(12)

/** Campo de importe pequeño, para los importes que no son el protagonista de la hoja (ese es [AmountField]). */
@Composable
fun MoneyField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    supportingText: String? = null,
    shape: Shape = MaterialTheme.shapes.medium,
) {
    AppField(
        value = value,
        onValueChange = { onValueChange(amountChars(it)) },
        label = { Text(label) },
        suffix = { Text(Currencies.symbol()) },
        supportingText = supportingText?.let { { Text(it) } },
        isError = isError,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        shape = shape,
        modifier = modifier.fillMaxWidth(),
    )
}

/** Opciones en píldoras, para elegir una o varias. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> ChoiceChips(options: List<T>, isSelected: (T) -> Boolean, label: (T) -> String, modifier: Modifier = Modifier, onClick: (T) -> Unit) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { o -> AppChip(selected = isSelected(o), onClick = { onClick(o) }, label = { Text(label(o)) }) }
    }
}

/** Elegir un icono: una tesela por emoji y la elegida, del color de lo que se edita. */
@Composable
fun EmojiTiles(options: List<String>, selected: String, color: Color, columns: Int = 6, onSelect: (String) -> Unit) {
    TileGrid(count = options.size, columns = columns) { i, tile ->
        val emoji = options[i]
        val chosen = emoji == selected
        Tile(tile.semantics { this.selected = chosen }, onClick = { onSelect(emoji) }, color = if (chosen) toneOf(color).container else MaterialTheme.controlSurface) {
            Box(Modifier.fillMaxWidth().height(48.dp), contentAlignment = Alignment.Center) { Text(emoji, fontSize = 22.sp) }
        }
    }
}

/** Elegir una de pocas opciones que merecen su icono: una tesela por opción. */
@Composable
fun ChoiceTiles(options: List<Pair<ImageVector, String>>, selected: Int, onSelect: (Int) -> Unit, columns: Int = options.size) {
    TileGrid(count = options.size, columns = columns) { i, tile ->
        val chosen = i == selected
        val ink = if (chosen) MaterialTheme.app.onSelected else MaterialTheme.colorScheme.onSurface
        Tile(tile.semantics { this.selected = chosen }, onClick = { onSelect(i) }, color = if (chosen) MaterialTheme.app.selected else MaterialTheme.controlSurface) {
            Column(Modifier.fillMaxWidth().heightIn(min = 78.dp).padding(12.dp), verticalArrangement = Arrangement.SpaceBetween) {
                Icon(options[i].first, contentDescription = null, tint = ink, modifier = Modifier.size(22.dp))
                Text(options[i].second, style = MaterialTheme.typography.labelLarge, color = ink, modifier = Modifier.padding(top = 10.dp))
            }
        }
    }
}

/** Una acción sobre lo que se está editando. */
class SheetAction(val icon: ImageVector, val label: String, val danger: Boolean = false, val onClick: () -> Unit)

/** Lo que se puede hacer con lo que se está editando, al final de su hoja: una tesela por acción. */
@Composable
fun SheetActions(actions: List<SheetAction>, modifier: Modifier = Modifier) {
    if (actions.isEmpty()) return
    val columns = when (actions.size) { 1 -> 1; 2, 4 -> 2; else -> 3 }
    TileGrid(count = actions.size, columns = columns, modifier = modifier.padding(top = 22.dp, bottom = 6.dp)) { i, tile ->
        val a = actions[i]
        ActionTile(a.icon, a.label, tile, danger = a.danger, onClick = a.onClick)
    }
}

/** «¿Seguro?» antes de algo que no se puede deshacer. */
@Composable
fun ConfirmDialog(
    title: String,
    text: String?,
    onDismiss: () -> Unit,
    confirm: String = tr("Eliminar", "Delete"),
    danger: Boolean = true,
    onConfirm: () -> Unit,
) {
    AppDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = text?.let { { Text(it) } },
        confirmButton = {
            QuietButton(onClick = { onDismiss(); onConfirm() }) {
                Text(confirm, color = if (danger) MaterialTheme.colorScheme.error else Color.Unspecified)
            }
        },
        dismissButton = { QuietButton(onClick = onDismiss) { Text(tr("Cancelar", "Cancel")) } },
    )
}

/** Tesela de una hoja que se enciende y se apaga: del tono de los campos. */
@Composable
internal fun SheetSwitch(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) =
    SwitchRow(title, subtitle, checked, color = MaterialTheme.controlSurface, onChange = onChange)

/** La moneda de un importe ([sign]: «€», «USD»), como botón: se toca para elegir otra. */
@Composable
internal fun CurrencyButton(currency: String, sign: String, style: TextStyle, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val description = tr("Moneda: $currency. Cambiar moneda", "Currency: $currency. Change currency")
    Box {
        Row(
            Modifier
                .clip(MaterialTheme.shapes.small)
                .background(MaterialTheme.controlSurface)
                .clickable(role = Role.Button) { open = true }
                .semantics { contentDescription = description }
                .heightIn(min = 48.dp)
                .padding(start = 12.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(sign, style = style, maxLines = 1, softWrap = false)
            Icon(AppIcons.Down, contentDescription = null, tint = style.color, modifier = Modifier.padding(start = 4.dp).size(16.dp))
        }
        AppMenu(expanded = open, onDismissRequest = { open = false }) {
            (listOf(Currencies.base to Currencies.mainName()) + Currencies.all.map { it.code to it.name }).forEach { (code, name) ->
                DropdownMenuItem(
                    text = { Text("$code · $name") },
                    onClick = {
                        onPick(code)
                        open = false
                    },
                )
            }
        }
    }
}
