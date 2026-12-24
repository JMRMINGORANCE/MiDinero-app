package com.midinero.control.ui.screens

import android.net.Uri
import android.os.Build
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.midinero.control.data.BackupData
import com.midinero.control.data.BackupPasswordException
import com.midinero.control.domain.dateOf
import com.midinero.control.domain.shortLabel
import com.midinero.control.domain.tr
import com.midinero.control.service.BackupWorker
import com.midinero.control.ui.DataViewModel
import com.midinero.control.ui.MainViewModel
import com.midinero.control.ui.theme.AppIcons
import java.time.LocalDate

// «Tus datos» de Ajustes: copias de seguridad (a mano, automáticas y con contraseña), CSV y borrarlo todo.

private const val MIN_BACKUP_PASSWORD = 6

/** Lo que abre los selectores de ficheros de Android. Si el móvil no los trae, cada uno tiene su alternativa. */
internal class BackupActions(val save: () -> Unit, val restore: () -> Unit, val exportCsv: () -> Unit, val pickFolder: () -> Unit)

/** Prepara los selectores de ficheros y pinta los diálogos que siguen a elegir una copia. Va a nivel de pantalla. */
@Composable
internal fun rememberBackupActions(vm: MainViewModel, dataVm: DataViewModel, say: (String) -> Unit): BackupActions {
    var pendingRestore by remember { mutableStateOf<BackupData?>(null) }
    // Copia cifrada que espera su contraseña (y si la última que se probó no valía)
    var lockedBackup by remember { mutableStateOf<Uri?>(null) }
    var lockedWrong by remember { mutableStateOf(false) }
    val unreadable = tr("No se ha podido leer la copia", "Couldn't read the backup")

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) dataVm.exportBackup(uri, say)
    }
    val csvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) dataVm.exportCsv(uri, say)
    }
    val folderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            dataVm.setAutoBackupFolder(uri)
            dataVm.backupNow(say)
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) dataVm.readBackup(uri) { result ->
            result.fold(
                { pendingRestore = it },
                {
                    if (it is BackupPasswordException) {
                        lockedWrong = false
                        lockedBackup = uri
                    } else say(it.message ?: unreadable)
                },
            )
        }
    }

    lockedBackup?.let { uri ->
        BackupPasswordDialog(
            title = tr("Copia protegida", "Protected backup"),
            message = if (lockedWrong) tr("La contraseña no es correcta. Prueba otra vez.", "Wrong password. Try again.")
            else tr("Esta copia está cifrada. Escribe la contraseña con la que se guardó.", "This backup is encrypted. Enter the password it was saved with."),
            confirm = false,
            onDismiss = { lockedBackup = null },
            onSave = { password ->
                dataVm.readBackup(uri, password) { result ->
                    result.fold(
                        { lockedBackup = null; pendingRestore = it },
                        {
                            if (it is BackupPasswordException) lockedWrong = true
                            else { lockedBackup = null; say(it.message ?: unreadable) }
                        },
                    )
                }
            },
        )
    }

    pendingRestore?.let { data ->
        RestoreDialog(data, onDismiss = { pendingRestore = null }) {
            pendingRestore = null
            dataVm.restoreBackup(data) { ok ->
                // Tras restaurar, se vuelve al mes actual
                if (ok) vm.goToCurrentMonth()
                say(if (ok) tr("Copia restaurada", "Backup restored") else tr("No se ha podido restaurar la copia; tus datos siguen como estaban", "Couldn't restore the backup; your data is unchanged"))
            }
        }
    }

    return BackupActions(
        // Si el móvil no abre el selector de archivos, se guarda directamente en Descargas/MiDinero
        save = {
            runCatching { exportLauncher.launch(tr("MiDinero-copia-${LocalDate.now()}.json", "MiDinero-backup-${LocalDate.now()}.json")) }
                .onFailure { dataVm.exportToDownloads(say) }
        },
        restore = {
            runCatching { importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }
                .onFailure { say(tr("Este móvil no deja abrir archivos desde aquí", "This phone can't open files from here")) }
        },
        exportCsv = {
            runCatching { csvLauncher.launch(tr("MiDinero-movimientos-${LocalDate.now()}.csv", "MiDinero-transactions-${LocalDate.now()}.csv")) }
                .onFailure { say(tr("Este móvil no deja elegir dónde guardar el archivo", "This phone can't open the file picker")) }
        },
        // Algunos móviles no traen el selector de carpetas: entonces se usa Descargas/MiDinero
        pickFolder = {
            runCatching { folderLauncher.launch(null) }.onFailure {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    say(tr("Este móvil no deja elegir una carpeta: se guardará en Descargas/MiDinero", "This phone can't pick a folder: backups go to Downloads/MiDinero"))
                    dataVm.setAutoBackupDownloads { }
                } else {
                    say(tr("Este móvil no deja elegir una carpeta para las copias automáticas", "This phone can't pick a folder for automatic backups"))
                }
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DataSection(vm: MainViewModel, dataVm: DataViewModel, actions: BackupActions, say: (String) -> Unit) {
    val prefsVersion by vm.prefs.changes.collectAsStateWithLifecycle()
    val autoUri = remember(prefsVersion) { vm.prefs.autoBackupUri }
    val autoDays = remember(prefsVersion) { vm.prefs.autoBackupDays }
    val autoError = remember(prefsVersion) { vm.prefs.lastAutoBackupError }
    val lastBackup = remember(prefsVersion) { vm.prefs.lastBackupAt }
    val passwordSet = remember(prefsVersion) { vm.prefs.backupPassword != null }
    var editingPassword by rememberSaveable { mutableStateOf(false) }
    var confirmWipe by rememberSaveable { mutableStateOf(false) }
    val receiptBytes by produceState(0L) { value = dataVm.receiptBytes() }
    // Descargas/MiDinero sin pedir permisos solo existe desde Android 10
    val downloads = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    SettingsGroup(AppIcons.Database, SectionColors.import, tr("Tus datos", "Your data")) {
        PlainTile {
            Text(
                tr(
                    "Tus datos solo están en este móvil. Guarda una copia de vez en cuando (por ejemplo en Google Drive) para no perderlos si cambias de móvil.",
                    "Your data is only on this phone. Save a backup now and then (for example to Google Drive) so you don't lose it if you change phones.",
                ),
                style = MaterialTheme.typography.bodySmall,
            )
            if (receiptBytes > 0) {
                SettingText(
                    tr("Las fotos de tickets (%.1f MB) no van en la copia en fichero; sí pasan al móvil nuevo con la transferencia de Android.", "Receipt photos (%.1f MB) aren't included in the backup file; they do move to a new phone with Android's transfer.")
                        .format(receiptBytes / 1_048_576.0),
                    Modifier.padding(top = 6.dp),
                )
            }
        }
        TileRows(count = 3, columns = 3) { i, tile ->
            when (i) {
                0 -> ActionTile(AppIcons.Upload, tr("Guardar copia", "Save backup"), tile, onClick = actions.save)
                1 -> ActionTile(AppIcons.Undo, tr("Restaurar", "Restore"), tile, onClick = actions.restore)
                else -> ActionTile(AppIcons.FileText, tr("Exportar CSV", "Export CSV"), tile, onClick = actions.exportCsv)
            }
        }
        PlainTile {
            Text(tr("Copia automática", "Automatic backup"), style = MaterialTheme.typography.titleSmall)
            SettingText(
                when {
                    autoError != null -> autoError
                    autoUri == null && !downloads -> tr("MiDinero guarda sola una copia en la carpeta que elijas (por ejemplo de Google Drive). Se conservan las 5 últimas.", "MiDinero saves a backup by itself to a folder you choose (for example in Google Drive). The last 5 are kept.")
                    autoUri == null -> tr("MiDinero guarda sola una copia en Descargas/MiDinero o en la carpeta que elijas (por ejemplo de Google Drive). Se conservan las 5 últimas.", "MiDinero saves a backup by itself to Downloads/MiDinero or to a folder you choose (for example in Google Drive). The last 5 are kept.")
                    autoDays == 0 -> tr("Desactivada", "Off")
                    else -> (if (autoUri == BackupWorker.DOWNLOADS) tr("En Descargas/MiDinero · ", "In Downloads/MiDinero · ") else "") +
                        (if (autoDays == 1) tr("Cada día", "Every day") else tr("Cada semana", "Every week")) +
                        tr(" · última copia: ", " · last backup: ") + (if (lastBackup > 0) DateUtils.getRelativeTimeSpanString(lastBackup, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS) else tr("todavía ninguna", "none yet"))
                },
                error = autoError != null,
            )
            if (autoUri != null) {
                val every = listOf(0 to tr("Desactivada", "Off"), 1 to tr("Diaria", "Daily"), 7 to tr("Semanal", "Weekly"))
                Spacer(Modifier.height(10.dp))
                SegmentedTabs(every.map { it.second }, every.indexOfFirst { it.first == autoDays }.coerceAtLeast(0), { vm.prefs.autoBackupDays = every[it].first })
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 10.dp)) {
                if (autoUri != BackupWorker.DOWNLOADS && downloads) {
                    TonalButton(onClick = { dataVm.setAutoBackupDownloads(say) }) { Text(tr("Guardar en Descargas", "Save to Downloads")) }
                }
                TonalButton(onClick = actions.pickFolder) {
                    Text(if (autoUri == null || autoUri == BackupWorker.DOWNLOADS) tr("Elegir carpeta", "Choose folder") else tr("Cambiar carpeta", "Change folder"))
                }
                if (autoUri != null) QuietButton(onClick = { dataVm.backupNow(say) }) { Text(tr("Copiar ahora", "Back up now")) }
            }
        }
        ActionRow(
            tr("Copias con contraseña", "Password-protected backups"),
            if (passwordSet) tr("Las copias (también las automáticas) se guardan cifradas. Para restaurarlas en otro móvil hará falta la contraseña.", "Backups (automatic ones too) are saved encrypted. You'll need the password to restore them on another phone.")
            else tr("Las copias se guardan sin cifrar: quien tenga el fichero puede leer tus movimientos.", "Backups are saved unencrypted: anyone with the file can read your transactions."),
            value = if (passwordSet) tr("Cambiar", "Change") else tr("Poner", "Set"),
        ) { editingPassword = true }
        ActionRow(tr("Borrar todos los datos", "Delete all data"), danger = true) { confirmWipe = true }
    }

    if (editingPassword) {
        BackupPasswordDialog(
            title = tr("Contraseña de las copias", "Backup password"),
            message = tr("Si la olvidas, no podrás restaurar las copias cifradas con ella. Guárdala en un sitio seguro.", "If you forget it, you won't be able to restore backups encrypted with it. Keep it somewhere safe."),
            confirm = true,
            onDismiss = { editingPassword = false },
            onSave = {
                vm.prefs.backupPassword = it
                editingPassword = false
                say(tr("Las próximas copias se guardarán cifradas", "Future backups will be saved encrypted"))
            },
            onRemove = if (passwordSet) {
                {
                    vm.prefs.backupPassword = null
                    editingPassword = false
                    say(tr("Las próximas copias se guardarán sin cifrar", "Future backups will be saved unencrypted"))
                }
            } else null,
        )
    }
    if (confirmWipe) {
        WipeDialog(onDismiss = { confirmWipe = false }) {
            confirmWipe = false
            dataVm.deleteAllData { say(tr("Datos borrados", "Data deleted")) }
        }
    }
}

@Composable
private fun RestoreDialog(data: BackupData, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AppDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("¿Restaurar esta copia?", "Restore this backup?")) },
        text = {
            val saved = if (data.exportedAt > 0) tr(", guardada el ${dateOf(data.exportedAt).shortLabel()}", ", saved on ${dateOf(data.exportedAt).shortLabel()}") else ""
            if (data.otherProfiles.isNotEmpty()) {
                // Copia de todos los perfiles: cada uno vuelve a su perfil
                val all = data.allProfiles
                Text(
                    tr("La copia tiene tus ${all.size} perfiles$saved:\n", "The backup has your ${all.size} profiles$saved:\n") +
                        all.joinToString("\n") { p -> "${p.profile.emoji} ${p.profile.name}: " + tr("${p.data.expenses.size} movimientos", "${p.data.expenses.size} transactions") } +
                        tr("\n\nSe sustituirán los datos de esos perfiles (los que no existan se crean).", "\n\nThose profiles' data will be replaced (missing ones are created).")
                )
            } else Text(
                tr("La copia tiene ${data.expenses.size} movimientos, ${data.categories.size} categorías y ", "The backup has ${data.expenses.size} transactions, ${data.categories.size} categories and ") +
                    tr("${data.recurring.size} recurrentes", "${data.recurring.size} recurring charges") + saved +
                    tr(".\n\nSe sustituirán todos los datos actuales.", ".\n\nAll current data will be replaced.")
            )
        },
        confirmButton = { QuietButton(onClick = onConfirm) { Text(tr("Restaurar", "Restore")) } },
        dismissButton = { QuietButton(onClick = onDismiss) { Text(tr("Cancelar", "Cancel")) } },
    )
}

/** Doble seguro para borrarlo todo: hay que escribir BORRAR para poder confirmar. */
@Composable
private fun WipeDialog(onDismiss: () -> Unit, onConfirm: () -> Unit) {
    var typed by rememberSaveable { mutableStateOf("") }
    val word = tr("BORRAR", "DELETE")
    AppDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("⚠️ ¿Seguro que quieres borrarlo todo?", "⚠️ Are you sure you want to delete everything?")) },
        text = {
            Column {
                Text(
                    tr(
                        "Todos los datos se borrarán: movimientos, cargos fijos, límites, metas, viajes, coches, seguros y lo aprendido. No se puede deshacer. Si quieres conservarlos, guarda antes una copia.",
                        "All your data will be deleted: transactions, recurring charges, limits, goals, trips, cars, insurance and what the app learned. This can't be undone. To keep it, save a backup first.",
                    )
                )
                Spacer(Modifier.height(12.dp))
                AppField(
                    value = typed,
                    onValueChange = { typed = it.take(20) },
                    label = { Text(tr("Escribe $word para confirmar:", "Type $word to confirm:")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            val ready = typed.trim().equals(word, ignoreCase = true)
            QuietButton(onClick = onConfirm, enabled = ready) {
                Text(tr("Borrar todo", "Delete everything"), color = if (ready) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        dismissButton = { QuietButton(onClick = onDismiss) { Text(tr("Cancelar", "Cancel")) } },
    )
}

/** Pide una contraseña para las copias; con [confirm] hay que escribirla dos veces. */
@Composable
private fun BackupPasswordDialog(
    title: String,
    message: String,
    confirm: Boolean,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
    onRemove: (() -> Unit)? = null,
) {
    var password by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    val tooShort = confirm && password.length in 1 until MIN_BACKUP_PASSWORD
    val mismatch = confirm && repeat.isNotEmpty() && repeat != password
    val valid = password.isNotEmpty() && !tooShort && (!confirm || repeat == password)
    AppDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(message, style = MaterialTheme.typography.bodyMedium)
                PasswordField(
                    password,
                    { password = it },
                    tr("Contraseña", "Password"),
                    error = if (tooShort) tr("Al menos $MIN_BACKUP_PASSWORD caracteres", "At least $MIN_BACKUP_PASSWORD characters") else null,
                )
                if (confirm) {
                    PasswordField(repeat, { repeat = it }, tr("Repite la contraseña", "Repeat the password"), error = if (mismatch) tr("No coinciden", "They don't match") else null)
                }
                if (onRemove != null) {
                    QuietButton(onClick = onRemove) { Text(tr("Quitar la contraseña", "Remove the password"), color = MaterialTheme.colorScheme.error) }
                }
            }
        },
        confirmButton = { QuietButton(onClick = { onSave(password) }, enabled = valid) { Text(if (confirm) tr("Guardar", "Save") else tr("Abrir", "Open")) } },
        dismissButton = { QuietButton(onClick = onDismiss) { Text(tr("Cancelar", "Cancel")) } },
    )
}

@Composable
private fun PasswordField(value: String, onChange: (String) -> Unit, label: String, error: String?) {
    AppField(
        value = value,
        onValueChange = { onChange(it.take(128)) },
        label = { Text(label) },
        singleLine = true,
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        modifier = Modifier.fillMaxWidth(),
    )
}
