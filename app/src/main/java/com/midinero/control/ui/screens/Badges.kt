package com.midinero.control.ui.screens

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.midinero.control.data.Category
import com.midinero.control.data.CustomMerchant
import com.midinero.control.data.CustomMerchantsState
import com.midinero.control.domain.CustomMerchants
import com.midinero.control.domain.KnownMerchant
import com.midinero.control.domain.MerchantCatalog
import com.midinero.control.domain.PaymentApp
import com.midinero.control.ui.theme.AppIcons
import com.midinero.control.ui.theme.Gabarito
import com.midinero.control.ui.theme.LocalDarkTheme
import com.midinero.control.ui.theme.Tone
import com.midinero.control.ui.theme.parseHexColor
import com.midinero.control.ui.theme.toneOf

// Distintivos: lo que acompaña a cada movimiento en las listas (la categoría, el comercio, un emoji).

/** Esquinas de un distintivo: las mismas en categorías, logos, fotos e iconos de sección. */
fun badgeShape(size: Int) = RoundedCornerShape((size * 0.32f).dp)

/** Icono de categoría: su emoji sobre una tesela de su color; sin categoría, una neutra con un interrogante. */
@Composable
fun CategoryBadge(category: Category?, size: Int = 44) {
    val color = if (category != null) toneOf(category).container else MaterialTheme.colorScheme.surfaceContainerHigh
    // Decorativo: el nombre de la categoría siempre aparece al lado, así que el lector de pantalla lo omite.
    Box(
        modifier = Modifier.size(size.dp).background(color, badgeShape(size)).clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        Text(category?.emoji ?: "❔", fontSize = (size * 0.46f).sp)
    }
}

/** Emoji sobre una tesela pequeña: el distintivo de un método de pago, un perfil, una meta, un viaje… */
@Composable
fun EmojiBadge(emoji: String, size: Int = 44, color: Color? = null) {
    Box(
        modifier = Modifier
            .size(size.dp)
            .background(if (color != null) toneOf(color).container else MaterialTheme.controlSurface, badgeShape(size))
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) { Text(emoji, fontSize = (size * 0.46f).sp) }
}

/**
 * Distintivo de un comercio: el tuyo con su foto si lo añadiste, el logo o las siglas de uno conocido y,
 * si no, el de su categoría.
 */
@Composable
fun MerchantBadge(merchant: String, category: Category?, size: Int = 44) {
    val customs by CustomMerchantsState.list.collectAsState()
    val custom = remember(merchant, customs) { CustomMerchants.find(customs, merchant) }
    val known = remember(merchant) { MerchantCatalog.find(merchant) }
    when {
        custom != null && (custom.photo != null || known == null) -> CustomMerchantBadge(custom, category, size)
        known != null -> MerchantLogo(known, size)
        else -> CategoryBadge(category, size)
    }
}

/** Foto de un comercio tuyo; sin foto, sus siglas sobre el color de su categoría. */
@Composable
fun CustomMerchantBadge(merchant: CustomMerchant, category: Category?, size: Int = 44) {
    val shape = badgeShape(size)
    val image = remember(merchant.photo) {
        merchant.photo?.let { bytes -> runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }.getOrNull() }
    }
    if (image != null) {
        Image(
            bitmap = image,
            contentDescription = null,
            modifier = Modifier.size(size.dp).clip(shape).clearAndSetSemantics { },
            contentScale = ContentScale.Crop,
            filterQuality = FilterQuality.High,
        )
        return
    }
    val tone = if (category != null) toneOf(category) else toneOf(MaterialTheme.colorScheme.primary)
    val mark = remember(merchant.name) { CustomMerchants.initials(merchant.name) }
    InitialsBadge(mark, tone, size)
}

/** Siglas sobre una tesela: un comercio tuyo sin foto o una persona. */
@Composable
private fun InitialsBadge(mark: String, tone: Tone, size: Int) {
    Box(
        modifier = Modifier.size(size.dp).background(tone.container, badgeShape(size)).clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        Text(mark, color = tone.content, fontFamily = Gabarito, fontWeight = FontWeight.Black, fontSize = (size * if (mark.length == 1) 0.46f else 0.38f).sp, maxLines = 1)
    }
}

/** Distintivo de una persona: sus iniciales, siempre del mismo color. */
@Composable
fun PersonBadge(name: String, size: Int = 44) =
    InitialsBadge(CustomMerchants.initials(name), toneOf(itemColor(name.trim().lowercase().hashCode().toLong())), size)

/** Un logo sobre blanco, con las esquinas de los demás distintivos y un borde fino. */
@Composable
private fun LogoImage(logo: MerchantLogoImage, size: Int) {
    val shape = badgeShape(size)
    Box(
        modifier = Modifier
            .size(size.dp)
            .clip(shape)
            .background(Color.White)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f), shape)
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        Image(
            bitmap = logo.image,
            contentDescription = null,
            modifier = if (logo.fullBleed) Modifier.fillMaxSize() else Modifier.fillMaxSize().padding((size * 0.14).dp),
            contentScale = ContentScale.Fit,
            filterQuality = FilterQuality.High,
        )
    }
}

/** El icono de una app de pago; si no lo tiene (los servicios de Google), el del pago sin contacto. */
@Composable
fun PaymentAppLogo(app: PaymentApp, size: Int = 44) {
    val context = LocalContext.current
    val logo = remember(app.packageName) { MerchantLogos.app(context, app.packageName) }
    if (logo != null) LogoImage(logo, size) else IconBadge(AppIcons.Contactless, SectionColors.rules, size.dp)
}

/** Logo de una marca conocida o, si no lo hay, sus siglas en sus colores. */
@Composable
fun MerchantLogo(known: KnownMerchant, size: Int = 44) {
    val context = LocalContext.current
    val logo = remember(known.name) { MerchantLogos.get(context, known.name) }
    if (logo != null) {
        LogoImage(logo, size)
        return
    }
    val background = parseHexColor(known.color)
    // Las marcas negras se pierden sobre el fondo oscuro: se les pone un borde fino.
    val outlined = LocalDarkTheme.current && background.luminance() < 0.08f
    val shape = badgeShape(size)
    Box(
        modifier = Modifier
            .size(size.dp)
            .background(background, shape)
            .then(if (outlined) Modifier.border(1.dp, MaterialTheme.colorScheme.outline, shape) else Modifier)
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        val scale = when (known.mark.length) { 1 -> 0.46; 2 -> 0.36; else -> 0.27 }
        Text(
            known.mark,
            color = parseHexColor(known.onColor, Color.White),
            fontFamily = Gabarito,
            fontWeight = FontWeight.Black,
            fontSize = (size * scale).sp,
            letterSpacing = (-0.5).sp,
            maxLines = 1,
        )
    }
}
