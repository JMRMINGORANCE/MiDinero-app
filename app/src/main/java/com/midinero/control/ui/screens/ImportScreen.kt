package com.midinero.control.ui.screens

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.midinero.control.domain.CsvImport
import com.midinero.control.domain.CsvMapping
import com.midinero.control.domain.CsvPreview
import com.midinero.control.domain.ImportedRow
import com.midinero.control.domain.formatCents
import com.midinero.control.domain.shortLabel
import com.midinero.control.domain.tr
import com.midinero.control.ui.DataViewModel
import com.midinero.control.ui.LocalSnackbarHostState
import com.midinero.control.ui.theme.AppIcons
import com.midinero.control.ui.theme.BudgetColors
import com.midinero.control.ui.theme.TileInner
import kotlinx.coroutines.launch
import kotlin.math.abs

/** Movimientos que se enseñan antes de importar. */
private const val PREVIEW_ROWS = 12

/** Importar movimientos de un CSV exportado desde la web o la app del banco, en tres pasos. */
@Composable
fun ImportScreen(onBack: () -> Unit, vm: DataViewModel = viewModel()) {
    val context = LocalContext.current
    var preview by remember { mutableStateOf<CsvPreview?>(null) }
    var mapping by remember { mutableStateOf<CsvMapping?>(null) }
    var includeIncome by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var importing by remember { mutableStateOf(false) }
    val snackbar = LocalSnackbarHostState.current
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.readBankCsv(uri) { p ->
            preview = p
            mapping = p?.mapping
            error = if (p == null) tr("No he encontrado movimientos en ese fichero. ¿Es un CSV con fechas e importes?", "I couldn't find any transactions in that file. Is it a CSV with dates and amounts?") else null
        }
    }
    val p = preview
    val m = mapping
    val rows = remember(p, m) { if (p != null && m != null) CsvImport.rows(p, m) else emptyList() }

    fun chooseFile() {
        runCatching { picker.launch(arrayOf("text/*", "application/csv", "application/vnd.ms-excel", "*/*")) }
            .onFailure { Toast.makeText(context, tr("Este móvil no deja abrir archivos desde aquí", "This phone can't open files from here"), Toast.LENGTH_LONG).show() }
    }

    fun import(file: CsvPreview, columns: CsvMapping) {
        importing = true
        vm.importBankCsv(file, columns, includeIncome) { r ->
            importing = false
            if (r == null) {
                error = tr("No se han podido importar los movimientos. Prueba de nuevo.", "Couldn't import the transactions. Please try again.")
                return@importBankCsv
            }
            scope.launch {
                snackbar.showSnackbar(
                    listOfNotNull(
                        tr("Importados ${r.added}", "Imported ${r.added}"),
                        if (r.duplicates > 0) tr("${r.duplicates} ya estaban", "${r.duplicates} already there") else null,
                        if (r.skippedIncome > 0) tr("${r.skippedIncome} ingresos omitidos", "${r.skippedIncome} income skipped") else null,
                    ).joinToString(" · "),
                )
            }
            onBack()
        }
    }

    ScreenGrid {
        fullLine("header") {
            ScreenHeader(
                tr("Importar del banco", "Import from bank"),
                subtitle = tr("Trae los movimientos que ya tienes. No se duplica nada de lo apuntado.", "Bring in the transactions you already have. Nothing already logged is duplicated."),
                onBack = onBack,
            )
        }
        item(key = "file") {
            var template by rememberSaveable { mutableStateOf(false) }
            Section(tr("1. El fichero", "1. The file")) {
                TileGroup {
                    PlainTile {
                        SettingText(
                            tr("Descarga tus movimientos en CSV desde la web o la app de tu banco y elígelo aquí. Se clasificarán con tus reglas y lo aprendido.",
                                "Download your transactions as CSV from your bank's website or app and choose the file here. They'll be categorised with your rules and what the app has learned."),
                        )
                        val text = if (p == null) tr("Elegir fichero CSV", "Choose CSV file") else tr("Elegir otro fichero", "Choose another file")
                        // Con el fichero ya elegido, lo importante pasa a ser importar
                        if (p == null) AppButton(onClick = ::chooseFile, modifier = Modifier.padding(top = 12.dp)) { Text(text) }
                        else TonalButton(onClick = ::chooseFile, modifier = Modifier.padding(top = 12.dp)) { Text(text) }
                    }
                    error?.let { NoticeTile(it) }
                    ExpandTile(tr("¿Vienes de otra app o de una hoja de cálculo?", "Coming from another app or a spreadsheet?"), template, { template = !template }) {
                        SettingText(
                            tr(
                                "Usa de plantilla un CSV exportado desde MiDinero (Ajustes → Exportar CSV): una fila por gasto con Fecha, Tipo (Gasto, Ingreso o Devolución), Importe, Comercio y Categoría. " +
                                    "Para los paneles de Casa y coche rellena también Litros, Km del repostaje, Km del coche, Coche, kWh punta, kWh llano, kWh valle, kWh excedentes, kWh gas, m³ o Mantenimiento (por ejemplo «Aceite y filtros, Ruedas»). Las columnas vacías se ignoran.",
                                "Use a CSV exported from MiDinero as a template (Settings → Export CSV): one row per expense with Date, Type (Expense, Income or Refund), Amount, Merchant and Category. " +
                                    "For the Home and car panels also fill in Litres, Refuel km, Odometer km, Car, Peak kWh, Flat kWh, Off-peak kWh, Exported kWh, Gas kWh, m³ or Servicing (e.g. “Oil and filters, Tyres”). Empty columns are ignored.",
                            ),
                        )
                    }
                }
            }
        }
        if (p != null && m != null) {
            item(key = "columns") {
                Section(tr("2. Las columnas", "2. The columns"), hint = tr("Comprueba que cada dato sale de la correcta", "Check each field comes from the right one")) {
                    TileGroup {
                        ColumnField(tr("Fecha", "Date"), p.header, m.date) { mapping = m.copy(date = it) }
                        ColumnField(tr("Concepto", "Description"), p.header, m.description) { mapping = m.copy(description = it) }
                        ColumnField(tr("Importe", "Amount"), p.header, m.amount) { mapping = m.copy(amount = it) }
                        SwitchRow(tr("Importar también los ingresos", "Also import income"), tr("Importes positivos (nómina, transferencias recibidas...)", "Positive amounts (salary, transfers received...)"), includeIncome) { includeIncome = it }
                        if (m.extras.isNotEmpty()) PlainTile {
                            SettingText(
                                tr("También se leen: ", "Also read: ") + m.extras.keys.sortedBy { it.ordinal }.joinToString(", ") { it.header } +
                                    if (m.midinero) tr(". Las categorías, coches y métodos de pago que no existan se crean.", ". Categories, cars and payment methods that don't exist are created.") else "",
                            )
                        }
                    }
                }
            }
            item(key = "rows") {
                Section(tr("3. Los movimientos", "3. The transactions"), hint = "${rows.size}") {
                    ImportPreview(rows)
                    AppButton(
                        onClick = { import(p, m) },
                        enabled = rows.isNotEmpty() && !importing,
                        modifier = Modifier.fillMaxWidth().padding(top = 14.dp).height(58.dp),
                    ) { Text(if (importing) tr("Importando…", "Importing…") else tr("Importar ${rows.size} movimientos", "Import ${rows.size} transactions"), style = MaterialTheme.typography.titleLarge) }
                }
            }
        }
    }
}

/** Lo que se va a importar: totales y los primeros movimientos. */
@Composable
private fun ImportPreview(rows: List<ImportedRow>) {
    val (income, spent) = rows.partition { it.amountCents > 0 }
    TileGroup {
        TileRows(2, columns = 2) { i, tile ->
            if (i == 0) StatTile(tr("Gastos", "Expenses"), formatCents(-spent.sumOf { it.amountCents }), "${spent.size}", tile)
            else StatTile(tr("Ingresos", "Income"), formatCents(income.sumOf { it.amountCents }), "${income.size}", tile)
        }
        rows.take(PREVIEW_ROWS).forEach { r ->
            ListTile(
                title = r.description,
                detail = r.date.shortLabel(),
                value = (if (r.amountCents > 0) "+" else "−") + formatCents(abs(r.amountCents)),
                valueColor = if (r.amountCents > 0) BudgetColors.ok else Color.Unspecified,
            )
        }
        if (rows.size > PREVIEW_ROWS) PlainTile { SettingText(tr("…y ${rows.size - PREVIEW_ROWS} más", "…and ${rows.size - PREVIEW_ROWS} more")) }
    }
}

@Composable
private fun ColumnField(label: String, header: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    fun name(i: Int) = header[i].ifBlank { tr("Columna ${i + 1}", "Column ${i + 1}") }
    MenuField(label, selected.takeIf { it in header.indices }?.let(::name), header.indices.toList(), ::name, Modifier.fillMaxWidth(), RoundedCornerShape(TileInner), onSelect)
}
