package com.midinero.control.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.midinero.control.data.UnrecognizedNotification
import com.midinero.control.domain.Currencies
import com.midinero.control.domain.TaughtKind
import com.midinero.control.domain.TaughtNotice
import com.midinero.control.domain.formatCents
import com.midinero.control.domain.tr
import com.midinero.control.ui.theme.app
import java.util.UUID

/** Qué se está marcando en el aviso. */
private enum class Mark { AMOUNT, MERCHANT }

/**
 * Enseñar a leer un aviso: se toca el importe y el comercio, y abajo se ve cómo quedaría. Lo que parece claro ya viene marcado.
 * [corrects]: se enseña desde un movimiento que ya está apuntado, con el comercio mal leído.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TeachSheet(notice: UnrecognizedNotification, onDismiss: () -> Unit, corrects: Boolean = false, onTeach: (TaughtNotice) -> Unit) {
    val words = remember(notice) { TaughtNotice.words(notice.title, notice.text) }
    val guess = remember(words) { TaughtNotice.guessAmount(words) }
    var kind by rememberSaveable { mutableStateOf(TaughtKind.EXPENSE) }
    var amount by rememberSaveable { mutableStateOf(guess) }
    val guessed = remember(words) { TaughtNotice.guessMerchant(notice.title, notice.text, words, guess) }
    var from by rememberSaveable { mutableStateOf(guessed?.first ?: -1) }
    var to by rememberSaveable { mutableStateOf(guessed?.last ?: -1) }
    // La primera palabra del comercio, mientras falta tocar la última
    var start by rememberSaveable { mutableStateOf(-1) }
    var marking by rememberSaveable { mutableStateOf(if (guess == null) Mark.AMOUNT else Mark.MERCHANT) }
    var name by rememberSaveable { mutableStateOf(notice.app.removeSuffix("⌚").trim()) }
    val merchant = if (from >= 0) from..to else null

    val taught = remember(kind, amount, merchant, name) {
        TaughtNotice(UUID.randomUUID().toString(), notice.packageName, notice.app, notice.title, notice.text, kind, amount, merchant, name.trim())
    }
    // Se comprueba leyéndolo: si con lo marcado no se entendiera a sí mismo, tampoco entendería los siguientes
    val result = remember(taught) { taught.read(notice.title, notice.text) }

    EditorSheet(
        title = tr("Enséñale este aviso", "Teach it this notification"),
        onDismiss = onDismiss,
        primaryText = when {
            kind == TaughtKind.IGNORE -> tr("No enseñarlo más", "Stop showing it")
            corrects -> tr("Enseñar y corregir", "Teach and fix")
            else -> tr("Enseñar y apuntar", "Teach and log")
        },
        primaryEnabled = if (kind == TaughtKind.IGNORE) words.isNotEmpty() else result != null,
        onPrimary = { onTeach(taught) },
    ) {
        FieldLabel(tr("¿Qué es?", "What is it?"))
        ChoiceChips(if (corrects) TaughtKind.entries - TaughtKind.IGNORE else TaughtKind.entries, { it == kind }, {
            when (it) {
                TaughtKind.EXPENSE -> tr("Un gasto", "An expense")
                TaughtKind.REFUND -> tr("Una devolución", "A refund")
                TaughtKind.INCOME -> tr("Un ingreso", "Income")
                TaughtKind.IGNORE -> tr("No es un pago", "Not a payment")
            }
        }) { kind = it }

        if (kind == TaughtKind.IGNORE) {
            Notice(words, { null }, null)
            FieldHint(tr("Los avisos de ${notice.app} que digan lo mismo no volverán a salir en la lista.", "Notifications from ${notice.app} saying the same won't be listed again."))
        } else {
            Spacer(Modifier.height(16.dp))
            SegmentedTabs(
                listOf(tr("Importe", "Amount"), if (kind == TaughtKind.INCOME) tr("Quién lo envía", "Who sent it") else tr("Comercio", "Merchant")),
                selected = marking.ordinal, onSelect = { marking = Mark.entries[it] },
            )
            FieldHint(
                if (marking == Mark.AMOUNT) tr("Toca el importe en el aviso.", "Tap the amount in the notification.")
                else tr("Toca la primera y la última palabra del nombre. Si el aviso no lo dice, déjalo sin marcar.", "Tap the first and last words of the name. If it isn't there, leave it unmarked."),
            )
            Notice(words, { i -> if (i == amount) Mark.AMOUNT else if (merchant != null && i in merchant) Mark.MERCHANT else null }) { i ->
                if (marking == Mark.AMOUNT) {
                    if (TaughtNotice.hasNumber(words[i].text)) {
                        amount = i
                        if (merchant != null && i in merchant) { from = -1; to = -1 }
                        start = -1
                        marking = Mark.MERCHANT
                    }
                } else if (i != amount) {
                    val range = if (start < 0) null else TaughtNotice.between(start, i, words, amount)
                    when {
                        // Tocarla otra vez la quita
                        i == start -> { from = -1; to = -1; start = -1 }
                        range == null -> { from = i; to = i; start = i }
                        else -> { from = range.first; to = range.last; start = -1 }
                    }
                }
            }
            if (merchant == null) {
                Spacer(Modifier.height(12.dp))
                AppField(
                    value = name, onValueChange = { name = it.take(60) }, label = { Text(tr("Cómo se llamará en tus movimientos", "What to call it in your activity")) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences), modifier = Modifier.fillMaxWidth(),
                )
            }
            SheetNote(
                if (result == null) tr("Marca el importe para ver cómo quedaría.", "Mark the amount to see how it would look.")
                else {
                    val money = if (result.currency == Currencies.base) formatCents(result.amountCents) else Currencies.format(result.amountCents, result.currency)
                    when (kind) {
                        TaughtKind.REFUND -> tr("Se apuntará así: devolución de $money de ${result.merchant}.", "It'll be logged like this: refund of $money from ${result.merchant}.")
                        TaughtKind.INCOME -> tr("Se apuntará así: ingreso de $money de ${result.merchant}.", "It'll be logged like this: income of $money from ${result.merchant}.")
                        else -> tr("Se apuntará así: $money en ${result.merchant}.", "It'll be logged like this: $money at ${result.merchant}.")
                    } + " " + tr("Y los siguientes, solos.", "And the next ones, automatically.")
                },
                Modifier.padding(top = 14.dp),
            )
        }
    }
}

/** El aviso, palabra a palabra, con lo marcado en su color. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Notice(words: List<com.midinero.control.domain.NoticeWord>, markOf: (Int) -> Mark?, onTap: ((Int) -> Unit)?) {
    words.indices.groupBy { words[it].line }.forEach { (line, indices) ->
        FlowRow(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            indices.forEach { i ->
                val mark = markOf(i)
                val color = when (mark) {
                    Mark.AMOUNT -> MaterialTheme.app.selected
                    Mark.MERCHANT -> MaterialTheme.colorScheme.primary
                    null -> MaterialTheme.controlSurface
                }
                val ink = when (mark) {
                    Mark.AMOUNT -> MaterialTheme.app.onSelected
                    Mark.MERCHANT -> MaterialTheme.colorScheme.onPrimary
                    null -> MaterialTheme.colorScheme.onSurface
                }
                val state = when (mark) { Mark.AMOUNT -> tr("Importe", "Amount"); Mark.MERCHANT -> tr("Comercio", "Merchant"); null -> null }
                Surface(
                    shape = RoundedCornerShape(10.dp), color = color, contentColor = ink,
                    modifier = if (onTap == null) Modifier
                    else Modifier.selectable(selected = mark != null, role = Role.Button) { onTap(i) }.semantics { if (state != null) stateDescription = state },
                ) {
                    // También las de una letra se tocan bien
                    Box(Modifier.heightIn(min = if (onTap == null) 28.dp else 40.dp).widthIn(min = if (onTap == null) 0.dp else 40.dp).padding(horizontal = 9.dp), contentAlignment = Alignment.Center) {
                        Text(words[i].text, style = MaterialTheme.typography.bodyLarge, fontWeight = if (line == 0) FontWeight.Bold else null)
                    }
                }
            }
        }
    }
}
