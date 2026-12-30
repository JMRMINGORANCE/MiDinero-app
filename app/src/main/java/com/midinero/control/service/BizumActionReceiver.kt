package com.midinero.control.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast
import com.midinero.control.MiDineroApp
import com.midinero.control.domain.Bizum
import com.midinero.control.domain.tr
import com.midinero.control.ui.PaidBackViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Los botones del aviso de un Bizum recibido: de qué gasto es, que salda lo que te debían o que es un ingreso. */
class BizumActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as MiDineroApp
        val id = intent.getStringExtra(EXTRA_BIZUM_ID) ?: return
        val expenseId = intent.getLongExtra(EXTRA_EXPENSE_ID, -1)
        val pending = goAsync()
        app.appScope.launch {
            try {
                val done = handle(app, intent.action, id, expenseId)
                AppNotifications.cancelBizum(app, id)
                if (done != null) withContext(Dispatchers.Main) { Toast.makeText(app, done, Toast.LENGTH_LONG).show() }
            } finally {
                pending.finish()
            }
        }
    }

    /** Lo hace y devuelve qué decir; null si ya estaba resuelto desde la app. */
    internal suspend fun handle(app: MiDineroApp, action: String?, id: String, expenseId: Long): String? {
        val repo = app.repository
        val bizum = app.prefs.pendingBizums.firstOrNull { it.id == id } ?: return null
        when (action) {
            ACTION_ASSIGN -> {
                val purchase = repo.expenseById(expenseId) ?: return null
                repo.assignBizum(bizum, purchase) ?: return null
                return PaidBackViewModel.costText(purchase, repo.refunded.first()[purchase.id] ?: 0)
            }
            ACTION_SETTLE -> {
                val debtor = Bizum.debtor(bizum, repo.debts.first()) ?: return null
                repo.settleWithBizum(bizum, debtor)
                return PaidBackViewModel.settledText(debtor, bizum)
            }
            ACTION_INCOME -> { repo.logBizumAsIncome(bizum); return tr("Ingreso apuntado", "Income logged") }
        }
        return null
    }

    companion object {
        const val ACTION_ASSIGN = "com.midinero.control.BIZUM_ASSIGN"
        const val ACTION_SETTLE = "com.midinero.control.BIZUM_SETTLE"
        const val ACTION_INCOME = "com.midinero.control.BIZUM_INCOME"
        const val EXTRA_BIZUM_ID = "bizum_id"
        const val EXTRA_EXPENSE_ID = "expense_id"
    }
}
