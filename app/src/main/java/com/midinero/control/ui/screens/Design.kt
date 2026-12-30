package com.midinero.control.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.midinero.control.data.Category
import com.midinero.control.domain.Currencies
import com.midinero.control.domain.Lang
import com.midinero.control.domain.currentPeriod
import com.midinero.control.domain.label
import com.midinero.control.domain.rangeLabel
import com.midinero.control.domain.shortLabel
import com.midinero.control.domain.tr
import com.midinero.control.ui.theme.AppIcons
import com.midinero.control.ui.theme.BudgetColors
import com.midinero.control.ui.theme.Grout
import com.midinero.control.ui.theme.HeroMoneyStyle
import com.midinero.control.ui.theme.LocalDarkTheme
import com.midinero.control.ui.theme.Motif
import com.midinero.control.ui.theme.TileInner
import com.midinero.control.ui.theme.app
import com.midinero.control.ui.theme.tileMotif
import com.midinero.control.ui.theme.toneOf
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import kotlinx.coroutines.launch

// Piezas del diseño de MiDinero: teselas de esquinas grandes sobre un lienzo liso, cifras en negrita y hojas
// inferiores para los editores.

/** Tarjeta de la app: una tesela suelta. Si se puede tocar, se hunde un poco y rebota. */
@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLowest,
    shape: Shape = MaterialTheme.shapes.large,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = CardDefaults.cardColors(containerColor = containerColor)
    val inner: @Composable ColumnScope.() -> Unit = { CompositionLocalProvider(LocalOnTile provides true) { content() } }
    if (onClick != null) {
        val source = remember { MutableInteractionSource() }
        Card(onClick = onClick, modifier = modifier.pressScale(source), shape = shape, colors = colors, interactionSource = source, content = inner)
    } else {
        Card(modifier = modifier, shape = shape, colors = colors, content = inner)
    }
}

/** Tarjeta de la cifra principal de una pantalla: cobalto macizo con un dibujo de azulejo. */
@Composable
fun HeroCard(
    modifier: Modifier = Modifier,
    motif: Motif = Motif.FLOWER,
    /** Con [TileInner] cuando va dentro de un [TileGroup]. */
    shape: Shape = MaterialTheme.shapes.large,
    content: @Composable ColumnScope.() -> Unit,
) {
    val figure = if (LocalDarkTheme.current) Color.Black.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.13f)
    Column(
        modifier
            .clip(shape)
            .background(MaterialTheme.app.action)
            .tileMotif(motif, figure, share = 0.9f, max = 200.dp),
    ) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.app.onAction, LocalOnTile provides true) { content() }
    }
}

/**
 * Cabecera de pantalla: título grande y subtítulo. En las pantallas interiores, el botón de volver y las acciones van
 * en una fila propia encima, para que el título tenga todo el ancho.
 */
@Composable
fun ScreenHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Column(modifier.fillMaxWidth().padding(top = 10.dp, bottom = 6.dp)) {
        if (onBack != null) {
            Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                ActionCluster { RoundAction(AppIcons.Back, tr("Volver", "Back"), onBack) }
                ActionCluster(actions)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.headlineLarge, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.asHeading())
                if (subtitle != null) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
            if (onBack == null) ActionCluster(actions)
        }
    }
}

/** Botones de icono juntos, como teselas de una misma pieza. */
@Composable
fun ActionCluster(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.clip(RoundedCornerShape(16.dp)), horizontalArrangement = Arrangement.spacedBy(Grout), content = content)
}

/** Botón de icono en una tesela, para las acciones de las cabeceras. Va dentro de [ActionCluster]. */
@Composable
fun RoundAction(icon: ImageVector, description: String, onClick: () -> Unit, tint: Color = MaterialTheme.colorScheme.onSurface) {
    val source = remember { MutableInteractionSource() }
    Box(
        Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(TileInner))
            .background(MaterialTheme.controlSurface)
            .clickable(interactionSource = source, indication = ripple(), role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = description, tint = tint, modifier = Modifier.size(22.dp).pressScale(source, 0.86f)) }
}

/** Título de sección sobre el lienzo, con una nota debajo ([hint]) y una acción a la derecha. */
@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, hint: String? = null, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(
        modifier.fillMaxWidth().padding(start = 4.dp, top = 14.dp).heightIn(min = 40.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.asHeading())
            if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (action != null && onAction != null) {
            QuietButton(onClick = onAction) { Text(action) }
        }
    }
}

/** Un bloque de una pantalla: su título sobre el lienzo y, debajo, sus teselas. */
@Composable
fun Section(
    title: String,
    modifier: Modifier = Modifier,
    hint: String? = null,
    action: String? = null,
    onAction: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxWidth()) {
        SectionHeader(title, Modifier.padding(bottom = 8.dp), hint, action, onAction)
        content()
    }
}

/** Selector de mes. */
@Composable
fun MonthSwitcher(month: YearMonth, onPrevious: () -> Unit, onNext: () -> Unit) {
    PeriodStepper(
        month.label(), tr("Mes anterior", "Previous month"), tr("Mes siguiente", "Next month"), onPrevious, onNext,
        canGoNext = month < currentPeriod(), detail = month.rangeLabel(),
    )
}

/** Selector de año. */
@Composable
fun YearSwitcher(year: Int, onPrevious: () -> Unit, onNext: () -> Unit) {
    PeriodStepper(
        "$year", tr("Año anterior", "Previous year"), tr("Año siguiente", "Next year"), onPrevious, onNext,
        canGoNext = year < currentPeriod().year,
    )
}

/** Tres teselas unidas: el periodo que se está viendo entre las dos flechas. */
@Composable
internal fun PeriodStepper(
    title: String,
    previousLabel: String,
    nextLabel: String,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    canGoNext: Boolean,
    detail: String? = null,
) {
    Row(
        Modifier.height(IntrinsicSize.Min).clip(RoundedCornerShape(16.dp)),
        horizontalArrangement = Arrangement.spacedBy(Grout),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PeriodArrow(AppIcons.Left, previousLabel, enabled = true, onPrevious)
        // Región viva: TalkBack anuncia el periodo nuevo al cambiarlo.
        Column(
            Modifier
                .fillMaxHeight()
                .background(MaterialTheme.controlSurface, RoundedCornerShape(TileInner))
                .padding(horizontal = 16.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            if (detail != null) Text(detail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        PeriodArrow(AppIcons.Right, nextLabel, enabled = canGoNext, onNext)
    }
}

@Composable
private fun PeriodArrow(icon: ImageVector, description: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxHeight()
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .clip(RoundedCornerShape(TileInner))
            .background(MaterialTheme.controlSurface)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            description,
            Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.3f),
        )
    }
}

/** Selector segmentado: una tesela por opción y un bloque de tinta que se desliza hasta la elegida. */
@Composable
fun SegmentedTabs(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier.fillMaxWidth().height(48.dp)) {
        val haptics = rememberHaptics()
        val outer = RoundedCornerShape(17.dp)
        val segment = (maxWidth - Grout * (options.size - 1)) / options.size
        val offset by animateDpAsState((segment + Grout) * selected, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow), label = "segment")
        val surface = MaterialTheme.controlSurface
        Row(Modifier.fillMaxSize().clip(outer), horizontalArrangement = Arrangement.spacedBy(Grout)) {
            repeat(options.size) { Box(Modifier.weight(1f).fillMaxHeight().background(surface, RoundedCornerShape(TileInner))) }
        }
        Box(
            Modifier
                // Con lambda, la animación solo recoloca el bloque sin recomponer
                .offset { IntOffset(offset.roundToPx(), 0) }
                .width(segment)
                .fillMaxHeight()
                .background(MaterialTheme.app.selected, outer),
        )
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(Grout)) {
            options.forEachIndexed { i, label ->
                val active = i == selected
                val color by animateColorAsState(
                    if (active) MaterialTheme.app.onSelected else MaterialTheme.colorScheme.onSurface,
                    label = "segmentText",
                )
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(outer)
                        .clickable {
                            if (i != selected) haptics.tick()
                            onSelect(i)
                        }
                        .semantics {
                            role = Role.Tab
                            this.selected = active
                        }
                        .padding(horizontal = 6.dp),
                    contentAlignment = Alignment.Center,
                ) { FitText(label, MaterialTheme.typography.titleSmall, color = color) }
            }
        }
    }
}

/** Icono sobre una tesela pequeña del color de su sección. */
@Composable
fun IconBadge(icon: ImageVector, color: Color, size: Dp = 44.dp) {
    val tone = toneOf(color)
    Box(
        Modifier
            .size(size)
            .background(tone.container, RoundedCornerShape(size * 0.32f))
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tone.content, modifier = Modifier.size(size * 0.52f))
    }
}

/** Barra de progreso para límites y presupuestos: la pista es el mismo color, aguado. */
@Composable
fun BudgetBar(ratio: Float, color: Color, modifier: Modifier = Modifier, height: Int = 10) {
    val value = ratio.coerceIn(0f, 1f)
    val track = color.copy(alpha = 0.18f)
    Spacer(
        modifier
            .fillMaxWidth()
            .height(height.dp)
            .semantics { progressBarRangeInfo = ProgressBarRangeInfo(value, 0f..1f) }
            .drawBehind {
                val radius = CornerRadius(size.height / 2)
                drawRoundRect(track, cornerRadius = radius)
                if (value > 0f) drawRoundRect(color, size = size.copy(width = (size.width * value).coerceAtLeast(size.height)), cornerRadius = radius)
            },
    )
}

/** Color de un límite según lo gastado: verde, ámbar desde el 80 % y rojo al pasarse. */
@Composable
@ReadOnlyComposable
fun limitColor(ratio: Float): Color = when {
    ratio > 1f -> BudgetColors.over
    ratio >= 0.8f -> BudgetColors.warning
    else -> BudgetColors.ok
}

/** Etiqueta pequeña del color de lo que nombra. */
@Composable
fun Pill(text: String, color: Color, modifier: Modifier = Modifier) {
    val tone = toneOf(color)
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = tone.content,
        modifier = modifier
            .background(tone.container, MaterialTheme.shapes.extraSmall)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

/** Estado vacío amable: un trozo de mosaico con su emoji, título y una explicación de qué hacer. */
@Composable
fun EmptyState(
    emoji: String,
    title: String,
    text: String,
    modifier: Modifier = Modifier,
    action: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier.fillMaxWidth().appearLate().padding(horizontal = 24.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        MosaicArt(emoji)
        Spacer(Modifier.height(20.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 420.dp),
        )
        if (action != null && onAction != null) {
            Spacer(Modifier.height(18.dp))
            AppButton(onClick = onAction) { Text(action) }
        }
    }
}

/**
 * Hoja que sube desde abajo, con título, contenido desplazable y botón principal fijo. Con [showTitle] false el título
 * solo se lee en voz alta (cuando lo primero de la hoja ya dice qué es).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorSheet(
    title: String,
    onDismiss: () -> Unit,
    primaryText: String,
    primaryEnabled: Boolean,
    onPrimary: () -> Unit,
    closeOnPrimary: Boolean = true,
    showTitle: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    AppSheet(onDismissRequest = onDismiss, sheetState = state) {
        Column(Modifier.fillMaxWidth().imePadding().navigationBarsPadding().semantics { paneTitle = title }) {
            if (showTitle) Text(
                title,
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(horizontal = 22.dp).padding(bottom = 12.dp).asHeading(),
            )
            Column(
                Modifier.weight(1f, fill = false).fadeBottom(MaterialTheme.app.sheet, 20.dp).verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
                content = content,
            )
            AppButton(
                onClick = {
                    haptics.confirm()
                    onPrimary()
                    if (closeOnPrimary) scope.launch { state.hide() }.invokeOnCompletion { onDismiss() }
                },
                enabled = primaryEnabled,
                modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 12.dp).heightIn(min = 58.dp),
            ) { Text(primaryText, style = MaterialTheme.typography.titleLarge) }
        }
    }
}

/** Lo que mide la moneda respecto a la cifra en un [AmountField]: un símbolo («€») va más grande que un código («USD»). */
private fun suffixScale(suffix: String) = if (suffix.length > 1) 0.36f else 0.55f

/**
 * Importe enorme y centrado, sin marco: la cifra es la protagonista y encoge lo justo para caber entera.
 * [suffix] es la moneda; [currencyButton] la sustituye por un botón para cambiarla (recibe su estilo de letra).
 */
@Composable
fun AmountField(
    value: String,
    onValueChange: (String) -> Unit,
    isError: Boolean,
    modifier: Modifier = Modifier,
    suffix: String = Currencies.symbol(),
    label: String = tr("Importe", "Amount"),
    focusRequester: FocusRequester? = null,
    supportingText: String? = null,
    currencyButton: (@Composable (TextStyle) -> Unit)? = null,
) {
    val focus = focusRequester ?: remember { FocusRequester() }
    val scheme = MaterialTheme.colorScheme
    val placeholder = if (Lang.english) "0.00" else "0,00"
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            // Tocar cerca de la cifra también la edita (sin semántica: para los lectores de pantalla solo existe el campo)
            .pointerInput(Unit) { detectTapGestures { runCatching { focus.requestFocus() } } },
    ) {
        val around = if (currencyButton != null) 58.dp else 16.dp
        val size = amountSize(value.ifEmpty { placeholder }, suffix, maxWidth - around)
        val style = HeroMoneyStyle.copy(fontSize = size, color = if (isError) scheme.error else scheme.onSurface)
        val suffixStyle = style.copy(fontSize = size * suffixScale(suffix), color = scheme.primary)
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BasicTextField(
                    value = value,
                    onValueChange = { onValueChange(it.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(12)) },
                    textStyle = style,
                    singleLine = true,
                    cursorBrush = SolidColor(scheme.primary),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                    modifier = Modifier
                        .alignByBaseline()
                        .width(IntrinsicSize.Min)
                        .focusRequester(focus)
                        .semantics { contentDescription = label },
                    decorationBox = { inner ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (value.isEmpty()) {
                                Text(
                                    placeholder,
                                    style = style.copy(color = scheme.onSurfaceVariant.copy(alpha = 0.4f)),
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                            inner()
                        }
                    },
                )
                Box(Modifier.alignByBaseline()) {
                    if (currencyButton != null) currencyButton(suffixStyle) else Text(suffix, style = suffixStyle)
                }
            }
            if (supportingText != null) {
                Text(
                    supportingText,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isError) scheme.error else scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/** Tamaño de letra con el que la cifra y su moneda caben en [width]: 72 sp o, si no llega, lo que quepa. */
@Composable
private fun amountSize(value: String, suffix: String, width: Dp): TextUnit {
    val measurer = rememberTextMeasurer()
    val full = 72.sp
    val natural = measurer.measure(value, HeroMoneyStyle.copy(fontSize = full), softWrap = false, maxLines = 1).size.width +
        measurer.measure(suffix, HeroMoneyStyle.copy(fontSize = full * suffixScale(suffix)), softWrap = false, maxLines = 1).size.width
    val room = with(LocalDensity.current) { width.toPx() }
    return full * (room / natural).coerceIn(0.3f, 1f)
}

/** Explicación corta bajo un campo, un grupo de píldoras o una acción de una hoja. */
@Composable
fun FieldHint(text: String, modifier: Modifier = Modifier, error: Boolean = false) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(horizontal = 2.dp, vertical = 6.dp),
    )
}

/** De dónde sale o qué significa lo que se está editando: una línea sobre cobalto aguado, arriba de la hoja. */
@Composable
fun SheetNote(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 10.dp)
            .background(MaterialTheme.app.wash, MaterialTheme.shapes.small)
            .padding(horizontal = 14.dp, vertical = 9.dp),
    )
}

/** Etiqueta encima de un grupo de campos del editor. */
@Composable
fun FieldLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(start = 2.dp, top = 18.dp, bottom = 8.dp).asHeading(),
    )
}

/**
 * Categorías seleccionables con su icono y color. Con [onCreate] aparece «+ Nueva» para crear una categoría
 * personalizada sin salir del editor; [onCreate] recibe la categoría y devuelve su id (null si el nombre ya existe),
 * y la nueva queda elegida.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CategoryPicker(
    categories: List<Category>,
    selectedId: Long?,
    onCreate: ((Category, (Long?) -> Unit) -> Unit)? = null,
    isIncome: Boolean = false,
    onSelect: (Long?) -> Unit,
) {
    var creating by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    // Las ocultas no se ofrecen, salvo la que ya tiene el movimiento
    val available = categories.filter { !it.hidden || it.id == selectedId }
    // Con muchas categorías, primero las más usadas y el resto en «Todas»
    val usage by com.midinero.control.data.CategoryUsageState.counts.collectAsState()
    var showAll by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val compact = available.size >= com.midinero.control.domain.CategoryUsage.COMPACT_FROM
    val shown = when {
        !compact -> available
        !showAll -> com.midinero.control.domain.CategoryUsage.compact(available, usage, selectedId)
        query.isBlank() -> available
        else -> com.midinero.control.domain.Categorizer.normalize(query).let { q ->
            available.filter { com.midinero.control.domain.Categorizer.normalize(it.name).contains(q) || it.id == selectedId }
        }
    }
    if (compact && showAll && available.size > 15) {
        AppField(
            value = query,
            onValueChange = { query = it.take(40) },
            placeholder = { Text(tr("Buscar categoría", "Search category")) },
            leadingIcon = { Icon(AppIcons.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        )
    }
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        shown.forEach { cat ->
            val selected = selectedId == cat.id
            val tone = toneOf(cat)
            val background by animateColorAsState(if (selected) tone.container else MaterialTheme.controlSurface, label = "category")
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(MaterialTheme.shapes.small)
                    .background(background)
                    .clickable { onSelect(if (selected) null else cat.id) }
                    .semantics {
                        role = Role.Checkbox
                        this.selected = selected
                    }
                    .padding(horizontal = 12.dp, vertical = 11.dp),
            ) {
                Text(cat.emoji, fontSize = 16.sp)
                Spacer(Modifier.width(7.dp))
                Text(
                    cat.name,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (selected) tone.content else MaterialTheme.colorScheme.onSurface,
                )
                if (selected) {
                    Spacer(Modifier.width(6.dp))
                    Icon(AppIcons.Check, contentDescription = null, Modifier.size(14.dp), tint = tone.content)
                }
            }
        }
        if (compact) {
            PickerAction(
                if (showAll) tr("Solo las más usadas", "Most used only") else tr("Todas (${available.size})", "All (${available.size})"),
                if (showAll) AppIcons.Up else AppIcons.Down,
            ) { showAll = !showAll; query = "" }
        }
        if (onCreate != null) {
            PickerAction(tr("Nueva", "New"), AppIcons.Add, description = tr("Nueva categoría", "New category")) { creating = true }
        }
    }
    if (creating && onCreate != null) {
        CategoryDialog(
            category = null,
            onDismiss = { creating = false },
            onSave = { cat ->
                onCreate(cat) { id ->
                    if (id != null) {
                        creating = false
                        onSelect(id)
                    } else {
                        android.widget.Toast.makeText(
                            context,
                            tr("Ya hay una categoría con ese nombre", "A category with that name already exists"),
                            android.widget.Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
            },
            onDelete = null,
            isIncome = isIncome,
        )
    }
}

/** Acción al final de un selector (crear, ver todas): solo borde, para no confundirla con una opción. */
@Composable
private fun PickerAction(text: String, icon: ImageVector, description: String? = null, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(MaterialTheme.shapes.small)
            .border(1.5.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.small)
            .clickable(onClick = onClick)
            .semantics {
                role = Role.Button
                if (description != null) contentDescription = description
            }
            .padding(horizontal = 12.dp, vertical = 11.dp),
    ) {
        Icon(icon, contentDescription = null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    }
}

/**
 * Selector de fecha con atajos: Hoy, Ayer u otra; si se pide, también la hora. Una fila de teselas con la elegida en tinta.
 */
@Composable
fun DateSelector(
    date: LocalDate,
    onChange: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    allowFuture: Boolean = false,
    time: LocalTime? = null,
    onPickTime: (() -> Unit)? = null,
    /** Esquinas de la fila; dentro de un [TileGroup] las pone el grupo. */
    shape: Shape = RoundedCornerShape(16.dp),
) {
    var showPicker by remember { mutableStateOf(false) }
    val today = LocalDate.now()
    val other = date != today && date != today.minusDays(1)
    Row(
        modifier.fillMaxWidth().height(IntrinsicSize.Min).clip(shape),
        horizontalArrangement = Arrangement.spacedBy(Grout),
    ) {
        ChoiceTile(tr("Hoy", "Today"), date == today, Modifier.weight(1f)) { onChange(today) }
        ChoiceTile(tr("Ayer", "Yesterday"), date == today.minusDays(1), Modifier.weight(1f)) { onChange(today.minusDays(1)) }
        ChoiceTile(
            if (other) date.shortLabel() else tr("Otra", "Other"), other, Modifier.weight(1.25f),
            icon = AppIcons.CalendarBlank, description = if (other) null else tr("Otra fecha", "Other date"),
        ) { showPicker = true }
        if (time != null && onPickTime != null) {
            val label = "%02d:%02d".format(time.hour, time.minute)
            ChoiceTile(label, false, Modifier.weight(1.1f), icon = AppIcons.Clock, description = tr("Hora: $label", "Time: $label"), onClick = onPickTime)
        }
    }
    if (showPicker) {
        DatePickerModal(
            initial = date,
            onDismiss = { showPicker = false },
            onPicked = {
                onChange(if (!allowFuture && it.isAfter(today)) today else it)
                showPicker = false
            },
        )
    }
}

/** Una opción de una fila de teselas unidas: de tinta si es la elegida. */
@Composable
private fun ChoiceTile(text: String, selected: Boolean, modifier: Modifier, icon: ImageVector? = null, description: String? = null, onClick: () -> Unit) {
    val background by animateColorAsState(if (selected) MaterialTheme.app.selected else MaterialTheme.controlSurface, label = "choice")
    val ink = if (selected) MaterialTheme.app.onSelected else MaterialTheme.colorScheme.onSurface
    Row(
        modifier
            .fillMaxHeight()
            .heightIn(min = 50.dp)
            .clip(RoundedCornerShape(TileInner))
            .background(background)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { if (description != null) contentDescription = description }
            .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Con la letra muy grande, el sitio es para el texto: la hora no cabía entera
        if (icon != null && !largeText()) {
            Icon(icon, contentDescription = null, Modifier.size(18.dp), tint = ink)
            Spacer(Modifier.width(5.dp))
        }
        FitText(text, MaterialTheme.typography.labelLarge, color = ink)
    }
}

/** Una acción sobre lo que se está viendo (duplicar, compartir, borrar…), para una [TileGrid]. */
@Composable
fun ActionTile(icon: ImageVector, label: String, modifier: Modifier = Modifier, danger: Boolean = false, onClick: () -> Unit) {
    val ink = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Tile(modifier, onClick = onClick, color = MaterialTheme.controlSurface) {
        Column(
            Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(horizontal = 6.dp, vertical = 11.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(22.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, color = ink, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 5.dp))
        }
    }
}
