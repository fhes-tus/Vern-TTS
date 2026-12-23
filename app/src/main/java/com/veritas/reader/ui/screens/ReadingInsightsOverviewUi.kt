package com.veritas.reader.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import com.veritas.reader.ui.LocalVeritasMotion
import com.veritas.reader.ui.rememberLoopPhase

// Animate ink within fixed bounds so the labels and cards never move.
@Composable
internal fun rememberInsightsPhase(label: String): State<Float> {
    if (LocalVeritasMotion.current.reduceMotion) return remember { mutableFloatStateOf(0f) }
    return key(label) { rememberLoopPhase(4200, running = LocalLibraryPageVisible.current) }
}
