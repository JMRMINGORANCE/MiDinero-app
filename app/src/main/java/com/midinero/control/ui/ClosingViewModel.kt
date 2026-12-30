package com.midinero.control.ui

import android.app.Application
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.midinero.control.MiDineroApp
import com.midinero.control.data.SavingsGoal
import com.midinero.control.domain.MonthClosing
import com.midinero.control.domain.formatCents
import com.midinero.control.domain.tr
import java.time.YearMonth
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/** El cierre de un mes: cómo acabó y pasar a una meta lo que ha sobrado. */
class ClosingViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = (app as MiDineroApp).repository
    private val prefs = (app as MiDineroApp).prefs

    fun closing(month: YearMonth): Flow<MonthClosing> = repo.closing(month)

    /** Ya se ha visto: ni se avisa ni sigue en Inicio. */
    fun seen(month: YearMonth) {
        if (prefs.closingSeen?.let { it >= month } != true) prefs.closingSeen = month
    }

    /** Aparta [cents] de lo que sobró en [month] para una meta, y deja deshacerlo. */
    fun save(month: YearMonth, goal: SavingsGoal, cents: Long, snackbar: SnackbarHostState) = viewModelScope.launch {
        val done = repo.saveLeftover(month, goal.id, cents)
        val answer = snackbar.showSnackbar(
            tr("${formatCents(cents)} para ${goal.emoji} ${goal.name}", "${formatCents(cents)} for ${goal.emoji} ${goal.name}"),
            actionLabel = tr("Deshacer", "Undo"), duration = SnackbarDuration.Long,
        )
        if (answer == SnackbarResult.ActionPerformed) repo.deleteContribution(done)
    }
}
