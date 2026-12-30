package com.midinero.control.ui

import android.app.Application
import android.content.Intent
import android.graphics.drawable.Drawable
import androidx.compose.material3.SnackbarHostState
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.midinero.control.MiDineroApp
import com.midinero.control.data.Detection
import com.midinero.control.data.Expense
import com.midinero.control.data.UnrecognizedNotification
import com.midinero.control.domain.MerchantCatalog
import com.midinero.control.domain.PaymentApps
import com.midinero.control.domain.TaughtKind
import com.midinero.control.domain.TaughtNotice
import com.midinero.control.domain.tr
import com.midinero.control.service.PaymentNotificationListener
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Una app del móvil que se puede añadir a las de pago. */
class PhoneApp(val packageName: String, val name: String, val icon: Drawable?)

/** Enseñar a la detección avisos que no sabe leer y añadir apps que no están en la lista. */
class DetectionViewModel(app: Application) : AndroidViewModel(app) {
    private val app = app as MiDineroApp

    /**
     * Aprende un aviso y apunta con él los que estaban sin reconocer. Si se enseña desde un movimiento que se había leído mal
     * ([wrong]), lo corrige.
     */
    fun teach(notice: TaughtNotice, snackbar: SnackbarHostState, wrong: Expense? = null) = viewModelScope.launch {
        Detection.teach(app, notice)
        val waiting = app.prefs.unrecognized.filter { it.packageName == notice.packageName }.sortedBy { it.time }
        if (notice.kind == TaughtKind.IGNORE) {
            waiting.filter { notice.ignores(it.title, it.text) }.forEach(app.prefs::removeUnrecognized)
            snackbar.showSnackbar(tr("Hecho: los parecidos no volverán a salir aquí", "Done: similar ones won't show up here again"))
            return@launch
        }
        if (wrong != null) notice.read(notice.title, notice.text)?.let { p ->
            val category = if (wrong.isIncome) wrong.categoryId else app.repository.categorize(p.merchant) ?: wrong.categoryId
            app.repository.updateExpense(wrong, wrong.copy(merchant = MerchantCatalog.displayName(p.merchant), categoryId = category), learnMerchant = false)
        }
        var logged = 0
        waiting.forEach { n ->
            val payment = notice.read(n.title, n.text) ?: return@forEach
            if (PaymentNotificationListener.log(app, payment, n, "taught:${UUID.nameUUIDFromBytes("${n.packageName}|${n.time}|${n.title}|${n.text}".toByteArray())}") != null) logged++
            app.prefs.removeUnrecognized(n)
        }
        snackbar.showSnackbar(
            when {
                logged > 1 -> tr("Aprendido: $logged apuntados. Los siguientes se apuntarán solos", "Got it: $logged logged. The next ones will be logged automatically")
                logged == 1 -> tr("Aprendido y apuntado. Los siguientes se apuntarán solos", "Got it, and logged. The next ones will be logged automatically")
                else -> tr("Aprendido. Los siguientes se apuntarán solos", "Got it. The next ones will be logged automatically")
            },
        )
    }

    fun forget(id: String) = Detection.forget(app, id)

    /** Añade una app a las de pago y empieza a leer sus avisos. */
    fun addApp(packageName: String, name: String) {
        Detection.addApp(app, packageName, name)
        app.prefs.setPaymentAppEnabled(packageName, true)
    }

    fun removeApp(packageName: String) {
        app.prefs.setPaymentAppEnabled(packageName, false)
        Detection.removeApp(app, packageName)
    }

    /** Las apps del móvil que aún no están en la lista, por orden alfabético. Se miran al abrir el selector y no se guardan. */
    suspend fun otherApps(): List<PhoneApp> = withContext(Dispatchers.IO) {
        val manager = app.packageManager
        val known = PaymentApps.all.map { it.packageName }.toSet() + app.packageName
        runCatching { manager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0) }.getOrDefault(emptyList())
            .distinctBy { it.activityInfo.packageName }
            .filter { it.activityInfo.packageName !in known }
            .map { PhoneApp(it.activityInfo.packageName, it.loadLabel(manager).toString(), runCatching { it.loadIcon(manager) }.getOrNull()) }
            .sortedBy { it.name.lowercase() }
    }

    companion object {
        /** El aviso del que salió un movimiento detectado («Santander | Compra | Has pagado…»), para enseñar a leerlo; null si no se sabe. */
        fun noticeOf(expense: Expense): UnrecognizedNotification? {
            val parts = expense.rawText.split(" | ", limit = 3)
            val packageName = PaymentApps.packageOf(parts[0]) ?: return null
            return if (parts.size < 2) null else UnrecognizedNotification(parts[0], if (parts.size == 3) parts[1] else "", parts.last(), expense.timestamp, packageName)
        }
    }
}
