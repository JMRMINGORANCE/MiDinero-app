package com.midinero.control.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.midinero.control.data.MerchantRoute
import com.midinero.control.data.Profile
import com.midinero.control.data.ProfileTotal
import com.midinero.control.data.Profiles
import com.midinero.control.domain.Categorizer
import com.midinero.control.domain.currentPeriod
import com.midinero.control.domain.formatCents
import com.midinero.control.domain.tr
import com.midinero.control.share.ShareApi
import com.midinero.control.share.ShareSync
import com.midinero.control.ui.ExtrasViewModel
import com.midinero.control.ui.theme.AppIcons
import com.midinero.control.ui.theme.Grout
import com.midinero.control.ui.theme.TileInner
import com.midinero.control.ui.theme.app
import com.midinero.control.ui.theme.motifFor
import kotlin.math.abs

internal fun Profile.color() = itemColor(id.toLong())

/** Perfiles: cada uno con sus datos aparte. Cambiar de perfil reinicia la app. */
@Composable
fun ProfilesScreen(onBack: () -> Unit, onOpenShare: (Int) -> Unit = {}, vm: ExtrasViewModel = viewModel()) {
    val profiles by vm.profiles.collectAsStateWithLifecycle()
    var creating by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<Int?>(null) }
    var switchingId by rememberSaveable { mutableStateOf<Int?>(null) }
    val routes by vm.routes.collectAsStateWithLifecycle()
    var addingRoute by rememberSaveable { mutableStateOf(false) }
    // Compartir: elegir cuál, crear uno para los dos o unirse al de otra persona
    var choosing by rememberSaveable { mutableStateOf(false) }
    var creatingShared by rememberSaveable { mutableStateOf(false) }
    var joining by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val sharedIds = remember(profiles) { ShareSync.sharedProfiles(context).map { it.id }.toSet() }
    Box(Modifier.fillMaxSize()) {
        ScreenGrid(bottom = 96.dp) {
            fullLine("header") {
                ScreenHeader(
                    tr("Perfiles", "Profiles"),
                    subtitle = tr("Cada perfil lleva sus gastos, categorías, presupuesto, ajustes y copias por separado", "Each profile keeps its own expenses, categories, budget, settings and backups"),
                    onBack = onBack,
                )
            }
            item(key = "profiles") {
                TileGrid(profiles.size, columns = 2) { i, tile ->
                    val p = profiles[i]
                    ProfileTile(p, open = p.id == vm.currentProfile, shared = p.id in sharedIds, tile, onEdit = { editingId = p.id }) { switchingId = p.id }
                }
            }
            if (ShareApi.available) item(key = "share") {
                MenuGroup(tr("En pareja o en familia", "With your partner or family")) {
                    profiles.filter { it.id in sharedIds }.forEach { p ->
                        ListTile(
                            title = p.name, detail = tr("Quién está, invitar o dejar de compartir", "Who's in, invite or stop sharing"), detailLines = 2,
                            onClick = { onOpenShare(p.id) }, chevron = true,
                        ) { EmojiBadge(p.emoji, color = p.color()) }
                    }
                    MenuRow(
                        AppIcons.Heart, SectionColors.merchants, tr("Compartir un perfil", "Share a profile"),
                        tr("Lo que apunta uno le aparece al otro, cada uno en su móvil", "What one logs shows up for the other, each on your own phone"),
                        onClick = { choosing = true },
                    )
                    MenuRow(
                        AppIcons.QrCode, SectionColors.trips, tr("Unirme al de otra persona", "Join someone else's"),
                        tr("Con el código que te enseñe en su móvil", "With the code shown on their phone"),
                        onClick = { joining = true },
                    )
                }
            }
            if (profiles.size > 1) {
                item(key = "totals") { AllProfilesTotals(vm) }
                item(key = "routes") { MerchantRoutes(profiles, routes, onAdd = { addingRoute = true }, onRemove = vm::removeRoute) }
            }
            item(key = "note") {
                TileGroup {
                    PlainTile {
                        SettingText(
                            tr(
                                "Los pagos detectados y los cargos fijos se apuntan en el perfil abierto, salvo los de los comercios que asignes a un perfil. Las apps de pago que se leen son las del perfil abierto (Ajustes → Detección); las copias automáticas de cada perfil se hacen aunque no esté abierto.",
                                "Detected payments and recurring charges go to the open profile, except those from merchants you assign to a profile. The payment apps read are the open profile's (Settings → Detection); each profile's automatic backups run even when it isn't open.",
                            ),
                        )
                    }
                }
            }
        }
        AppFab(tr("Nuevo perfil", "New profile"), action = { creating = true }, modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp))
    }

    if (addingRoute) {
        val frequent by vm.frequentMerchants.collectAsStateWithLifecycle()
        MerchantRouteEditor(profiles, frequent, onDismiss = { addingRoute = false }, onSave = { merchant, id -> vm.addRoute(merchant, id) })
    }
    if (choosing) ChooseSharedSheet(
        profiles.filter { it.id !in sharedIds },
        onNew = { choosing = false; creatingShared = true },
        onPick = { choosing = false; onOpenShare(it.id) },
        onDismiss = { choosing = false },
    )
    if (creatingShared) ProfileEditor(
        null, onDismiss = { creatingShared = false },
        onSave = { name, emoji ->
            vm.setFeatures(vm.features.value.copy(profiles = true))
            onOpenShare(vm.createProfile(name, emoji).id)
        },
        onDelete = null, startEmoji = "👫", startName = tr("Casa", "Home"),
    )
    if (joining) JoinSheet(onDismiss = { joining = false }, onJoined = { joining = false; vm.reloadProfiles(); switchingId = it.id })
    if (creating) ProfileEditor(null, onDismiss = { creating = false }, onSave = { name, emoji -> switchingId = vm.createProfile(name, emoji).id }, onDelete = null)
    profiles.firstOrNull { it.id == editingId }?.let { p ->
        ProfileEditor(
            p, onDismiss = { editingId = null },
            onSave = { name, emoji -> vm.renameProfile(p.copy(name = name.trim(), emoji = emoji)) },
            onDelete = if (p.id == Profiles.MAIN || p.id == vm.currentProfile) null else ({ vm.deleteProfile(p.id); editingId = null }),
        )
    }
    profiles.firstOrNull { it.id == switchingId }?.let { p ->
        AppDialog(
            onDismissRequest = { switchingId = null },
            title = { Text(tr("¿Abrir «${p.name}»?", "Open “${p.name}”?")) },
            text = { Text(tr("La app se reiniciará con los datos de ese perfil. No se pierde nada del actual.", "The app will restart with that profile's data. Nothing from the current one is lost.")) },
            confirmButton = { QuietButton(onClick = { switchingId = null; vm.switchTo(p.id) }) { Text(tr("Abrir", "Open")) } },
            dismissButton = { QuietButton(onClick = { switchingId = null }) { Text(tr("Ahora no", "Not now")) } },
        )
    }
}

/** Un perfil: su emoji y su nombre en grande. Tocarlo lo abre; el lápiz lo cambia. */
@Composable
private fun ProfileTile(p: Profile, open: Boolean, shared: Boolean, modifier: Modifier, onEdit: () -> Unit, onOpen: () -> Unit) {
    FillTile(p.color(), motifFor(p.emoji), fraction = null, modifier.semantics { selected = open }, onClick = if (open) null else onOpen, onClickLabel = tr("Abrir este perfil", "Open this profile"), shape = RoundedCornerShape(TileInner)) { tone ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(p.emoji, fontSize = 34.sp)
            // La zona táctil es de 48 dp, pero el lápiz queda alineado con el borde del texto
            IconButton(onClick = onEdit, modifier = Modifier.offset(x = 14.dp, y = (-10).dp)) {
                Icon(AppIcons.Edit, contentDescription = tr("Editar ${p.name}", "Edit ${p.name}"), tint = tone.content, modifier = Modifier.size(20.dp))
            }
        }
        Spacer(Modifier.weight(1f).height(18.dp))
        Text(p.name, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (open) Icon(AppIcons.CheckCircle, contentDescription = null, modifier = Modifier.padding(end = 5.dp).size(16.dp))
            Text(
                when { open -> tr("Abierto", "Open now"); p.id == Profiles.MAIN -> tr("Principal", "Main"); else -> tr("Toca para abrirlo", "Tap to open") } +
                    if (shared) tr(" · compartido", " · shared") else "",
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

// Los que se ofrecen a la vista; con «Ver todos los iconos…» se puede elegir cualquiera
private val profileEmojis = listOf("👤", "🙋", "👩", "👨", "👵", "👶", "👫", "👨‍👩‍👧", "🐶", "💼", "🏪", "🏠", "🏖️", "🚗", "🎓", "💰", "✈️", "⭐")

@Composable
private fun ProfileEditor(
    profile: Profile?, onDismiss: () -> Unit, onSave: (String, String) -> Unit, onDelete: (() -> Unit)?, startEmoji: String = "💼", startName: String = "",
) {
    var name by rememberSaveable { mutableStateOf(profile?.name ?: startName) }
    var emoji by rememberSaveable { mutableStateOf(profile?.emoji ?: startEmoji) }
    var pickingEmoji by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    EditorSheet(
        title = if (profile == null) tr("Nuevo perfil", "New profile") else tr("Editar perfil", "Edit profile"),
        onDismiss = onDismiss,
        primaryText = if (profile == null) tr("Crear", "Create") else tr("Guardar", "Save"),
        primaryEnabled = name.isNotBlank(),
        onPrimary = { onSave(name, emoji.trim().ifEmpty { "👤" }) },
    ) {
        if (profile == null) {
            SheetNote(tr("Empieza vacío, con las categorías de serie. Se lleva tu idioma, tema, moneda y bloqueo.", "It starts empty, with the default categories. It keeps your language, theme, currency and lock."))
            Spacer(Modifier.height(12.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Grout)) {
            AppField(
                value = emoji,
                // Cualquier emoji del teclado (los compuestos, como 👨‍👩‍👧, ocupan varios caracteres)
                onValueChange = { if (it.length <= 16) emoji = it },
                label = { Text(tr("Icono", "Icon")) },
                singleLine = true,
                shape = tileShape(top = true, bottom = true, end = false),
                modifier = Modifier.width(92.dp),
            )
            AppField(
                value = name, onValueChange = { name = it.take(30) },
                label = { Text(tr("Nombre", "Name")) },
                placeholder = { Text(tr("Ej.: Negocio, Casa…", "E.g. Business, Home…")) },
                singleLine = true,
                shape = tileShape(top = true, bottom = true, start = false),
                modifier = Modifier.weight(1f),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
        }
        FieldLabel(tr("Icono", "Icon"))
        EmojiTiles(profileEmojis, emoji, profile?.color() ?: SectionColors.trips) { emoji = it }
        QuietButton(onClick = { pickingEmoji = true }) { Text(tr("Ver todos los iconos…", "See all icons…")) }
        FieldHint(tr("O toca «Icono» y escribe cualquier emoji con el teclado.", "Or tap “Icon” and type any emoji with the keyboard."))
        if (pickingEmoji) EmojiPickerSheet(onDismiss = { pickingEmoji = false }, onPick = { emoji = it; pickingEmoji = false })
        if (onDelete != null) SheetActions(listOf(SheetAction(AppIcons.Delete, tr("Borrar perfil", "Delete profile"), danger = true) { confirmDelete = true }))
    }
    if (confirmDelete && onDelete != null && profile != null) DeleteProfileDialog(profile, onDismiss = { confirmDelete = false }, onDelete = onDelete)
}

/** Borrar un perfil no se puede deshacer: hay que escribir la palabra para confirmarlo. */
@Composable
private fun DeleteProfileDialog(profile: Profile, onDismiss: () -> Unit, onDelete: () -> Unit) {
    val word = tr("BORRAR", "DELETE")
    var typed by rememberSaveable { mutableStateOf("") }
    AppDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("¿Borrar «${profile.name}» y todos sus datos?", "Delete “${profile.name}” and all its data?")) },
        text = {
            Column {
                Text(tr("Se borran sus gastos, categorías, ajustes y tickets de este móvil. No se puede deshacer: si quieres conservarlos, haz antes una copia desde ese perfil. Escribe $word para confirmar.", "Its expenses, categories, settings and receipts are deleted from this phone. This can't be undone: to keep them, make a backup from that profile first. Type $word to confirm."))
                Spacer(Modifier.height(10.dp))
                AppField(value = typed, onValueChange = { typed = it }, label = { Text(tr("Escribe $word", "Type $word")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            val ready = typed.trim().equals(word, ignoreCase = true)
            QuietButton(onClick = { onDismiss(); onDelete() }, enabled = ready) {
                Text(tr("Borrar", "Delete"), color = if (ready) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        dismissButton = { QuietButton(onClick = onDismiss) { Text(tr("Cancelar", "Cancel")) } },
    )
}

/** En Más: el perfil abierto y un toque para cambiar a otro. */
@Composable
fun ProfileSwitcherCard(onManage: () -> Unit, modifier: Modifier = Modifier, vm: ExtrasViewModel = viewModel()) {
    val profiles by vm.profiles.collectAsStateWithLifecycle()
    var choosing by rememberSaveable { mutableStateOf(false) }
    val current = profiles.firstOrNull { it.id == vm.currentProfile } ?: return
    TileGroup(modifier) {
        ListTile(
            title = current.name,
            detail = tr("Perfil abierto", "Open profile"),
            onClick = { choosing = true },
            trailing = { Text(tr("Cambiar", "Switch"), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary) },
        ) { EmojiBadge(current.emoji, color = current.color()) }
    }
    if (choosing) ProfileSwitchSheet(vm, onManage = { choosing = false; onManage() }, onDismiss = { choosing = false })
}

/** Los perfiles, con lo gastado este mes en cada uno, para pasar de uno a otro con un toque (desde Más o desde Inicio). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileSwitchSheet(vm: ExtrasViewModel, onManage: () -> Unit, onDismiss: () -> Unit) {
    val profiles by vm.profiles.collectAsStateWithLifecycle()
    // Vacío mientras se calcula
    val totals by vm.profileTotals.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.loadProfileTotals(currentPeriod()) }
    AppSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 14.dp)) {
            Text(tr("Cambiar de perfil", "Switch profile"), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(bottom = 12.dp).asHeading())
            TileGroup {
                profiles.forEach { p ->
                    val open = p.id == vm.currentProfile
                    ListTile(
                        title = p.name,
                        detail = if (open) tr("Abierto", "Open now") else null,
                        modifier = Modifier.semantics { selected = open },
                        value = totals.firstOrNull { it.profile.id == p.id }?.let { formatCents(it.spentCents) },
                        valueDetail = if (totals.isEmpty()) null else tr("este mes", "this month"),
                        onClick = { onDismiss(); vm.switchTo(p.id) },
                        color = MaterialTheme.controlSurface,
                        trailing = if (open) ({ Icon(AppIcons.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp)) }) else null,
                    ) { EmojiBadge(p.emoji, color = p.color()) }
                }
                if (totals.size > 1) ListTile(title = tr("Todos los perfiles", "All profiles"), detail = null, value = formatCents(totals.sumOf { it.spentCents }), valueDetail = tr("este mes", "this month"), color = MaterialTheme.controlSurface)
            }
            FieldHint(tr("La app se reinicia con los datos del perfil elegido.", "The app restarts with the chosen profile's data."))
            TonalButton(onClick = onManage, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) { Text(tr("Gestionar perfiles", "Manage profiles")) }
        }
    }
}

/** Comercios asignados a un perfil: sus pagos detectados se apuntan ahí aunque esté abierto otro. */
@Composable
private fun MerchantRoutes(profiles: List<Profile>, routes: List<MerchantRoute>, onAdd: () -> Unit, onRemove: (String) -> Unit) {
    Section(tr("Comercios de cada perfil", "Merchants per profile")) {
        TileGroup {
            routes.forEach { r ->
                val p = profiles.firstOrNull { it.id == r.profileId } ?: return@forEach
                ListTile(
                    title = r.merchant,
                    detail = "→ ${p.emoji} ${p.name}",
                    trailing = { RoundAction(AppIcons.Close, tr("Quitar ${r.merchant}", "Remove ${r.merchant}"), { onRemove(r.merchant) }) },
                ) { MerchantBadge(r.merchant, null) }
            }
            PlainTile {
                SettingText(
                    tr(
                        "Los pagos detectados en estos comercios se apuntan siempre en su perfil, aunque tengas otro abierto. Ej.: Makro → 💼 Negocio.",
                        "Detected payments at these merchants always go to their profile, even if another one is open. E.g. Makro → 💼 Business.",
                    ),
                )
                TonalButton(onClick = onAdd, modifier = Modifier.padding(top = 12.dp)) { Text(tr("Asignar un comercio", "Assign a merchant")) }
            }
        }
    }
}

@Composable
private fun MerchantRouteEditor(profiles: List<Profile>, frequent: List<String>, onDismiss: () -> Unit, onSave: (String, Int) -> Unit) {
    var merchant by rememberSaveable { mutableStateOf("") }
    var profileId by rememberSaveable { mutableStateOf(profiles.firstOrNull { it.id != Profiles.current }?.id ?: Profiles.MAIN) }
    EditorSheet(
        title = tr("Comercio de un perfil", "Merchant for a profile"),
        onDismiss = onDismiss,
        primaryText = tr("Guardar", "Save"),
        primaryEnabled = Categorizer.merchantKey(merchant).isNotBlank(),
        onPrimary = { onSave(merchant.trim(), profileId) },
    ) {
        AppField(
            value = merchant, onValueChange = { merchant = it.take(40) },
            label = { Text(tr("Comercio", "Merchant")) },
            placeholder = { Text(tr("Ej.: Mercadona, Makro…", "E.g. Tesco, Makro…")) },
            supportingText = { Text(tr("Vale con una parte del nombre: «Mercadona» sirve para «MERCADONA 4432 VALENCIA».", "Part of the name is enough: “Tesco” matches “TESCO STORES 2041”.")) },
            singleLine = true, modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        )
        if (frequent.isNotEmpty()) {
            FieldLabel(tr("Tus comercios más habituales", "Your most frequent merchants"))
            ChoiceChips(frequent, { it == merchant }, { it }) { merchant = it }
        }
        FieldLabel(tr("Se apunta en", "Goes to"))
        ChoiceChips(profiles, { it.id == profileId }, { "${it.emoji} ${it.name}" }) { profileId = it.id }
    }
}

/** Lo gastado e ingresado en cada perfil y en todos juntos, mes a mes. */
@Composable
private fun AllProfilesTotals(vm: ExtrasViewModel) {
    var month by remember { mutableStateOf(currentPeriod()) }
    val totals by vm.profileTotals.collectAsStateWithLifecycle()
    LaunchedEffect(month) { vm.loadProfileTotals(month) }
    Section(tr("Total de todos los perfiles", "All profiles total")) {
        MonthSwitcher(month, onPrevious = { month = month.minusMonths(1) }, onNext = { month = month.plusMonths(1) })
        Spacer(Modifier.height(10.dp))
        TileGroup {
            totals.forEach { t ->
                ListTile(
                    title = t.profile.name,
                    detail = if (t.incomeCents > 0) tr("Ingresos ${formatCents(t.incomeCents)}", "Income ${formatCents(t.incomeCents)}") else null,
                    value = formatCents(t.spentCents),
                    valueDetail = tr("gastado", "spent"),
                ) { EmojiBadge(t.profile.emoji, color = t.profile.color()) }
            }
            if (totals.isNotEmpty()) TotalsTiles(totals)
        }
    }
}

@Composable
private fun TotalsTiles(totals: List<ProfileTotal>) {
    val spent = totals.sumOf { it.spentCents }
    val income = totals.sumOf { it.incomeCents }
    val balance = income - spent
    TileRows(3, columns = 3) { i, tile ->
        when (i) {
            0 -> StatTile(tr("Gastos", "Spent"), formatCents(spent), null, tile)
            1 -> StatTile(tr("Ingresos", "Income"), formatCents(income), null, tile)
            else -> StatTile(
                tr("Balance", "Balance"), (if (balance >= 0) "+" else "−") + formatCents(abs(balance)), null, tile,
                container = if (balance >= 0) MaterialTheme.app.okWash else MaterialTheme.app.overWash,
            )
        }
    }
}
