package com.midinero.control.wear

import androidx.wear.protolayout.LayoutElementBuilders.LayoutElement
import com.midinero.control.link.WatchState

/** Tarjeta «Hoy puedes gastar»: la cifra de hoy, el presupuesto del mes llenándose y el botón de apuntar. */
class SpendTileService : MiDineroTile() {

    override fun layout(state: WatchState, kit: TileKit): LayoutElement {
        val over = state.todayOver
        val ink = if (over) W.OnOverTile else W.OnAction
        val ratio = state.budgetRatio
        val month = when {
            state.spent.isBlank() -> state.monthLabel
            state.budget.isBlank() -> "${state.monthLabel} · ${state.spent}"
            else -> tr("${state.spent} de ${state.budget}", "${state.spent} of ${state.budget}")
        }
        return kit.stack(
            kit.band(
                109f, if (over) W.OverTile else W.Action,
                kit.column(
                    kit.text(state.todayLabel, 14f, ink),
                    kit.text(state.todayValue, if (state.todayValue.length > 9) 27f else 35f, ink, bold = true),
                    if (state.todayNote.isNotBlank()) kit.text(state.todayNote, 12f, if (over) ink else W.OnActionQuiet) else null,
                ),
                listOf(state.todayLabel, state.todayValue, state.todayNote).filter { it.isNotBlank() }.joinToString(". "),
                top = 20f,
                behind = kit.image(R.drawable.ic_waves, 92f, if (over) W.OverWaves else W.ActionWaves),
            ),
            kit.band(
                44f, W.Tile, kit.text(month, 14f, W.Text, bold = true), "${state.monthLabel}: $month",
                ratio = ratio, fill = budgetFill(ratio, state.pace),
            ),
            kit.band(null, W.Accent, kit.image(R.drawable.ic_add, 28f, W.OnAccent), tr("Apuntar gasto", "Add expense"), kit.open("add"), bottom = 14f),
        )
    }
}
