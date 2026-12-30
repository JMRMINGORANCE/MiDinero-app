package com.midinero.control.ui.screens

import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.clickable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.midinero.control.data.Category
import com.midinero.control.data.Expense
import com.midinero.control.domain.Currencies
import com.midinero.control.domain.amountsHidden
import com.midinero.control.domain.signedAmount
import com.midinero.control.domain.tr
import com.midinero.control.ui.theme.AppIcons
import com.midinero.control.ui.theme.BudgetColors
import com.midinero.control.ui.theme.MoneyStyle

// Filas de las listas: siempre la misma forma (distintivo, título y detalle, cifra a la derecha), cada una en su tesela.

/** El contenido de una fila: distintivo, título con su detalle y, a la derecha, una cifra con su nota. */
@Composable
fun RowScope.RowBody(
    title: String,
    detail: String?,
    value: String? = null,
    valueColor: Color = Color.Unspecified,
    valueDetail: String? = null,
    titleColor: Color = Color.Unspecified,
    detailColor: Color = Color.Unspecified,
    detailLines: Int = 1,
    /** Lo que va debajo del detalle: una etiqueta, una barra… */
    extra: (@Composable ColumnScope.() -> Unit)? = null,
) {
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = titleColor, maxLines = if (largeText()) 2 else 1, overflow = TextOverflow.Ellipsis)
        if (!detail.isNullOrBlank()) {
            Text(
                detail,
                style = MaterialTheme.typography.bodySmall,
                color = detailColor.takeOrElse { MaterialTheme.colorScheme.onSurfaceVariant },
                maxLines = detailLines,
                overflow = TextOverflow.Ellipsis,
            )
        }
        extra?.invoke(this)
    }
    if (value != null) {
        Column(Modifier.padding(start = 10.dp), horizontalAlignment = Alignment.End) {
            Text(value, style = MaterialTheme.typography.titleMedium.merge(MoneyStyle), color = valueColor, maxLines = 1)
            if (valueDetail != null) Text(valueDetail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

/** Una fila en su tesela. [chevron] añade la flecha de «hay más dentro» cuando no hay cifra que mirar. */
@Composable
fun ListTile(
    title: String,
    detail: String?,
    modifier: Modifier = Modifier,
    value: String? = null,
    valueColor: Color = Color.Unspecified,
    valueDetail: String? = null,
    titleColor: Color = Color.Unspecified,
    detailColor: Color = Color.Unspecified,
    detailLines: Int = 1,
    onClick: (() -> Unit)? = null,
    chevron: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
    extra: (@Composable ColumnScope.() -> Unit)? = null,
    color: Color = MaterialTheme.colorScheme.surfaceContainerLowest,
    badge: (@Composable () -> Unit)? = null,
) {
    Tile(modifier.fillMaxWidth(), onClick = onClick, color = color) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (badge != null) {
                badge()
                Spacer(Modifier.width(13.dp))
            }
            RowBody(title, detail, value, valueColor, valueDetail, titleColor, detailColor, detailLines, extra)
            if (trailing != null) {
                Spacer(Modifier.width(10.dp))
                trailing()
            }
            if (chevron) Chevron()
        }
    }
}

/** Pregunta o explicación que se despliega al tocarla. */
@Composable
internal fun ExpandTile(title: String, open: Boolean, onToggle: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val turn by animateFloatAsState(if (open) 180f else 0f, label = "expand")
    Tile(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onToggle)
                .semantics { stateDescription = if (open) tr("Desplegado", "Expanded") else tr("Plegado", "Collapsed") }
                .heightIn(min = 56.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Icon(AppIcons.Down, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 12.dp).size(18.dp).graphicsLayer { rotationZ = turn })
        }
        AnimatedVisibility(open) { Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp), content = content) }
    }
}

/** Flecha de una fila que lleva a otra pantalla. */
@Composable
fun Chevron(modifier: Modifier = Modifier) {
    Icon(AppIcons.Right, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier.padding(start = 8.dp).size(18.dp))
}

/** Un movimiento en una lista corta (Inicio, un día del calendario, un viaje, un comercio…). */
@Composable
fun MovementTile(e: Expense, category: Category?, detail: String, onClick: (() -> Unit)? = null) {
    ListTile(
        title = e.merchant.ifBlank { category?.name.orEmpty() },
        detail = detail,
        value = signedAmount(e),
        valueColor = if (e.isIncome || e.isRefund) BudgetColors.ok else Color.Unspecified,
        // Lo pagado en otra moneda, tal como se pagó
        valueDetail = e.originalAmountCents?.takeIf { !amountsHidden() }?.let { cents -> e.originalCurrency?.let { Currencies.format(cents, it) } },
        onClick = onClick,
    ) { MerchantBadge(e.merchant, category) }
}

/** Última tesela de una lista recortada: enseña lo que falta. */
@Composable
internal fun MoreTile(text: String, onClick: () -> Unit) {
    Tile(Modifier.fillMaxWidth(), onClick = onClick) {
        Row(Modifier.fillMaxWidth().heightIn(min = 50.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Icon(AppIcons.Down, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 6.dp).size(15.dp))
        }
    }
}

/** Lista larga en teselas: enseña las primeras y añade más al pulsar, para no pintar cientos de filas de golpe. */
@Composable
internal fun <T> PagedTiles(items: List<T>, page: Int = 30, row: @Composable (T) -> Unit) {
    var shown by rememberSaveable { mutableIntStateOf(page) }
    TileGroup {
        items.take(shown).forEach { row(it) }
        val rest = items.size - shown
        if (rest > 0) MoreTile(tr("Ver ${minOf(rest, page)} más", "Show ${minOf(rest, page)} more")) { shown += page }
    }
}
