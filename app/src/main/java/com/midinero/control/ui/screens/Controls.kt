package com.midinero.control.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.SheetState
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.midinero.control.domain.tr
import com.midinero.control.ui.theme.app

// Controles de MiDinero. Envuelven los de Material para que toda la app comparta forma, color y tacto:
// botones de esquinas suaves en cobalto, píldoras y campos que son teselas, hojas y diálogos lisos.

/** true dentro de una tesela: lo que va encima usa el tono siguiente para distinguirse del fondo. */
val LocalOnTile = compositionLocalOf { false }

/** Fondo de un control (campo, píldora, selector) según esté sobre el lienzo o dentro de una tesela. */
@Suppress("UnusedReceiverParameter")
val MaterialTheme.controlSurface: Color
    @Composable @ReadOnlyComposable
    get() = if (LocalOnTile.current) colorScheme.surfaceContainerHigh else colorScheme.surfaceContainerLowest

/** Botón principal: cobalto macizo. Uno por pantalla o tarjeta. */
@Composable
fun AppButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 22.dp, vertical = 12.dp),
    content: @Composable RowScope.() -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val colors = MaterialTheme.app
    Button(
        onClick = onClick,
        modifier = modifier.pressScale(source).heightIn(min = 48.dp),
        enabled = enabled,
        shape = MaterialTheme.shapes.medium,
        colors = ButtonDefaults.buttonColors(
            containerColor = colors.action,
            contentColor = colors.onAction,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
        ),
        elevation = null,
        contentPadding = contentPadding,
        interactionSource = source,
    ) { ProvideTextStyle(MaterialTheme.typography.titleMedium) { content() } }
}

/** Botón secundario: cobalto aguado con texto de tinta. */
@Composable
fun TonalButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
    content: @Composable RowScope.() -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        modifier = modifier.pressScale(source).heightIn(min = 48.dp),
        enabled = enabled,
        shape = MaterialTheme.shapes.medium,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.app.wash,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
        ),
        elevation = null,
        contentPadding = contentPadding,
        interactionSource = source,
    ) { ProvideTextStyle(MaterialTheme.typography.titleSmall) { content() } }
}

/** Botón de solo texto, para acciones menores y para los diálogos. */
@Composable
fun QuietButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
    content: @Composable RowScope.() -> Unit,
) {
    TextButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shape = MaterialTheme.shapes.small,
        contentPadding = contentPadding,
        content = content,
    )
}

/** Píldora para elegir o filtrar: tesela pequeña que se rellena de tinta al elegirla. */
@Composable
fun AppChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
) {
    val source = remember { MutableInteractionSource() }
    val container by animateColorAsState(if (selected) MaterialTheme.app.selected else MaterialTheme.controlSurface, label = "chip")
    val content = if (selected) MaterialTheme.app.onSelected else MaterialTheme.colorScheme.onSurface
    val shape = MaterialTheme.shapes.small
    // La zona táctil mide 48 dp aunque la píldora sea más baja
    Box(
        modifier
            .defaultMinSize(minWidth = 44.dp, minHeight = 48.dp)
            .selectable(selected = selected, interactionSource = source, indication = null, role = Role.Checkbox, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier
                .pressScale(source)
                .clip(shape)
                .background(container)
                .indication(source, ripple())
                .defaultMinSize(minHeight = 40.dp)
                .padding(horizontal = 13.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            CompositionLocalProvider(LocalContentColor provides content) {
                ProvideTextStyle(MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)) {
                    leadingIcon?.let { Box(Modifier.size(18.dp), contentAlignment = Alignment.Center) { it() } }
                    label()
                    trailingIcon?.let { Box(Modifier.size(16.dp), contentAlignment = Alignment.Center) { it() } }
                }
            }
        }
    }
}

/** Píldora que propone algo (una etiqueta, un comercio): al tocarla lo rellena. */
@Composable
fun HintChip(
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
) = AppChip(selected = false, onClick = onClick, label = label, modifier = modifier, leadingIcon = leadingIcon, trailingIcon = trailingIcon)

/** Interruptor en cobalto, sin borde. */
@Composable
fun AppSwitch(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val scheme = MaterialTheme.colorScheme
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
        colors = SwitchDefaults.colors(
            checkedThumbColor = Color.White,
            checkedTrackColor = MaterialTheme.app.action,
            checkedBorderColor = Color.Transparent,
            uncheckedThumbColor = scheme.surfaceBright,
            uncheckedTrackColor = scheme.outline.copy(alpha = 0.55f),
            uncheckedBorderColor = Color.Transparent,
        ),
        // Con contenido, el botón mide lo mismo apagado que encendido
        thumbContent = { Box(Modifier.size(SwitchDefaults.IconSize)) },
    )
}

/** Diálogo liso de esquinas grandes. */
@Composable
fun AppDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirmButton,
        modifier = modifier,
        dismissButton = dismissButton,
        title = title,
        text = text,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 0.dp,
    )
}

/** Hoja que sube desde abajo, con su tirador. Como mucho llega hasta la barra de estado, sin meterse debajo. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppSheet(onDismissRequest: () -> Unit, sheetState: SheetState = rememberModalBottomSheetState(), content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = Modifier.statusBarsPadding(),
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        containerColor = MaterialTheme.app.sheet,
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 0.dp,
        scrimColor = MaterialTheme.colorScheme.scrim.copy(alpha = 0.5f),
        dragHandle = {
            Box(
                Modifier
                    .padding(top = 12.dp, bottom = 14.dp)
                    .size(width = 44.dp, height = 5.dp)
                    .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), RoundedCornerShape(3.dp)),
            )
        },
    ) {
        CompositionLocalProvider(LocalOnTile provides false) { content() }
    }
}

/** Menú desplegable con las esquinas y la superficie de la app. */
@Composable
fun AppMenu(expanded: Boolean, onDismissRequest: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        shape = MaterialTheme.shapes.medium,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 0.dp,
        shadowElevation = 10.dp,
        content = content,
    )
}

/**
 * Campo de texto: una tesela con la etiqueta dentro, arriba, y el valor debajo. Al escribir en él lo rodea un borde
 * cobalto (rojo si hay un error).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: TextStyle = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
    label: (@Composable () -> Unit)? = null,
    placeholder: (@Composable () -> Unit)? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    prefix: (@Composable () -> Unit)? = null,
    suffix: (@Composable () -> Unit)? = null,
    supportingText: (@Composable () -> Unit)? = null,
    isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1,
    /** Las esquinas; dentro de un [TileGroup], las de una tesela interior. */
    shape: Shape = MaterialTheme.shapes.medium,
) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val colors = fieldColors()
    val content = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
    val errorText = tr("Valor no válido", "Invalid value")
    CompositionLocalProvider(LocalTextSelectionColors provides colors.textSelectionColors) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = modifier
                .semantics { if (isError) error(errorText) }
                .defaultMinSize(minWidth = 64.dp, minHeight = 58.dp),
            enabled = enabled,
            readOnly = readOnly,
            textStyle = LocalTextStyle.current.merge(textStyle).copy(color = content),
            cursorBrush = SolidColor(if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary),
            visualTransformation = visualTransformation,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            interactionSource = source,
            singleLine = singleLine,
            maxLines = maxLines,
            minLines = minLines,
            decorationBox = { inner ->
                TextFieldDefaults.DecorationBox(
                    value = value,
                    innerTextField = inner,
                    enabled = enabled,
                    singleLine = singleLine,
                    visualTransformation = visualTransformation,
                    interactionSource = source,
                    isError = isError,
                    label = label,
                    placeholder = placeholder,
                    leadingIcon = leadingIcon,
                    trailingIcon = trailingIcon,
                    prefix = prefix,
                    suffix = suffix,
                    supportingText = supportingText,
                    colors = colors,
                    container = { FieldContainer(focused, isError, shape) },
                )
            },
        )
    }
}

@Composable
private fun FieldContainer(focused: Boolean, isError: Boolean, shape: Shape) {
    val scheme = MaterialTheme.colorScheme
    val line by animateColorAsState(
        when { isError -> scheme.error; focused -> scheme.primary; else -> Color.Transparent },
        label = "fieldLine",
    )
    val width by animateDpAsState(if (focused || isError) 2.dp else 0.dp, label = "fieldWidth")
    Box(Modifier.background(MaterialTheme.controlSurface, shape).border(width, line, shape))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun fieldColors(): TextFieldColors {
    val scheme = MaterialTheme.colorScheme
    return TextFieldDefaults.colors(
        focusedContainerColor = Color.Transparent,
        unfocusedContainerColor = Color.Transparent,
        errorContainerColor = Color.Transparent,
        disabledContainerColor = Color.Transparent,
        focusedIndicatorColor = Color.Transparent,
        unfocusedIndicatorColor = Color.Transparent,
        errorIndicatorColor = Color.Transparent,
        disabledIndicatorColor = Color.Transparent,
        focusedLabelColor = scheme.primary,
        unfocusedLabelColor = scheme.onSurfaceVariant,
        focusedPlaceholderColor = scheme.onSurfaceVariant,
        unfocusedPlaceholderColor = scheme.onSurfaceVariant,
        focusedLeadingIconColor = scheme.onSurfaceVariant,
        unfocusedLeadingIconColor = scheme.onSurfaceVariant,
        focusedSuffixColor = scheme.onSurfaceVariant,
        unfocusedSuffixColor = scheme.onSurfaceVariant,
    )
}

/** Punto o muestra de color junto a un texto: la identidad de una serie sin teñir las letras. */
@Composable
fun Swatch(color: Color, modifier: Modifier = Modifier) {
    Box(modifier.size(11.dp).background(color, RoundedCornerShape(4.dp)).clearAndSetSemantics { })
}
