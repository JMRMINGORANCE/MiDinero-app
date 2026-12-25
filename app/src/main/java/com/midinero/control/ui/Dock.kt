package com.midinero.control.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.midinero.control.domain.tr
import com.midinero.control.ui.screens.FitText
import com.midinero.control.ui.screens.pressScale
import com.midinero.control.ui.screens.rememberHaptics
import com.midinero.control.ui.theme.AppIcons
import com.midinero.control.ui.theme.Navy
import com.midinero.control.ui.theme.app

// Navegación principal: la barra flotante de abajo y, en pantallas anchas, la misma barra puesta de pie al lado.

/** Las cuatro pestañas de la app. */
internal enum class Tab(
    val route: String,
    private val es: String,
    private val en: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
) {
    HOME("home", "Inicio", "Home", AppIcons.Home, AppIcons.HomeFill),
    EXPENSES("expenses", "Actividad", "Activity", AppIcons.Receipt, AppIcons.ReceiptFill),
    STATS("stats", "Análisis", "Insights", AppIcons.Bars, AppIcons.BarsFill),
    MORE("more", "Más", "More", AppIcons.Grid, AppIcons.GridFill);

    val label: String get() = tr(es, en)
}

/** Lo que tapa la barra flotante por abajo, sin contar la barra del sistema. */
internal val DockSpace = 68.dp + 10.dp

private val DockShape = RoundedCornerShape(26.dp)
private val PillShape = RoundedCornerShape(20.dp)

/** Barra flotante: las pestañas en una pieza y, aparte, el botón de añadir. La lista se desvanece al pasar por debajo. */
@Composable
internal fun Dock(currentRoute: String?, onSelect: (Tab) -> Unit, onAdd: () -> Unit, modifier: Modifier = Modifier) {
    val canvas = MaterialTheme.colorScheme.background
    Row(
        modifier
            .fillMaxWidth()
            // Del todo opaco antes de que acabe la barra: nada se transparenta detrás de los botones del sistema
            .drawBehind { drawRect(Brush.verticalGradient(listOf(canvas.copy(alpha = 0f), canvas.copy(alpha = 0.85f), canvas), endY = 80.dp.toPx())) }
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 26.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BoxWithConstraints(Modifier.weight(1f).height(68.dp).dockSurface()) {
            val slot = (maxWidth - 12.dp) / Tab.entries.size
            SelectedPill(currentRoute) { x -> Modifier.offset { IntOffset((6.dp + slot * x).roundToPx(), 0) }.padding(vertical = 6.dp).width(slot).fillMaxHeight() }
            Row(Modifier.fillMaxSize().padding(6.dp).selectableGroup()) {
                Tab.entries.forEach { DockItem(it, it.route == currentRoute, onSelect, Modifier.weight(1f).fillMaxHeight()) }
            }
        }
        AddButton(68.dp, onAdd)
    }
}

/** La misma barra, de pie, para tablets, plegables abiertos y el móvil en horizontal. */
@Composable
internal fun SideDock(currentRoute: String?, onSelect: (Tab) -> Unit, onAdd: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier
            .fillMaxHeight()
            .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Vertical))
            .verticalScroll(rememberScrollState())
            .padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AddButton(74.dp, onAdd, height = 60.dp)
        Spacer(Modifier.height(10.dp))
        val slot = 58.dp
        Box(Modifier.width(74.dp).height(slot * Tab.entries.size + 12.dp).dockSurface()) {
            SelectedPill(currentRoute) { x -> Modifier.offset { IntOffset(0, (6.dp + slot * x).roundToPx()) }.padding(horizontal = 6.dp).height(slot).fillMaxWidth() }
            Column(Modifier.fillMaxSize().padding(6.dp).selectableGroup()) {
                Tab.entries.forEach { DockItem(it, it.route == currentRoute, onSelect, Modifier.height(slot).fillMaxWidth()) }
            }
        }
    }
}

@Composable
private fun Modifier.dockSurface(): Modifier = this
    .shadow(16.dp, DockShape, ambientColor = Navy.copy(alpha = 0.5f), spotColor = Navy.copy(alpha = 0.5f))
    .clip(DockShape)
    .background(MaterialTheme.app.dock)
    .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f), DockShape)

/** Píldora de la pestaña activa, que se desliza de una a otra. [place] la coloca en la posición (0 a 3, con decimales al moverse). */
@Composable
private fun SelectedPill(currentRoute: String?, place: (Float) -> Modifier) {
    val index = Tab.entries.indexOfFirst { it.route == currentRoute }
    if (index < 0) return
    val x by animateFloatAsState(index.toFloat(), spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow), label = "dockPill")
    Box(place(x).background(MaterialTheme.app.wash, PillShape))
}

@Composable
private fun DockItem(tab: Tab, selected: Boolean, onSelect: (Tab) -> Unit, modifier: Modifier) {
    val haptics = rememberHaptics()
    val tint by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        label = "dockItem",
    )
    val lift by animateDpAsState(if (selected) 24.dp else 22.dp, spring(dampingRatio = 0.5f), label = "dockIcon")
    Column(
        modifier
            .clip(PillShape)
            .selectable(selected = selected, role = Role.Tab, onClick = {
                haptics.tick()
                onSelect(tab)
            })
            .padding(horizontal = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
            Icon(if (selected) tab.selectedIcon else tab.icon, contentDescription = null, tint = tint, modifier = Modifier.size(lift))
        }
        Spacer(Modifier.height(2.dp))
        // La barra no crece con la letra del sistema: su texto, solo hasta donde cabe entero
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.15f))) {
            FitText(tab.label, MaterialTheme.typography.labelSmall, color = tint)
        }
    }
}

/** El «+»: una tesela de cobalto. Al pulsarla se hunde y gira la cruz. */
@Composable
private fun AddButton(width: Dp, onAdd: () -> Unit, height: Dp = width) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val turn by animateFloatAsState(if (pressed) 90f else 0f, spring(dampingRatio = 0.6f), label = "add")
    val label = tr("Añadir gasto", "Add expense")
    val colors = MaterialTheme.app
    Box(
        Modifier
            .pressScale(source, 0.92f)
            .size(width, height)
            .shadow(14.dp, DockShape, ambientColor = colors.action, spotColor = colors.action)
            .clip(DockShape)
            .background(colors.action)
            .clickable(interactionSource = source, indication = ripple(color = colors.onAction), onClick = onAdd)
            .semantics {
                contentDescription = label
                role = Role.Button
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(AppIcons.Add, contentDescription = null, tint = colors.onAction, modifier = Modifier.size(30.dp).graphicsLayer { rotationZ = turn })
    }
}

/** Avisos breves («Apuntado…», «Deshacer»): una tesela de tinta por encima de la barra. */
@Composable
internal fun AppSnackbarHost(state: SnackbarHostState, modifier: Modifier = Modifier) {
    SnackbarHost(state, modifier) { data ->
        Snackbar(
            snackbarData = data,
            modifier = Modifier.padding(horizontal = 4.dp),
            shape = MaterialTheme.shapes.medium,
            containerColor = MaterialTheme.colorScheme.inverseSurface,
            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            actionColor = MaterialTheme.colorScheme.inversePrimary,
        )
    }
}
