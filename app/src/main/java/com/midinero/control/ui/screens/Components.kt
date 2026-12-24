package com.midinero.control.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.midinero.control.domain.currentPeriod
import com.midinero.control.domain.endDateExclusive
import com.midinero.control.domain.tr
import com.midinero.control.ui.MainViewModel
import com.midinero.control.ui.theme.AppIcons
import com.midinero.control.ui.theme.app
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset

// Piezas sueltas que se usan en varias pantallas: pistas, selectores de mes y de fecha y el botón flotante.

/** Pista de uso que se muestra hasta que el usuario la cierra. */
@Composable
fun HintCard(vm: MainViewModel, id: String, text: String, modifier: Modifier = Modifier) {
    val version by vm.prefs.changes.collectAsStateWithLifecycle()
    val dismissed = remember(version) { id in vm.prefs.dismissedHints }
    if (dismissed) return
    Row(
        modifier
            .fillMaxWidth()
            .background(MaterialTheme.app.wash, MaterialTheme.shapes.medium)
            .padding(start = 16.dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(AppIcons.Bulb, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.weight(1f).padding(vertical = 8.dp),
        )
        QuietButton(onClick = { vm.prefs.dismissHint(id) }) { Text(tr("Entendido", "Got it")) }
    }
}

/** Marca un texto como encabezado para los lectores de pantalla (TalkBack salta entre encabezados). */
fun Modifier.asHeading(): Modifier = this.semantics { heading() }

/** Fecha propuesta para un gasto nuevo: hoy, o el último día del mes que se está viendo. */
fun defaultDateFor(month: YearMonth): LocalDate =
    if (month == currentPeriod()) LocalDate.now() else month.endDateExclusive().minusDays(1)

/** Selector de mes centrado. */
@Composable
fun MonthSelector(month: YearMonth, onPrevious: () -> Unit, onNext: () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
        MonthSwitcher(month, onPrevious, onNext)
    }
}

/** Selector de fecha. Trabaja en UTC internamente, como pide el DatePicker de Material. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DatePickerModal(initial: LocalDate, onDismiss: () -> Unit, onPicked: (LocalDate) -> Unit) {
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    )
    val colors = DatePickerDefaults.colors(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        selectedDayContainerColor = MaterialTheme.app.action,
        selectedDayContentColor = MaterialTheme.app.onAction,
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            QuietButton(onClick = {
                val picked = state.selectedDateMillis?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
                if (picked != null) onPicked(picked) else onDismiss()
            }) { Text(tr("Aceptar", "OK")) }
        },
        dismissButton = { QuietButton(onClick = onDismiss) { Text(tr("Cancelar", "Cancel")) } },
        shape = MaterialTheme.shapes.extraLarge,
        colors = colors,
    ) {
        DatePicker(state = state, colors = colors)
    }
}

/**
 * Botón flotante con texto. Se coloca él solo por encima de la barra de navegación. Declara su nombre y su acción de
 * forma explícita para que TalkBack lo lea bien («Añadir, botón») y se pueda pulsar desde la accesibilidad.
 */
@Composable
fun AppFab(
    text: String,
    action: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector = AppIcons.Add,
) {
    val source = remember { MutableInteractionSource() }
    ExtendedFloatingActionButton(
        onClick = action,
        icon = { Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp)) },
        text = { Text(text, style = MaterialTheme.typography.titleMedium) },
        shape = RoundedCornerShape(20.dp),
        containerColor = MaterialTheme.app.action,
        contentColor = MaterialTheme.app.onAction,
        interactionSource = source,
        modifier = modifier
            .padding(bottom = LocalBottomInset.current)
            .pressScale(source)
            .semantics(mergeDescendants = true) {
                contentDescription = text
                role = Role.Button
                onClick(label = text) { action(); true }
            },
    )
}
