package com.veritas.reader.ui.kit

import android.graphics.Paint
import android.graphics.Path as NativePath
import android.graphics.RectF
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.veritas.reader.VeritasPackStyle
import com.veritas.reader.VeritasThemePackCatalog
import com.veritas.reader.VeritasThemeState
import kotlin.math.max
import kotlin.math.min

/*
 * What Vern's surfaces are made of. Screens never draw a card, well or shadow themselves: they use
 * the components in VernKit.kt, and this file decides what those look like in the current pack.
 *
 *   page   the background everything sits on
 *   card   a raised group of content, one step off the page
 *   well   something you put a value into: a text field, a track, an unselected option
 *   accent the one filled action or the current choice
 *
 * Neumorphic is the only pack with relief, and Liquid Glass the only one you can see through
 * (VernGlass.kt). The High Contrast themes stay flat with outlines in
 * every pack, because a soft shadow alone cannot show where a control ends.
 */

/** The colour under the current content, so nested cards always step away from what they sit on. */
internal val LocalVernCardBase = compositionLocalOf<Color?> { null }

/** Corner radius of the card around the current content; null outside a card. */
internal val LocalVernOuterRadius = compositionLocalOf<Dp?> { null }

/** True for the outermost panel of a dialog. It floats over a dimmed page, so it is lit flat and takes the sheet colour. */
internal val LocalVernFloating = compositionLocalOf { false }

internal object VernMaterial {
    val highContrast: Boolean get() = VeritasThemeState.themeId.contains("high_contrast")

    @Composable
    fun soft(): Boolean = VeritasPackStyle.currentPackId() == VeritasThemePackCatalog.NEUMORPHIC && !highContrast

    /** Liquid Glass: clear panes over a softly coloured page. Off with "Reduce transparency" and High Contrast. */
    @Composable
    fun glass(): Boolean = VeritasPackStyle.currentPackId() == "liquid_glass" && !highContrast && !VeritasThemeState.reduceTransparency

    /** Packs whose material needs room around each piece, so joined tiles come apart. */
    @Composable
    fun separate(): Boolean = soft() || glass()

    @Composable
    fun page(): Color = LocalVernCardBase.current ?: MaterialTheme.colorScheme.background

    /** Opaque fill for a card on this background: a tinted step in flat packs, the same clay in Neumorphic. */
    @Composable
    fun card(on: Color = page()): Color {
        val scheme = MaterialTheme.colorScheme
        val base = on.copy(alpha = 1f)
        // Black cannot hold a shadow, so on an AMOLED page the card also needs a tone of its own.
        if (soft()) return if (base == Color.Black) scheme.surface else base
        if (highContrast) return scheme.surface
        when (VeritasPackStyle.currentPackId()) {
            "material_you" -> return if (base.luminance() > .5f) scheme.surfaceContainerLowest else lerp(base, scheme.surfaceContainerHigh, .8f)
            "one_ui" -> return if (base.luminance() > .5f) Color.White else com.veritas.reader.blendColors(base, Color.White, .105f)
        }
        // What the eye sees through the pane; glassPane draws the real, translucent one.
        if (glass()) return lerp(base, Color.White, if (base.luminance() < .3f) .09f else .62f)
        return scheme.primary.copy(alpha = .03f).compositeOver(scheme.onSurface.copy(alpha = .06f).compositeOver(base))
    }

    /** Fill for a text field, track or unselected option on this background. */
    @Composable
    fun well(on: Color = page()): Color {
        val base = on.copy(alpha = 1f)
        if (glass()) return lerp(base, Color.Black, if (base.luminance() < .3f) .26f else .055f)
        if (!soft()) return when (VeritasPackStyle.currentPackId()) {
            "material_you" -> MaterialTheme.colorScheme.surfaceContainerHighest
            "one_ui" -> if (base.luminance() > .5f) Color(0xFFE4E5E9) else com.veritas.reader.blendColors(base, Color.White, .17f)
            else -> card(base)
        }
        return lerp(base, Color.Black, if (base.luminance() < .3f) .18f else .05f)
    }

    /** Only the High Contrast themes outline their surfaces. */
    @Composable
    fun border(): BorderStroke? =
        if (highContrast) BorderStroke(1.dp, MaterialTheme.colorScheme.outline) else null

    /** [color] if it is readable as text on this background, otherwise the nearest shade that is. */
    @Composable
    fun ink(color: Color = MaterialTheme.colorScheme.primary, on: Color = page()): Color =
        remember(color, on) { readableInk(color, on) }
}

internal fun contrast(a: Color, b: Color): Float {
    val first = a.luminance(); val second = b.luminance()
    return (max(first, second) + .05f) / (min(first, second) + .05f)
}

/** Moves a colour towards black or white only as far as 4.5:1 needs, keeping its hue. */
internal fun readableInk(color: Color, on: Color, ratio: Float = 4.5f): Color {
    val background = on.copy(alpha = 1f)
    val text = color.copy(alpha = 1f)
    if (contrast(text, background) >= ratio) return text
    val end = if (contrast(Color.Black, background) >= contrast(Color.White, background)) Color.Black else Color.White
    for (step in 1..20) lerp(text, end, step / 20f).let { if (contrast(it, background) >= ratio) return it }
    return end
}

/** Black or white, whichever reads better on a solid fill that has no matching "on" colour. */
internal fun inkOn(fill: Color): Color =
    if (contrast(Color.White, fill) >= 4.5f) Color.White else Color(0xFF15161A)

/** The scheme's plain surfaces. A card or control painted with one of these has no colour of its own. */
internal fun ColorScheme.isNeutral(color: Color): Boolean {
    if (color.alpha == 0f || color == Color.Unspecified) return false
    val solid = color.copy(alpha = 1f)
    return solid == surface || solid == background || solid == surfaceVariant || solid == surfaceContainerLowest ||
        solid == surfaceContainerLow || solid == surfaceContainer || solid == surfaceContainerHigh ||
        solid == surfaceContainerHighest || solid == surfaceBright || solid == surfaceDim
}

/**
 * Concentric corners: a card inside a card takes the outer radius minus the usual 14 dp gap, so
 * both curves share a centre. Circles and pills are left alone.
 */
@Composable
internal fun nestedShape(shape: Shape): Shape {
    val outer = LocalVernOuterRadius.current ?: return shape
    if (shape !is RoundedCornerShape || shape == CircleShape) return shape
    val inner = (outer - 14.dp).coerceAtLeast(8.dp)
    val probe = Size(4000f, 4000f)
    val density = Density(1f)
    // At this size a percentage corner is enormous, which is how a pill is told from a card.
    val top = shape.topStart.toPx(probe, density)
    val all = top == shape.topEnd.toPx(probe, density) && top == shape.bottomStart.toPx(probe, density) &&
        top == shape.bottomEnd.toPx(probe, density)
    return if (!all || top >= 400f || top <= inner.value) shape else RoundedCornerShape(inner)
}

internal fun radiusOf(shape: Shape): Dp? {
    val corners = shape as? CornerBasedShape ?: return null
    val px = corners.topStart.toPx(Size(4000f, 4000f), Density(1f))
    return if (px >= 400f) null else px.dp
}

private class Relief(val light: Int, val dark: Int)

private fun reliefFor(clay: Color): Relief {
    // On a strongly coloured card, such as a warning, white and grey look like dirt: its own colour is lit and shaded.
    if (maxOf(clay.red, clay.green, clay.blue) - minOf(clay.red, clay.green, clay.blue) > .3f)
        return Relief(lerp(clay, Color.White, .35f).copy(alpha = .8f).toArgb(), lerp(clay, Color.Black, .5f).copy(alpha = .45f).toArgb())
    val night = clay.luminance() < .3f
    // A full white light from the top left and a cool blue-grey shade, the classic soft-UI pair (design-refs/neumorphic).
    return if (night) Relief(Color.White.copy(alpha = .085f).toArgb(), Color.Black.copy(alpha = .66f).toArgb())
    else Relief(Color.White.copy(alpha = .96f).toArgb(),
        lerp(clay, Color(0xFF8C97AE), .78f).copy(alpha = .62f).toArgb())
}

internal fun Outline.toNativePath(): NativePath = when (this) {
    is Outline.Rectangle -> NativePath().apply { addRect(rect.left, rect.top, rect.right, rect.bottom, NativePath.Direction.CW) }
    is Outline.Rounded -> NativePath().apply {
        val r = roundRect
        addRoundRect(RectF(r.left, r.top, r.right, r.bottom), floatArrayOf(
            r.topLeftCornerRadius.x, r.topLeftCornerRadius.y, r.topRightCornerRadius.x, r.topRightCornerRadius.y,
            r.bottomRightCornerRadius.x, r.bottomRightCornerRadius.y, r.bottomLeftCornerRadius.x, r.bottomLeftCornerRadius.y
        ), NativePath.Direction.CW)
    }
    is Outline.Generic -> path.asAndroidPath()
}

/**
 * Lit from the top left: a highlight on that side, a soft shadow on the other, and a faint gradient
 * across the face so it reads as a shape rather than two blurs. Draws its own fill.
 */
internal fun Modifier.softRaised(shape: Shape, fill: Color, lift: Dp = 5.dp, clay: Color = fill): Modifier = drawWithCache {
    val raised = raised(shape, fill, lift, clay)
    onDrawBehind { raised(1f) }
}

/** Pressed into the page: the shadow falls inside the top-left edge. Draws its own fill. */
internal fun Modifier.softInset(shape: Shape, fill: Color, depth: Dp = 3.dp, clay: Color = fill): Modifier = drawWithCache {
    val inset = inset(shape, fill, depth, clay)
    onDrawBehind { inset(1f) }
}

/**
 * A key that goes from standing out (0) to pressed in (1). The two reliefs fade into each other: the shadows of each are
 * still drawn only once, where a changing height needed new ones for every frame.
 */
internal fun Modifier.softKey(shape: Shape, fill: Color, lift: Dp, clay: Color, sunk: () -> Float): Modifier = drawWithCache {
    val raised = raised(shape, fill, lift, clay)
    // Most keys on a page are never pressed, so theirs is made when it is first needed.
    val inset by lazy(LazyThreadSafetyMode.NONE) { inset(shape, fill, 3.dp, clay) }
    onDrawBehind {
        val down = sunk().coerceIn(0f, 1f)
        if (down < 1f) raised(1f - down)
        if (down > 0f) inset(down)
    }
}

private fun CacheDrawScope.raised(shape: Shape, fill: Color, lift: Dp, clay: Color): DrawScope.(Float) -> Unit {
    val outline = shape.createOutline(size, layoutDirection, this)
    val path = outline.toNativePath()
    val relief = reliefFor(clay)
    val offset = min(lift.toPx(), size.minDimension / 4.5f)
    // Wide, soft light and shade: the shape rises out of the page instead of sitting on two blurs.
    val blur = offset * 2.5f
    // Drawn once as alpha masks and tinted (ShadowMasks): a live shadow layer was blurred again every frame.
    val reach = kotlin.math.ceil(blur * 1.3f + offset).toInt() + 1
    val w = kotlin.math.ceil(size.width).toInt() + reach * 2
    val h = kotlin.math.ceil(size.height).toInt() + reach * 2
    val key = "raised|$shape|${size.width}x${size.height}|$layoutDirection|$offset"
    fun mask(dx: Float) = ShadowMasks.get("$key|$dx", w, h) { canvas ->
        canvas.translate(reach.toFloat(), reach.toFloat())
        canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.BLACK; setShadowLayer(blur, dx, dx, android.graphics.Color.BLACK) })
    }
    val darkMask = mask(offset)
    val lightMask = mask(-offset)
    val darkTint = androidx.compose.ui.graphics.ColorFilter.tint(Color(relief.dark))
    val lightTint = androidx.compose.ui.graphics.ColorFilter.tint(Color(relief.light))
    val solid = fill.copy(alpha = 1f)
    val night = clay.luminance() < .3f
    // An accent key keeps its colour; only the plain clay is bright enough to show a highlight.
    val accent = contrast(fill, clay) > 1.35f
    // The face is the clay itself with only a breath of sheen; a strong gradient read as plastic.
    val face = Brush.linearGradient(listOf(
        lerp(fill, Color.White, if (night || accent) .04f else .08f), fill, lerp(fill, Color.Black, if (night) .06f else if (accent) .04f else .02f)))
    return { amount ->
        drawImage(darkMask, topLeft = Offset(-reach.toFloat(), -reach.toFloat()), alpha = amount, colorFilter = darkTint)
        drawImage(lightMask, topLeft = Offset(-reach.toFloat(), -reach.toFloat()), alpha = amount, colorFilter = lightTint)
        drawOutline(outline, solid)
        drawOutline(outline, face, alpha = amount)
    }
}

private fun CacheDrawScope.inset(shape: Shape, fill: Color, depth: Dp, clay: Color): DrawScope.(Float) -> Unit {
    val outline = shape.createOutline(size, layoutDirection, this)
    val path = outline.toNativePath()
    val relief = reliefFor(clay)
    val offset = min(depth.toPx(), size.minDimension / 6f)
    val blur = offset * 1.9f
    val reach = blur * 3f + offset
    // A ring just outside the shape; only the shadow it throws inwards survives the clip.
    val ring = NativePath().apply {
        fillType = NativePath.FillType.EVEN_ODD
        addRect(-reach, -reach, size.width + reach, size.height + reach, NativePath.Direction.CW)
        addPath(path)
    }
    // Inner shadows drawn once as alpha masks and tinted (ShadowMasks), not blurred again every frame.
    val w = kotlin.math.ceil(size.width).toInt()
    val h = kotlin.math.ceil(size.height).toInt()
    val key = "inset|$shape|${size.width}x${size.height}|$layoutDirection|$offset"
    fun mask(dx: Float) = ShadowMasks.get("$key|$dx", w, h) { canvas ->
        canvas.clipPath(path)
        canvas.drawPath(ring, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.BLACK; setShadowLayer(blur, dx, dx, android.graphics.Color.BLACK) })
    }
    val lightMask = mask(-offset)
    val darkMask = mask(offset)
    val darkTint = androidx.compose.ui.graphics.ColorFilter.tint(Color(relief.dark))
    val lightTint = androidx.compose.ui.graphics.ColorFilter.tint(Color(relief.light))
    return { amount ->
        drawOutline(outline, fill, alpha = amount)
        drawImage(lightMask, alpha = amount, colorFilter = lightTint)
        drawImage(darkMask, alpha = amount, colorFilter = darkTint)
    }
}

/** A card surface in the current pack: relief in Neumorphic, a plain fill elsewhere. */
@Composable
internal fun Modifier.vernCard(shape: Shape, fill: Color = VernMaterial.card(), lift: Dp = 5.dp): Modifier {
    val line = VernMaterial.border()
    return when {
        VernMaterial.soft() -> softRaised(shape, fill, lift, VernMaterial.page())
        VernMaterial.glass() -> glassPane(shape, fill, lift = lift)
        line != null -> background(fill, shape).border(line, shape)
        else -> background(fill, shape)
    }
}

/** A field, track or unselected option in the current pack. */
@Composable
internal fun Modifier.vernWell(shape: Shape, fill: Color = VernMaterial.well(), depth: Dp = 3.dp): Modifier {
    val line = VernMaterial.border()
    return when {
        VernMaterial.soft() -> softInset(shape, fill, depth, clay = VernMaterial.page())
        VernMaterial.glass() -> glassWell(shape, fill)
        line != null -> background(fill, shape).border(line, shape)
        else -> background(fill, shape)
    }
}
