package com.veritas.reader.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.veritas.reader.R
import com.veritas.reader.VeritasPackStyle
import com.veritas.reader.ui.OnboardingController
import com.veritas.reader.ui.OnboardingStep
import com.veritas.reader.ui.VeritasMotion
import com.veritas.reader.ui.kit.Button
import com.veritas.reader.ui.kit.TextButton
import kotlin.math.roundToInt

/** The tour: the page dims, a light glides to the button of [step], and a bubble points at it. Tapping the lit button goes on. */
@Composable
fun OnboardingSpotlightOverlay(step: OnboardingStep, onNext: () -> Unit, onBack: () -> Unit, onDismiss: () -> Unit) {
    val density = LocalDensity.current
    val halo = with(density) { 8.dp.toPx() }
    var origin by remember { mutableStateOf(Offset.Zero) }
    fun lit(of: OnboardingStep): Rect? = OnboardingController.componentBounds[of.targetKey]?.translate(-origin)?.inflate(halo)

    val target = lit(step)
    val light = remember { Animatable(Rect.Zero, Rect.VectorConverter) }
    val glide = VeritasMotion.spatialSlow<Rect>()
    LaunchedEffect(target) {
        if (target != null) if (light.value == Rect.Zero) light.snapTo(target) else light.animateTo(target, glide)
    }
    var open by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { open = true }
    val dim = animateFloatAsState(if (open) 1f else 0f, VeritasMotion.effectsSlow(), label = "tour dim")
    val go by rememberUpdatedState(onNext)
    val ring = MaterialTheme.colorScheme.primary

    BoxWithConstraints(
        Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInRoot() }
            // Takes every touch, so nothing under the tour is pressed by accident.
            .pointerInput(Unit) { detectTapGestures { if (light.value.contains(it)) go() } }
            .graphicsLayer { alpha = dim.value; compositingStrategy = CompositingStrategy.Offscreen }
            .drawBehind {
                drawRect(Color.Black.copy(alpha = .66f))
                val at = light.value
                if (at.isEmpty) return@drawBehind
                val corner = CornerRadius(minOf(20.dp.toPx(), at.height / 2))
                drawRoundRect(Color.Black, at.topLeft, at.size, corner, blendMode = BlendMode.Clear)
                drawRoundRect(ring, at.topLeft, at.size, corner, style = Stroke(2.dp.toPx()))
            },
        contentAlignment = AbsoluteAlignment.TopLeft
    ) {
        val windowWidth = constraints.maxWidth.toFloat()
        val windowHeight = constraints.maxHeight.toFloat()
        val direction = LocalLayoutDirection.current
        val insets = WindowInsets.safeDrawing
        val top = insets.getTop(density) + halo
        val bottom = windowHeight - insets.getBottom(density) - halo
        val left = insets.getLeft(density, direction) + halo * 2
        val right = windowWidth - insets.getRight(density, direction) - halo * 2
        val grow = VeritasMotion.spatial<Float>()
        val reduce = VeritasMotion.scheme.reduceMotion
        val effects = VeritasMotion.effects<Float>()
        val effectsFast = VeritasMotion.effectsFast<Float>()
        AnimatedContent(step, Modifier.fillMaxSize(), label = "tour bubble", transitionSpec = {
            val button = lit(targetState)?.center
            val from = if (button == null) TransformOrigin.Center else TransformOrigin(button.x / windowWidth, button.y / windowHeight)
            ((if (reduce) fadeIn(effects) else fadeIn(effects) + scaleIn(grow, .8f, from)) togetherWith fadeOut(effectsFast)).using(null)
        }) { shown ->
            val button = lit(shown)
            val width = minOf(with(density) { 340.dp.toPx() }, right - left)
            val x = if (button == null) (windowWidth - width) / 2 else (button.center.x - width / 2).coerceIn(left, right - width)
            val below = button == null || button.center.y < windowHeight / 2
            Box(Modifier.fillMaxSize(), contentAlignment = AbsoluteAlignment.TopLeft) {
                BubbleCard(
                    if (button == null) VeritasPackStyle.cardShape() else PointerShape(VeritasPackStyle.cardShape(), button.center.x - x, below),
                    Modifier.layout { measurable, limits ->
                        val room = when {
                            button == null -> bottom - top
                            below -> bottom - button.bottom
                            else -> button.top - top
                        }.coerceAtLeast(0f).roundToInt()
                        val card = measurable.measure(limits.copy(minWidth = 0, minHeight = 0, maxHeight = room))
                        layout(card.width, card.height) {
                            card.place(x.roundToInt(), when {
                                button == null -> ((windowHeight - card.height) / 2).roundToInt()
                                below -> button.bottom.roundToInt()
                                else -> button.top.roundToInt() - card.height
                            })
                        }
                    }.width(with(density) { width.toDp() }).testTag("spotlight-card")
                ) { TourWords(shown, onNext, onBack, onDismiss) }
            }
        }
    }
}

@Composable
internal fun TourWords(step: OnboardingStep, onNext: () -> Unit, onBack: () -> Unit, onDismiss: () -> Unit) {
    val count = OnboardingStep.entries.size
    Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 20.dp, top = 16.dp, end = 12.dp, bottom = 10.dp)) {
        Text(menuString(step.titleRes), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        Text(menuString(step.bodyRes), Modifier.padding(top = 4.dp, end = 8.dp, bottom = 8.dp), style = MaterialTheme.typography.bodyMedium)
        FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
            Text(menuString(R.string.l10n_dynamic_127, localizedUiValue(step.ordinal + 1), localizedUiValue(count)), style = MaterialTheme.typography.labelMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                val last = step.ordinal == count - 1
                if (!last) TextButton(onDismiss, Modifier.testTag("spotlight-skip")) { Text(menuString(R.string.ui_skip)) }
                if (step.ordinal > 0) TextButton(onBack) { Text(menuString(R.string.ui_back)) }
                Button(onNext, Modifier.testTag("spotlight-next")) { Text(menuString(if (last) R.string.ui_done else R.string.ui_next)) }
            }
        }
    }
}
