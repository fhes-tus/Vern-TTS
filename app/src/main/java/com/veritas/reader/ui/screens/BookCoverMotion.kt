package com.veritas.reader.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.veritas.reader.ui.LocalVeritasMotion
import com.veritas.reader.ui.rememberPageOnTop
import kotlin.math.PI
import kotlin.math.sin

/** One gentle float and tilt each time the page comes into view, then still: a cover that never rests keeps the screen drawing. */
@Composable
internal fun Modifier.bookCoverMotion(key: String): Modifier {
    if (LocalVeritasMotion.current.reduceMotion) return this
    val phase = remember(key) { Animatable(0f) }
    val showing = LocalLibraryPageVisible.current && rememberPageOnTop()
    LaunchedEffect(phase, showing) {
        if (showing) { phase.snapTo(0f); phase.animateTo(1f, tween(4200, easing = LinearEasing)) } else phase.snapTo(0f)
    }
    return graphicsLayer {
        val wave = sin(phase.value * 2f * PI.toFloat())
        translationY = wave * -1.5.dp.toPx()
        rotationZ = wave * .65f
    }
}
