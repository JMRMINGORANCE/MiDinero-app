package com.midinero.control.ui.screens

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.midinero.control.domain.MonthForecast
import com.midinero.control.domain.Tip
import com.midinero.control.domain.formatCents
import com.midinero.control.domain.shortLabel
import com.midinero.control.domain.tr
import com.midinero.control.ui.LocalSnackbarHostState
import com.midinero.control.ui.MainViewModel
import com.midinero.control.ui.theme.AppIcons
import com.midinero.control.ui.theme.BudgetColors
import com.midinero.control.ui.theme.MoneyStyle
import com.midinero.control.ui.theme.app
import kotlinx.coroutines.launch
import java.time.LocalDate

// Tarjetas de Inicio: la barra para apuntar rápido, consejos, avisos y la previsión del mes.

/** Apuntar escribiendo: "12,50 café", "taxi 18 ayer", "+1200 nómina". */
@Composable
internal fun QuickEntryBar(vm: MainViewModel, modifier: Modifier = Modifier) {
    var text by rememberSaveable { mutableStateOf("") }
    val snackbar = LocalSnackbarHostState.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    fun submit() {
        if (text.isBlank()) return
        val entry = vm.quickAdd(text)
        scope.launch {
            snackbar.showSnackbar(
                entry?.let {
                    (if (it.isIncome) tr("Ingreso apuntado: +", "Income logged: +") else tr("Apuntado: ", "Logged: ")) + formatCents(it.amountCents) + " · " + it.merchant +
                        if (it.date != LocalDate.now()) " (${it.date.shortLabel()})" else ""
                } ?: tr("Escribe también el importe, por ejemplo «12,50 café»", "Include the amount too, e.g. “12.50 coffee”")
            )
        }
        if (entry != null) {
            text = ""
            focus.clearFocus()
        }
    }
    // Dictar: se usa el reconocimiento de voz del móvil y el texto se apunta como si se hubiera escrito.
    val speech = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val spoken = result.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!spoken.isNullOrBlank()) {
            text = com.midinero.control.domain.SpokenEntry.normalize(spoken)
            submit()
        }
    }
    fun dictate() {
        val intent = android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, com.midinero.control.domain.Lang.locale.toLanguageTag())
            .putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, tr("Di el importe y en qué: «doce con cincuenta café»", "Say the amount and what for: “twelve fifty coffee”"))
        try {
            speech.launch(intent)
        } catch (_: android.content.ActivityNotFoundException) {
            scope.launch { snackbar.showSnackbar(tr("Este móvil no tiene reconocimiento de voz", "This phone has no speech recognition")) }
        }
    }
    AppField(
        value = text,
        onValueChange = { text = it.take(100) },
        placeholder = { Text(tr("Apunta rápido: 12,50 café ayer", "Quick add: 12.50 coffee yesterday")) },
        leadingIcon = { Icon(AppIcons.Bolt, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done, capitalization = KeyboardCapitalization.Sentences),
        keyboardActions = KeyboardActions(onDone = { submit() }),
        trailingIcon = {
            if (text.isBlank()) {
                IconButton(onClick = { dictate() }) {
                    Icon(AppIcons.Mic, contentDescription = tr("Dictar un gasto", "Dictate an expense"))
                }
            } else {
                IconButton(onClick = { submit() }) {
                    Icon(AppIcons.Send, contentDescription = tr("Apuntar", "Add"))
                }
            }
        },
        modifier = modifier.fillMaxWidth(),
    )
}

/** Consejo breve con emoji; si es de una categoría, al tocar se abre su detalle. */
@Composable
fun TipCard(tip: Tip, onClick: (() -> Unit)?, modifier: Modifier = Modifier) {
    AppCard(onClick = onClick, modifier = modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(tip.emoji, fontSize = 24.sp, modifier = Modifier.clearAndSetSemantics { })
            Spacer(Modifier.width(14.dp))
            Text(tip.text, style = MaterialTheme.typography.bodyMedium, fontWeight = if (tip.important) FontWeight.Bold else FontWeight.Medium, modifier = Modifier.weight(1f))
            if (onClick != null) {
                Icon(AppIcons.Right, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 10.dp).size(18.dp))
            }
        }
    }
}

/** Aviso con un botón (y, si acaso, otro menor): qué pasa y qué se puede hacer. */
@Composable
fun InfoCard(
    title: String,
    text: String,
    button: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    secondary: Pair<String, () -> Unit>? = null,
    icon: ImageVector = AppIcons.Sparkle,
    color: Color = MaterialTheme.colorScheme.primary,
) {
    AppCard(modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 14.dp)) {
            IconBadge(icon, color, size = 42.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp, bottom = 12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (secondary == null) TonalButton(onClick = onClick) { Text(button) }
                    else {
                        AppButton(onClick = onClick) { Text(button) }
                        QuietButton(onClick = secondary.second) { Text(secondary.first) }
                    }
                }
            }
        }
    }
}

/** Elegir cómo compartir el resumen del mes: como imagen o como texto. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun ShareMonthSheet(onDismiss: () -> Unit, onImage: () -> Unit, onText: () -> Unit) {
    AppSheet(
        onDismissRequest = onDismiss,
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
            Text(
                tr("Compartir el resumen del mes", "Share the month summary"),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(horizontal = 6.dp).padding(bottom = 14.dp).asHeading(),
            )
            TileGroup {
            MenuRow(
                AppIcons.Image, SectionColors.trips, tr("Como imagen", "As an image"),
                tr("Una tarjeta con el total, la curva del mes y en qué se ha ido", "A card with the total, the month's curve and where it went"),
                onClick = onImage,
            )
            MenuRow(
                AppIcons.FileText, SectionColors.settings, tr("Como texto", "As text"),
                tr("Para pegarlo en un mensaje", "To paste into a message"),
                onClick = onText,
            )
            }
        }
    }
}

/** «Si sigues así»: cómo acabará el mes frente al presupuesto y lo que sobrará o faltará con tus ingresos. */
@Composable
fun ForecastCard(forecast: MonthForecast, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    TileGroup(modifier) {
        Tile(Modifier.fillMaxWidth(), onClick = onClick) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Si sigues así", "If you keep this up"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Text(
                        if (forecast.daysLeft == 1) tr("queda 1 día", "1 day left") else tr("quedan ${forecast.daysLeft} días", "${forecast.daysLeft} days left"),
                        style = MaterialTheme.typography.labelMedium,
                        color = quiet,
                    )
                }
                Text(
                    tr("Acabarás el mes gastando unos ${formatCents(forecast.projectedSpendCents)}", "You'll end the month spending about ${formatCents(forecast.projectedSpendCents)}"),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 2.dp),
                )
                forecast.vsBudgetCents?.let { diff ->
                    val over = diff > 0
                    Text(
                        if (over) tr("${formatCents(diff)} por encima de tu presupuesto", "${formatCents(diff)} over your budget")
                        else tr("${formatCents(-diff)} por debajo de tu presupuesto", "${formatCents(-diff)} under your budget"),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (over) BudgetColors.over else BudgetColors.ok,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
        }
        forecast.balanceCents?.let { balance ->
            val ok = balance >= 0
            val ink = if (ok) BudgetColors.ok else BudgetColors.over
            Tile(Modifier.fillMaxWidth(), color = if (ok) MaterialTheme.app.okWash else MaterialTheme.app.overWash) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(
                        if (ok) tr("Con tus ingresos te sobrarán", "With your income you'll have left") else tr("Con tus ingresos te faltarán", "With your income you'll be short"),
                        style = MaterialTheme.typography.labelMedium,
                        color = ink,
                    )
                    FitText((if (ok) "+" else "−") + formatCents(kotlin.math.abs(balance)), MaterialTheme.typography.headlineSmall.merge(MoneyStyle), color = ink)
                    if (forecast.pendingIncomeCents > 0) Text(
                        tr("Cuenta ${formatCents(forecast.pendingIncomeCents)} de ingresos fijos que aún no han llegado", "Includes ${formatCents(forecast.pendingIncomeCents)} of recurring income still to come"),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

/** «¿Es un cargo fijo?»: un pago que se repite cada mes y aún no está en Fijos, para añadirlo con un toque. */
@Composable
fun SubscriptionSuggestionCard(
    candidate: com.midinero.control.domain.SubscriptionCandidate,
    category: com.midinero.control.data.Category?,
    more: Int,
    onAdd: () -> Unit,
    onIgnore: () -> Unit,
    onSeeAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AppCard(modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(tr("¿Es un cargo fijo?", "Is this a recurring charge?"), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                MerchantBadge(candidate.merchant, category, size = 44)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(candidate.merchant, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Text(
                        tr(
                            "${formatCents(candidate.amountCents)} cada mes, hacia el día ${candidate.dayOfMonth} · ${candidate.occurrences} pagos",
                            "${formatCents(candidate.amountCents)} every month, around day ${candidate.dayOfMonth} · ${candidate.occurrences} payments",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                tr(
                    "Si lo añades a Fijos, se tiene en cuenta en la previsión del mes y te avisamos antes de cada cobro.",
                    "If you add it to Recurring, it counts in the month forecast and you get a reminder before each charge.",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                if (more > 0) QuietButton(onClick = onSeeAll) { Text(tr("Ver ${more + 1}", "See ${more + 1}")) }
                Spacer(Modifier.weight(1f))
                QuietButton(onClick = onIgnore) { Text(tr("No es fijo", "Not recurring")) }
                AppButton(onClick = onAdd) { Text(tr("Añadir a Fijos", "Add to Recurring")) }
            }
        }
    }
}
