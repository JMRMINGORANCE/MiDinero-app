package com.midinero.control.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withClip
import androidx.core.graphics.withTranslation
import com.midinero.control.domain.Lang
import com.midinero.control.domain.Treemap
import com.midinero.control.domain.formatCents
import com.midinero.control.domain.roundMoney
import com.midinero.control.domain.tr
import com.midinero.control.ui.theme.Cobalt
import com.midinero.control.ui.theme.LightAppColors
import com.midinero.control.ui.theme.LightColors
import com.midinero.control.ui.theme.Motif
import com.midinero.control.ui.theme.NoCategory
import com.midinero.control.ui.theme.TypeCanvas
import com.midinero.control.ui.theme.drawBrandMark
import com.midinero.control.ui.theme.motifFor
import com.midinero.control.ui.theme.motifPath
import com.midinero.control.ui.theme.toneOf
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs

/** Una categoría en las imágenes para compartir. */
data class ReportCategory(val name: String, val emoji: String?, val color: Color, val cents: Long)

/** Lo que sale en la imagen del resumen del mes. */
data class MonthReportImage(
    val monthLabel: String,
    val totalCents: Long,
    val previousTotalCents: Long,
    val previousMonthName: String,
    val incomeCents: Long,
    val dailyAverageCents: Long,
    /** Gasto acumulado de cada día del mes (hasta hoy en el mes en curso) y los días que tiene el mes. */
    val cumulative: List<Long>,
    val days: Int,
    /** Todas las categorías: las que no caben en el mosaico se juntan en una tesela. */
    val categories: List<ReportCategory>,
)

/** Lo que sale en la imagen del resumen del año. */
data class YearReportImage(
    val year: Int,
    val totalCents: Long,
    val previousCents: Long,
    /** Año en curso: la comparación es con el año pasado a estas alturas. */
    val partial: Boolean,
    val incomeCents: Long,
    val monthlyAverageCents: Long,
    /** Gasto de enero a diciembre. */
    val byMonth: List<Long>,
    val maxMonthName: String,
    val topMerchant: Pair<String, Long>?,
    val categories: List<ReportCategory>,
)

/** Dibuja el resumen del mes o del año como una imagen para compartir: el mosaico de la app, en un cartel. */
object ReportImage {
    private const val W = 1080
    private const val H = 1350

    fun render(context: Context, r: MonthReportImage): Bitmap = poster(context, r.monthLabel) {
        val trend = trend(r.totalCents, r.previousTotalCents, r.previousMonthName)
        hero(tr("Gastado", "Spent"), r.totalCents, trend, height = 420f) { area ->
            canvas.drawLine(area.left, area.bottom, area.right, area.bottom, paint(0x4DFFFFFF).apply { strokeWidth = 3f })
            drawCurve(canvas, area, r.cumulative, r.days, WHITE, strokeWidth = 9f, ring = Cobalt.toArgb())
        }
        figures(
            tr("Ingresos", "Income") to if (r.incomeCents > 0) "+" + formatCents(r.incomeCents) else "—",
            saved(r.incomeCents, r.totalCents),
            tr("Media al día", "Daily average") to formatCents(r.dailyAverageCents),
        )
        mosaic(r.categories)
        footer(tr("Hecho con MiDinero · tus datos, solo en tu móvil", "Made with MiDinero · your data stays on your phone"))
    }

    fun renderYear(context: Context, r: YearReportImage): Bitmap = poster(context, tr("Mi año ${r.year}", "My ${r.year}")) {
        val before = "${r.year - 1}" + if (r.partial) tr(" a estas alturas", " so far") else ""
        hero(tr("Gastado", "Spent"), r.totalCents, trend(r.totalCents, r.previousCents, before), height = 500f) { area -> months(area, r.byMonth) }
        figures(
            tr("Media al mes", "Monthly average") to formatCents(r.monthlyAverageCents),
            tr("Mes más caro", "Priciest month") to r.maxMonthName.replaceFirstChar { it.uppercase() }.ifBlank { "—" },
            saved(r.incomeCents, r.totalCents),
        )
        mosaic(r.categories)
        footer(
            r.topMerchant?.let { (name, cents) -> tr("Donde más: $name, ${formatCents(cents)} · Hecho con MiDinero", "Top merchant: $name, ${formatCents(cents)} · Made with MiDinero") }
                ?: tr("Hecho con MiDinero · tus datos, solo en tu móvil", "Made with MiDinero · your data stays on your phone"),
        )
    }

    private fun saved(incomeCents: Long, totalCents: Long): Pair<String, String> {
        val balance = incomeCents - totalCents
        val label = if (incomeCents > 0 && balance < 0) tr("Déficit", "Deficit") else tr("Ahorro", "Saved")
        return label to if (incomeCents > 0) formatCents(balance) else "—"
    }

    /** «▲ 12 % vs noviembre» y si es a más, o null si no hay con qué comparar. */
    private fun trend(total: Long, previous: Long, name: String): Pair<String, Boolean>? {
        if (previous <= 0) return null
        val pct = abs(total - previous) * 100 / previous
        val up = total > previous
        return (if (up) "▲ " else "▼ ") + tr("$pct % vs $name", "$pct% vs $name") to up
    }

    private fun poster(context: Context, title: String, content: Poster.() -> Unit): Bitmap {
        val bitmap = createBitmap(W, H)
        Poster(Canvas(bitmap), TypeCanvas(context)).apply {
            canvas.drawColor(LightColors.background.toArgb())
            header(title)
            content()
        }
        return bitmap
    }

    private const val WHITE = 0xFFFFFFFF.toInt()
    private val INK = LightColors.onSurface.toArgb()
    private val QUIET = LightColors.onSurfaceVariant.toArgb()
    private val ON_COBALT = Color(0xFFD5DEFF).toArgb()

    private fun paint(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }

    /** El cartel, de arriba abajo: cada parte ocupa el ancho entero y deja la junta antes de la siguiente. */
    private class Poster(val canvas: Canvas, private val type: TypeCanvas) {
        private val left = 44f
        private val right = W - 44f
        private val end = H - 88f
        private val grout = 9f
        private var top = 164f

        fun header(title: String) {
            val mark = 84f
            type.text(canvas, title, left + 4f, 118f, 70f, INK, type.display, maxWidth = right - left - mark - 40f)
            CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(canvas), Size(W.toFloat(), H.toFloat())) {
                drawBrandMark(Offset(right - mark, 48f), mark)
            }
        }

        /** Tesela de cobalto con la cifra protagonista y, debajo, su gráfico. */
        fun hero(label: String, cents: Long, trend: Pair<String, Boolean>?, height: Float, chart: Poster.(RectF) -> Unit) {
            val tile = RectF(left, top, right, top + height)
            tile(tile, Cobalt.toArgb(), isTop = true)
            motif(tile, Motif.FLOWER, 0x21FFFFFF, 250f)
            val pad = 46f
            type.text(canvas, label, tile.left + pad, tile.top + 80f, 40f, ON_COBALT, type.body)
            if (trend != null) {
                val (text, up) = trend
                val size = 35f
                val width = type.measure(text, size, type.title)
                val pill = RectF(tile.right - pad + 10f - width - 56f, tile.top + 34f, tile.right - pad + 10f, tile.top + 100f)
                canvas.drawRoundRect(pill, 30f, 30f, paint(WHITE))
                type.text(canvas, text, pill.left + 28f, pill.top + 45f, size, (if (up) LightAppColors.over else LightAppColors.ok).toArgb(), type.title)
            }
            type.money(canvas, formatCents(cents), tile.left + pad - 6f, tile.top + 222f, 160f, WHITE, maxWidth = tile.width() - 2 * pad)
            chart(RectF(tile.left + pad, tile.top + 262f, tile.right - pad, tile.bottom - 36f))
            top = tile.bottom + grout
        }

        /** Tres cifras en una fila. */
        fun figures(vararg items: Pair<String, String>) {
            val width = (right - left - grout * (items.size - 1)) / items.size
            items.forEachIndexed { i, (label, value) ->
                val x = left + i * (width + grout)
                tile(RectF(x, top, x + width, top + 134f), LightColors.surfaceContainerLowest.toArgb())
                type.text(canvas, label, x + 30f, top + 52f, 31f, QUIET, type.body, maxWidth = width - 50f)
                type.text(canvas, value, x + 30f, top + 102f, 44f, INK, type.title, maxWidth = width - 50f)
            }
            top += 134f + grout
        }

        /** En qué se ha ido: cada categoría, con un área proporcional a lo gastado. */
        fun mosaic(categories: List<ReportCategory>) {
            val spent = categories.filter { it.cents > 0 }
            val area = RectF(left, top, right, end)
            if (spent.isEmpty()) {
                tile(area, LightColors.surfaceContainerLowest.toArgb(), isBottom = true)
                type.text(canvas, tr("Sin gastos", "No spending"), left + 40f, area.centerY() + 14f, 42f, QUIET, type.title)
                return
            }
            val pieces = Treemap.mosaic(spent.map { it.cents }, area.width() + grout, area.height() + grout, minSide = 150f, maxPieces = 8)
            pieces.forEach { piece ->
                val r = piece.rect
                val tile = RectF(area.left + r.x, area.top + r.y, area.left + r.right - grout, area.top + r.bottom - grout)
                val atBottom = tile.bottom > area.bottom - 1f
                tile(tile, piece.index?.let { spent[it] }, piece.value, spent.size - pieces.count { it.index != null }, bottomLeft = atBottom && tile.left < area.left + 1f, bottomRight = atBottom && tile.right > area.right - 1f)
            }
        }

        private fun tile(area: RectF, category: ReportCategory?, cents: Long, restCount: Int, bottomLeft: Boolean, bottomRight: Boolean) {
            val tone = toneOf(category?.color ?: NoCategory, dark = false)
            val ink = tone.content.toArgb()
            val emoji = category?.emoji
            val name = category?.name ?: tr("y $restCount más", "and $restCount more")
            tile(area, tone.container.toArgb(), bottomLeft = bottomLeft, bottomRight = bottomRight)
            motif(area, if (emoji == null) Motif.RING else motifFor(emoji), tone.motif.toArgb(), minOf(area.width(), area.height()) * 0.74f)
            val w = area.width()
            val h = area.height()
            when {
                w >= 360 && h >= 330 -> {
                    emoji?.let { type.text(canvas, it, area.left + 38f, area.top + 104f, 76f, ink, type.body) }
                    type.text(canvas, name, area.left + 40f, area.bottom - 104f, 42f, ink, type.body, maxWidth = w - 76f)
                    type.money(canvas, formatCents(cents), area.left + 37f, area.bottom - 40f, 74f, ink, maxWidth = w - 76f)
                }
                w >= 220 && h >= 200 -> {
                    emoji?.let { type.text(canvas, it, area.left + 28f, area.top + 74f, 54f, ink, type.body) }
                    type.text(canvas, name, area.left + 30f, area.bottom - 76f, 34f, ink, type.body, maxWidth = w - 56f)
                    type.text(canvas, formatCents(cents), area.left + 29f, area.bottom - 30f, 48f, ink, type.title, maxWidth = w - 56f)
                }
                w >= 330 -> {
                    val y = area.centerY()
                    emoji?.let { type.text(canvas, it, area.left + 28f, y + 20f, 54f, ink, type.body) }
                    val x = area.left + if (emoji == null) 30f else 112f
                    type.text(canvas, name, x, y - 8f, 34f, ink, type.body, maxWidth = area.right - x - 24f)
                    type.text(canvas, formatCents(cents), x, y + 40f, 46f, ink, type.title, maxWidth = area.right - x - 24f)
                }
                else -> {
                    val head = emoji ?: "+$restCount"
                    type.text(canvas, head, area.centerX() - type.measure(head, 46f, type.title) / 2, area.centerY() - 4f, 46f, ink, type.title)
                    val amount = roundMoney(cents)
                    val size = minOf(38f, 38f * (w - 24f) / type.measure(amount, 38f, type.title))
                    type.text(canvas, amount, area.centerX() - type.measure(amount, size, type.title) / 2, area.centerY() + 46f, size, ink, type.title)
                }
            }
        }

        /** Los doce meses en columnas; el más caro, en amarillo. */
        fun months(area: RectF, byMonth: List<Long>) {
            val max = byMonth.maxOrNull()?.coerceAtLeast(1) ?: 1
            val initials = if (Lang.english) "JFMAMJJASOND" else "EFMAMJJASOND"
            val base = area.bottom - 44f
            val gap = 12f
            val width = (area.width() - gap * 11) / 12
            byMonth.forEachIndexed { i, cents ->
                val x = area.left + i * (width + gap)
                val h = ((base - area.top) * cents / max).coerceAtLeast(if (cents > 0) 10f else 4f)
                val bar = RectF(x, base - h, x + width, base)
                canvas.drawRoundRect(bar, minOf(16f, h / 2), minOf(16f, h / 2), paint(if (cents == max) 0xFFFFC94A.toInt() else if (cents > 0) WHITE else 0x66FFFFFF))
                val letter = initials[i].toString()
                type.text(canvas, letter, x + width / 2 - type.measure(letter, 31f, type.body) / 2, area.bottom, 31f, ON_COBALT, type.body)
            }
        }

        fun footer(text: String) = type.text(canvas, text, left + 4f, H - 34f, 29f, QUIET, type.body, maxWidth = right - left)

        private fun tile(area: RectF, color: Int, isTop: Boolean = false, isBottom: Boolean = false, bottomLeft: Boolean = isBottom, bottomRight: Boolean = isBottom) {
            fun r(outer: Boolean) = if (outer) 66f else 21f
            val corners = floatArrayOf(r(isTop), r(isTop), r(isTop), r(isTop), r(bottomRight), r(bottomRight), r(bottomLeft), r(bottomLeft))
            shape = Path().apply { addRoundRect(area, corners, Path.Direction.CW) }
            canvas.drawPath(shape, paint(color))
        }

        /** La forma de la última tesela pintada, para que su dibujo no se salga. */
        private var shape = Path()

        /** Dibujo de la última tesela, pegado a su esquina superior derecha. */
        private fun motif(area: RectF, motif: Motif, color: Int, side: Float) = canvas.withClip(shape) {
            withTranslation(area.right - side, area.top) {
                withClip(0f, 0f, side, side) { drawPath(motifPath(motif, side).asAndroidPath(), paint(color)) }
            }
        }
    }

    /**
     * Curva de gasto acumulado (también la usa el widget): [days] son los del mes, así que en el mes en curso se queda
     * donde va hoy. El punto final lleva un cerco [ring]; sin él, el cerco queda transparente.
     */
    fun drawCurve(c: Canvas, area: RectF, cumulative: List<Long>, days: Int, color: Int, strokeWidth: Float, ring: Int? = null) {
        if (cumulative.isEmpty()) return
        val dot = strokeWidth * 1.7f
        val max = cumulative.max().coerceAtLeast(1)
        val steps = (maxOf(days, cumulative.size) - 1).coerceAtLeast(1)
        fun x(i: Int) = area.left + (area.width() - dot) * i / steps
        fun y(v: Long) = area.bottom - strokeWidth / 2 - (area.height() - dot * 2) * v / max
        val last = cumulative.lastIndex
        val line = Path().apply {
            moveTo(x(0), y(cumulative[0]))
            for (i in 1..last) lineTo(x(i), y(cumulative[i]))
        }
        val fill = Path(line).apply {
            lineTo(x(last), area.bottom)
            lineTo(area.left, area.bottom)
            close()
        }
        c.drawPath(fill, paint((color and 0x00FFFFFF) or 0x29000000))
        c.drawPath(
            line,
            paint(color).apply {
                style = Paint.Style.STROKE
                this.strokeWidth = strokeWidth
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            },
        )
        val cut = paint(ring ?: 0).apply { if (ring == null) xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }
        c.drawCircle(x(last), y(cumulative[last]), dot + strokeWidth * 0.6f, cut)
        c.drawCircle(x(last), y(cumulative[last]), dot, paint(color))
    }

    /** Guarda la imagen y abre el menú de compartir del móvil. */
    fun share(context: Context, bitmap: Bitmap) {
        val dir = File(context.cacheDir, "reports").apply { mkdirs() }
        val file = File(dir, "resumen.png")
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND)
            .setType("image/png")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(send, tr("Compartir resumen", "Share summary")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
