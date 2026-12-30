package com.midinero.control.ui.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.midinero.control.BuildConfig
import com.midinero.control.data.Detection
import com.midinero.control.data.UnrecognizedNotification
import com.midinero.control.domain.PaymentParser
import com.midinero.control.domain.tr
import com.midinero.control.domain.zone
import com.midinero.control.ui.DataViewModel
import com.midinero.control.ui.DetectionViewModel
import com.midinero.control.ui.LocalSnackbarHostState
import com.midinero.control.ui.MainViewModel
import com.midinero.control.ui.theme.AppIcons
import java.time.Instant
import kotlinx.coroutines.launch

/** Ajustes: primero lo que hace funcionar la detección de pagos y, después, un grupo de teselas por tema. */
@Composable
fun SettingsScreen(
    vm: MainViewModel,
    onBack: () -> Unit,
    onOpenHelp: () -> Unit = {},
    onOpenPaymentMethods: () -> Unit = {},
    onOpenProfiles: () -> Unit = {},
    dataVm: DataViewModel = viewModel(),
    detectionVm: DetectionViewModel = viewModel(),
) {
    // Se relee cada vez que cambia una preferencia.
    val prefsVersion by vm.prefs.changes.collectAsStateWithLifecycle()
    val unrecognized = remember(prefsVersion) { vm.prefs.unrecognized }
    val learned by vm.learnedRules.collectAsStateWithLifecycle()
    // Aviso no reconocido que se está apuntando a mano
    var loggingNotice by remember { mutableStateOf<UnrecognizedNotification?>(null) }
    // Y el que se le está enseñando a leer
    var teachingNotice by remember { mutableStateOf<UnrecognizedNotification?>(null) }
    val taught by Detection.taught.collectAsStateWithLifecycle()
    var showTaught by rememberSaveable { mutableStateOf(false) }
    var showPeriod by rememberSaveable { mutableStateOf(false) }
    var showLearned by rememberSaveable { mutableStateOf(false) }
    val snackbar = LocalSnackbarHostState.current
    val scope = rememberCoroutineScope()
    fun say(msg: String) { scope.launch { snackbar.showSnackbar(msg) } }
    // Los selectores de ficheros viven en la pantalla, no en la tarjeta, que se descarta al desplazarse
    val backup = rememberBackupActions(vm, dataVm, ::say)

    ScreenGrid {
        fullLine("header") {
            ScreenHeader(tr("Ajustes", "Settings"), onBack = onBack) { RoundAction(AppIcons.Help, tr("Ayuda", "Help"), onOpenHelp) }
        }
        item(key = "detection") { DetectionSection(vm, detectionVm) }
        if (unrecognized.isNotEmpty() || taught.isNotEmpty()) item(key = "unrecognized") {
            UnrecognizedSection(
                unrecognized, taught.size, onTeach = { teachingNotice = it }, onLog = { loggingNotice = it },
                onClear = { vm.prefs.clearUnrecognized() }, onOpenTaught = { showTaught = true },
            )
        }
        item(key = "notices") { NoticesSection(vm) }
        item(key = "appearance") { AppearanceSection(vm, onPickPeriod = { showPeriod = true }) }
        item(key = "extras") { ExtraFeaturesSection(onOpenPaymentMethods, onOpenProfiles) }
        item(key = "data") { DataSection(vm, dataVm, backup, ::say) }
        item(key = "learned") { LearnedSection(learned, onOpen = { showLearned = true }, onForget = vm::forgetLearnedRules) }
        item(key = "watch") { WatchSection() }
        item(key = "privacy") { PrivacySection() }
        fullLine("version") {
            Text(
                tr("MiDinero Control de gastos · versión ${BuildConfig.VERSION_NAME}", "MiDinero Expense tracker · version ${BuildConfig.VERSION_NAME}"),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            )
        }
    }

    loggingNotice?.let { n ->
        val categories by vm.expenseCategories.collectAsStateWithLifecycle()
        val incomeCategories by vm.incomeCategories.collectAsStateWithLifecycle()
        val posted = Instant.ofEpochMilli(n.time).atZone(zone)
        ExpenseEditorDialog(
            expense = null,
            categories = categories,
            incomeCategories = incomeCategories,
            onDismiss = { loggingNotice = null },
            rateFor = vm.prefs::rateFor,
            onCreateCategory = vm::createCategory,
            defaultDate = posted.toLocalDate(),
            initialTime = posted.toLocalTime().withSecond(0).withNano(0),
            initialAmountCents = PaymentParser.guessAmount("${n.title}\n${n.text}"),
            initialNote = "${n.app}: ${n.title} ${n.text}".trim().take(300),
            onSave = { d ->
                vm.addExpense(d)
                vm.prefs.removeUnrecognized(n)
                loggingNotice = null
                say(tr("Apuntado", "Logged"))
            },
        )
    }

    teachingNotice?.let { n -> TeachSheet(n, onDismiss = { teachingNotice = null }) { detectionVm.teach(it, snackbar) } }
    if (showTaught) TaughtSheet(taught, detectionVm::forget, onDismiss = { showTaught = false })
    if (showLearned) LearnedRulesSheet(vm, onDismiss = { showLearned = false })

    if (showPeriod) {
        PeriodSheet(
            current = remember(prefsVersion) { vm.prefs.periodStartDay },
            onDismiss = { showPeriod = false },
            onSave = vm::setPeriodStartDay,
        )
    }
}
