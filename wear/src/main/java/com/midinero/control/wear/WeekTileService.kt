package com.midinero.control.wear

import androidx.wear.protolayout.LayoutElementBuilders.LayoutElement
import com.midinero.control.link.WatchCategory
import com.midinero.control.link.WatchState

/** Tarjeta «Semana y límites»: lo que te queda esta semana y las dos categorías más cerca de su límite. */
class WeekTileService : MiDineroTile() {

    override fun layout(state: WatchState, kit: TileKit): LayoutElement {
        if (state.weekValue.isBlank()) return kit.empty()
        val limits = state.categories.filter { it.ratio >= 0 }.sortedByDescending { it.ratio }.take(2)
        val week = kit.band(
            // Sin límites, la semana ocupa toda la pantalla
            when (limits.size) { 0 -> null; 1 -> 140f; else -> 102f },
            if (state.weekOver) W.OverTile else W.Action,
            kit.column(
                kit.text(state.weekLabel, 14f, if (state.weekOver) W.OnOverTile else W.OnAction),
                kit.text(state.weekValue, if (state.weekValue.length > 9) 27f else 33f, if (state.weekOver) W.OnOverTile else W.OnAction, bold = true),
            ),
            "${state.weekLabel}: ${state.weekValue}",
            ratio = state.weekRatio, fill = if (state.weekOver) W.OverTile else W.ActionWaves,
            top = 16f,
        )
        return kit.stack(week, *limits.mapIndexed { i, c -> category(c, state.hidden, kit, last = i == limits.lastIndex) }.toTypedArray())
    }

    /** Una categoría, de su color, llena con lo gastado de su límite. */
    private fun category(c: WatchCategory, hidden: Boolean, kit: TileKit, last: Boolean): LayoutElement {
        val tone = tone(c.color)
        val spent = if (hidden) percent(c.ratio) else tr("${compactMoney(c.spent)} de ${compactMoney(c.limit)}", "${compactMoney(c.spent)} of ${compactMoney(c.limit)}")
        return kit.band(
            if (last) null else 50f, tone.container,
            kit.column(kit.text("${c.emoji} ${c.name}", 14f, tone.content, bold = true), kit.text(spent, 13f, tone.content)),
            "${c.name}: $spent" + if (c.ratio > 1f) tr(". Límite superado", ". Over the limit") else "",
            ratio = c.ratio, fill = tone.motif, bottom = if (last) 20f else 0f,
        )
    }
}
