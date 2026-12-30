package com.midinero.control.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.midinero.control.data.Profile
import com.midinero.control.data.Profiles
import com.midinero.control.domain.SharedBooks
import com.midinero.control.domain.formatCents
import com.midinero.control.domain.tr
import com.midinero.control.share.ShareKey
import com.midinero.control.share.ShareProblem
import com.midinero.control.share.ShareSync
import com.midinero.control.share.SharedPerson
import com.midinero.control.ui.ShareViewModel
import com.midinero.control.ui.theme.AppIcons
import com.midinero.control.ui.theme.Grout
import com.midinero.control.ui.theme.TileInner
import com.midinero.control.ui.theme.app
import com.midinero.control.ui.theme.toneOf
import kotlinx.coroutines.delay

/** Compartir un perfil: qué supone y cómo te verán o, si ya se comparte, el código para invitar, quién está y cuánto lleva cada uno. */
@Composable
fun ShareScreen(profileId: Int, onBack: () -> Unit, vm: ShareViewModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val problem by vm.problem.collectAsStateWithLifecycle()
    var leaving by rememberSaveable { mutableStateOf(false) }
    var starting by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(profileId) { vm.clearProblem(); vm.load(profileId) }
    val context = LocalContext.current
    val profile = remember(profileId) { Profiles.list(context).firstOrNull { it.id == profileId } } ?: return
    // Mientras se lee cómo está, solo la cabecera
    val loaded = state?.takeIf { it.id == profileId }
    val info = loaded?.info
    val alone = info != null && info.people.count { !it.left } < 2

    // Con la pantalla abierta se está pendiente: así se ve al momento que la otra persona ha entrado
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    if (info != null) LaunchedEffect(profileId) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) { vm.keepUpToDate(profileId); delay(4_000) }
        }
    }

    ScreenGrid {
        fullLine("header") {
            ScreenHeader(
                "${profile.emoji} ${profile.name}",
                subtitle = when {
                    loaded == null -> null
                    info == null -> tr("Llevad las mismas cuentas, cada uno en su móvil", "Keep the same accounts, each on your own phone")
                    alone -> tr("Falta que entre la otra persona", "Waiting for the other person to join")
                    else -> tr("Compartido", "Shared")
                },
                onBack = onBack,
            )
        }
        if (loaded == null) return@ScreenGrid
        if (info == null) {
            item(key = "what") { WhatIsShared() }
            item(key = "start") {
                AppButton(onClick = { starting = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 58.dp)) {
                    Text(tr("Compartir este perfil", "Share this profile"), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                }
            }
        } else {
            if (!alone) item(key = "people") { PeopleTiles(info) }
            // Con las cuentas llevándose, siguen a la vista aunque la otra persona haya dejado el perfil
            if (!alone || info.books.rules.on) item(key = "books") { BooksSection(info, profile, vm) }
            item(key = "invite") { InviteTile(info.code, profile, open = alone) }
            if (alone) item(key = "people") { PeopleTiles(info) }
            item(key = "status") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TileGroup {
                        if (profile.id != Profiles.current) ListTile(
                            title = tr("Abrir «${profile.name}»", "Open “${profile.name}”"), detailLines = 6,
                            detail = tr("Ahora tienes abierto otro perfil, y ahí se apuntan tus pagos. La app se reiniciará.", "You have another profile open, and your payments are logged there. The app will restart."),
                            onClick = { vm.open(profile.id) }, chevron = true,
                        ) { EmojiBadge(profile.emoji, color = profile.color()) }
                        ListTile(
                            title = if (problem == null) tr("Al día", "Up to date") else tr("Pendiente", "Pending"),
                            detail = problem?.message() ?: tr("Actualizado ${ago(info.syncedAt)}. Toca para actualizar.", "Updated ${ago(info.syncedAt)}. Tap to refresh."),
                            detailLines = 6,
                            onClick = { vm.sync(profileId) },
                            trailing = if (busy) ({ CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 3.dp) }) else null,
                        ) { IconBadge(AppIcons.Sync, SectionColors.goals) }
                    }
                    SheetActions(listOf(SheetAction(AppIcons.Leave, tr("Dejar de compartir", "Stop sharing"), danger = true) { leaving = true }))
                }
            }
        }
    }
    if (starting && loaded != null && info == null) StartSheet(vm.me, busy, problem, onDismiss = { starting = false; vm.clearProblem() }) { name, emoji -> vm.create(profileId, name, emoji) }
    if (leaving) ConfirmDialog(
        title = tr("¿Dejar de compartir «${profile.name}»?", "Stop sharing “${profile.name}”?"),
        text = tr(
            "Todo lo apuntado se queda en este móvil y también en los demás, pero desde ahora cada uno seguirá por su cuenta.",
            "Everything logged stays on this phone and on the others too, but from now on each of you carries on separately.",
        ) + info?.books?.owed?.firstOrNull { it.from == info.me || it.to == info.me }?.let {
            "\n\n" + tr("Antes, tenlo en cuenta: ", "Before you go: ") + it.sentence(info.people, info.me) + tr(". Aquí dejará de verse.", ". It will no longer be shown here.")
        }.orEmpty(),
        confirm = tr("Dejar de compartir", "Stop sharing"),
        onDismiss = { leaving = false },
        onConfirm = { starting = false; vm.leave(profileId) },
    )
}

/** Qué se comparte, qué no y quién puede verlo. */
@Composable
private fun WhatIsShared() {
    TileGroup {
        PlainTile {
            Text(
                tr(
                    "Lo que apunta uno, a mano o al pagar con el móvil, le aparece al otro en unos segundos y con su nombre.",
                    "What one of you logs, by hand or by paying with the phone, shows up for the other in seconds, with their name.",
                ),
                style = MaterialTheme.typography.bodyLarge,
            )
        }
        ListTile(
            title = tr("Se comparte", "What's shared"), detailLines = 9,
            detail = tr("Todo lo de este perfil: gastos, ingresos, categorías, límites, presupuesto y cargos fijos", "Everything in this profile: expenses, income, categories, limits, budget and recurring charges"),
        ) { IconBadge(AppIcons.People, SectionColors.debts) }
        ListTile(
            title = tr("No se comparte", "What isn't"), detailLines = 9,
            detail = tr("Tus otros perfiles, las fotos de los tickets, los métodos de pago y el texto de los avisos del banco", "Your other profiles, receipt photos, payment methods and the text of your bank's notifications"),
        ) { IconBadge(AppIcons.EyeOff, SectionColors.settings) }
        ListTile(
            title = tr("Va cifrado", "It's encrypted"), detailLines = 9,
            detail = tr("Pasa por Internet, pero solo se puede leer en vuestros móviles", "It goes over the Internet, but it can only be read on your phones"),
        ) { IconBadge(AppIcons.Lock, SectionColors.goals) }
    }
}

private val personEmojis = listOf("🙂", "👩", "👨", "👱‍♀️", "👨‍🦱", "👩‍🦰", "👵", "👴", "🦊", "🐻", "🐱", "🌻")

/** Cómo te verán los demás. */
@Composable
private fun PersonFields(name: String, emoji: String, onName: (String) -> Unit, onEmoji: (String) -> Unit) {
    Column {
        AppField(
            value = name, onValueChange = { onName(it.take(20)) },
            label = { Text(tr("Tu nombre", "Your name")) },
            placeholder = { Text(tr("Así te verá la otra persona", "How the other person will see you")) },
            leadingIcon = { Text(emoji, fontSize = 22.sp) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        EmojiTiles(personEmojis, emoji, SectionColors.debts, onSelect = onEmoji)
    }
}

/** Antes de compartir: cómo te llamas. En una hoja, para que el teclado no tape el campo. */
@Composable
private fun StartSheet(me: Pair<String, String>, busy: Boolean, problem: ShareProblem?, onDismiss: () -> Unit, onStart: (String, String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(me.first) }
    var emoji by rememberSaveable { mutableStateOf(me.second) }
    EditorSheet(
        title = tr("¿Quién eres?", "Who are you?"),
        onDismiss = { if (!busy) onDismiss() },
        primaryText = if (busy) tr("Un momento…", "One moment…") else tr("Compartir", "Share"),
        primaryEnabled = name.isNotBlank() && !busy,
        closeOnPrimary = false,
        onPrimary = { onStart(name.trim(), emoji) },
    ) {
        PersonFields(name, emoji, { name = it }, { emoji = it })
        problem?.let { FieldHint(it.message(), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, error = true) }
    }
}

/** El código para que entre otra persona. Con alguien ya dentro se queda plegado. */
@Composable
private fun InviteTile(code: String, profile: Profile, open: Boolean) {
    val context = LocalContext.current
    var shown by rememberSaveable(open) { mutableStateOf(open) }
    TileGroup {
        if (!open) ExpandTile(tr("Invitar a alguien más", "Invite someone else"), shown, { shown = !shown }) { }
        if (shown) {
            PlainTile {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    QrCode(code, Modifier.widthIn(max = 260.dp).fillMaxWidth())
                    Text(
                        tr("Que lo escanee desde su MiDinero: Más, Compartir en pareja, Unirme al de otra persona.", "Have them scan it from their MiDinero: More, Share with your partner, Join someone's."),
                        style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 14.dp),
                    )
                    Text(
                        tr("Quien tenga este código verá todo lo de este perfil.", "Whoever has this code will see everything in this profile."),
                        style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
            TileRows(2, columns = 2) { i, tile ->
                if (i == 0) ActionTile(AppIcons.Share, tr("Enviar el código", "Send the code"), tile) {
                    val text = tr("Para llevar juntos «${profile.name}» en MiDinero, copia este código entero y pégalo en Más → Compartir en pareja → Unirme:", "To keep “${profile.name}” together in MiDinero, copy this whole code and paste it in More → Share with your partner → Join:")
                    runCatching { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "$text\n\n$code"), null)) }
                } else ActionTile(AppIcons.Copy, tr("Copiar", "Copy"), tile) {
                    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(
                        ClipData.newPlainText("MiDinero", code).apply {
                            // Que Android no enseñe el código en la vista previa del portapapeles
                            description.extras = android.os.PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
                        },
                    )
                    Toast.makeText(context, tr("Código copiado", "Code copied"), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}

/** Un código QR en oscuro sobre blanco, también con el tema oscuro: así lo leen todas las cámaras. */
@Composable
private fun QrCode(text: String, modifier: Modifier = Modifier) {
    val matrix = remember(text) {
        QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 0, EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M))
    }
    val description = tr("Código QR para entrar en el perfil", "QR code to join the profile")
    Box(modifier.aspectRatio(1f).background(Color.White, RoundedCornerShape(20.dp)).padding(22.dp).semantics { contentDescription = description }) {
        Canvas(Modifier.fillMaxWidth().aspectRatio(1f)) {
            val cell = size.width / matrix.width
            for (y in 0 until matrix.height) for (x in 0 until matrix.width) if (matrix[x, y]) {
                // Un pelo más grande, para que no se vean juntas entre los cuadros
                drawRect(Color(0xFF10123A), Offset(x * cell, y * cell), Size(cell + 0.6f, cell + 0.6f))
            }
        }
    }
}

/** Quién está en el perfil y lo que ha gastado cada uno este mes. */
@Composable
private fun PeopleTiles(info: ShareSync.Info) {
    TileGroup {
        info.people.forEach { p ->
            ListTile(
                title = if (p.id == info.me) tr("${p.name} (tú)", "${p.name} (you)") else p.name,
                detail = if (p.left) tr("Ya no comparte este perfil", "No longer shares this profile") else null,
                value = formatCents(info.spent[p.id] ?: 0),
                valueDetail = tr("este mes", "this month"),
            ) { EmojiBadge(p.emoji, color = p.color()) }
        }
    }
}

private val personColors = with(SectionColors) { listOf(trips, merchants, goals, recurring, electricity, debts) }

/** El color de cada persona: distinto del de las demás y el mismo en todas las pantallas y móviles. */
internal fun SharedPerson.color(): Color = personColors[order % personColors.size]

/**
 * Lo gastado por cada persona, en teselas tan anchas como su parte, y debajo cómo van las cuentas entre ellas ([books]), si se
 * llevan. Va en Inicio cuando el perfil abierto se comparte.
 */
@Composable
internal fun PeopleSplit(people: List<Pair<SharedPerson, Long>>, me: String, onClick: () -> Unit, modifier: Modifier = Modifier, books: SharedBooks? = null) {
    val total = people.sumOf { it.second.coerceAtLeast(0) }
    if (people.size < 2 || (total <= 0 && books == null)) return
    @Composable
    fun Part(p: SharedPerson, cents: Long, size: Modifier) {
        val tone = toneOf(p.color())
        Tile(size, onClick = onClick, color = tone.container, shape = RoundedCornerShape(TileInner)) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                Text("${p.emoji} ${if (p.id == me) tr("Tú", "You") else p.name}", style = MaterialTheme.typography.labelLarge, color = tone.content, maxLines = 1, overflow = TextOverflow.Ellipsis)
                FitText(formatCents(cents), MaterialTheme.typography.titleLarge, color = tone.content)
            }
        }
    }
    TileGroup(modifier) {
        // Con la letra grande no caben una al lado de otra
        if (total <= 0) Unit
        else if (largeText()) people.forEach { (p, cents) -> Part(p, cents, Modifier.fillMaxWidth()) }
        else Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Grout)) {
            people.forEach { (p, cents) ->
                // Aunque haya puesto poco, que se lea su nombre
                Part(p, cents, Modifier.weight((cents.coerceAtLeast(0).toFloat() / total).coerceIn(0.3f, 1f)).fillMaxHeight())
            }
        }
        if (books != null) Tile(Modifier.fillMaxWidth(), onClick = onClick) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(books.headline(people.map { it.first }, me), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Chevron()
            }
        }
    }
}

/** Unirse al perfil de otra persona: escanear o pegar su código y decir cómo te llamas. */
@Composable
internal fun JoinSheet(onDismiss: () -> Unit, onJoined: (Profile) -> Unit, vm: ShareViewModel = viewModel()) {
    val context = LocalContext.current
    val busy by vm.busy.collectAsStateWithLifecycle()
    val problem by vm.problem.collectAsStateWithLifecycle()
    var code by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf(vm.me.first) }
    var emoji by rememberSaveable { mutableStateOf(vm.me.second) }
    val valid = remember(code) { ShareKey.parse(code) != null }
    var nothingToPaste by rememberSaveable { mutableStateOf(false) }
    fun use(text: String) { code = text; nothingToPaste = ShareKey.parse(text) == null; vm.clearProblem() }
    LaunchedEffect(Unit) { vm.clearProblem() }
    EditorSheet(
        title = tr("Unirme a un perfil", "Join a profile"),
        onDismiss = { if (!busy) onDismiss() },
        primaryText = if (busy) tr("Descargando…", "Downloading…") else tr("Unirme", "Join"),
        primaryEnabled = valid && name.isNotBlank() && !busy,
        closeOnPrimary = false,
        onPrimary = { vm.join(code, name.trim(), emoji) { onJoined(it) } },
    ) {
        if (valid) SheetNote(tr("Código leído. Al unirte se crea un perfil nuevo en este móvil con todo lo que tenga; los tuyos no cambian.", "Code read. Joining creates a new profile on this phone with everything in it; yours don't change."))
        else {
            TileGrid(2, columns = 2) { i, tile ->
                if (i == 0) ActionTile(AppIcons.QrCode, tr("Escanear su código", "Scan their code"), tile) {
                    scan(context, onCode = ::use) {
                        Toast.makeText(context, tr("Este móvil no puede escanear desde aquí. Pídele que te envíe el código, cópialo y pulsa Pegar.", "This phone can't scan from here. Ask them to send you the code, copy it and tap Paste."), Toast.LENGTH_LONG).show()
                    }
                } else ActionTile(AppIcons.Copy, tr("Pegar el código", "Paste the code"), tile) {
                    use(context.getSystemService(ClipboardManager::class.java)?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty().take(2_000))
                }
            }
            if (nothingToPaste) FieldHint(
                tr("Ahí no hay ningún código de MiDinero. Copia entero el mensaje que te ha enviado y vuelve a pulsar Pegar.", "There's no MiDinero code there. Copy the whole message they sent you and tap Paste again."),
                Modifier.semantics { liveRegion = LiveRegionMode.Polite }, error = true,
            ) else FieldHint(tr("Lo tiene en Más → Compartir en pareja. Te lo puede enseñar o enviar.", "They'll find it in More → Share with your partner. They can show it or send it to you."))
        }
        Spacer(Modifier.height(10.dp))
        PersonFields(name, emoji, { name = it }, { emoji = it })
        problem?.let { FieldHint(it.message(), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, error = true) }
    }
}

/** Abre el lector de códigos de Google Play, que no necesita permiso de cámara. */
private fun scan(context: Context, onCode: (String) -> Unit, onUnavailable: () -> Unit) {
    val options = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).enableAutoZoom().build()
    runCatching {
        GmsBarcodeScanning.getClient(context, options).startScan()
            .addOnSuccessListener { it.rawValue?.let(onCode) }
            .addOnFailureListener { onUnavailable() }
    }.onFailure { onUnavailable() }
}

/** Qué perfil compartir: uno nuevo para los dos o uno de los que ya hay. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChooseSharedSheet(profiles: List<Profile>, onNew: () -> Unit, onPick: (Profile) -> Unit, onDismiss: () -> Unit) {
    AppSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 20.dp)) {
            Text(tr("¿Qué queréis compartir?", "What do you want to share?"), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(bottom = 12.dp).asHeading())
            TileGroup {
                ListTile(
                    title = tr("Un perfil nuevo", "A new profile"),
                    detail = tr("Empieza vacío, y cada uno conserva el suyo aparte", "It starts empty, and each of you keeps your own separately"), detailLines = 2,
                    color = MaterialTheme.controlSurface, onClick = onNew, chevron = true,
                ) { EmojiBadge("👫", color = SectionColors.debts) }
                profiles.forEach { p ->
                    ListTile(
                        title = p.name, detail = tr("Con todo lo que ya tiene", "With everything already in it"),
                        color = MaterialTheme.controlSurface, onClick = { onPick(p) }, chevron = true,
                    ) { EmojiBadge(p.emoji, color = p.color()) }
                }
            }
        }
    }
}

internal fun ShareProblem.message(): String = when (this) {
    ShareProblem.NO_INTERNET -> tr("No hay conexión. Prueba otra vez cuando vuelva.", "No connection. Try again when you're back online.")
    ShareProblem.BAD_CODE -> tr("Ese código no es de MiDinero o está incompleto. Empieza por MD1.", "That isn't a MiDinero code or it's incomplete. It starts with MD1.")
    ShareProblem.NOT_FOUND -> tr("Ese código ya no sirve: la otra persona ha dejado de compartir ese perfil.", "That code no longer works: the other person has stopped sharing that profile.")
    ShareProblem.FULL -> tr("Ese perfil ya está en 6 móviles, el máximo.", "That profile is already on 6 phones, the maximum.")
    ShareProblem.OLD_APP -> tr("La otra persona usa una versión más nueva de MiDinero. Actualiza la app para seguir al día.", "The other person uses a newer version of MiDinero. Update the app to stay up to date.")
    ShareProblem.OTHER -> tr("El servidor no responde ahora mismo. Lo que apuntes se enviará en cuanto vuelva.", "The server isn't responding right now. What you log will be sent as soon as it's back.")
}

/** «ahora mismo», «hace 5 min», «hace 3 h»… */
private fun ago(time: Long): String {
    val minutes = (System.currentTimeMillis() - time) / 60_000
    return when {
        time == 0L || minutes < 1 -> tr("ahora mismo", "just now")
        minutes < 60 -> tr("hace $minutes min", "$minutes min ago")
        minutes < 48 * 60 -> tr("hace ${minutes / 60} h", "${minutes / 60} h ago")
        else -> tr("hace ${minutes / 60 / 24} días", "${minutes / 60 / 24} days ago")
    }
}
