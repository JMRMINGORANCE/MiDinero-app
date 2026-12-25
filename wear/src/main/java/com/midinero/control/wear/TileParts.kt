package com.midinero.control.wear

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.annotation.OptIn
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.concurrent.futures.CallbackToFutureAdapter
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DeviceParametersBuilders.DeviceParameters
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.DimensionBuilders.sp
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.LayoutElementBuilders.LayoutElement
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.protolayout.expression.ProtoLayoutExperimental
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import com.google.common.util.concurrent.ListenableFuture
import com.midinero.control.link.WatchState

/**
 * Una tarjeta del reloj. Se vuelve a pintar cada vez que llega un resumen del móvil; [layout] la dibuja con las piezas
 * de [TileKit] y sus dibujos son los de [TileKit.IMAGES].
 */
abstract class MiDineroTile : TileService() {

    protected abstract fun layout(state: WatchState, kit: TileKit): LayoutElement

    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> {
        val tile = TileBuilders.Tile.Builder()
            .setResourcesVersion(RESOURCES)
            .setFreshnessIntervalMillis(60 * 60_000L)
            .setTileTimeline(TimelineBuilders.Timeline.fromLayoutElement(draw(this, WatchStore.current(this), requestParams.deviceConfiguration)))
            .build()
        return CallbackToFutureAdapter.getFuture { it.set(tile); "tile" }
    }

    fun draw(context: Context, state: WatchState, device: DeviceParameters): LayoutElement {
        val kit = TileKit(context.packageName, device)
        return if (state.isEmpty) kit.empty() else layout(state, kit)
    }

    override fun onTileResourcesRequest(requestParams: RequestBuilders.ResourcesRequest): ListenableFuture<ResourceBuilders.Resources> =
        CallbackToFutureAdapter.getFuture { it.set(resources()); "resources" }

    companion object {
        /** Cambia cuando cambian los dibujos de [TileKit.IMAGES]. */
        private const val RESOURCES = "2"

        fun resources(): ResourceBuilders.Resources = ResourceBuilders.Resources.Builder().setVersion(RESOURCES)
            .apply {
                TileKit.IMAGES.forEach { image ->
                    addIdToImageMapping(
                        image.toString(),
                        ResourceBuilders.ImageResource.Builder()
                            .setAndroidResourceByResId(ResourceBuilders.AndroidImageResourceByResId.Builder().setResourceId(image).build())
                            .build(),
                    )
                }
            }
            .build()
    }
}

/**
 * Piezas de las tarjetas. Son bandas que llenan la pantalla de lado a lado, separadas por la junta: el borde redondo del
 * reloj las corta, igual que en la esfera de la app. Las medidas son para 225 dp y se ajustan a cada reloj.
 */
class TileKit(private val packageName: String, device: DeviceParameters) {
    private val width = device.screenWidthDp.toFloat()
    private val k = (width / 225f).coerceIn(0.85f, 1.25f)

    /** Al tocar, se abre la app; con [extra], en esa pantalla. */
    fun open(extra: String? = null): ModifiersBuilders.Clickable {
        val activity = ActionBuilders.AndroidActivity.Builder().setPackageName(packageName).setClassName(MainActivity::class.java.name)
        if (extra != null) activity.addKeyToExtraMapping(MainActivity.EXTRA_OPEN, ActionBuilders.AndroidStringExtra.Builder().setValue(extra).build())
        return ModifiersBuilders.Clickable.Builder()
            .setId(extra ?: "open")
            .setOnClick(ActionBuilders.LaunchAction.Builder().setAndroidActivity(activity.build()).build())
            .build()
    }

    @OptIn(ProtoLayoutExperimental::class)
    fun text(value: String, size: Float, color: Color, bold: Boolean = false, lines: Int = 1): LayoutElement = LayoutElementBuilders.Text.Builder()
        .setText(value)
        .setMaxLines(lines)
        .setFontStyle(
            LayoutElementBuilders.FontStyle.Builder()
                .setSize(sp(size * k))
                .setColor(argb(color.toArgb()))
                .setWeight(if (bold) LayoutElementBuilders.FONT_WEIGHT_BOLD else LayoutElementBuilders.FONT_WEIGHT_MEDIUM)
                .build(),
        )
        .build()

    fun image(@DrawableRes image: Int, size: Float, tint: Color? = null): LayoutElement = LayoutElementBuilders.Image.Builder()
        .setResourceId(image.toString()).setWidth(dp(size * k)).setHeight(dp(size * k))
        .apply { if (tint != null) setColorFilter(LayoutElementBuilders.ColorFilter.Builder().setTint(argb(tint.toArgb())).build()) }
        .build()

    fun space(size: Float): LayoutElement = LayoutElementBuilders.Spacer.Builder().setWidth(dp(size * k)).setHeight(dp(size * k)).build()

    fun column(vararg parts: LayoutElement?): LayoutElement = LayoutElementBuilders.Column.Builder()
        .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
        .apply { parts.filterNotNull().forEach { addContent(it) } }
        .build()

    /**
     * Una banda de [height] dp (null, lo que quede) y color [color]. Con [ratio] entre 0 y 1 se llena de [fill] desde la
     * izquierda. [top] y [bottom] apartan el contenido de lo que corta el borde.
     */
    fun band(
        height: Float?, color: Color, content: LayoutElement, description: String, click: ModifiersBuilders.Clickable = open(),
        ratio: Float = -1f, fill: Color = color, top: Float = 0f, bottom: Float = 0f, behind: LayoutElement? = null,
    ): LayoutElement {
        val box = LayoutElementBuilders.Box.Builder()
            .setWidth(expand())
            .setHeight(if (height == null) expand() else dp(height * k))
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_START)
            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_TOP)
            .setModifiers(
                ModifiersBuilders.Modifiers.Builder()
                    .setBackground(background(color))
                    .setClickable(click)
                    .setSemantics(ModifiersBuilders.Semantics.Builder().setContentDescription(description).build())
                    .build(),
            )
        if (ratio > 0f) box.addContent(
            LayoutElementBuilders.Box.Builder().setWidth(dp((width * ratio.coerceAtMost(1f)).coerceAtLeast(8f))).setHeight(expand())
                .setModifiers(ModifiersBuilders.Modifiers.Builder().setBackground(background(fill)).build()).build(),
        )
        if (behind != null) box.addContent(place(behind, LayoutElementBuilders.HORIZONTAL_ALIGN_END, LayoutElementBuilders.VERTICAL_ALIGN_TOP))
        return box.addContent(place(content, LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER, LayoutElementBuilders.VERTICAL_ALIGN_CENTER, top, bottom)).build()
    }

    /** Las bandas, una debajo de otra, con la junta entre ellas. */
    fun stack(vararg bands: LayoutElement): LayoutElement = LayoutElementBuilders.Column.Builder()
        .setWidth(expand()).setHeight(expand())
        .apply {
            bands.forEachIndexed { i, band ->
                if (i > 0) addContent(LayoutElementBuilders.Spacer.Builder().setHeight(dp(3f)).build())
                addContent(band)
            }
        }
        .build()

    /** Aún no hay datos del móvil. */
    fun empty(): LayoutElement = band(
        null, W.Black,
        column(
            image(R.drawable.ic_coin, 54f), space(8f), text("MiDinero", 18f, W.Text, bold = true), space(2f),
            text(tr("Abre la app en el móvil", "Open the phone app"), 13f, W.Soft),
        ),
        "MiDinero. " + tr("Abre la app en el móvil", "Open the phone app"),
    )

    private fun place(content: LayoutElement, horizontal: Int, vertical: Int, top: Float = 0f, bottom: Float = 0f): LayoutElement =
        LayoutElementBuilders.Box.Builder().setWidth(expand()).setHeight(expand())
            .setHorizontalAlignment(horizontal).setVerticalAlignment(vertical)
            .setModifiers(
                ModifiersBuilders.Modifiers.Builder()
                    .setPadding(ModifiersBuilders.Padding.Builder().setTop(dp(top * k)).setBottom(dp(bottom * k)).build())
                    .build(),
            )
            .addContent(content)
            .build()

    private fun background(color: Color) = ModifiersBuilders.Background.Builder().setColor(argb(color.toArgb()))
        .setCorner(ModifiersBuilders.Corner.Builder().setRadius(dp(TileInner.value)).build())
        .build()

    companion object {
        val IMAGES = listOf(R.drawable.ic_add, R.drawable.ic_waves, R.drawable.ic_coin)
    }
}
