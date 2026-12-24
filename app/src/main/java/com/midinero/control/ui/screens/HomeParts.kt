package com.midinero.control.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.midinero.control.data.Category
import com.midinero.control.data.Expense
import com.midinero.control.data.Profiles
import com.midinero.control.domain.Lang
import com.midinero.control.domain.dateOf
import com.midinero.control.domain.formatCents
import com.midinero.control.domain.periodOf
import com.midinero.control.domain.signedAmount
import com.midinero.control.domain.tr
import com.midinero.control.ui.ExtrasViewModel
import com.midinero.control.ui.PrivacyState
import com.midinero.control.ui.theme.AppIcons
import com.midinero.control.ui.theme.BudgetColors
import com.midinero.control.ui.theme.Grout
import com.midinero.control.ui.theme.MoneyStyle
import com.midinero.control.ui.theme.NoCategory
import com.midinero.control.ui.theme.TileInner
import com.midinero.control.ui.theme.parseHexColor
import java.time.LocalDate

// Piezas de Inicio: cabecera, categorías en lista, accesos directos y últimos movimientos.

/** Fecha y saludo (o el perfil abierto, que al tocarlo se cambia), y a la derecha buscar, ocultar importes y ajustes. */
@Composable
internal fun HomeHeader(hideAmounts: (Boolean) -> Unit, onOpenSearch: () -> Unit, onOpenSettings: () -> Unit, onOpenProfiles: () -> Unit, modifier: Modifier = Modifier) {
    val features by Profiles.features.collectAsStateWithLifecycle()
    val context = LocalContext.current.applicationContext
    val profiles = if (!features.profiles) emptyList() else remember { Profiles.list(context) }
    val profile = profiles.firstOrNull { it.id == Profiles.current }
    var switching by rememberSaveable { mutableStateOf(false) }
    Row(modifier.fillMaxWidth().padding(top = 8.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier
                .weight(1f)
                .clip(RoundedCornerShape(16.dp))
                .then(
                    if (profile == null) Modifier
                    else Modifier
                        .clickable(role = Role.Button) { switching = true }
                        .semantics { contentDescription = tr("Perfil ${profile.name}. Cambiar de perfil", "Profile ${profile.name}. Switch profile") },
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (profile != null) {
                Box(
                    Modifier.size(48.dp).background(MaterialTheme.colorScheme.surfaceContainerLowest, RoundedCornerShape(16.dp)),
                    contentAlignment = Alignment.Center,
                ) { Text(profile.emoji, fontSize = 22.sp) }
            } else {
                BrandMark(48.dp)
            }
            Spacer(Modifier.width(11.dp))
            Column {
                Text(
                    LocalDate.now().format(Lang.dateFormat("EEEE, d MMM", "EEEE, d MMM")).replace(".", "").replaceFirstChar { it.uppercase() },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        profile?.name ?: greeting(),
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false).asHeading(),
                    )
                    if (profile != null) Icon(AppIcons.Down, contentDescription = null, modifier = Modifier.padding(start = 4.dp).size(14.dp))
                }
            }
        }
        Spacer(Modifier.width(10.dp))
        ActionCluster {
            RoundAction(AppIcons.Search, tr("Buscar en todos los meses", "Search all months"), onOpenSearch)
            RoundAction(
                if (PrivacyState.hidden) AppIcons.EyeOff else AppIcons.Eye,
                if (PrivacyState.hidden) tr("Mostrar importes", "Show amounts") else tr("Ocultar importes", "Hide amounts"),
                { hideAmounts(!PrivacyState.hidden) },
            )
            RoundAction(AppIcons.Settings, tr("Ajustes", "Settings"), onOpenSettings)
        }
    }
    if (switching && profile != null) {
        val extras: ExtrasViewModel = viewModel()
        val totals by extras.profileTotals.collectAsStateWithLifecycle()
        LaunchedEffect(Unit) { extras.loadProfileTotals(periodOf(LocalDate.now())) }
        ProfileSwitchDialog(
            profiles, profile.id,
            onSwitch = { switching = false; extras.switchTo(it) },
            onManage = { switching = false; onOpenProfiles() },
            onDismiss = { switching = false },
            totals = totals,
        )
    }
}

/** Una categoría del mes en la vista de lista: la fila se llena según lo gastado y debajo dice cómo va su límite. */
@Composable
internal fun SpendRow(spend: CategorySpend, monthTotal: Long, topCents: Long, onClick: () -> Unit) {
    val limit = spend.limitCents ?: 0L
    val left = limit - spend.spentCents
    val warn = spend.hasLimit && spend.ratio >= 0.8f
    val detail = when {
        spend.category == null -> tr("Toca para ponerles categoría", "Tap to give them a category")
        spend.hasLimit && left < 0 -> tr("Te has pasado ${formatCents(-left)}", "${formatCents(-left)} over")
        spend.hasLimit -> tr("Quedan ${formatCents(left)} de ${formatCents(limit)}", "${formatCents(left)} left of ${formatCents(limit)}")
        monthTotal > 0 -> tr("${spend.spentCents * 100 / monthTotal} % del gasto", "${spend.spentCents * 100 / monthTotal}% of spending")
        else -> null
    }
    RankRow(
        fraction = if (topCents > 0) spend.spentCents.toFloat() / topCents else 0f,
        color = spend.category?.let { parseHexColor(it.colorHex) } ?: NoCategory,
        onClick = onClick,
    ) {
        Text(spend.category?.emoji ?: "❔", fontSize = 21.sp, modifier = Modifier.widthIn(min = 28.dp))
        Column(Modifier.weight(1f)) {
            Text(spend.category?.name ?: tr("Sin categoría", "Uncategorised"), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (detail != null) {
                Text(
                    detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                    fontWeight = if (warn) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (warn) {
            Icon(
                AppIcons.Warning, contentDescription = null, modifier = Modifier.size(18.dp),
                tint = if (left < 0) BudgetColors.over else BudgetColors.warning,
            )
        }
        Text(formatCents(spend.spentCents), style = MaterialTheme.typography.titleMedium.merge(MoneyStyle))
    }
}

internal data class QuickAction(val icon: ImageVector, val label: String, val onClick: () -> Unit)

/** Accesos directos: una fila de teselas unidas. */
@Composable
internal fun QuickActions(actions: List<QuickAction>, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().height(IntrinsicSize.Max).clip(MaterialTheme.shapes.large),
        horizontalArrangement = Arrangement.spacedBy(Grout),
    ) {
        actions.forEach { a ->
            val source = remember { MutableInteractionSource() }
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(TileInner))
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                    .clickable(interactionSource = source, indication = ripple(), role = Role.Button, onClick = a.onClick)
                    .heightIn(min = 74.dp)
                    .padding(horizontal = 4.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(a.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(25.dp).pressScale(source, 0.85f))
                Spacer(Modifier.height(6.dp))
                FitText(a.label, MaterialTheme.typography.labelMedium)
            }
        }
    }
}

/** «Hoy», «Ayer» o el día corto («lun 22 sept»). */
internal fun relativeDay(date: LocalDate): String {
    val today = LocalDate.now()
    return when (date) {
        today -> tr("Hoy", "Today")
        today.minusDays(1) -> tr("Ayer", "Yesterday")
        else -> date.format(Lang.dateFormat("EEE d MMM", "EEE d MMM")).replace(".", "")
    }
}
