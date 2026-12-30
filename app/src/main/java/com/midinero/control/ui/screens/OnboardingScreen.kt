package com.midinero.control.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.midinero.control.MiDineroApp
import com.midinero.control.domain.MerchantCatalog
import com.midinero.control.domain.tr
import com.midinero.control.ui.theme.AppIcons
import com.midinero.control.ui.theme.Grout
import com.midinero.control.ui.theme.Motif
import com.midinero.control.ui.theme.TileInner
import com.midinero.control.ui.theme.app
import com.midinero.control.ui.theme.tileMotif
import com.midinero.control.ui.theme.toneOf
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Pasos de la configuración inicial (después de la presentación). */
private const val STEP_LANDING = 0
private const val STEP_DETECTION = 1
private const val STEP_APPS = 2
private const val STEP_ALERTS = 3
private const val STEP_MONTH = 4
private const val STEP_PRIVACY = 5
private const val STEP_DONE = 6
private const val SETUP_STEPS = 5

/** Ancho a partir del cual el mural se pone al lado del contenido en vez de encima (plegable abierto, tablet). */
private val WIDE = 680.dp

/**
 * Bienvenida: una presentación de la app y una configuración guiada en 5 pasos.
 * Cada paso se puede saltar; todo se puede cambiar después en Ajustes.
 */
@Composable
fun OnboardingScreen(onFinish: () -> Unit, onTryDemo: (() -> Unit)? = null) {
    var step by rememberSaveable { mutableIntStateOf(STEP_LANDING) }
    BackHandler(enabled = step > STEP_LANDING) { step-- }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        AnimatedContent(
            targetState = step,
            // Los pasos avanzan hacia la izquierda y vuelven hacia la derecha
            transitionSpec = {
                val forward = if (targetState > initialState) 1 else -1
                (slideInHorizontally { forward * it / 5 } + fadeIn()) togetherWith (slideOutHorizontally { -forward * it / 5 } + fadeOut())
            },
            label = "onboarding",
        ) { current ->
            if (current == STEP_LANDING) {
                Landing(onStart = { step = STEP_DETECTION }, onSkip = onFinish, onTryDemo = onTryDemo)
            } else {
                SetupStep(
                    step = current,
                    onBack = { step = current - 1 },
                    onNext = { if (current == STEP_DONE) onFinish() else step = current + 1 },
                    onTryDemo = onTryDemo,
                )
            }
        }
    }
}

/** Presentación: qué es MiDinero y qué hace, antes de pedir nada. */
@Composable
private fun Landing(onStart: () -> Unit, onSkip: () -> Unit, onTryDemo: (() -> Unit)?) {
    val canvas = MaterialTheme.colorScheme.background
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val height = maxHeight
        if (maxWidth >= WIDE) {
            Row(Modifier.fillMaxSize()) {
                Mural(columns = 5, height = height, Modifier.weight(0.8f).statusBarsPadding(), fade = false)
                Column(Modifier.weight(1f).fillMaxHeight().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.End))) {
                    Column(Modifier.weight(1f).fadeBottom(canvas).verticalScroll(rememberScrollState()).padding(horizontal = 28.dp)) {
                        Spacer(Modifier.height(72.dp))
                        Pitch()
                    }
                    LandingActions(onStart, onTryDemo, sides = 28.dp)
                }
            }
        } else {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))) {
                Column(Modifier.weight(1f).fadeBottom(canvas).verticalScroll(rememberScrollState())) {
                    // El mural empieza justo bajo la barra de estado (encima de él no se leería la hora) y por abajo se funde con el lienzo
                    Mural(columns = PHONE_COLUMNS, height = (height * 0.36f).coerceIn(200.dp, 340.dp), Modifier.statusBarsPadding().fillMaxWidth(), fade = true)
                    Column(Modifier.padding(horizontal = 20.dp)) { Pitch() }
                }
                LandingActions(onStart, onTryDemo)
            }
        }
        // «Saltar», siempre a mano: en el móvil ocupa justo el azulejo de la esquina del mural
        val skipSize = if (maxWidth >= WIDE) Modifier.padding(10.dp).sizeIn(minWidth = 64.dp, minHeight = 48.dp) else Modifier.wholeTiles((maxWidth + MuralGap) / PHONE_COLUMNS)
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .then(skipSize)
                .background(canvas)
                .clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Button, onClick = onSkip)
                .padding(horizontal = 4.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center,
        ) { Text(tr("Saltar", "Skip"), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, maxLines = 1) }
    }
}

/** Azulejos por fila del mural en el móvil. */
private const val PHONE_COLUMNS = 6

/** Ocupa azulejos enteros del mural (los que haga falta para que quepa el contenido); [step] es lo que hay de uno al siguiente. */
private fun Modifier.wholeTiles(step: Dp) = layout { measurable, _ ->
    val gap = MuralGap.toPx()
    // Acaba a media junta: tapa el azulejo entero, sin que asome su borde
    fun whole(px: Int) = (ceil((px + gap) / step.toPx()) * step.toPx() - gap / 2).roundToInt()
    val width = whole(measurable.maxIntrinsicWidth(Constraints.Infinity))
    val height = whole(measurable.maxIntrinsicHeight(width))
    val placeable = measurable.measure(Constraints.fixed(width, height))
    layout(width, height) { placeable.place(0, 0) }
}

/** El mural de azulejos de la marca, con su moneda en el centro. */
@Composable
private fun Mural(columns: Int, height: Dp, modifier: Modifier, fade: Boolean) {
    val canvas = MaterialTheme.colorScheme.background
    BoxWithConstraints(modifier.height(height).clip(RoundedCornerShape(0.dp))) {
        val rows = (height / (maxWidth / columns)).toInt() + 1
        BrandMural(rows = rows, columns = columns, Modifier.fillMaxSize(), radius = 10.dp)
        if (fade) {
            Box(Modifier.fillMaxWidth().height(height * 0.4f).align(Alignment.BottomCenter).background(Brush.verticalGradient(listOf(canvas.copy(alpha = 0f), canvas))))
        }
        Box(
            Modifier.align(Alignment.Center).background(canvas, RoundedCornerShape(34.dp)).padding(8.dp),
        ) { BrandMark(size = 104.dp) }
    }
}

@Composable
private fun ColumnScope.Pitch() {
    Text(
        tr("Bienvenido a MiDinero", "Welcome to MiDinero"),
        style = MaterialTheme.typography.displaySmall,
        modifier = Modifier.asHeading(),
    )
    Text(
        tr(
            "Tus pagos con el móvil se apuntan solos. Tú solo miras cuánto te queda.",
            "Your phone payments log themselves. You just check how much you have left.",
        ),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 10.dp, bottom = 22.dp),
    )
    TileGroup {
        Feature(AppIcons.Contactless, SectionColors.import, Motif.RIPPLE, tr("Se apunta solo", "Logs itself"), tr(
            "Detecta los pagos de Google Wallet (y de tu banco, si quieres) y ya reconoce ${MerchantCatalog.all.size} comercios habituales con su categoría.",
            "Detects Google Wallet payments (and your bank's, if you like) and already knows ${MerchantCatalog.all.size} common merchants and their category.",
        ))
        Feature(AppIcons.Gauge, SectionColors.limits, Motif.RING, tr("Límites que avisan a tiempo", "Limits that warn you in time"), tr(
            "Presupuesto del mes y por categoría, con avisos antes de pasarte y lo que puedes gastar al día.",
            "A monthly budget and per-category limits, with alerts before you go over and what you can spend per day.",
        ))
        Feature(AppIcons.Mosaic, SectionColors.categories, Motif.DIAMOND, tr("Entiende en qué se va", "See where it goes"), tr(
            "Comparación con el mes anterior, previsión, calendario de gasto y consejos para ahorrar.",
            "Comparison with last month, forecast, spending calendar and tips to save.",
        ))
        Feature(AppIcons.Plane, SectionColors.trips, Motif.PINWHEEL, tr("Viajes, amigos y metas", "Trips, friends and goals"), tr(
            "Presupuesto para cada viaje, otras monedas, gastos compartidos, fotos de tickets y metas de ahorro.",
            "A budget for each trip, other currencies, shared expenses, receipt photos and savings goals.",
        ))
        Feature(AppIcons.Shield, SectionColors.goals, Motif.FLOWER, tr("Tus datos, solo en tu móvil", "Your data, only on your phone"), tr(
            "Sin cuentas y sin anuncios. Si compartes un perfil con tu pareja, va cifrado: solo se puede leer en vuestros móviles.",
            "No accounts and no ads. If you share a profile with your partner, it's encrypted: only your phones can read it.",
        ))
    }
    Spacer(Modifier.height(32.dp))
}

/** Una de las cosas que hace la app: su color, su dibujo de azulejo y su explicación. */
@Composable
private fun Feature(icon: ImageVector, color: Color, motif: Motif, title: String, text: String) {
    val tone = toneOf(color)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(TileInner))
            .background(tone.container)
            .tileMotif(motif, tone.motif, share = 1f, max = 104.dp)
            .padding(18.dp),
    ) {
        Icon(icon, contentDescription = null, tint = tone.content, modifier = Modifier.size(26.dp))
        Column(Modifier.weight(1f).padding(start = 14.dp, end = 44.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = tone.content)
            Text(text, style = MaterialTheme.typography.bodySmall, color = tone.content, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

@Composable
private fun LandingActions(onStart: () -> Unit, onTryDemo: (() -> Unit)?, sides: Dp = 20.dp) {
    Column(Modifier.fillMaxWidth().padding(horizontal = sides, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        AppButton(onClick = onStart, modifier = Modifier.fillMaxWidth().heightIn(min = 58.dp)) {
            Text(tr("Empezar la configuración", "Start setup"), textAlign = TextAlign.Center)
        }
        Text(
            tr("5 pasos cortos, todos opcionales.", "5 short steps, all optional."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp),
        )
        if (onTryDemo != null) QuietButton(onClick = onTryDemo) { Text(tr("Probar con datos de ejemplo", "Try with sample data"), textAlign = TextAlign.Center) }
    }
}

/** Marco común de cada paso: progreso, título, contenido y botones Atrás / Siguiente. */
@Composable
private fun SetupStep(step: Int, onBack: () -> Unit, onNext: () -> Unit, onTryDemo: (() -> Unit)?) {
    val context = LocalContext.current
    val prefs = remember { (context.applicationContext as MiDineroApp).prefs }
    Column(Modifier.fillMaxSize().safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        val column = Modifier.widthIn(max = 620.dp).fillMaxWidth()
        if (step != STEP_DONE) {
            Column(column.padding(horizontal = 20.dp).padding(top = 14.dp)) {
                StepProgress(step)
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        tr("Paso $step de $SETUP_STEPS", "Step $step of $SETUP_STEPS"),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                    )
                    QuietButton(onClick = onNext) { Text(tr("Omitir paso", "Skip step")) }
                }
            }
        }
        Column(
            column.weight(1f).fadeBottom(MaterialTheme.colorScheme.background).verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 28.dp),
        ) {
            when (step) {
                STEP_DETECTION -> DetectionStep()
                STEP_APPS -> AppsStep(prefs)
                STEP_ALERTS -> AlertsStep(prefs)
                STEP_MONTH -> MonthStep(prefs)
                STEP_PRIVACY -> PrivacyStep(prefs)
                else -> DoneStep(prefs)
            }
        }
        Row(
            column.padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (step != STEP_DONE) {
                TonalButton(onClick = onBack, modifier = Modifier.heightIn(min = 58.dp)) { Text(tr("Atrás", "Back"), style = MaterialTheme.typography.titleMedium) }
            }
            AppButton(onClick = onNext, modifier = Modifier.weight(1f).heightIn(min = 58.dp)) {
                Text(if (step == STEP_DONE) tr("Entrar en MiDinero", "Open MiDinero") else tr("Siguiente", "Next"))
            }
        }
        if (step == STEP_DONE && onTryDemo != null) {
            QuietButton(onClick = onTryDemo, modifier = Modifier.padding(bottom = 8.dp)) { Text(tr("Probar con datos de ejemplo", "Try with sample data"), textAlign = TextAlign.Center) }
        }
    }
}

/** Los pasos como piezas de una misma fila, que se van rellenando. El texto «Paso 2 de 5» ya lo dice en voz alta. */
@Composable
private fun StepProgress(step: Int) {
    Row(
        Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(6.dp)).clearAndSetSemantics { },
        horizontalArrangement = Arrangement.spacedBy(Grout),
    ) {
        repeat(SETUP_STEPS) { i ->
            val color by animateColorAsState(if (i < step) MaterialTheme.app.action else MaterialTheme.colorScheme.surfaceContainerHigh, label = "step")
            Box(Modifier.weight(1f).fillMaxHeight().background(color, RoundedCornerShape(2.dp)))
        }
    }
}
