package com.midinero.control.ui

import android.app.Application
import androidx.compose.material3.SnackbarHostState
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.midinero.control.MiDineroApp
import com.midinero.control.data.Category
import com.midinero.control.data.Expense
import com.midinero.control.domain.Bizum
import com.midinero.control.domain.PendingBizum
import com.midinero.control.domain.PersonBalance
import com.midinero.control.domain.formatCents
import com.midinero.control.domain.tr
import com.midinero.control.service.AppNotifications
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Lo que te devuelven los amigos: Bizums recibidos que hay que repartir y lo devuelto de cada gasto. */
class PaidBackViewModel(app: Application) : AndroidViewModel(app) {

    private val midinero = app as MiDineroApp
    private val repo = midinero.repository

    /** Cuánto te han devuelto de cada gasto, por su id. */
    val refunded: StateFlow<Map<Long, Long>> = repo.refunded.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** Bizums que esperan a que digas de qué gasto son, el más reciente primero. */
    val pending: StateFlow<List<PendingBizum>> = midinero.prefs.changes.map { midinero.prefs.pendingBizums }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), midinero.prefs.pendingBizums)

    val categories: StateFlow<List<Category>> = repo.categories.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun refundsOf(expenseId: Long): Flow<List<Expense>> = repo.observeRefundsOf(expenseId)

    suspend fun purchase(refund: Expense): Expense? = refund.refundOf?.let { repo.expenseById(it) }

    /** Gastos de los que puede ser un dinero recibido: primero, los que más se parecen; al final, los que valían menos. */
    suspend fun purchasesFor(money: PendingBizum): List<Expense> = repo.bizumCandidates(money, all = true)

    /** Lo que debía quien ha hecho el Bizum, si está en Cuentas con amigos. */
    suspend fun debtor(bizum: PendingBizum): PersonBalance? = Bizum.debtor(bizum, repo.debts.first())

    // ---------- Qué hacer con un Bizum ----------

    fun assign(bizum: PendingBizum, purchase: Expense, snackbar: SnackbarHostState) = resolve(bizum) {
        val refund = repo.assignBizum(bizum, purchase) ?: return@resolve
        snackbar.showUndo(costText(purchase)) { undo { repo.deleteExpense(refund); repo.keepPendingBizum(bizum) } }
    }

    fun settle(bizum: PendingBizum, debtor: PersonBalance, snackbar: SnackbarHostState) = resolve(bizum) {
        val back = repo.settleWithBizum(bizum, debtor)
        snackbar.showUndo(settledText(debtor, bizum)) { undo { back() } }
    }

    fun logAsIncome(bizum: PendingBizum, snackbar: SnackbarHostState) = resolve(bizum) {
        val income = repo.logBizumAsIncome(bizum)
        snackbar.showUndo(tr("Apuntado como ingreso: ${formatCents(bizum.amountCents)}", "Logged as income: ${formatCents(bizum.amountCents)}")) {
            undo { repo.deleteExpense(income); repo.keepPendingBizum(bizum) }
        }
    }

    fun ignore(bizum: PendingBizum, snackbar: SnackbarHostState) = resolve(bizum) {
        repo.removePendingBizum(bizum.id)
        snackbar.showUndo(tr("No se apunta: ${bizum.title()}", "Not logged: ${bizum.title()}")) { undo { repo.keepPendingBizum(bizum) } }
    }

    // ---------- Desde un movimiento ya apuntado ----------

    /** Un ingreso que era la parte de un amigo: deja de ser un ingreso y se resta de [purchase]. */
    fun subtractIncome(income: Expense, purchase: Expense, snackbar: SnackbarHostState) {
        viewModelScope.launch {
            val refund = repo.payBackWithIncome(income, purchase) ?: return@launch
            snackbar.showUndo(costText(purchase)) { undo { repo.undoPayBack(refund, income) } }
        }
    }

    /** Alguien te ha pagado su parte de [purchase]. */
    fun payBack(purchase: Expense, cents: Long, from: String) {
        viewModelScope.launch { repo.payBack(purchase, cents, from, bizum = false) }
    }

    /** Un Bizum que ya estaba esperando, elegido desde el propio gasto. */
    fun assign(bizum: PendingBizum, purchase: Expense) = resolve(bizum) { repo.assignBizum(bizum, purchase) }

    /** La tienda te devuelve el dinero (todo o una parte): resta hoy, que es cuando llega. */
    fun refund(purchase: Expense, cents: Long) {
        viewModelScope.launch { repo.addRefund(purchase, cents) }
    }

    fun remove(refund: Expense) {
        viewModelScope.launch { repo.deleteExpense(refund) }
    }

    /** En el ámbito del ViewModel: el aviso con «Deshacer» sigue aunque se cierre la hoja. */
    private fun resolve(bizum: PendingBizum, block: suspend () -> Unit) {
        AppNotifications.cancelBizum(midinero, bizum.id)
        viewModelScope.launch { block() }
    }

    private fun undo(block: suspend () -> Unit) { viewModelScope.launch { block() } }

    private suspend fun costText(purchase: Expense): String = costText(purchase, repo.refunded.first()[purchase.id] ?: 0)

    companion object {
        /** Lo que se dice al restar algo de un gasto: lo que te ha costado al final. */
        fun costText(purchase: Expense, refundedCents: Long): String {
            val cost = formatCents(purchase.amountCents - refundedCents)
            return tr("${purchase.merchant}: te ha costado $cost", "${purchase.merchant}: it cost you $cost")
        }

        fun settledText(debtor: PersonBalance, bizum: PendingBizum): String =
            if (debtor.balanceCents == bizum.amountCents) tr("${debtor.person} ya no te debe nada", "${debtor.person} is all square")
            else tr("Apuntado en tus cuentas con ${debtor.person}", "Added to your accounts with ${debtor.person}")
    }
}
