package com.midinero.control.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.midinero.control.data.Category
import com.midinero.control.domain.ChallengeProgress
import com.midinero.control.domain.ChallengeState
import com.midinero.control.domain.ChallengeType
import com.midinero.control.domain.Challenges
import com.midinero.control.domain.Currencies
import com.midinero.control.domain.formatCents
import com.midinero.control.domain.parseUserAmount
import com.midinero.control.domain.tr
import com.midinero.control.ui.MainViewModel
import com.midinero.control.ui.theme.AppIcons
import com.midinero.control.ui.theme.BudgetColors
import com.midinero.control.ui.theme.Grout
import com.midinero.control.ui.theme.Motif
import com.midinero.control.ui.theme.Tone
import com.midinero.control.ui.theme.motifFor

/** Retos de ahorro: días sin gastos, gastar menos en una categoría y rachas. Avisan al cumplirse. */
@Composable
fun ChallengesScreen(vm: MainViewModel, onBack: () -> Unit) {
    val progress by vm.challengeProgress.collectAsStateWithLifecycle()
    val categories by vm.expenseCategories.collectAsStateWithLifecycle()
    var creating by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }

    Box(Modifier.fillMaxSize()) {
        ScreenGrid(bottom = 96.dp) {
            fullLine("header") {
                ScreenHeader(
                    tr("Retos de ahorro", "Savings challenges"),
                    subtitle = tr("Ponte un reto y te avisamos cuando lo consigas. Los de cada mes vuelven a empezar el día 1.", "Set yourself a challenge and we'll tell you when you make it. Monthly ones start again each month."),
                    onBack = onBack,
                )
            }
            if (progress.isEmpty()) fullLine("empty") {
                EmptyState(
                    emoji = "🏆",
                    title = tr("Aún no tienes retos", "No challenges yet"),
                    text = tr("Prueba con «8 días sin gastos este mes» o «menos de 60 ${Currencies.symbol()} en comida a domicilio».", "Try “8 no-spend days this month” or “under 60 ${Currencies.symbol()} on food delivery”."),
                )
            }
            items(progress, key = { it.challenge.id }) { p -> ChallengeCard(p, categories, onDelete = { deleting = p.challenge.id }) }
        }
        AppFab(
            text = tr("Nuevo reto", "New challenge"),
            action = { creating = true },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        )
    }

    if (creating) NewChallengeSheet(categories, onDismiss = { creating = false }) { type, target, categoryId ->
        vm.addChallenge(type, target, categoryId)
        creating = false
    }
    deleting?.let { id ->
        ConfirmDialog(tr("¿Quitar este reto?", "Remove this challenge?"), null, onDismiss = { deleting = null }, confirm = tr("Quitar", "Remove")) { vm.deleteChallenge(id) }
    }
}

/** Un reto: los de días son un mosaico con una tesela por día; en los de gasto, la tesela se llena con lo gastado. */
@Composable
fun ChallengeCard(p: ChallengeProgress, categories: List<Category>, onDelete: (() -> Unit)? = null, onClick: (() -> Unit)? = null) {
    val c = p.challenge
    val category = c.categoryId?.let { id -> categories.firstOrNull { it.id == id } }
    val cap = c.type == ChallengeType.CATEGORY_CAP
    val color = when (p.state) {
        ChallengeState.COMPLETED -> BudgetColors.ok
        ChallengeState.FAILED -> BudgetColors.over
        ChallengeState.IN_PROGRESS -> if (category != null) categoryColor(category) else MaterialTheme.colorScheme.primary
    }
    FillTile(color, if (category != null) motifFor(category) else Motif.STAR, if (cap) p.ratio else null, onClick = onClick) { tone ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                when (p.state) {
                    ChallengeState.COMPLETED -> AppIcons.Trophy
                    ChallengeState.FAILED -> AppIcons.WarningCircle
                    ChallengeState.IN_PROGRESS -> when (c.type) {
                        ChallengeType.NO_SPEND_DAYS -> AppIcons.CalendarCheck
                        ChallengeType.CATEGORY_CAP -> AppIcons.Gauge
                        ChallengeType.CATEGORY_STREAK -> AppIcons.Fire
                    }
                },
                contentDescription = null,
                modifier = Modifier.size(28.dp),
            )
            Spacer(Modifier.weight(1f))
            if (onDelete != null) IconButton(onClick = onDelete) { Icon(AppIcons.Delete, contentDescription = tr("Quitar este reto", "Remove this challenge"), modifier = Modifier.size(20.dp)) }
        }
        Spacer(Modifier.height(if (onDelete != null) 12.dp else 20.dp))
        Text(Challenges.title(c, category?.name), style = MaterialTheme.typography.titleLarge)
        if (!cap) DayTiles(p.current.toInt(), c.target.toInt(), tone)
        Text(challengeDetail(p), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
    }
}

private fun challengeDetail(p: ChallengeProgress): String {
    val c = p.challenge
    return when (c.type) {
        ChallengeType.NO_SPEND_DAYS -> when (p.state) {
            ChallengeState.COMPLETED -> tr("¡Conseguido! ${p.current} días sin gastos este mes", "Done! ${p.current} no-spend days this month")
            ChallengeState.FAILED -> tr("Este mes ya no da tiempo (${p.current} de ${c.target}). El mes que viene, otra vez.", "Not enough days left this month (${p.current} of ${c.target}). Try again next month.")
            else -> tr("${p.current} de ${c.target} días", "${p.current} of ${c.target} days")
        }
        ChallengeType.CATEGORY_CAP -> when (p.state) {
            ChallengeState.FAILED -> tr("Te has pasado: ${formatCents(p.current)} de ${formatCents(c.target)}", "Over the limit: ${formatCents(p.current)} of ${formatCents(c.target)}")
            else -> tr("Llevas ${formatCents(p.current)}; te quedan ${formatCents(c.target - p.current)}", "${formatCents(p.current)} so far; ${formatCents(c.target - p.current)} left")
        } + if (p.wonLastMonth) tr(" · el mes pasado lo cumpliste", " · you made it last month") else ""
        ChallengeType.CATEGORY_STREAK -> if (p.state == ChallengeState.COMPLETED) tr("¡Conseguido! ${p.current} días seguidos", "Done! ${p.current} days in a row")
            else tr("Llevas ${p.current} de ${c.target} días seguidos", "${p.current} of ${c.target} days in a row")
    }
}

/** Una tesela por día del reto, encendidas las cumplidas. Con más de un mes de días no cabrían: entonces, una barra. */
@Composable
private fun DayTiles(done: Int, total: Int, tone: Tone) {
    val pending = tone.content.copy(alpha = 0.16f)
    if (total !in 1..31) {
        Box(Modifier.padding(top = 14.dp).fillMaxWidth().height(22.dp).background(pending, RoundedCornerShape(6.dp))) {
            Box(Modifier.fillMaxWidth(animatedRatio((done.toFloat() / total.coerceAtLeast(1)).coerceIn(0f, 1f))).height(22.dp).background(tone.content, RoundedCornerShape(6.dp)))
        }
        return
    }
    val rows = (total + 9) / 10
    val columns = (total + rows - 1) / rows
    Column(Modifier.padding(top = 14.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Grout)) {
        (0 until total).chunked(columns).forEach { days ->
            Row(horizontalArrangement = Arrangement.spacedBy(Grout)) {
                days.forEach { i -> Box(Modifier.weight(1f).height(22.dp).background(if (i < done) tone.content else pending, RoundedCornerShape(6.dp))) }
                repeat(columns - days.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun NewChallengeSheet(categories: List<Category>, onDismiss: () -> Unit, onCreate: (ChallengeType, Long, Long?) -> Unit) {
    var type by rememberSaveable { mutableStateOf(ChallengeType.NO_SPEND_DAYS) }
    var number by rememberSaveable { mutableStateOf("8") }
    var categoryId by rememberSaveable { mutableStateOf<Long?>(null) }
    val cap = type == ChallengeType.CATEGORY_CAP
    val needsCategory = type != ChallengeType.NO_SPEND_DAYS
    val target: Long? = if (cap) parseUserAmount(number) else number.toLongOrNull()
    val validTarget = target != null && target > 0 && (type != ChallengeType.NO_SPEND_DAYS || target <= 31)
    EditorSheet(
        title = tr("Nuevo reto", "New challenge"),
        onDismiss = onDismiss,
        primaryText = tr("Crear", "Create"),
        primaryEnabled = validTarget && (!needsCategory || categoryId != null),
        onPrimary = { onCreate(type, target!!, categoryId.takeIf { needsCategory }) },
    ) {
        ChoiceTiles(
            listOf(
                AppIcons.CalendarCheck to tr("Días sin gastos", "No-spend days"),
                AppIcons.Gauge to tr("Gastar menos en…", "Spend less on…"),
                AppIcons.Fire to tr("Racha sin…", "Streak without…"),
            ),
            selected = type.ordinal,
            onSelect = { i ->
                type = ChallengeType.entries[i]
                number = when (type) { ChallengeType.NO_SPEND_DAYS -> "8"; ChallengeType.CATEGORY_CAP -> "60"; ChallengeType.CATEGORY_STREAK -> "7" }
            },
        )
        AmountField(
            value = number,
            onValueChange = { number = if (cap) it else it.filter(Char::isDigit).take(3) },
            isError = number.isNotEmpty() && !validTarget,
            suffix = if (cap) Currencies.symbol() else tr("días", "days"),
            label = when (type) {
                ChallengeType.NO_SPEND_DAYS -> tr("Días sin gastos al mes", "No-spend days per month")
                ChallengeType.CATEGORY_CAP -> tr("Como mucho al mes", "At most per month")
                ChallengeType.CATEGORY_STREAK -> tr("Días seguidos", "Days in a row")
            },
        )
        if (needsCategory) {
            FieldLabel(tr("Categoría", "Category"))
            CategoryPicker(categories = categories, selectedId = categoryId, onSelect = { categoryId = it })
        } else FieldHint(tr("Los cargos fijos (alquiler, suscripciones…) no cuentan como gasto del día.", "Recurring charges (rent, subscriptions…) don't count as spending that day."))
    }
}
