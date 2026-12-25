package com.midinero.control.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.midinero.control.domain.tr
import com.midinero.control.ui.theme.AppIcons

/** Pantalla que tapa la app hasta que el usuario se identifica. Pide la huella nada más aparecer. */
@Composable
fun LockScreen(onUnlock: () -> Unit) {
    LaunchedEffect(Unit) { onUnlock() }
    val canvas = MaterialTheme.colorScheme.background
    // Tapa la app por completo y se queda con los toques: lo de debajo sigue vivo pero no se ve ni se pulsa
    Surface(
        Modifier.fillMaxSize().pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } },
        color = canvas,
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val columns = if (maxWidth >= 600.dp) 10 else 6
            val wall = maxHeight * 0.45f
            val rows = (wall / (maxWidth / columns)).toInt() + 1
            // Empieza bajo la barra de estado: encima del mosaico no se leería la hora
            Box(Modifier.statusBarsPadding()) {
                BrandMural(rows = rows, columns = columns, Modifier.fillMaxWidth().height(wall), seed = 3, radius = 10.dp)
                Box(Modifier.fillMaxWidth().height(wall).background(Brush.verticalGradient(0.35f to canvas.copy(alpha = 0f), 1f to canvas)))
            }
            Column(
                Modifier.align(Alignment.BottomCenter).safeDrawingPadding().widthIn(max = 480.dp).fillMaxWidth().heightIn(min = maxHeight * 0.62f).padding(horizontal = 28.dp, vertical = 24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.background(canvas, RoundedCornerShape(34.dp)).padding(7.dp)) { BrandMark(size = 92.dp) }
                Text(
                    tr("MiDinero está bloqueado", "MiDinero is locked"),
                    style = MaterialTheme.typography.headlineSmall,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 22.dp).asHeading(),
                )
                Text(
                    tr("Identifícate para ver tus gastos.", "Verify it's you to see your expenses."),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 6.dp, bottom = 28.dp),
                )
                AppButton(onClick = onUnlock, modifier = Modifier.fillMaxWidth().heightIn(min = 58.dp)) {
                    Icon(AppIcons.Fingerprint, contentDescription = null, modifier = Modifier.size(24.dp))
                    Text(tr("Desbloquear", "Unlock"), modifier = Modifier.padding(start = 10.dp))
                }
            }
        }
    }
}
