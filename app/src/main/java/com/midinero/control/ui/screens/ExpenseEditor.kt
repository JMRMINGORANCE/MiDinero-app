package com.midinero.control.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.midinero.control.MiDineroApp
import com.midinero.control.data.Category
import com.midinero.control.data.CustomMerchantsState
import com.midinero.control.data.DEMO_MARKER
import com.midinero.control.data.Expense
import com.midinero.control.data.ExpenseSource
import com.midinero.control.data.FuelState
import com.midinero.control.data.MerchantSuggestion
import com.midinero.control.data.PaymentMethodsState
import com.midinero.control.data.Profile
import com.midinero.control.data.Profiles
import com.midinero.control.data.ReceiptOcr
import com.midinero.control.data.ReceiptStore
import com.midinero.control.data.TagsState
import com.midinero.control.data.Trip
import com.midinero.control.data.VehiclesState
import com.midinero.control.domain.Categorizer
import com.midinero.control.domain.Currencies
import com.midinero.control.domain.CustomMerchants
import com.midinero.control.domain.Lang
import com.midinero.control.domain.MerchantCatalog
import com.midinero.control.domain.Meters
import com.midinero.control.domain.ReceiptReading
import com.midinero.control.domain.Recurrence
import com.midinero.control.domain.Tags
import com.midinero.control.domain.TrackerKind
import com.midinero.control.domain.TripStats
import com.midinero.control.domain.TripStatus
import com.midinero.control.domain.centsToInput
import com.midinero.control.domain.dateOf
import com.midinero.control.domain.formatCents
import com.midinero.control.domain.parseQuantity
import com.midinero.control.domain.parseUserAmount
import com.midinero.control.domain.shortLabel
import com.midinero.control.domain.tr
import com.midinero.control.domain.zone
import com.midinero.control.share.SharedPerson
import com.midinero.control.ui.theme.AppIcons
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.abs
import kotlinx.coroutines.launch

/** Lo que devuelve el editor al guardar. [amountCents] siempre en euros; si se pagó en otra moneda, el original va aparte. */
data class ExpenseDraft(
    val amountCents: Long,
    val merchant: String,
    val note: String,
    val categoryId: Long?,
    val timestamp: Long,
    val learn: Boolean,
    val isIncome: Boolean,
    val originalCurrency: String? = null,
    val originalAmountCents: Long? = null,
    val rate: Double? = null,
    val tripId: Long? = null,
    val receipt: String? = null,
    /** Datos extra del panel de su categoría (litros, kWh…), ya codificados; null = ninguno. */
    val details: String? = null,
    /** Repostaje anterior al que anotar los km que duró (solo al apuntar uno nuevo). */
    val previousFuelId: Long? = null,
    val previousFuelKm: Double? = null,
    /** Método de pago (tabla de cuentas); null = ninguno. */
    val accountId: Long? = null,
)


/**
 * Hoja para crear o editar un movimiento: el tipo, la cifra en grande, dónde y cuándo en una sola pieza, la categoría
 * y, después, lo opcional. [expense] null = gasto nuevo.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ExpenseEditorDialog(
    expense: Expense?,
    categories: List<Category>,
    onDismiss: () -> Unit,
    onSave: (ExpenseDraft) -> Unit,
    onDelete: (() -> Unit)? = null,
    defaultDate: LocalDate = LocalDate.now(),
    /** Para un gasto nuevo: hora, comercio, nota e importe con que empieza (al apuntar un aviso a mano). */
    initialTime: LocalTime? = null,
    initialMerchant: String = "",
    initialNote: String = "",
    initialAmountCents: Long? = null,
    merchantSuggestions: List<MerchantSuggestion> = emptyList(),
    onDuplicate: (() -> Unit)? = null,
    incomeCategories: List<Category> = emptyList(),
    onOpenHistory: (() -> Unit)? = null,
    initialCategoryId: Long? = null,
    onShare: (() -> Unit)? = null,
    /** De un pago de un cargo fijo con fin: cuántos quedan después de él. */
    paymentsLeft: Int? = null,
    /** En un perfil compartido, quién lo apuntó si no eres tú. */
    author: SharedPerson? = null,
    /** Con varios perfiles: los otros perfiles a los que se puede pasar el movimiento. */
    moveProfiles: List<Profile> = emptyList(),
    onMoveToProfile: ((Profile) -> Unit)? = null,
    rateFor: (String) -> Double? = { null },
    trips: List<Trip> = emptyList(),
    /** Si se pasa, el selector de categorías ofrece crear una nueva (ver [CategoryPicker]). */
    onCreateCategory: ((Category, (Long?) -> Unit) -> Unit)? = null,
    /** Apunta la devolución de este gasto por el importe (en positivo) que recibe. */
    onRefund: ((Long) -> Unit)? = null,
    /** Para un gasto nuevo: datos extra con que empieza (el coche ya elegido, por ejemplo). */
    initialDetails: String? = null,
) {
    // Una devolución se edita en positivo y se guarda en negativo (resta de lo gastado; no es un ingreso)
    var refundMode by rememberSaveable { mutableStateOf(expense?.isRefund == true) }
    var isIncome by rememberSaveable { mutableStateOf(expense?.isIncome ?: false) }
    val shownCategories = if (isIncome) incomeCategories else categories
    var currency by rememberSaveable { mutableStateOf(expense?.originalCurrency ?: Currencies.base) }
    var amountText by rememberSaveable {
        mutableStateOf(expense?.let { centsToInput(abs(it.originalAmountCents ?: it.amountCents)) } ?: initialAmountCents?.let { centsToInput(it) } ?: "")
    }
    var rateText by rememberSaveable {
        mutableStateOf(
            expense?.let { e ->
                val orig = e.originalAmountCents
                if (e.originalCurrency != null && orig != null && orig > 0) rateToInput(e.amountCents.toDouble() / orig) else null
            } ?: "",
        )
    }
    var moveMenu by remember { mutableStateOf(false) }
    var askingRefund by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val receiptStore = remember { ReceiptStore(context.applicationContext) }
    val scope = rememberCoroutineScope()
    var receipt by rememberSaveable { mutableStateOf(expense?.receipt) }
    var importingReceipt by remember { mutableStateOf(false) }
    var viewingReceipt by remember { mutableStateOf(false) }
    var receiptError by remember { mutableStateOf(false) }
    // Lectura del ticket (importe, comercio y fecha): se aplica más abajo, donde están esos campos
    var readingReceipt by remember { mutableStateOf(false) }
    var receiptReading by remember { mutableStateOf<ReceiptReading?>(null) }
    var receiptReadFailed by remember { mutableStateOf(false) }
    fun readReceipt(name: String) {
        val file = receiptStore.file(name) ?: return
        readingReceipt = true
        receiptReadFailed = false
        scope.launch {
            val r = ReceiptOcr.read(context.applicationContext, file)
            readingReceipt = false
            if (r == null) receiptReadFailed = true else receiptReading = r
        }
    }
    fun importReceipt(uri: Uri) {
        importingReceipt = true
        scope.launch {
            val name = receiptStore.import(uri)
            importingReceipt = false
            receiptError = name == null
            if (name != null) {
                receipt = name
                // Gasto nuevo sin importe: se lee el ticket para rellenarlo
                if (expense == null) readReceipt(name)
            }
        }
    }
    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) importReceipt(uri)
    }
    // La ruta de la foto se crea al pulsar «Hacer foto», no al dibujar el editor: si fallara, no rompe la hoja
    var cameraUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = cameraUri
        if (ok && uri != null) importReceipt(uri)
    }
    // Viajes que se pueden elegir: los que no han terminado y el que ya tuviera el gasto
    val tripChoices = remember(trips, expense) {
        trips.filter { it.id == expense?.tripId || TripStats.status(it, defaultDate) != TripStatus.FINISHED }
    }
    var tripId by rememberSaveable {
        mutableStateOf(
            if (expense != null) expense.tripId
            else trips.firstOrNull { it.autoAssign && TripStats.status(it, defaultDate) == TripStatus.ACTIVE }?.id,
        )
    }
    var merchant by rememberSaveable { mutableStateOf(expense?.merchant ?: initialMerchant) }
    // Foto del comercio: se guarda como comercio tuyo y se recuerda en sus próximos pagos
    var editingMerchantPhoto by rememberSaveable { mutableStateOf(false) }
    val customMerchants by CustomMerchantsState.list.collectAsState()
    val customMerchant = remember(merchant, customMerchants) { CustomMerchants.find(customMerchants, merchant) }
    val canPhoto = !isIncome && merchant.isNotBlank()
    val merchantPhotoName = remember(merchant, customMerchant) { customMerchant?.name ?: CustomMerchants.suggestName(merchant) }
    val hasPhotoOrLogo = remember(merchant, customMerchant) {
        customMerchant?.photo != null || MerchantCatalog.find(merchant)?.let { MerchantLogos.get(context, it.name) } != null
    }
    var note by rememberSaveable { mutableStateOf(expense?.note ?: initialNote) }
    var categoryId by rememberSaveable { mutableStateOf(expense?.categoryId ?: initialCategoryId) }
    // Datos extra (litros, kWh…) si la categoría va a un panel de casa y coche
    val vehicles by VehiclesState.list.collectAsState()
    val detailsInput = rememberDetailsInput(expense?.details ?: initialDetails, vehicles)
    // Método de pago (si está activado en Ajustes → Activar más funciones)
    val features by Profiles.features.collectAsState()
    val paymentMethods by PaymentMethodsState.list.collectAsState()
    val defaultMethod by PaymentMethodsState.defaultId.collectAsState()
    var methodId by rememberSaveable { mutableStateOf(if (expense != null) expense.accountId else defaultMethod) }
    val trackerKind = if (isIncome) null else TrackerKind.of(shownCategories.firstOrNull { it.id == categoryId }?.kind)
    var date by rememberSaveable { mutableStateOf(expense?.let { dateOf(it.timestamp) } ?: defaultDate) }
    var receiptFilled by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(receiptReading) {
        val r = receiptReading ?: return@LaunchedEffect
        val parts = mutableListOf<String>()
        if (r.amountCents != null && (amountText.isBlank() || expense != null)) { amountText = centsToInput(r.amountCents); parts += formatCents(r.amountCents) }
        if (r.merchant != null && (merchant.isBlank() || expense != null)) { merchant = r.merchant; parts += r.merchant }
        if (r.date != null) { date = r.date; parts += r.date.shortLabel() }
        receiptFilled = parts.joinToString(" · ").ifBlank { null }
        receiptReading = null
    }
    var time by rememberSaveable {
        mutableStateOf(
            expense?.let { Instant.ofEpochMilli(it.timestamp).atZone(zone).toLocalTime() }
                ?: initialTime ?: if (defaultDate == LocalDate.now()) LocalTime.now() else LocalTime.NOON,
        )
    }
    var learn by rememberSaveable { mutableStateOf(true) }
    var showTimePicker by rememberSaveable { mutableStateOf(false) }
    var merchantFocused by remember { mutableStateOf(false) }
    val amountFocus = remember { FocusRequester() }

    val foreign = currency != Currencies.base
    val typed = parseUserAmount(amountText)
    val rate = rateText.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 }
    val amount = if (foreign) typed?.let { t -> rate?.let { Currencies.toBaseCents(t, it) } } else typed
    val tooBig = amount != null && amount > MAX_AMOUNT_CENTS
    val canSave = amount != null && amount > 0 && !tooBig && merchant.isNotBlank()
    val categoryChanged = !isIncome && expense != null && categoryId != null && categoryId != expense.categoryId
    val suggestions = remember(merchant, merchantSuggestions) {
        val q = Categorizer.normalize(merchant)
        if (q.isEmpty()) merchantSuggestions.take(5)
        else merchantSuggestions.filter {
            val m = Categorizer.normalize(it.merchant)
            m != q && m.contains(q)
        }.take(5)
    }

    LaunchedEffect(Unit) {
        if (expense == null) runCatching { amountFocus.requestFocus() }
    }

    // Repostaje anterior (del mismo coche): al apuntar uno nuevo se le anotan los km que duró
    val fuelFills by FuelState.fills.collectAsState()
    val previousFill = if (expense == null && trackerKind == TrackerKind.FUEL) {
        val ts = date.atTime(time).atZone(zone).toInstant().toEpochMilli()
        Meters.previousFill(fuelFills, ts, detailsInput.vehicleId)
    } else null

    // Gasto, ingreso o devolución. También para lo detectado o importado: un reembolso que llegó como ingreso
    // se pasa a devolución desde aquí (los cargos fijos no cambian de tipo)
    val canChangeType = incomeCategories.isNotEmpty() && expense?.source != ExpenseSource.RECURRING

    EditorSheet(
        title = when {
            refundMode && expense == null -> tr("Nueva devolución", "New refund")
            refundMode && expense?.isRefund == true -> tr("Editar devolución", "Edit refund")
            refundMode -> tr("Cambiar a devolución", "Change to refund")
            expense == null && isIncome -> tr("Nuevo ingreso", "New income")
            expense == null -> tr("Nuevo gasto", "New expense")
            isIncome -> tr("Editar ingreso", "Edit income")
            else -> tr("Editar gasto", "Edit expense")
        },
        // Al apuntar uno nuevo, el selector de tipo ya dice qué es: la cifra sube y todo cabe mejor
        showTitle = expense != null || !canChangeType,
        onDismiss = onDismiss,
        primaryText = tr("Guardar", "Save"),
        primaryEnabled = canSave,
        onPrimary = {
            val ts = date.atTime(time).atZone(zone).toInstant().toEpochMilli()
            onSave(
                ExpenseDraft(
                    amountCents = if (refundMode) -amount!! else amount!!,
                    merchant = merchant.trim(),
                    note = note.trim(),
                    categoryId = categoryId,
                    timestamp = ts,
                    learn = learn && categoryChanged,
                    isIncome = isIncome,
                    originalCurrency = if (foreign) currency else null,
                    originalAmountCents = if (foreign) typed?.let { if (refundMode) -it else it } else null,
                    rate = if (foreign) rate else null,
                    tripId = if (isIncome) null else tripId,
                    receipt = receipt,
                    details = detailsInput.build(trackerKind),
                    accountId = if (features.paymentMethods) methodId else expense?.accountId,
                    previousFuelId = if (trackerKind == TrackerKind.FUEL) previousFill?.id else null,
                    previousFuelKm = if (trackerKind == TrackerKind.FUEL && previousFill != null) parseQuantity(detailsInput.previousKm)?.takeIf { it > 0 } else null,
                ),
            )
        },
    ) {
        if (canChangeType) {
            SegmentedTabs(
                listOf(tr("Gasto", "Expense"), tr("Ingreso", "Income"), tr("Devolución", "Refund")),
                selected = when { refundMode -> 2; isIncome -> 1; else -> 0 },
                onSelect = { i ->
                    val income = i == 1
                    // Ingreso ↔ gasto/devolución usan categorías distintas: se vuelve a elegir
                    if (isIncome != income) categoryId = null
                    isIncome = income
                    refundMode = i == 2
                },
            )
        }
        if (refundMode) {
            SheetNote(tr("No es un ingreso: resta de lo gastado en su categoría y su mes.", "It isn't income: it's subtracted from its category's and month's spending."))
        } else if (expense != null && (expense.source != ExpenseSource.MANUAL || author != null)) {
            SheetNote(listOfNotNull(
                author?.let { tr("Lo apuntó ${it.emoji} ${it.name}", "Logged by ${it.emoji} ${it.name}") },
                when (expense.source) {
                    ExpenseSource.MANUAL -> null
                    ExpenseSource.GOOGLE_PAY -> tr("Detectado automáticamente en una notificación de pago", "Detected automatically from a payment notification")
                    ExpenseSource.IMPORTED -> tr("Importado de un fichero del banco", "Imported from a bank file")
                    else -> tr("Cargo fijo apuntado automáticamente", "Recurring charge logged automatically") +
                        paymentsLeft?.let { ". " + Recurrence.leftSentence(it, expense.isIncome) }.orEmpty()
                },
            ).joinToString(". "))
        }

        val currencySign = if (foreign) currency else Currencies.symbol()
        AmountField(
            value = amountText,
            onValueChange = { amountText = it },
            isError = (amountText.isNotEmpty() && typed == null) || tooBig,
            suffix = currencySign,
            label = tr("Importe", "Amount"),
            focusRequester = amountFocus,
            supportingText = if (tooBig) tr("Importe demasiado alto", "Amount too high") else null,
            currencyButton = { style ->
                CurrencyButton(currency, currencySign, style) { code ->
                    currency = code
                    rateText = if (code == Currencies.base) "" else rateToInput(rateFor(code) ?: Currencies.approxRate(code))
                }
            },
        )
        if (foreign) {
            Spacer(Modifier.height(8.dp))
            AppField(
                value = rateText,
                onValueChange = { rateText = it.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(10) },
                label = { Text(tr("Cambio: 1 $currency = … ${Currencies.symbol()}", "Rate: 1 $currency = … ${Currencies.symbol()}")) },
                singleLine = true,
                isError = rate == null,
                supportingText = {
                    Text(
                        if (amount != null) tr("Se apuntará como ${formatCents(amount)}. Pon el cambio de tu banco si lo sabes.", "It will be logged as ${formatCents(amount)}. Use your bank's rate if you know it.")
                        else tr("Escribe el importe y el cambio.", "Enter the amount and the rate."),
                    )
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        // Dónde, cuándo y, con varios perfiles, en cuál está: una sola pieza de teselas
        TileGroup(Modifier.padding(top = 14.dp)) {
            AppField(
                value = merchant,
                onValueChange = { merchant = it.take(80) },
                label = { Text(if (isIncome) tr("Concepto (ej. Nómina)", "Description (e.g. Salary)") else tr("¿Dónde o en qué?", "Where or on what?")) },
                // Su distintivo (tu foto, el logo o la categoría); al tocarlo se le pone foto
                leadingIcon = if (canPhoto || MerchantCatalog.find(merchant) != null) {
                    {
                        Box(
                            Modifier.clip(RoundedCornerShape(12.dp)).clickable(enabled = canPhoto) { editingMerchantPhoto = true }
                                .semantics { if (canPhoto) contentDescription = tr("Poner foto al comercio", "Set merchant photo") },
                        ) {
                            MerchantBadge(merchant, shownCategories.firstOrNull { it.id == categoryId }, size = 34)
                        }
                    }
                } else null,
                singleLine = true,
                shape = tileShape(top = true),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Done,
                ),
                modifier = Modifier.fillMaxWidth().onFocusChanged { merchantFocused = it.isFocused },
            )
            if (merchantFocused && suggestions.isNotEmpty()) {
                Tile(Modifier.fillMaxWidth(), color = MaterialTheme.controlSurface) {
                    FlowRow(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        suggestions.forEach { sug ->
                            val cat = categories.firstOrNull { it.id == sug.categoryId }
                            HintChip(
                                onClick = {
                                    merchant = sug.merchant
                                    if (categoryId == null && shownCategories.any { it.id == sug.categoryId }) {
                                        categoryId = sug.categoryId
                                    }
                                },
                                label = { Text(listOfNotNull(cat?.emoji, sug.merchant).joinToString(" ")) },
                            )
                        }
                    }
                }
            }
            DateSelector(date, { date = it }, allowFuture = true, time = time, onPickTime = { showTimePicker = true }, shape = RectangleShape)
            val profile = remember(features) { Profiles.currentAmongSeveral(context) }
            if (expense != null && profile != null) ProfileRow(profile, moveProfiles, onMoveToProfile)
        }
        if (canPhoto && !merchantFocused && !hasPhotoOrLogo) {
            QuietButton(onClick = { editingMerchantPhoto = true }) {
                Icon(AppIcons.CameraPlus, contentDescription = null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(tr("Poner foto a «${merchantPhotoName}»", "Set a photo for “${merchantPhotoName}”"), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (editingMerchantPhoto) {
            val repo = remember { (context.applicationContext as MiDineroApp).repository }
            CustomMerchantEditor(
                existing = customMerchant,
                initialName = merchantPhotoName,
                categories = categories,
                initialCategoryId = categoryId.takeIf { !isIncome },
                onDismiss = { editingMerchantPhoto = false },
                onSave = { m, done -> scope.launch { done(repo.saveCustomMerchant(m)) } },
                onDelete = customMerchant?.let { c -> { scope.launch { repo.deleteCustomMerchant(c) } } },
            )
        }

        FieldLabel(tr("Categoría", "Category"))
        CategoryPicker(shownCategories, categoryId, onCreate = onCreateCategory, isIncome = isIncome) { categoryId = it }
        if (expense == null && categoryId == null && !isIncome) {
            FieldHint(tr("Si no eliges ninguna, MiDinero intentará adivinarla por el comercio.", "If you don't pick one, MiDinero will guess it from the merchant."))
        }
        if (categoryChanged && merchant.isNotBlank()) {
            Row(
                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
                    .toggleable(value = learn, role = Role.Checkbox, onValueChange = { learn = it })
                    .heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked = learn, onCheckedChange = null, modifier = Modifier.padding(horizontal = 6.dp))
                Text(
                    tr("Usar siempre esta categoría para «${merchant.trim()}»", "Always use this category for “${merchant.trim()}”"),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
        }
        if (features.paymentMethods) {
            FieldLabel(if (isIncome) tr("Cobrado en", "Received in") else tr("Pagado con", "Paid with"))
            val shown = paymentMethods.filter { !it.archived || it.id == methodId }
            if (shown.isEmpty()) {
                FieldHint(tr("Crea tus métodos de pago en Más → Métodos de pago.", "Create your payment methods in More → Payment methods."))
            } else {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    shown.forEach { m ->
                        AppChip(
                            selected = methodId == m.id,
                            onClick = { methodId = if (methodId == m.id) null else m.id },
                            label = { Text("${m.emoji} ${m.name}") },
                        )
                    }
                }
            }
        }
        trackerKind?.let { DetailsFields(it, detailsInput, vehicles, amountCents = amount, previous = previousFill, editing = expense != null) }
        if (tripChoices.isNotEmpty() && !isIncome) {
            FieldLabel(tr("Viaje o evento", "Trip or event"))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                tripChoices.forEach { t ->
                    AppChip(
                        selected = tripId == t.id,
                        onClick = { tripId = if (tripId == t.id) null else t.id },
                        label = { Text("${t.emoji} ${t.name}") },
                    )
                }
            }
        }

        Spacer(Modifier.height(18.dp))
        AppField(
            value = note,
            onValueChange = { note = it.take(300) },
            label = { Text(tr("Nota (opcional)", "Note (optional)")) },
            supportingText = { Text(tr("Añade #etiquetas para juntar gastos: #cumpleaños, #coche…", "Add #tags to group expenses: #birthday, #car…")) },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth(),
        )
        // Las etiquetas que más usas, para añadirlas con un toque
        val tagSuggestions by TagsState.suggestions.collectAsState()
        val noteTags = remember(note) { Tags.of(note) }
        val offered = tagSuggestions.filter { Tags.key(it) !in noteTags }
        if (offered.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                offered.forEach { t ->
                    HintChip(onClick = { note = Tags.append(note, t).take(300) }, label = { Text("#$t") })
                }
            }
        }

        FieldLabel(tr("Ticket", "Receipt"))
        val receiptFile = receipt?.let { receiptStore.file(it) }
        if (receiptFile != null) {
            AppCard(Modifier.fillMaxWidth(), containerColor = MaterialTheme.controlSurface) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    ReceiptThumbnail(receiptFile, onClick = { viewingReceipt = true })
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(tr("Ticket adjunto", "Receipt attached"), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 12.dp))
                        FlowRow {
                            QuietButton(onClick = { viewingReceipt = true }) { Text(tr("Ver", "View")) }
                            QuietButton(onClick = { receipt?.let { readReceipt(it) } }, enabled = !readingReceipt) {
                                Text(if (readingReceipt) tr("Leyendo…", "Reading…") else tr("Leer ticket", "Read receipt"))
                            }
                            QuietButton(onClick = { receipt = null }) { Text(tr("Quitar", "Remove")) }
                        }
                    }
                }
            }
            receiptFilled?.let { FieldHint(tr("Leído del ticket: $it", "Read from the receipt: $it")) }
            if (receiptReadFailed) {
                FieldHint(tr("No se ha podido leer el ticket. Prueba con una foto más recta y con buena luz.", "Couldn't read the receipt. Try a straighter, well-lit photo."), error = true)
            }
        } else if (importingReceipt) {
            Box(Modifier.fillMaxWidth().height(72.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(26.dp), strokeWidth = 3.dp) }
        } else {
            TileGrid(count = 2, columns = 2) { i, tile ->
                if (i == 0) ActionTile(AppIcons.Camera, tr("Hacer foto", "Take photo"), tile) {
                    receiptError = runCatching {
                        val uri = receiptStore.cameraTarget()
                        cameraUri = uri
                        runCatching { cameraLauncher.launch(uri) }.onFailure {
                            Toast.makeText(context, tr("Este móvil no deja abrir la cámara desde aquí", "This phone can't open the camera from here"), Toast.LENGTH_LONG).show()
                        }
                    }.isFailure
                } else ActionTile(AppIcons.Image, tr("Galería", "Gallery"), tile) {
                    runCatching { galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }.onFailure {
                        Toast.makeText(context, tr("Este móvil no deja abrir archivos desde aquí", "This phone can't open files from here"), Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
        if (receiptError) FieldHint(tr("No se ha podido guardar la foto. Prueba con otra.", "Couldn't save the photo. Try another one."), error = true)

        if (expense != null && expense.rawText.isNotBlank() && expense.rawText != DEMO_MARKER) {
            FieldHint((if (expense.source == ExpenseSource.IMPORTED) tr("Concepto del banco: ", "Bank description: ") else tr("Notificación original: ", "Original notification: ")) + expense.rawText)
        }

        // Lo que se puede hacer con un movimiento ya apuntado
        val actions = buildList {
            if (onOpenHistory != null && !isIncome) add(SheetAction(AppIcons.Clock, tr("Historial", "History"), onClick = onOpenHistory))
            if (onShare != null && !isIncome) add(SheetAction(AppIcons.Share, tr("Compartir", "Share"), onClick = onShare))
            if (onDuplicate != null) add(SheetAction(AppIcons.Copy, tr("Duplicar", "Duplicate"), onClick = onDuplicate))
            if (onRefund != null && expense != null && !expense.isIncome && expense.amountCents > 0) add(SheetAction(AppIcons.Undo, tr("Devolución", "Refund")) { askingRefund = true })
            if (onMoveToProfile != null && moveProfiles.isNotEmpty()) add(SheetAction(AppIcons.Swap, tr("Mover a otro perfil", "Move to another profile")) { moveMenu = true })
            if (onDelete != null) add(SheetAction(AppIcons.Delete, tr("Eliminar", "Delete"), danger = true, onClick = onDelete))
        }
        Box {
            SheetActions(actions)
            if (onMoveToProfile != null) MoveMenu(moveMenu, moveProfiles, { moveMenu = false }, onMoveToProfile)
        }
    }

    if (askingRefund && onRefund != null && expense != null) {
        RefundDialog(
            maxCents = expense.amountCents,
            onDismiss = { askingRefund = false },
            onConfirm = { askingRefund = false; onRefund(it) },
        )
    }

    if (viewingReceipt) {
        receipt?.let { receiptStore.file(it) }?.let { f ->
            ReceiptViewer(
                file = f,
                onDismiss = { viewingReceipt = false },
                onShare = {
                    receiptStore.shareIntent(f.name)?.let { intent ->
                        runCatching { context.startActivity(Intent.createChooser(intent, tr("Compartir ticket", "Share receipt"))) }
                    }
                },
            )
        }
    }

    if (showTimePicker) {
        val state = rememberTimePickerState(initialHour = time.hour, initialMinute = time.minute, is24Hour = true)
        AppDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text(tr("Hora del gasto", "Time of the expense")) },
            text = { TimePicker(state = state) },
            confirmButton = {
                QuietButton(onClick = {
                    time = LocalTime.of(state.hour, state.minute)
                    showTimePicker = false
                }) { Text(tr("Aceptar", "OK")) }
            },
            dismissButton = { QuietButton(onClick = { showTimePicker = false }) { Text(tr("Cancelar", "Cancel")) } },
        )
    }
}

/** El perfil en el que está el movimiento. Al tocarlo se pasa a otro, si desde esta pantalla se puede ([onMove]). */
@Composable
private fun ProfileRow(profile: Profile, others: List<Profile>, onMove: ((Profile) -> Unit)?) {
    val movable = onMove != null && others.isNotEmpty()
    var choosing by remember { mutableStateOf(false) }
    Box {
        Tile(Modifier.fillMaxWidth(), onClick = if (movable) ({ choosing = true }) else null, color = MaterialTheme.controlSurface) {
            Row(Modifier.fillMaxWidth().heightIn(min = 58.dp).padding(start = 8.dp, top = 8.dp, end = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                EmojiBadge(profile.emoji, size = 34, color = profile.color())
                Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                    Text(tr("Perfil", "Profile"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(profile.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (movable) Text(tr("Mover", "Move"), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            }
        }
        if (onMove != null) MoveMenu(choosing, others, { choosing = false }, onMove)
    }
}

/** Los perfiles a los que se puede pasar un movimiento. */
@Composable
private fun MoveMenu(expanded: Boolean, profiles: List<Profile>, onDismiss: () -> Unit, onMove: (Profile) -> Unit) {
    AppMenu(expanded = expanded, onDismissRequest = onDismiss) {
        profiles.forEach { p ->
            DropdownMenuItem(
                text = { Text(tr("Mover a ${p.emoji} ${p.name}", "Move to ${p.emoji} ${p.name}")) },
                onClick = { onDismiss(); onMove(p) },
            )
        }
    }
}

/** Cuánto te devuelven de una compra: por defecto todo, como mucho [maxCents]. */
@Composable
private fun RefundDialog(maxCents: Long, onDismiss: () -> Unit, onConfirm: (Long) -> Unit) {
    var text by rememberSaveable { mutableStateOf(centsToInput(maxCents)) }
    val cents = parseUserAmount(text)
    val valid = cents != null && cents in 1..maxCents
    AppDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Apuntar una devolución", "Log a refund")) },
        text = {
            Column {
                Text(
                    tr("Se apunta hoy, en la misma categoría, y resta de lo gastado. Si te devuelven solo una parte, cambia el importe.", "It's logged today, in the same category, and subtracted from your spending. If only part is refunded, change the amount."),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(12.dp))
                MoneyField(
                    text, { text = it }, tr("Importe devuelto", "Amount refunded"),
                    isError = text.isNotBlank() && !valid,
                    supportingText = if (cents != null && cents > maxCents) tr("Como mucho ${formatCents(maxCents)}", "At most ${formatCents(maxCents)}") else null,
                )
            }
        },
        confirmButton = { QuietButton(onClick = { onConfirm(cents!!) }, enabled = valid) { Text(tr("Apuntar", "Log")) } },
        dismissButton = { QuietButton(onClick = onDismiss) { Text(tr("Cancelar", "Cancel")) } },
    )
}

/** Importe máximo razonable para un gasto (1 millón de euros). */
const val MAX_AMOUNT_CENTS = 100_000_000L

/** El cambio con cuatro decimales como mucho y sin ceros sobrantes: «0,92» («0.92» en inglés). */
private fun rateToInput(rate: Double): String =
    BigDecimal(rate).setScale(4, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString().let { if (Lang.english) it else it.replace('.', ',') }
