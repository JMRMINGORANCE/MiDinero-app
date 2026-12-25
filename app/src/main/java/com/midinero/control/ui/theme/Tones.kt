package com.midinero.control.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import com.midinero.control.data.Category

/** Tonos de [color] para el tema actual. */
@Composable
@ReadOnlyComposable
fun toneOf(color: Color): Tone = toneOf(color, LocalDarkTheme.current)

/** Tonos de una categoría; sin categoría, los neutros de «por clasificar». */
@Composable
@ReadOnlyComposable
fun toneOf(category: Category?): Tone = toneOf(category?.let { parseHexColor(it.colorHex) } ?: NoCategory)

/** Dibujo de azulejo de una categoría. */
fun motifFor(category: Category?): Motif = if (category == null) Motif.RING else motifFor(category.emoji)
