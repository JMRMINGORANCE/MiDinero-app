package com.midinero.control.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.midinero.control.data.Category
import com.midinero.control.data.Expense
import com.midinero.control.data.Vehicle
import com.midinero.control.domain.DateRange
import com.midinero.control.domain.TrackerKind
import com.midinero.control.domain.dateOf
import com.midinero.control.domain.shortLabel
import com.midinero.control.domain.signedAmount
import com.midinero.control.domain.tr
import com.midinero.control.ui.HouseholdViewModel
import com.midinero.control.ui.MainViewModel
import com.midinero.control.ui.theme.AppIcons
import com.midinero.control.ui.theme.Grout
import com.midinero.control.ui.theme.TileInner
import com.midinero.control.ui.theme.app
import com.midinero.control.ui.theme.motifFor
import java.time.LocalDate
import java.time.YearMonth

/** Tramos de fechas que se ofrecen en los paneles. Mes y año se mueven con las flechas. */
enum class RangePreset {
    MONTH, YEAR, LAST_12, ALL, CUSTOM;

    val label: String get() = when (this) {
        MONTH -> tr("Mes", "Month")
        YEAR -> tr("Año", "Year")
        LAST_12 -> tr("12 meses", "12 months")
        ALL -> tr("Todo", "All")
        CUSTOM -> tr("Fechas…", "Dates…")
    }
}

/** El tramo elegido en un panel: un mes o un año (que se pueden mover), los últimos 12 meses, todo o unas fechas. */
@Stable
class RangeSelection(preset: RangePreset, anchor: LocalDate, start: LocalDate, end: LocalDate) {
    var preset by mutableStateOf(preset)
    /** Un día del mes o del año que se enseña. */
    var anchor by mutableStateOf(anchor)
    var start by mutableStateOf(start)
    var end by mutableStateOf(end)

    /** null = sin límite. */
    val range: DateRange?
        get() {
            val today = LocalDate.now()
            return when (preset) {
                RangePreset.MONTH -> DateRange.month(YearMonth.from(anchor))
                RangePreset.YEAR -> DateRange.year(anchor.year)
                RangePreset.LAST_12 -> DateRange(today.withDayOfMonth(1).minusMonths(11), today)
                RangePreset.ALL -> null
                RangePreset.CUSTOM -> DateRange(minOf(start, end), maxOf(start, end))
            }
        }

    fun shift(by: Long) {
        anchor = if (preset == RangePreset.MONTH) anchor.plusMonths(by) else anchor.plusYears(by)
    }

    companion object {
        val Saver = listSaver<RangeSelection, Long>(
            save = { listOf(it.preset.ordinal.toLong(), it.anchor.toEpochDay(), it.start.toEpochDay(), it.end.toEpochDay()) },
            restore = { RangeSelection(RangePreset.entries[it[0].toInt()], LocalDate.ofEpochDay(it[1]), LocalDate.ofEpochDay(it[2]), LocalDate.ofEpochDay(it[3])) },
        )
    }
}

@Composable
fun rememberRangeSelection(preset: RangePreset = RangePreset.YEAR): RangeSelection = rememberSaveable(saver = RangeSelection.Saver) {
    val today = LocalDate.now()
    RangeSelection(preset, today, today.withDayOfYear(1), today)
}

/** El tramo y, debajo, el mes o el año con flechas o las dos fechas. [onChange] avisa de cada cambio. */
@Composable
fun RangeSelector(selection: RangeSelection, modifier: Modifier = Modifier, onChange: () -> Unit = {}) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SegmentedTabs(
            RangePreset.entries.map { it.label },
            selected = selection.preset.ordinal,
            onSelect = { i ->
                val p = RangePreset.entries[i]
                if (p != selection.preset && (p == RangePreset.MONTH || p == RangePreset.YEAR)) selection.anchor = LocalDate.now()
                selection.preset = p
                onChange()
            },
        )
        when (selection.preset) {
            RangePreset.MONTH -> PeriodStepper(
                YearMonth.from(selection.anchor).longName().replaceFirstChar { it.uppercase() }, tr("Mes anterior", "Previous month"), tr("Mes siguiente", "Next month"),
                { selection.shift(-1); onChange() }, { selection.shift(1); onChange() }, canGoNext = YearMonth.from(selection.anchor) < YearMonth.now(),
            )
            RangePreset.YEAR -> PeriodStepper(
                "${selection.anchor.year}", tr("Año anterior", "Previous year"), tr("Año siguiente", "Next year"),
                { selection.shift(-1); onChange() }, { selection.shift(1); onChange() }, canGoNext = selection.anchor.year < LocalDate.now().year,
            )
            RangePreset.CUSTOM -> DateRangeFields(selection.start, selection.end, { selection.start = it; onChange() }, { selection.end = it; onChange() })
            else -> Unit
        }
    }
}

/** Dos fechas unidas: desde y hasta. */
@Composable
internal fun DateRangeFields(
    start: LocalDate,
    end: LocalDate?,
    onStart: (LocalDate) -> Unit,
    onEnd: (LocalDate) -> Unit,
    /** Si puede no tener fin: aparece una cruz para quitarlo. */
    onClearEnd: (() -> Unit)? = null,
) {
    val inner = RoundedCornerShape(TileInner)
    TileGroup {
        Row(horizontalArrangement = Arrangement.spacedBy(Grout)) {
            DateField(tr("Desde", "From"), start, onStart, Modifier.weight(1f), shape = inner)
            DateField(tr("Hasta", "To"), end, onEnd, Modifier.weight(1f), placeholder = tr("Sin fin", "No end"), initial = end ?: start, onClear = onClearEnd, shape = inner)
        }
    }
}

/** Fichas para ver solo un coche o una vivienda (o todos). Con uno o ninguno no se enseñan. */
@Composable
fun AssetFilter(assets: List<Vehicle>, selectedId: Long?, onSelect: (Long?) -> Unit, modifier: Modifier = Modifier) {
    if (assets.size < 2) return
    ChoiceChips(
        listOf(null) + assets, { it?.id == selectedId }, { if (it == null) tr("Todos", "All") else "${it.emoji} ${it.name}" }, modifier,
    ) { onSelect(if (it?.id == selectedId) null else it?.id) }
}

/** Icono, color y dibujo de cada panel: los mismos en Más y en su pantalla. */
internal val TrackerKind.icon: ImageVector get() = when (this) {
    TrackerKind.FUEL -> AppIcons.GasPump
    TrackerKind.ELECTRICITY -> AppIcons.Bulb
    TrackerKind.GAS -> AppIcons.Fire
    TrackerKind.WATER -> AppIcons.Drop
    TrackerKind.CAR -> AppIcons.Wrench
    TrackerKind.HOME -> AppIcons.Home
}

internal val TrackerKind.color: Color get() = when (this) {
    TrackerKind.FUEL -> SectionColors.fuel
    TrackerKind.ELECTRICITY -> SectionColors.electricity
    TrackerKind.GAS -> SectionColors.gas
    TrackerKind.WATER -> SectionColors.water
    TrackerKind.CAR -> SectionColors.cars
    TrackerKind.HOME -> SectionColors.homes
}

/** En qué categorías se apunta un panel, en una fila que al tocarla deja cambiarlas. */
@Composable
fun KindCategoryRow(kind: TrackerKind, hvm: HouseholdViewModel, title: String = tr("Se apunta en", "Logged in")) {
    val categories by hvm.categories.collectAsStateWithLifecycle()
    val mine = categories.filter { it.kind == kind.name }
    var choosing by rememberSaveable { mutableStateOf(false) }
    ListTile(
        title = title,
        detail = mine.joinToString(" · ") { "${it.emoji} ${it.name}" }.ifBlank { tr("Elige en qué categoría", "Choose its category") },
        detailColor = if (mine.isEmpty()) MaterialTheme.colorScheme.primary else Color.Unspecified,
        detailLines = 2,
        onClick = { choosing = true },
        chevron = true,
    ) { IconBadge(kind.icon, kind.color, 44.dp) }
    if (choosing) KindCategorySheet(kind, categories, hvm, onDismiss = { choosing = false })
}

/** Lo primero de un panel sin categoría: para qué sirve y crearla o usar una que ya se tenga. */
@Composable
fun KindCategorySetup(kind: TrackerKind, hvm: HouseholdViewModel) {
    val categories by hvm.categories.collectAsStateWithLifecycle()
    var choosing by rememberSaveable { mutableStateOf(false) }
    FillTile(kind.color, motifFor(kind.emoji), fraction = null) { tone ->
        Icon(kind.icon, contentDescription = null, modifier = Modifier.size(32.dp))
        Spacer(Modifier.height(24.dp))
        Text(tr("¿En qué categoría lo apuntas?", "Which category do you use for it?"), style = MaterialTheme.typography.titleLarge)
        Text(
            tr(
                "Los gastos de esa categoría aparecerán aquí y, al apuntarlos, podrás añadir sus datos (${hintFor(kind)}).",
                "Expenses in that category show up here and, when you log them, you can add their details (${hintFor(kind)}).",
            ),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = 4.dp, bottom = 14.dp),
        )
        TileButton(tone, onClick = { hvm.createKindCategory(kind) }) { Text(tr("Crear «${kind.categoryName}»", "Create “${kind.categoryName}”")) }
        TextButton(onClick = { choosing = true }, colors = ButtonDefaults.textButtonColors(contentColor = tone.content)) {
            Text(tr("Usar una mía", "Use one of mine"), style = MaterialTheme.typography.titleSmall)
        }
    }
    if (choosing) KindCategorySheet(kind, categories, hvm, onDismiss = { choosing = false })
}

private fun hintFor(kind: TrackerKind): String = when (kind) {
    TrackerKind.FUEL -> tr("litros y km", "litres and km")
    TrackerKind.ELECTRICITY -> tr("kWh punta, llano, valle y excedentes", "peak, flat, off-peak and exported kWh")
    TrackerKind.GAS -> "kWh"
    TrackerKind.WATER -> "m³"
    TrackerKind.CAR -> tr("coche, km y qué se le hizo", "car, km and what was done")
    TrackerKind.HOME -> tr("la vivienda", "the home")
}

@Composable
private fun KindCategorySheet(kind: TrackerKind, categories: List<Category>, hvm: HouseholdViewModel, onDismiss: () -> Unit) {
    val choices = categories.filter { !it.isIncome && (!it.hidden || it.kind == kind.name) }
    EditorSheet(
        title = tr("Categorías de ${kind.label.lowercase()}", "${kind.label} categories"),
        onDismiss = onDismiss,
        primaryText = tr("Hecho", "Done"),
        primaryEnabled = true,
        onPrimary = {},
    ) {
        TileGroup {
            if (choices.none { it.kind == kind.name }) ListTile(
                title = tr("Crear «${kind.categoryName}»", "Create “${kind.categoryName}”"),
                detail = null,
                titleColor = MaterialTheme.colorScheme.primary,
                onClick = { hvm.createKindCategory(kind) },
                color = MaterialTheme.controlSurface,
            ) { IconBadge(AppIcons.Add, kind.color, 38.dp) }
            choices.forEach { c ->
                val on = c.kind == kind.name
                val other = TrackerKind.of(c.kind)?.takeIf { it != kind }
                ListTile(
                    title = c.name,
                    detail = other?.let { tr("Ahora en ${it.label}", "Now in ${it.label}") },
                    modifier = Modifier.semantics { selected = on },
                    onClick = { hvm.setCategoryKind(c.id, if (on) null else kind) },
                    trailing = { if (on) Icon(AppIcons.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                    color = if (on) MaterialTheme.app.wash else MaterialTheme.controlSurface,
                ) { CategoryBadge(c, size = 38) }
            }
        }
    }
}

/** Un gasto de un panel: comercio, fecha con sus datos e importe. */
@Composable
fun PanelEntryTile(expense: Expense, category: Category?, detail: String?, onClick: () -> Unit) {
    ListTile(
        title = expense.merchant.ifBlank { category?.name.orEmpty() },
        detail = listOfNotNull(dateOf(expense.timestamp).shortLabel(), detail).joinToString(" · "),
        detailLines = 2,
        value = signedAmount(expense),
        onClick = onClick,
    ) { MerchantBadge(expense.merchant, category) }
}

/** Editor de gastos para los paneles: nuevo (con su categoría y datos de partida) o uno ya apuntado. */
@Composable
fun PanelExpenseEditor(
    vm: MainViewModel,
    expense: Expense?,
    initialCategoryId: Long?,
    initialDetails: String? = null,
    onDismiss: () -> Unit,
) {
    val categories by vm.expenseCategories.collectAsStateWithLifecycle()
    val incomeCategories by vm.incomeCategories.collectAsStateWithLifecycle()
    val trips by vm.trips.collectAsStateWithLifecycle()
    ExpenseEditorDialog(
        expense = expense,
        categories = categories.filter { !it.hidden || it.id == expense?.categoryId || it.id == initialCategoryId },
        incomeCategories = if (expense == null) emptyList() else incomeCategories,
        trips = trips,
        rateFor = vm.prefs::rateFor,
        onCreateCategory = vm::createCategory,
        initialCategoryId = initialCategoryId,
        initialDetails = initialDetails,
        onDismiss = onDismiss,
        onSave = { d ->
            if (expense == null) vm.addExpense(d) else vm.updateExpense(expense, d)
            onDismiss()
        },
        onDelete = if (expense != null) ({ onDismiss(); vm.deleteExpense(expense) }) else null,
    )
}
