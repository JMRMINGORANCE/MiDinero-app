package com.midinero.control.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.midinero.control.data.Policy
import com.midinero.control.data.PolicyPrice
import com.midinero.control.data.Vehicle
import com.midinero.control.domain.Garage
import com.midinero.control.domain.Lang
import com.midinero.control.domain.Reminder
import com.midinero.control.domain.ReminderKind
import com.midinero.control.domain.centsToInput
import com.midinero.control.domain.formatCents
import com.midinero.control.domain.formatQuantity
import com.midinero.control.domain.parseUserAmount
import com.midinero.control.domain.percentLabel
import com.midinero.control.domain.tr
import com.midinero.control.ui.HouseholdViewModel
import com.midinero.control.ui.theme.AppIcons
import com.midinero.control.ui.theme.Grout
import com.midinero.control.ui.theme.Motif
import java.time.LocalDate
import kotlin.math.abs

/** Tipos de seguro que se ofrecen. */
private enum class PolicyType(val icon: ImageVector, val es: String, val en: String) {
    CAR(AppIcons.Car, "Coche", "Car"), HOME(AppIcons.Home, "Hogar", "Home"), LIFE(AppIcons.Heart, "Vida", "Life"),
    HEALTH(AppIcons.FirstAid, "Salud", "Health"), OTHER(AppIcons.Shield, "Otro", "Other");

    val label: String get() = tr(es, en)
    /** Los que son de un coche o de una vivienda. */
    val hasAsset: Boolean get() = this == CAR || this == HOME

    companion object {
        fun of(v: String) = entries.firstOrNull { it.name == v } ?: OTHER
    }
}

private val longDate get() = Lang.dateFormat("d MMM yyyy")

private fun percentChange(from: Long, to: Long): String {
    val change = (to - from).toDouble() / from * 100
    return (if (change >= 0) "+" else "−") + percentLabel(formatQuantity(abs(change), 1))
}

/** Seguros con su precio, cuánto han subido y el aviso para negociar antes de renovar. */
@Composable
fun PoliciesScreen(onBack: () -> Unit, hvm: HouseholdViewModel = viewModel()) {
    val policies by hvm.policies.collectAsStateWithLifecycle()
    val prices by hvm.prices.collectAsStateWithLifecycle()
    val vehicles by hvm.vehicles.collectAsStateWithLifecycle()
    var editingId by rememberSaveable { mutableStateOf<Long?>(null) }
    var creating by rememberSaveable { mutableStateOf(false) }
    var renewingId by rememberSaveable { mutableStateOf<Long?>(null) }
    val reminders = remember(policies) { Garage.reminders(emptyList(), emptyList(), policies).associateBy { it.refId } }
    val (archived, current) = policies.partition { it.archived }
    val yearly = current.sumOf { p -> Garage.priceHistory(p.id, prices).lastOrNull()?.amountCents ?: 0L }

    Box(Modifier.fillMaxSize()) {
        ScreenGrid(bottom = 96.dp) {
            fullLine("header") {
                ScreenHeader(
                    tr("Seguros", "Insurance"),
                    subtitle = tr("Te avisamos antes de que renueven para que pidas precio y negocies", "We remind you before they renew so you can ask for the price and haggle"),
                    onBack = onBack,
                )
            }
            if (policies.isEmpty()) fullLine("empty") {
                EmptyState(
                    "🛡️", tr("Apunta tus seguros", "Add your insurance"),
                    tr(
                        "Con la fecha de vencimiento te avisamos 45 días antes para que pidas el precio de renovación y negocies, antes del plazo de un mes para darte de baja.",
                        "With the renewal date we remind you 45 days before so you can ask for the renewal price and haggle, before the one-month notice to cancel.",
                    ),
                    action = tr("Añadir seguro", "Add insurance"), onAction = { creating = true },
                )
            }
            if (yearly > 0) fullLine("total") {
                TileGroup {
                    LeadTile(
                        SectionColors.insurance, Motif.SCALES, tr("Al año entre todos", "A year in total"), yearly,
                        badge = { Icon(AppIcons.Shield, contentDescription = null, modifier = Modifier.size(32.dp)) },
                    ) {
                        Text(tr("${formatCents(yearly / 12)} al mes", "${formatCents(yearly / 12)} a month"), style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
            items(current, key = { it.id }) { p ->
                PolicyCard(p, Garage.priceHistory(p.id, prices), vehicles.firstOrNull { it.id == p.vehicleId }, reminders[p.id], onEdit = { editingId = p.id }, onRenew = { renewingId = p.id })
            }
            if (archived.isNotEmpty()) item(key = "archived") {
                Section(tr("Archivados", "Archived")) {
                    TileGroup {
                        archived.forEach { p ->
                            PolicyRow(p, Garage.priceHistory(p.id, prices), vehicles.firstOrNull { it.id == p.vehicleId }) { editingId = p.id }
                        }
                    }
                }
            }
        }
        if (policies.isNotEmpty()) AppFab(tr("Nuevo seguro", "New policy"), action = { creating = true }, modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp))
    }

    if (creating) PolicyEditor(null, emptyList(), vehicles, hvm, onDismiss = { creating = false })
    policies.firstOrNull { it.id == editingId }?.let { p ->
        PolicyEditor(p, Garage.priceHistory(p.id, prices), vehicles, hvm, onDismiss = { editingId = null }, onRenew = { editingId = null; renewingId = p.id })
    }
    policies.firstOrNull { it.id == renewingId }?.let { p ->
        RenewSheet(p, Garage.priceHistory(p.id, prices).lastOrNull(), onDismiss = { renewingId = null }) { cents, note -> hvm.renewPolicy(p, cents, note) }
    }
}

/** Un seguro: su precio, el contacto a mano y cuándo renueva. Cuando toca negociar, lo dice bien claro. */
@Composable
private fun PolicyCard(p: Policy, history: List<PolicyPrice>, asset: Vehicle?, reminder: Reminder?, onEdit: () -> Unit, onRenew: () -> Unit) {
    val today = LocalDate.now()
    TileGroup {
        PolicyRow(p, history, asset, onEdit)
        PolicyContact(p)
        if (reminder != null) {
            if (reminder.isActive(today)) NoticeTile(reminder.message(today), icon = AppIcons.Bell) {
                Spacer(Modifier.height(10.dp))
                AppButton(onClick = onRenew) { Text(tr("Apuntar renovación", "Log renewal")) }
            } else PlainTile {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(AppIcons.CalendarBlank, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    Text(reminder.message(today), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 10.dp))
                }
            }
        }
    }
}

@Composable
private fun PolicyRow(p: Policy, history: List<PolicyPrice>, asset: Vehicle?, onClick: () -> Unit) {
    val type = PolicyType.of(p.type)
    val change = Garage.lastChange(history)
    ListTile(
        title = p.name,
        detail = listOfNotNull(p.company.ifBlank { null }, asset?.name).joinToString(" · ").ifBlank { type.label },
        value = history.lastOrNull()?.let { formatCents(it.amountCents) } ?: "—",
        valueDetail = change?.let { (if (it > 0) "▲ " else "▼ ") + percentLabel(formatQuantity(abs(it) * 100, 1)) },
        onClick = onClick,
    ) { IconBadge(type.icon, asset?.let { itemColor(it.id) } ?: SectionColors.insurance, 44.dp) }
}

/** Nº de póliza y teléfono a mano: al tocarlos se copian (para pegarlos en un parte), y a la derecha, llamar. */
@Composable
private fun PolicyContact(p: Policy) {
    val context = LocalContext.current
    val tiles = listOfNotNull(
        p.policyNumber.ifBlank { null }?.let { Triple(AppIcons.FileText, it) { copy(context, tr("Nº de póliza", "Policy number"), it) } },
        p.phone.ifBlank { null }?.let { Triple(AppIcons.Copy, it) { copy(context, tr("Teléfono", "Phone"), it) } },
        p.phone.ifBlank { null }?.let { Triple(AppIcons.Phone, tr("Llamar", "Call")) { dial(context, it) } },
    )
    if (tiles.isNotEmpty()) TileRows(tiles.size, columns = 3) { i, tile ->
        val (icon, text, action) = tiles[i]
        Tile(tile, onClick = action) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                FitText(text, MaterialTheme.typography.labelLarge)
            }
        }
    }
}

private fun copy(context: Context, label: String, value: String) {
    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(label, value))
    Toast.makeText(context, tr("$label copiado", "$label copied"), Toast.LENGTH_SHORT).show()
}

private fun dial(context: Context, phone: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, ("tel:" + phone.filter { it.isDigit() || it == '+' }).toUri())) }
}

/** Apuntar la renovación: el precio nuevo, comparado con el de antes. */
@Composable
private fun RenewSheet(policy: Policy, last: PolicyPrice?, onDismiss: () -> Unit, onConfirm: (Long, String) -> Unit) {
    var amount by rememberSaveable { mutableStateOf(last?.let { centsToInput(it.amountCents) } ?: "") }
    var note by rememberSaveable { mutableStateOf("") }
    val cents = parseUserAmount(amount)?.takeIf { it > 0 }
    val start = LocalDate.ofEpochDay(policy.renewalEpochDay)
    EditorSheet(
        title = tr("Renovar «${policy.name}»", "Renew “${policy.name}”"),
        onDismiss = onDismiss,
        primaryText = tr("Guardar", "Save"),
        primaryEnabled = cents != null,
        onPrimary = { cents?.let { onConfirm(it, note) } },
    ) {
        SheetNote(
            tr("Precio del año que empieza el ${start.format(longDate)}. El próximo vencimiento pasará al ${start.plusYears(1).format(longDate)}.",
                "Price for the year starting on ${start.format(longDate)}. The next renewal moves to ${start.plusYears(1).format(longDate)}."),
        )
        AmountField(
            amount, { amount = it }, isError = amount.isNotBlank() && cents == null,
            label = tr("Precio nuevo (al año)", "New price (per year)"),
            supportingText = if (last != null && last.amountCents > 0) tr("Antes ${formatCents(last.amountCents)}", "Before ${formatCents(last.amountCents)}") + (cents?.let { " · " + percentChange(last.amountCents, it) } ?: "") else null,
        )
        Spacer(Modifier.height(12.dp))
        AppField(
            value = note, onValueChange = { note = it.take(120) },
            label = { Text(tr("Nota (opcional)", "Note (optional)")) },
            placeholder = { Text(tr("Ej.: negociado, otra compañía…", "E.g. haggled, new company…")) },
            singleLine = true, modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun PolicyEditor(
    policy: Policy?,
    history: List<PolicyPrice>,
    vehicles: List<Vehicle>,
    hvm: HouseholdViewModel,
    onDismiss: () -> Unit,
    onRenew: (() -> Unit)? = null,
) {
    var name by rememberSaveable { mutableStateOf(policy?.name ?: "") }
    var typeName by rememberSaveable { mutableStateOf(policy?.type ?: PolicyType.CAR.name) }
    var company by rememberSaveable { mutableStateOf(policy?.company ?: "") }
    var vehicleId by rememberSaveable { mutableStateOf(policy?.vehicleId) }
    var renewal by rememberSaveable { mutableStateOf(policy?.renewalEpochDay ?: LocalDate.now().plusMonths(6).toEpochDay()) }
    var notice by rememberSaveable { mutableStateOf((policy?.noticeDays ?: 45).toString()) }
    var cancel by rememberSaveable { mutableStateOf((policy?.cancelDays ?: 30).toString()) }
    var note by rememberSaveable { mutableStateOf(policy?.note ?: "") }
    var policyNumber by rememberSaveable { mutableStateOf(policy?.policyNumber ?: "") }
    var phone by rememberSaveable { mutableStateOf(policy?.phone ?: "") }
    var price by rememberSaveable { mutableStateOf("") }
    var archived by rememberSaveable { mutableStateOf(policy?.archived ?: false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var deletingPrice by remember { mutableStateOf<PolicyPrice?>(null) }
    val type = PolicyType.of(typeName)
    val noticeDays = notice.toIntOrNull()?.takeIf { it in 0..365 }
    val cancelDays = cancel.toIntOrNull()?.takeIf { it in 0..365 }
    val priceCents = parseUserAmount(price)?.takeIf { it > 0 }

    EditorSheet(
        title = if (policy == null) tr("Nuevo seguro", "New policy") else tr("Editar seguro", "Edit policy"),
        onDismiss = onDismiss,
        primaryText = tr("Guardar", "Save"),
        primaryEnabled = name.isNotBlank() && noticeDays != null && cancelDays != null && (price.isBlank() || priceCents != null),
        onPrimary = {
            hvm.savePolicy(
                (policy ?: Policy(name = "", renewalEpochDay = renewal)).copy(
                    name = name, type = typeName, company = company, vehicleId = if (type.hasAsset) vehicleId else null,
                    policyNumber = policyNumber.trim(), phone = phone.trim(),
                    renewalEpochDay = renewal, noticeDays = noticeDays ?: 45, cancelDays = cancelDays ?: 30, note = note.trim(), archived = archived,
                ),
                if (policy == null) priceCents else null,
            )
        },
    ) {
        ChoiceTiles(PolicyType.entries.map { it.icon to it.label }, type.ordinal, { typeName = PolicyType.entries[it].name }, columns = 3)
        Spacer(Modifier.height(14.dp))
        TileGroup {
            AppField(
                value = name, onValueChange = { name = it.take(50) }, label = { Text(tr("Nombre", "Name")) },
                placeholder = { Text(tr("Ej.: Seguro del León, Hogar…", "E.g. León insurance, Home…")) },
                singleLine = true, modifier = Modifier.fillMaxWidth(), shape = tileShape(top = true),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
            AppField(
                value = company, onValueChange = { company = it.take(50) }, label = { Text(tr("Compañía (opcional)", "Company (optional)")) },
                singleLine = true, modifier = Modifier.fillMaxWidth(), shape = tileShape(),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(Grout)) {
                AppField(
                    value = policyNumber, onValueChange = { policyNumber = it.take(40) }, label = { Text(tr("Nº de póliza", "Policy number")) },
                    singleLine = true, modifier = Modifier.weight(1f), shape = tileShape(bottom = true, end = false),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                )
                AppField(
                    value = phone, onValueChange = { phone = it.filter { c -> c.isDigit() || c in "+ ()-" }.take(20) }, label = { Text(tr("Teléfono", "Phone")) },
                    placeholder = { Text(tr("Partes y asistencia", "Claims and assistance")) },
                    singleLine = true, modifier = Modifier.weight(1f), shape = tileShape(bottom = true, start = false),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                )
            }
        }
        if (type.hasAsset) AssetPicker(vehicles, home = type == PolicyType.HOME, selectedId = vehicleId, onSelect = { vehicleId = it }) { v -> hvm.saveVehicle(v) { id -> vehicleId = id } }

        FieldLabel(tr("Renovación", "Renewal"))
        TileGroup {
            DateField(tr("Vence el", "Renews on"), LocalDate.ofEpochDay(renewal), { renewal = it.toEpochDay() }, Modifier.fillMaxWidth(), shape = tileShape(top = true))
            Row(horizontalArrangement = Arrangement.spacedBy(Grout)) {
                DaysField(tr("Avisar días antes", "Remind days before"), notice, noticeDays == null, Modifier.weight(1f), tileShape(bottom = true, end = false)) { notice = it }
                DaysField(tr("Plazo de baja (días)", "Notice to cancel (days)"), cancel, cancelDays == null, Modifier.weight(1f), tileShape(bottom = true, start = false)) { cancel = it }
            }
        }
        FieldHint(tr("Normalmente hay que avisar a la compañía un mes antes del vencimiento si no quieres renovar.", "You usually have to tell the company a month before the renewal date if you don't want to renew."))

        FieldLabel(if (policy == null) tr("Precio", "Price") else tr("Precios", "Prices"))
        if (policy == null) MoneyField(price, { price = it }, tr("Precio actual al año (opcional)", "Current yearly price (optional)"), Modifier.fillMaxWidth(), isError = price.isNotBlank() && priceCents == null)
        else if (history.isEmpty()) FieldHint(tr("Aún sin precios.", "No prices yet."))
        else TileGroup {
            history.indices.reversed().forEach { i ->
                val h = history[i]
                ListTile(
                    title = formatCents(h.amountCents),
                    detail = listOfNotNull(
                        tr("Desde el ", "From ") + LocalDate.ofEpochDay(h.startEpochDay).format(longDate),
                        history.getOrNull(i - 1)?.takeIf { it.amountCents > 0 }?.let { percentChange(it.amountCents, h.amountCents) },
                        h.note.ifBlank { null },
                    ).joinToString(" · "),
                    detailLines = 2,
                    color = MaterialTheme.controlSurface,
                    trailing = { RoundAction(AppIcons.Close, tr("Quitar el precio de ${formatCents(h.amountCents)}", "Remove the ${formatCents(h.amountCents)} price"), { deletingPrice = h }) },
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        TileGroup {
            AppField(
                value = note, onValueChange = { note = it.take(200) }, label = { Text(tr("Nota (opcional)", "Note (optional)")) },
                placeholder = { Text(tr("Coberturas, franquicia…", "Cover, excess…")) }, modifier = Modifier.fillMaxWidth(), shape = tileShape(top = true, bottom = policy == null),
            )
            if (policy != null) SheetSwitch(tr("Archivado", "Archived"), tr("Ya no lo tienes: no avisa", "You no longer have it: no reminders"), archived) { archived = it }
        }
        if (policy != null) SheetActions(
            listOfNotNull(
                onRenew?.let { SheetAction(AppIcons.Renew, tr("Apuntar renovación", "Log renewal"), onClick = it) },
                SheetAction(AppIcons.Delete, tr("Eliminar seguro", "Delete policy"), danger = true) { confirmDelete = true },
            ),
        )
    }
    deletingPrice?.let { p ->
        ConfirmDialog(
            title = tr("¿Quitar el precio de ${formatCents(p.amountCents)}?", "Remove the ${formatCents(p.amountCents)} price?"),
            text = null, onDismiss = { deletingPrice = null }, confirm = tr("Quitar", "Remove"),
        ) { hvm.deletePolicyPrice(p) }
    }
    if (confirmDelete && policy != null) ConfirmDialog(
        title = tr("¿Eliminar «${policy.name}»?", "Delete “${policy.name}”?"),
        text = tr("Se borran también sus precios. Los pagos que apuntaste como gastos no se tocan.", "Its prices are deleted too. Payments you logged as expenses aren't touched."),
        onDismiss = { confirmDelete = false },
    ) { hvm.deletePolicy(policy); onDismiss() }
}

@Composable
private fun DaysField(label: String, value: String, isError: Boolean, modifier: Modifier, shape: Shape, onChange: (String) -> Unit) = AppField(
    value = value, onValueChange = { onChange(it.filter(Char::isDigit).take(3)) }, label = { Text(label) }, isError = isError,
    singleLine = true, modifier = modifier, shape = shape, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
)

/** El coche (o la vivienda) del seguro; si aún no está, se puede crear aquí mismo. */
@Composable
private fun AssetPicker(vehicles: List<Vehicle>, home: Boolean, selectedId: Long?, onSelect: (Long?) -> Unit, onCreate: (Vehicle) -> Unit) {
    var newName by rememberSaveable(home) { mutableStateOf("") }
    val assets = vehicles.filter { it.isHome == home && (!it.archived || it.id == selectedId) }
    FieldLabel(if (home) tr("Vivienda", "Home") else tr("Coche", "Car"))
    if (assets.isNotEmpty()) {
        ChoiceChips(assets, { it.id == selectedId }, { "${it.emoji} ${it.name}" }) { onSelect(if (selectedId == it.id) null else it.id) }
        Spacer(Modifier.height(8.dp))
    }
    if (selectedId == null) AppField(
        value = newName, onValueChange = { newName = it.take(40) },
        label = { Text(if (home) tr("Añadir vivienda", "Add home") else tr("Añadir coche", "Add car")) },
        placeholder = { Text(if (home) tr("Ej.: Piso", "E.g. Flat") else tr("Ej.: León", "E.g. León")) },
        singleLine = true, modifier = Modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        trailingIcon = {
            QuietButton(
                onClick = {
                    onCreate(
                        if (home) Vehicle(name = newName.trim(), emoji = "🏠", kind = Vehicle.KIND_HOME, oilReminderMonths = null)
                        else Vehicle(name = newName.trim()),
                    )
                    newName = ""
                },
                enabled = newName.isNotBlank(),
            ) { Text(tr("Añadir", "Add")) }
        },
    )
}

/** Para la tarjeta de Más: el seguro que antes renueva. */
fun nextPolicyLabel(policies: List<Policy>, today: LocalDate = LocalDate.now()): String? {
    val r = Garage.reminders(emptyList(), emptyList(), policies).filter { it.kind == ReminderKind.POLICY && it.daysLeft(today) >= 0 }.minByOrNull { it.dueDate } ?: return null
    val days = r.daysLeft(today)
    return if (days == 0L) tr("${r.title} renueva hoy", "${r.title} renews today") else tr("${r.title} renueva en $days días", "${r.title} renews in $days days")
}
