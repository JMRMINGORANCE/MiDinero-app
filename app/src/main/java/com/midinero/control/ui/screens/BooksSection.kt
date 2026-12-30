package com.midinero.control.ui.screens

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.midinero.control.data.Profile
import com.midinero.control.domain.MoneyRequest
import com.midinero.control.domain.Owed
import com.midinero.control.domain.Settlement
import com.midinero.control.domain.SharedBooks
import com.midinero.control.domain.SplitRules
import com.midinero.control.domain.SplitTerms
import com.midinero.control.domain.centsToInput
import com.midinero.control.domain.currentPeriod
import com.midinero.control.domain.dateOf
import com.midinero.control.domain.formatCents
import com.midinero.control.domain.parseUserAmount
import com.midinero.control.domain.percentLabel
import com.midinero.control.domain.shortLabel
import com.midinero.control.domain.startDate
import com.midinero.control.domain.tr
import com.midinero.control.share.ShareSync
import com.midinero.control.share.SharedPerson
import com.midinero.control.ui.ShareViewModel
import com.midinero.control.ui.theme.AppIcons
import com.midinero.control.ui.theme.BudgetColors
import com.midinero.control.ui.theme.app
import java.time.LocalDate
import kotlin.math.abs

// Quién debe a quién en un perfil compartido. Es opcional: se enciende aquí y vale para todos los que lo comparten.

/** Abre el menú de compartir de Android con un mensaje ya escrito. */
internal fun sendText(context: Context, text: String) {
    runCatching { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null)) }
}

/** «Ana te debe 77,83 €», «Le debes 12 € a Ana», «Eva le debe 8 € a Ana». */
internal fun Owed.sentence(people: List<SharedPerson>, me: String): String {
    fun name(id: String) = people.firstOrNull { it.id == id }?.name.orEmpty()
    val money = formatCents(cents)
    return when (me) {
        to -> tr("${name(from)} te debe $money", "${name(from)} owes you $money")
        from -> tr("Le debes $money a ${name(to)}", "You owe ${name(to)} $money")
        else -> tr("${name(from)} le debe $money a ${name(to)}", "${name(from)} owes ${name(to)} $money")
    }
}

/** Cómo van las cuentas para ti, en una frase, para Inicio. */
internal fun SharedBooks.headline(people: List<SharedPerson>, me: String): String {
    val mine = owed.filter { it.to == me || it.from == me }
    val names = mine.map { o -> people.firstOrNull { it.id == if (o.to == me) o.from else o.to }?.name.orEmpty() }.joinToString(", ")
    val total = formatCents(mine.sumOf { it.cents })
    return when {
        mine.size == 1 -> mine[0].sentence(people, me)
        mine.isNotEmpty() && mine[0].to == me -> tr("Te deben $total ($names)", "You're owed $total ($names)")
        mine.isNotEmpty() -> tr("Debes $total ($names)", "You owe $total ($names)")
        owed.isEmpty() -> tr("Estáis en paz", "You're all square")
        else -> tr("No debes nada ni te deben", "You owe nothing and nobody owes you")
    }
}

/** El reparto que vale hoy. */
private fun SplitRules.current(): SplitTerms? = LocalDate.now().toEpochDay().let { today -> terms.filter { it.from <= today }.maxByOrNull { it.from } ?: terms.minByOrNull { it.from } }

private fun SplitTerms.describe(people: List<SharedPerson>): String {
    val included = people.filter { (parts[it.id] ?: 0) > 0 }
    return when {
        !equal -> included.joinToString(" · ") { "${it.name} ${percentLabel(percent(it.id))}" }
        included.size == 2 -> tr("A medias", "Half each")
        else -> tr("A partes iguales entre ${included.size}", "Equal parts between ${included.size}")
    }
}

/** El apartado de las cuentas en la pantalla de un perfil compartido. */
@Composable
internal fun BooksSection(info: ShareSync.Info, profile: Profile, vm: ShareViewModel) {
    val books = info.books
    val context = LocalContext.current
    var choosing by rememberSaveable { mutableStateOf(false) }
    var stopping by rememberSaveable { mutableStateOf(false) }
    var settling by remember { mutableStateOf<Owed?>(null) }
    var removing by remember { mutableStateOf<Settlement?>(null) }
    var showHow by rememberSaveable { mutableStateOf(false) }
    var showSettled by rememberSaveable { mutableStateOf(false) }

    Section(tr("Quién debe a quién", "Who owes whom")) {
        TileGroup {
            if (books.rules.on) {
                if (books.owed.isEmpty()) ListTile(tr("Estáis en paz", "You're all square"), tr("Nadie le debe nada a nadie", "Nobody owes anybody anything"), color = MaterialTheme.app.okWash) {
                    IconBadge(AppIcons.CheckCircle, SectionColors.goals)
                }
                // Lo tuyo, primero
                books.owed.sortedByDescending { it.from == info.me || it.to == info.me }.forEach { o ->
                    val debtor = info.people.firstOrNull { it.id == o.from }
                    ListTile(
                        title = o.sentence(info.people, info.me), detail = null,
                        color = if (o.to == info.me) MaterialTheme.app.okWash else if (o.from == info.me) MaterialTheme.app.warningWash else MaterialTheme.colorScheme.surfaceContainerLowest,
                    ) { EmojiBadge(debtor?.emoji ?: "🙂", color = debtor?.color()) }
                    val actions = listOfNotNull(
                        if (o.to != info.me) null else Triple(AppIcons.Share, tr("Pedir", "Ask for it")) {
                            sendText(context, MoneyRequest.ofProfile(debtor?.name.orEmpty(), "${profile.emoji} ${profile.name}", o.cents))
                        },
                        Triple(AppIcons.Hand, tr("Saldar", "Settle up")) { settling = o },
                    )
                    TileRows(actions.size, columns = actions.size) { i, tile -> ActionTile(actions[i].first, actions[i].second, tile, onClick = actions[i].third) }
                }
                ExpandTile(tr("Cómo sale", "How it adds up"), showHow, { showHow = !showHow }) {
                    info.people.forEach { p ->
                        val a = books.accounts.firstOrNull { it.id == p.id } ?: return@forEach
                        Column(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("${p.emoji} ${if (p.id == info.me) tr("Tú", "You") else p.name}", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                Text(
                                    (if (a.balance > 0) "+" else if (a.balance < 0) "−" else "") + formatCents(abs(a.balance)),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (a.balance < 0) BudgetColors.warning else BudgetColors.ok,
                                )
                            }
                            val (paid, share, settled) = listOf(a.paid, a.share, abs(a.settled)).map { formatCents(it) }
                            SettingText(
                                if (p.id == info.me) tr("Has puesto $paid · te tocan $share", "You paid $paid · your part is $share") + when {
                                    a.settled > 0 -> tr(" · ya has pagado $settled", " · you've paid back $settled")
                                    a.settled < 0 -> tr(" · ya te han pagado $settled", " · you've been paid back $settled")
                                    else -> ""
                                } else tr("Ha puesto $paid · le tocan $share", "Paid $paid · their part is $share") + when {
                                    a.settled > 0 -> tr(" · ya ha pagado $settled", " · has paid back $settled")
                                    a.settled < 0 -> tr(" · ya le han pagado $settled", " · has been paid back $settled")
                                    else -> ""
                                },
                            )
                        }
                    }
                    SettingText(tr("Cuentan los gastos de este perfil, sin los ingresos. En cada gasto puedes cambiar quién lo ha pagado y para quién es.", "This profile's expenses count, not its income. In each expense you can change who paid and who it's for."))
                }
                if (books.settlements.isNotEmpty()) ExpandTile(tr("Ya saldado (${books.settlements.size})", "Settled (${books.settlements.size})"), showSettled, { showSettled = !showSettled }) {
                    books.settlements.take(20).forEach { s ->
                        fun name(id: String) = if (id == info.me) tr("Tú", "You") else info.people.firstOrNull { it.id == id }?.name.orEmpty()
                        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("${name(s.from)} → ${name(s.to)}: ${formatCents(s.cents)}", style = MaterialTheme.typography.titleSmall)
                                SettingText(dateOf(s.at).shortLabel())
                            }
                            QuietButton(onClick = { removing = s }) { Text(tr("Quitar", "Remove")) }
                        }
                    }
                }
                val terms = books.rules.current()
                if (terms != null) {
                    // Alguien ha entrado o se ha ido después de acordarlo
                    val missing = info.people.firstOrNull { !it.left && (terms.parts[it.id] ?: 0) == 0 }
                    val gone = info.people.firstOrNull { it.left && (terms.parts[it.id] ?: 0) > 0 }
                    ListTile(
                        title = tr("Cómo se reparte", "How it's split"), detailLines = 4,
                        detail = when {
                            missing != null -> tr("${missing.name} no está en el reparto. Toca para incluirle.", "${missing.name} isn't in the split. Tap to include them.")
                            gone != null -> tr("${gone.name} ya no comparte este perfil y sigue en el reparto. Toca para cambiarlo.", "${gone.name} no longer shares this profile but is still in the split. Tap to change it.")
                            else -> listOfNotNull(
                                terms.describe(info.people),
                                books.rules.terms.minOf { it.from }.takeIf { it > 0 }?.let { tr("cuenta desde el ${LocalDate.ofEpochDay(it).shortLabel()}", "counting from ${LocalDate.ofEpochDay(it).shortLabel()}") },
                            ).joinToString(", ")
                        },
                        detailColor = if (missing != null || gone != null) BudgetColors.warning else androidx.compose.ui.graphics.Color.Unspecified,
                        onClick = { choosing = true }, chevron = true,
                    ) { IconBadge(AppIcons.People, SectionColors.debts) }
                }
            }
            SwitchRow(
                tr("Llevar las cuentas", "Keep track of who owes what"),
                if (books.rules.on) tr("Se ve en todos los móviles que comparten el perfil", "Everyone who shares the profile sees it")
                else tr("Si queréis: reparte lo gastado entre vosotros y dice quién debe a quién. Lo veréis todos.", "Optional: it splits what you spend between you and says who owes whom. You'll all see it."),
                checked = books.rules.on,
            ) { on -> if (on) choosing = true else stopping = true }
        }
    }

    if (choosing) SplitSheet(info, onDismiss = { choosing = false }) { vm.setSplitRules(profile.id, it) }
    settling?.let { o -> SettleSheet(o, info, onDismiss = { settling = null }) { cents -> vm.settle(profile.id, o, cents) } }
    removing?.let { s ->
        ConfirmDialog(
            title = tr("¿Quitar este pago de ${formatCents(s.cents)}?", "Remove this ${formatCents(s.cents)} payment?"),
            text = tr("Volverá a contar como pendiente, para todos.", "It will count as pending again, for everyone."),
            onDismiss = { removing = null },
            confirm = tr("Quitar", "Remove"),
            onConfirm = { vm.removeSettlement(profile.id, s) },
        )
    }
    if (stopping) ConfirmDialog(
        title = tr("¿Dejar de llevar las cuentas?", "Stop keeping track?"),
        text = tr("Dejará de verse quién debe a quién, en todos los móviles. Los gastos siguen igual, y puedes volver a activarlo cuando quieras.", "Who owes whom will no longer be shown, on any phone. Expenses stay the same, and you can turn it back on whenever you like."),
        onDismiss = { stopping = false },
        confirm = tr("Dejar de llevarlas", "Stop"),
        danger = false,
        onConfirm = { vm.setSplitRules(profile.id, books.rules.copy(on = false)) },
    )
}

/** Apuntar que alguien ha pagado lo que debía, todo o una parte. */
@Composable
private fun SettleSheet(owed: Owed, info: ShareSync.Info, onDismiss: () -> Unit, onSettle: (Long) -> Unit) {
    var text by rememberSaveable { mutableStateOf(centsToInput(owed.cents)) }
    val cents = parseUserAmount(text)
    fun name(id: String) = info.people.firstOrNull { it.id == id }?.name.orEmpty()
    EditorSheet(
        title = when (info.me) {
            owed.to -> tr("${name(owed.from)} te ha pagado", "${name(owed.from)} paid you")
            owed.from -> tr("Le has pagado a ${name(owed.to)}", "You paid ${name(owed.to)}")
            else -> tr("${name(owed.from)} ha pagado a ${name(owed.to)}", "${name(owed.from)} paid ${name(owed.to)}")
        },
        onDismiss = onDismiss,
        primaryText = tr("Saldar", "Settle up"),
        primaryEnabled = cents != null && cents > 0,
        onPrimary = { onSettle(cents!!) },
    ) {
        AmountField(text, { text = it }, isError = text.isNotEmpty() && cents == null)
        FieldHint(
            when {
                cents == null || cents == owed.cents -> tr("Quedaréis en paz. No es un gasto ni un ingreso: no cambia lo que lleváis gastado.", "You'll be all square. It isn't an expense or income: it doesn't change what you've spent.")
                cents < owed.cents -> tr("Quedarán pendientes ${formatCents(owed.cents - cents)}.", "${formatCents(owed.cents - cents)} will still be pending.")
                else -> tr("Son ${formatCents(cents - owed.cents)} de más: quedarán a favor de quien paga.", "That's ${formatCents(cents - owed.cents)} extra: it will count in favour of whoever pays.")
            },
        )
    }
}

/** Cómo se reparte lo gastado y desde cuándo cuenta. */
@Composable
private fun SplitSheet(info: ShareSync.Info, onDismiss: () -> Unit, onSave: (SplitRules) -> Unit) {
    val rules = info.books.rules
    val before = rules.current().takeIf { rules.on }
    val people = info.people.filter { !it.left }
    var equal by rememberSaveable { mutableStateOf(before?.equal ?: true) }
    var included by rememberSaveable { mutableStateOf(people.filter { before == null || (before.parts[it.id] ?: 0) > 0 }.map { it.id }.ifEmpty { people.map { it.id } }) }
    // Lo que pone cada uno, escrito; entre dos, el del otro sale solo
    var shares by rememberSaveable { mutableStateOf(people.withIndex().associate { (i, p) -> p.id to (if (before != null && !before.equal) before.percent(p.id) else 100 / people.size + if (i < 100 % people.size) 1 else 0).toString() }) }
    val today = LocalDate.now()
    val monthStart = currentPeriod().startDate()
    val starts = listOf(monthStart.toEpochDay(), today.toEpochDay(), 0L).distinct()
    var from by rememberSaveable { mutableStateOf(if (before == null) monthStart.toEpochDay() else today.toEpochDay()) }

    val percents = people.associate { it.id to (shares[it.id]?.toIntOrNull() ?: 0) }
    val sum = percents.values.sum()
    val valid = if (equal) included.size >= 2 else sum == 100 && percents.values.count { it > 0 } >= 1
    EditorSheet(
        title = tr("Cómo se reparte", "How it's split"),
        onDismiss = onDismiss,
        primaryText = if (rules.on) tr("Guardar", "Save") else tr("Llevar las cuentas", "Keep track"),
        primaryEnabled = valid,
        onPrimary = {
            val terms = SplitTerms(from, if (equal) included.associateWith { 1 } else percents.filterValues { it > 0 })
            // Lo acordado antes sigue valiendo para lo de antes; al activarlas de nuevo se empieza de cero
            onSave(SplitRules(true, (if (rules.on) rules.terms.filter { it.from < from } else emptyList()) + terms))
        },
    ) {
        SegmentedTabs(
            listOf(if (people.size == 2) tr("A medias", "Half each") else tr("A partes iguales", "Equal parts"), tr("Por porcentajes", "By percentage")),
            selected = if (equal) 0 else 1, onSelect = { equal = it == 0 },
        )
        Spacer(Modifier.height(12.dp))
        if (!equal) TileGroup {
            people.forEach { p ->
                Tile(Modifier.fillMaxWidth(), color = MaterialTheme.controlSurface) {
                    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        EmojiBadge(p.emoji, size = 38, color = p.color())
                        Text(if (p.id == info.me) tr("Tú", "You") else p.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        AppField(
                            value = shares[p.id].orEmpty(),
                            onValueChange = { typed ->
                                val value = typed.filter(Char::isDigit).take(3).let { if ((it.toIntOrNull() ?: 0) > 100) "100" else it }
                                val other = people.singleOrNull { it.id != p.id }
                                shares = shares + (p.id to value) + listOfNotNull(other?.let { it.id to (100 - (value.toIntOrNull() ?: 0)).toString() })
                            },
                            suffix = { Text("%") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                            modifier = Modifier.width(104.dp),
                        )
                    }
                }
            }
        } else if (people.size > 2) {
            FieldLabel(tr("¿Entre quiénes?", "Between whom?"))
            ChoiceChips(people, { it.id in included }, { "${it.emoji} " + if (it.id == info.me) tr("Tú", "You") else it.name }) { p -> included = if (p.id in included) included - p.id else included + p.id }
        }
        if (!equal && sum != 100) FieldHint(if (sum < 100) tr("Suman ${percentLabel(sum)}: faltan ${percentLabel(100 - sum)}.", "They add up to ${percentLabel(sum)}: ${percentLabel(100 - sum)} missing.") else tr("Suman ${percentLabel(sum)}: sobran ${percentLabel(sum - 100)}.", "They add up to ${percentLabel(sum)}: ${percentLabel(sum - 100)} too much."), error = true)

        FieldLabel(if (before == null) tr("¿Desde cuándo cuenta?", "Counting from when?") else tr("¿Desde cuándo vale?", "Valid from when?"))
        ChoiceChips(starts, { it == from }, {
            when (it) {
                0L -> tr("Todo lo compartido", "Everything shared")
                today.toEpochDay() -> tr("Hoy", "Today")
                else -> tr("El ${LocalDate.ofEpochDay(it).shortLabel()}", LocalDate.ofEpochDay(it).shortLabel())
            }
        }) { from = it }
        FieldHint(
            if (before == null) tr("Lo gastado antes de esa fecha no entra en las cuentas.", "What was spent before that date doesn't count.")
            else tr("Lo de antes de esa fecha sigue repartido como estaba.", "Anything before that date stays split as it was."),
        )
    }
}
