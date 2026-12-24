package com.midinero.control.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import androidx.annotation.FontRes
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.createBitmap
import com.midinero.control.R
import com.midinero.control.domain.moneyParts

/** Las letras de la app sobre un Canvas de Android, para lo que no pinta Compose: las imágenes y los widgets. */
class TypeCanvas(context: Context) {
    val display = font(context, R.font.gabarito_extrabold)
    val title = font(context, R.font.gabarito_bold)
    val body = font(context, R.font.figtree_semibold)

    private fun font(context: Context, @FontRes id: Int): Typeface =
        runCatching { ResourcesCompat.getFont(context, id) }.getOrNull() ?: Typeface.DEFAULT_BOLD

    private fun paint(face: Typeface, size: Float, color: Int = 0) = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = face
        textSize = size
        this.color = color
        if (face === display) letterSpacing = -0.02f
    }

    fun measure(text: String, size: Float, face: Typeface): Float = paint(face, size).measureText(text)

    /** Escribe [text]; si no cabe en [maxWidth], encoge hasta el 70 % y, si ni así, se corta con puntos suspensivos. */
    fun text(c: Canvas, text: String, x: Float, baseline: Float, size: Float, color: Int, face: Typeface, maxWidth: Float = Float.MAX_VALUE) {
        val p = paint(face, size, color)
        val width = p.measureText(text)
        if (width > maxWidth) p.textSize = maxOf(size * maxWidth / width, size * 0.7f)
        val fitted = if (p.measureText(text) > maxWidth + 1f) TextUtils.ellipsize(text, p, maxWidth, TextUtils.TruncateAt.END).toString() else text
        c.drawText(fitted, x, baseline, p)
    }

    /** Escribe una cifra con los decimales y la moneda al 58 %, como en Inicio; encoge hasta caber en [maxWidth]. */
    fun money(c: Canvas, text: String, x: Float, baseline: Float, size: Float, color: Int, maxWidth: Float = Float.MAX_VALUE) {
        val fitted = size * minOf(1f, maxWidth / moneyWidth(text, size))
        var at = x
        for ((run, scale) in runs(text)) {
            val p = paint(display, fitted * scale, color)
            c.drawText(run, at, baseline, p)
            at += p.measureText(run)
        }
    }

    /** La cifra en una imagen a su medida, en blanco para teñirla. */
    fun moneyBitmap(text: String, size: Float): Bitmap {
        // El alto, el de una cifra con su coma: así no baila al cambiar los dígitos
        val bounds = Rect().also { paint(display, size).getTextBounds("0,€", 0, 3, it) }
        val margin = 2f
        val bitmap = createBitmap((moneyWidth(text, size) + margin * 2).toInt().coerceAtLeast(1), (bounds.height() + margin * 2).toInt().coerceAtLeast(1))
        money(Canvas(bitmap), text, margin, margin - bounds.top, size, android.graphics.Color.WHITE)
        return bitmap
    }

    private fun moneyWidth(text: String, size: Float): Float = runs(text).sumOf { (run, scale) -> measure(run, size * scale, display).toDouble() }.toFloat()

    private fun runs(text: String): List<Pair<String, Float>> =
        moneyParts(text).let { listOf(it.before to SMALL, it.whole to 1f, it.decimals + it.after to SMALL) }.filter { it.first.isNotEmpty() }

    private companion object {
        const val SMALL = 0.58f
    }
}
