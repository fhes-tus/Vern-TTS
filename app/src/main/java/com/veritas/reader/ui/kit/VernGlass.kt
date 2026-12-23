package com.veritas.reader.ui.kit

import com.veritas.reader.ui.VeritasMotion
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.core.Animatable
import android.graphics.ComposeShader
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.veritas.reader.isDeviceGlassCapable

/*
 * The Liquid Glass pack. Two kinds of glass, as on iOS:
 *
 *   pane          a card, button or key lying on the page: light passes through the fill, and the
 *                 edge catches it. Cheap enough for every row of a long list.
 *   window glass  a sheet, menu or dialog floating above a page: it blurs and bends what is really
 *                 behind it, taken from the window underneath.
 *
 * Bars that float over scrolling text use the same lens through VeritasBackdropGlass.kt.
 */

/** What a window is showing, kept so that a sheet or menu opened over it has something to look through to. */
private class WindowLayer(val layer: LayerBackdrop) {
    var origin = Offset.Zero

    /** Windows do not share coordinates, so the two are lined up by where they are on the screen. */
    val backdrop = object : Backdrop {
        override val isCoordinatesDependent = true
        override fun DrawScope.drawBackdrop(density: Density, coordinates: LayoutCoordinates?, layerBlock: (GraphicsLayerScope.() -> Unit)?) {
            val here = coordinates?.takeIf { it.isAttached }?.positionOnScreen() ?: return
            translate(origin.x - here.x, origin.y - here.y) { drawLayer(layer.graphicsLayer) }
        }
    }
}

private val windowLayers = mutableStateListOf<WindowLayer>()

/** Wraps everything one window shows. Does nothing outside the Liquid Glass pack. */
@Composable
internal fun VernGlassWindow(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val glass = VernMaterial.glass() && isDeviceGlassCapable()
    val layer = rememberLayerBackdrop { drawContent() }
    val window = remember(layer) { WindowLayer(layer) }
    DisposableEffect(glass, window) {
        if (glass) windowLayers += window
        onDispose { windowLayers -= window }
    }
    Box(
        (if (glass) Modifier.onGloballyPositioned { window.origin = it.positionOnScreen() }.layerBackdrop(layer) else Modifier).then(modifier),
        propagateMinConstraints = true, content = content
    )
}

/**
 * True where the page behind a sheet is not drawn by Compose (the PDF viewer's pages are an Android view), so glass
 * has nothing to blur and would let the page's text show through. Sheets there use the solid pane instead.
 */
internal val LocalGlassBehindUnavailable = androidx.compose.runtime.staticCompositionLocalOf { false }

/** The glass of a sheet, menu or dialog. [tint] is how much of the surface colour keeps its text readable. */
@Composable
internal fun Modifier.windowGlass(shape: Shape, tint: Float = .66f, blurDp: Float = 22f, bentEdge: Boolean = true): Modifier {
    val surface = MaterialTheme.colorScheme.surface
    // It lies over the windows that were open when it opened. One of them may be closing, such as the menu this was
    // chosen from: once that is gone, the window under it shows through instead of nothing.
    val opened = remember { windowLayers.toList() }
    val behind = opened.lastOrNull { it in windowLayers }
    // With nothing recorded behind it (the PDF viewer's sheets lie over a native page view), it cannot blur, so it is
    // frosted solid: a clear pane let the PDF text show through (phone check, 16 December 2026).
    if (behind == null || LocalGlassBehindUnavailable.current) return background(surface.copy(alpha = .96f), shape).glassPane(shape, surface, strength = 2.4f)
    val density = LocalDensity.current
    val corner = (shape as? CornerBasedShape)?.topStart?.toPx(Size(4000f, 4000f), density) ?: 0f
    // Glass arrives by thickening, not by fading in: what is behind it goes from nearly sharp to frosted.
    val still = VeritasMotion.scheme.reduceMotion
    val thickness = remember { Animatable(if (still) 1f else .3f) }
    val thicken = VeritasMotion.effectsSlow<Float>()
    LaunchedEffect(Unit) { thickness.animateTo(1f, thicken) }
    return drawBackdrop(
        backdrop = behind.backdrop, shape = { shape }, highlight = { Highlight(width = 1.dp) }, shadow = { null },
        effects = {
            vibrancy()
            blur(with(density) { blurDp.dp.toPx() } * thickness.value)
            // The bent edge that makes it read as a thick sheet of glass. Needs Android 13.
            // A sheet leaves it out: along its open bottom edge the bend pulls in the page unblurred, so text showed through.
            if (bentEdge && corner > 0f) runCatching { lens(corner * .55f, corner, depthEffect = true) }
        },
        onDrawSurface = { drawRect(surface.copy(alpha = tint)) }
    )
}

/**
 * A pane lying on the page. The plain card colour becomes clear glass; a colour of its own becomes
 * tinted glass. [strength] above 1 makes it more solid, for panes with nothing sampled behind them.
 */
@Composable
internal fun Modifier.glassPane(shape: Shape, fill: Color = VernMaterial.card(), strength: Float = 1f, lift: Dp = 5.dp): Modifier {
    val scheme = MaterialTheme.colorScheme
    val night = scheme.surface.luminance() < .3f
    val clear = scheme.isNeutral(fill) || fill == VernMaterial.card()
    return drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val path = outline.toNativePath()
        val drop = lift.toPx()
        // The pane's shadow, drawn once as an alpha mask (ShadowMasks) instead of blurred again every frame.
        val reach = kotlin.math.ceil(drop * 2.6f * 1.3f + drop).toInt() + 1
        val shadowMask = if (lift > 0.dp) ShadowMasks.get("pane|$shape|${size.width}x${size.height}|$layoutDirection|$drop",
            kotlin.math.ceil(size.width).toInt() + reach * 2, kotlin.math.ceil(size.height).toInt() + reach * 2) { canvas ->
            canvas.translate(reach.toFloat(), reach.toFloat())
            canvas.clipOutPath(path)
            canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.BLACK
                setShadowLayer(drop * 2.6f, 0f, drop * .8f, android.graphics.Color.BLACK)
            })
        } else null
        val shadowTint = androidx.compose.ui.graphics.ColorFilter.tint(Color.Black.copy(alpha = if (night) .34f else .10f))
        val body = when {
            !clear -> Brush.verticalGradient(listOf(lerp(fill, Color.White, .16f), fill, lerp(fill, Color.Black, .06f)))
            night -> Brush.verticalGradient(listOf(Color.White.copy(alpha = (.13f * strength).coerceAtMost(.3f)), Color.White.copy(alpha = (.06f * strength).coerceAtMost(.2f))))
            else -> Brush.verticalGradient(listOf(Color.White.copy(alpha = (.78f * strength).coerceAtMost(.97f)), Color.White.copy(alpha = (.50f * strength).coerceAtMost(.94f))))
        }
        // Light from above: bright on the top left, gone along the sides, caught again at the bottom right.
        val bright = if (night) .42f else if (clear) 1f else .6f
        val rim = Brush.linearGradient(0f to Color.White.copy(alpha = bright), .32f to Color.White.copy(alpha = bright * .12f),
            .68f to Color.White.copy(alpha = bright * .06f), 1f to Color.White.copy(alpha = bright * .55f), start = Offset.Zero, end = Offset(size.width, size.height))
        val edge = Color.Black.copy(alpha = if (night) .30f else .045f)
        val line = 1.2.dp.toPx()
        onDrawBehind {
            // Only around the pane: under clear glass a shadow would look like dirt.
            if (shadowMask != null) drawImage(shadowMask, topLeft = Offset(-reach.toFloat(), -reach.toFloat()), colorFilter = shadowTint)
            if (night && clear && strength > 1f) drawOutline(outline, scheme.surface.copy(alpha = .97f))
            drawOutline(outline, body)
            drawOutline(outline, edge, style = Stroke(line * 1.6f))
            drawOutline(outline, rim, style = Stroke(line))
        }
    }
}

/** A hollow in the glass: a track, field or unselected option. */
@Composable
internal fun Modifier.glassWell(shape: Shape, fill: Color): Modifier {
    val night = MaterialTheme.colorScheme.surface.luminance() < .3f
    val clear = fill == VernMaterial.well()
    return drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val face = if (!clear) fill else if (night) Color.Black.copy(alpha = .26f) else Color.Black.copy(alpha = .055f)
        val rim = Brush.verticalGradient(listOf(Color.Black.copy(alpha = if (night) .3f else .08f), Color.White.copy(alpha = if (night) .14f else .7f)))
        onDrawBehind {
            drawOutline(outline, face)
            drawOutline(outline, rim, style = Stroke(1.dp.toPx()))
        }
    }
}

/**
 * The page under the glass. Clear panes over a flat colour are just grey boxes, so the page carries
 * three soft pools of the theme's own colours for them to pick up. The top stays plain to meet the status bar.
 */
internal fun glassPageBrush(scheme: ColorScheme): Brush = object : ShaderBrush() {
    override fun createShader(size: Size): Shader {
        val night = scheme.background.luminance() < .3f
        val page = scheme.background
        val amount = if (night) .26f else .30f
        val w = size.width.coerceAtLeast(1f); val h = size.height.coerceAtLeast(1f)
        fun pool(color: Color, x: Float, y: Float, radius: Float) = RadialGradient(w * x, h * y, maxOf(w, h * .5f) * radius,
            color.copy(alpha = amount).toArgb(), color.copy(alpha = 0f).toArgb(), Shader.TileMode.CLAMP)
        var shader: Shader = LinearGradient(0f, 0f, 0f, h, page.toArgb(), lerp(page, scheme.primary, if (night) .05f else .04f).toArgb(), Shader.TileMode.CLAMP)
        listOf(pool(scheme.primary, .08f, .30f, .78f), pool(scheme.tertiary, 1.02f, .56f, .70f), pool(scheme.primary, .30f, 1.0f, .80f))
            .forEach { shader = ComposeShader(shader, it, PorterDuff.Mode.SRC_OVER) }
        return shader
    }
}

/** A full page painted with the plain background colour gets the glass page instead. Small strips keep the plain colour. */
@Composable
internal fun Modifier.pageBackground(color: Color): Modifier {
    val scheme = MaterialTheme.colorScheme
    if (!VernMaterial.glass() || color != scheme.background || color == Color.Black) return background(color)
    val brush = remember(scheme) { glassPageBrush(scheme) }
    return drawBehind { if (size.height > 360.dp.toPx()) drawRect(brush) else drawRect(color) }
}
