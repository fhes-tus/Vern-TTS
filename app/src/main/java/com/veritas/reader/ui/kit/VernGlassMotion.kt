package com.veritas.reader.ui.kit

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.veritas.reader.ui.VeritasMotion
import kotlinx.coroutines.flow.collectLatest

/*
 * How Liquid Glass moves (Apple's fluid interface rules): it answers on touch-down, follows the finger, and never plays a
 * fixed film. Everything here is a spring or follows a position, so it can be caught and turned round at any moment, and
 * everything is drawn, not laid out, so it costs no measuring.
 */

/** How far a drop of glass is drawn out at [position]: not at all on an option, most of all halfway between two. */
internal fun glassStretch(position: Float): Float =
    kotlin.math.sin((position - kotlin.math.floor(position)) * Math.PI.toFloat())

/** A chosen-option marker that lengthens and thins as it travels, like a drop, and rounds up again where it lands. */
internal fun Modifier.glassTravel(position: () -> Float): Modifier = graphicsLayer {
    val drawn = glassStretch(position())
    scaleX = 1f + .16f * drawn
    scaleY = 1f - .10f * drawn
}

/** The option a flick of [velocity] (options a second) from [position] is heading for: Apple's projection, the scroll's own slowing down. */
internal fun flickLanding(position: Float, velocity: Float, last: Int): Int =
    (position + velocity / 1000f * .99f / (1f - .99f)).let { kotlin.math.round(it).toInt() }.coerceIn(0, last)

/** Light gathers in the glass under the finger, spreads while it is held and fades on release. It stays on the control a keyboard has reached. */
@Composable
internal fun Modifier.glassTouchLight(source: InteractionSource, fill: Color): Modifier {
    val scheme = MaterialTheme.colorScheme
    val light = remember(source) { Animatable(0f) }
    var at by remember(source) { mutableStateOf(Offset.Unspecified) }
    val rise = VeritasMotion.effects<Float>()
    val fade = VeritasMotion.effectsSlow<Float>()
    LaunchedEffect(source) {
        var rest = 0f
        source.interactions.collectLatest { touch ->
            when (touch) {
                is PressInteraction.Press -> { at = touch.pressPosition; light.animateTo(1f, rise) }
                // A quick tap still shows: the light comes up before it goes.
                is PressInteraction.Release -> { if (light.value < .7f) light.animateTo(.7f, rise); light.animateTo(rest, fade) }
                is PressInteraction.Cancel -> light.animateTo(rest, fade)
                is FocusInteraction.Focus -> { rest = .7f; at = Offset.Unspecified; light.animateTo(rest, rise) }
                is FocusInteraction.Unfocus -> { rest = 0f; light.animateTo(rest, fade) }
            }
        }
    }
    // White light cannot be seen in white glass, so by day it carries the theme's colour.
    val colour = if (scheme.surface.luminance() < .3f || !scheme.isNeutral(fill)) Color.White.copy(alpha = .30f) else scheme.primary.copy(alpha = .20f)
    return drawWithContent {
        drawContent()
        val shown = light.value
        if (shown > 0f) drawRect(Brush.radialGradient(listOf(colour.copy(alpha = colour.alpha * shown), Color.Transparent), center = at,
            radius = maxOf(48.dp.toPx(), size.maxDimension * (.35f + .5f * shown))))
    }
}

/** Tells whether a finger is down anywhere on this, dragging included, without taking the touch from anything. */
internal fun Modifier.onHeld(change: (Boolean) -> Unit): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false)
        change(true)
        try {
            do { val event = awaitPointerEvent(PointerEventPass.Final) } while (event.changes.any { it.pressed })
        } finally { change(false) }
    }
}
