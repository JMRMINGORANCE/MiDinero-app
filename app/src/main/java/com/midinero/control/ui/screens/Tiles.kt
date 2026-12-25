package com.midinero.control.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridScope
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.midinero.control.ui.theme.AppIcons
import com.midinero.control.ui.theme.Grout
import com.midinero.control.ui.theme.TileInner
import com.midinero.control.ui.theme.TileOuter

// Las teselas: grupos, rejillas y filas unidas por la junta, y las listas de pantalla completa.

/** Con la letra del sistema muy grande, lo que iba en columnas se apila. */
@Composable
@ReadOnlyComposable
fun largeText(): Boolean = LocalDensity.current.fontScale >= 1.5f

/** Lo que tapan por abajo la barra flotante o la del sistema: las listas llegan hasta el borde y dejan este margen. */
val LocalBottomInset = compositionLocalOf { 0.dp }

/** Márgenes de una lista a pantalla completa. [bottom] se suma a lo que tapen las barras; con botón flotante, 96 dp. */
@Composable
fun screenPadding(top: Dp = 0.dp, bottom: Dp = 28.dp, sides: Dp = 16.dp): PaddingValues =
    PaddingValues(start = sides, end = sides, top = top, bottom = bottom + LocalBottomInset.current)

/**
 * Pantalla hecha de bloques: una columna en el móvil y dos en pantallas anchas (plegable abierto, tablet), donde cada
 * bloque va a la columna que lleve menos altura. [content] recibe si va a dos columnas.
 */
@Composable
fun ScreenGrid(
    modifier: Modifier = Modifier,
    state: LazyStaggeredGridState = rememberLazyStaggeredGridState(),
    bottom: Dp = 28.dp,
    content: LazyStaggeredGridScope.(wide: Boolean) -> Unit,
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val wide = maxWidth >= 680.dp
        LazyVerticalStaggeredGrid(
            columns = StaggeredGridCells.Fixed(if (wide) 2 else 1),
            state = state,
            contentPadding = screenPadding(bottom = bottom),
            verticalItemSpacing = 14.dp,
            horizontalArrangement = Arrangement.spacedBy(18.dp),
        ) { content(wide) }
    }
}

/** Lo que se desplaza por encima de unos botones fijos se funde con el fondo ([color]) en vez de cortarse a pico. */
fun Modifier.fadeBottom(color: Color, height: Dp = 28.dp): Modifier = drawWithContent {
    drawContent()
    val top = size.height - height.toPx()
    drawRect(Brush.verticalGradient(listOf(color.copy(alpha = 0f), color), startY = top, endY = size.height), topLeft = Offset(0f, top))
}

/** Un bloque de una [ScreenGrid] que ocupa todo el ancho: la cabecera, un aviso… */
fun LazyStaggeredGridScope.fullLine(key: Any, content: @Composable () -> Unit) =
    item(key = key, span = StaggeredGridItemSpan.FullLine) { content() }

/** Grupo de teselas apiladas: esquinas grandes por fuera y junta fina entre ellas. */
@Composable
fun TileGroup(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(MaterialTheme.shapes.large),
        verticalArrangement = Arrangement.spacedBy(Grout),
        content = content,
    )
}

/** Una tesela: su fondo, sus esquinas (pequeñas: las grandes las pone el grupo) y, si se puede tocar, su respuesta. */
@Composable
fun Tile(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    color: Color = MaterialTheme.colorScheme.surfaceContainerLowest,
    shape: Shape = RoundedCornerShape(TileInner),
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .clip(shape)
            .background(color)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier),
    ) { CompositionLocalProvider(LocalOnTile provides true) { content() } }
}

/**
 * Las esquinas de una pieza que pinta su propio borde (un campo al enfocarlo), según por qué lados da al exterior de
 * su grupo: grandes por fuera y pequeñas hacia las demás.
 */
fun tileShape(top: Boolean = false, bottom: Boolean = false, start: Boolean = true, end: Boolean = true): Shape {
    fun corner(outer: Boolean) = if (outer) TileOuter else TileInner
    return RoundedCornerShape(topStart = corner(top && start), topEnd = corner(top && end), bottomEnd = corner(bottom && end), bottomStart = corner(bottom && start))
}

/**
 * Rejilla de [count] teselas con [columns] por fila, la junta entre ellas y las esquinas grandes solo por fuera.
 * Si la última fila queda incompleta, sus teselas se reparten el ancho.
 */
@Composable
fun TileGrid(count: Int, columns: Int, modifier: Modifier = Modifier, tile: @Composable RowScope.(Int, Modifier) -> Unit) {
    TileGroup(modifier) { TileRows(count, columns, tile) }
}

/**
 * Las filas de una [TileGrid], para juntarlas con otras teselas en un mismo [TileGroup]. Con la letra muy grande, lo
 * que iba a dos o tres por fila va a una o dos, para no partir palabras.
 */
@Composable
fun TileRows(count: Int, columns: Int, tile: @Composable RowScope.(Int, Modifier) -> Unit) {
    val perRow = if (columns <= 3 && largeText()) (columns + 1) / 2 else columns
    (0 until count).chunked(perRow).forEach { row ->
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(Grout)) {
            row.forEach { i -> tile(i, Modifier.weight(1f).fillMaxHeight()) }
        }
    }
}

/** Grupo de opciones con título: cada fila es una tesela. */
@Composable
fun MenuGroup(title: String?, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    if (title == null) TileGroup(modifier, content) else Section(title, modifier) { TileGroup(content = content) }
}

/** Fila de menú: icono de color, título, subtítulo y flecha (o lo que se ponga a la derecha). */
@Composable
fun MenuRow(
    icon: ImageVector,
    color: Color,
    title: String,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Tile(Modifier.fillMaxWidth(), onClick = onClick) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon, color, size = 42.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (subtitle != null) {
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            when {
                trailing != null -> { Spacer(Modifier.width(10.dp)); trailing() }
                onClick != null -> Icon(
                    AppIcons.Right,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 8.dp).size(18.dp),
                )
            }
        }
    }
}

/**
 * Fondo de fila agrupada en una lista perezosa: las filas [index] de [count] son teselas apiladas, con las esquinas
 * grandes arriba en la primera y abajo en la última.
 */
fun Modifier.grouped(index: Int, count: Int): Modifier = composed {
    val top = if (index == 0) TileOuter else TileInner
    val bottom = if (index == count - 1) TileOuter else TileInner
    this
        .padding(horizontal = 16.dp)
        .padding(top = if (index == 0) 0.dp else Grout)
        .clip(RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom))
        .background(MaterialTheme.colorScheme.surfaceContainerLowest)
}

/**
 * Junta entre dos filas de una tarjeta: la parte en dos teselas, con sus esquinas pequeñas. Ocupa todo el ancho, así
 * que va fuera de los márgenes del contenido.
 */
@Composable
fun GroutLine(modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.background) {
    Spacer(
        modifier.fillMaxWidth().height(Grout).drawBehind {
            val r = TileInner.toPx()
            val h = size.height
            val w = size.width
            drawRect(color)
            // Las esquinas redondeadas de las teselas de arriba y de abajo
            fun corner(x: Float, y: Float, dx: Float, dy: Float) {
                val path = Path().apply {
                    moveTo(x, y)
                    lineTo(x + dx * r, y)
                    quadraticTo(x, y, x, y + dy * r)
                    close()
                }
                drawPath(path, color)
            }
            corner(0f, 0f, 1f, -1f)
            corner(w, 0f, -1f, -1f)
            corner(0f, h, 1f, 1f)
            corner(w, h, -1f, 1f)
        },
    )
}

