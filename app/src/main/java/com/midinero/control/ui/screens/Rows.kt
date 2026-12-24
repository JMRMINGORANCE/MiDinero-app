package com.midinero.control.ui.screens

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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.midinero.control.data.Category
import com.midinero.control.data.Expense
import com.midinero.control.domain.signedAmount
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
    detailLines: Int = 1,
    /** Lo que va debajo del detalle: una etiqueta, una barra… */
    extra: (@Composable ColumnScope.() -> Unit)? = null,
) {
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = titleColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (!detail.isNullOrBlank()) {
            Text(
                detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
    detailLines: Int = 1,
    onClick: (() -> Unit)? = null,
    chevron: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
    extra: (@Composable ColumnScope.() -> Unit)? = null,
    badge: (@Composable () -> Unit)? = null,
) {
    Tile(modifier.fillMaxWidth(), onClick = onClick) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (badge != null) {
                badge()
                Spacer(Modifier.width(13.dp))
            }
            RowBody(title, detail, value, valueColor, valueDetail, titleColor, detailLines, extra)
            if (trailing != null) {
                Spacer(Modifier.width(10.dp))
                trailing()
            }
            if (chevron) Chevron()
        }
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
        onClick = onClick,
    ) { MerchantBadge(e.merchant, category) }
}
