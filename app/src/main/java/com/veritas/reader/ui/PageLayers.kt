package com.veritas.reader.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics

/**
 * True for a screen that stays loaded under another one, such as the library while a book is open.
 * It must not show windows, answer Back or run loops until it is uncovered.
 */
internal val LocalScreenCovered = compositionLocalOf { false }

/**
 * Keeps [content] loaded while another screen covers it, so going back does not build it again.
 * [covered] is true from the moment the other screen starts to arrive, [hidden] once nothing of this one shows.
 */
@Composable
internal fun KeptScreen(covered: Boolean, hidden: () -> Boolean, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalScreenCovered provides covered) {
        Box(
            Modifier.fillMaxSize()
                .then(if (covered) Modifier.clearAndSetSemantics {} else Modifier)
                // Read during placement, so hiding and showing costs no recomposition and nothing is drawn when hidden.
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints)
                    layout(placeable.width, placeable.height) { if (!hidden()) placeable.place(0, 0) }
                }
        ) { content() }
    }
}

/** For a dialog, sheet or menu: true when its screen is covered, in which case it asks to be closed and must not be shown. */
@Composable
internal fun closedByCover(onDismissRequest: () -> Unit): Boolean {
    if (!LocalScreenCovered.current) return false
    val dismiss by rememberUpdatedState(onDismissRequest)
    LaunchedEffect(Unit) { dismiss() }
    return true
}

/** Full-screen dialogs that are open, and how many of them the current content sits in. */
private var openPages by mutableIntStateOf(0)
private val LocalPageDepth = staticCompositionLocalOf { 0 }

/** Wraps the content of a full-screen dialog, so the loops on the pages behind it can rest. */
@Composable
internal fun PageLayer(content: @Composable () -> Unit) {
    DisposableEffect(Unit) {
        openPages++
        onDispose { openPages-- }
    }
    CompositionLocalProvider(LocalPageDepth provides LocalPageDepth.current + 1, content = content)
}

/** False while a full-screen page lies over this content. */
@Composable
internal fun rememberPageOnTop(): Boolean {
    val depth = LocalPageDepth.current
    val onTop by remember(depth) { derivedStateOf { openPages <= depth } }
    return onTop
}

/**
 * Scroll position for a row sorted newest first. A lazy list holds on to the item it showed first, so a book that moves
 * to the front would land out of sight; the row goes back to its start when [newest] changes.
 */
@Composable
internal fun rememberNewestFirstState(newest: String?): androidx.compose.foundation.lazy.LazyListState {
    val state = androidx.compose.foundation.lazy.rememberLazyListState()
    var shown by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(newest) }
    DisposableEffect(newest) {
        if (shown != newest) { shown = newest; state.requestScrollToItem(0) }
        onDispose {}
    }
    return state
}

/** An endless 0 to 1 loop that rests in place while [running] is false or a page covers it, and carries on from there. */
@Composable
internal fun rememberLoopPhase(periodMillis: Int, running: Boolean = true): State<Float> {
    val phase = remember { Animatable(0f) }
    val active = running && rememberPageOnTop()
    LaunchedEffect(active, periodMillis) {
        if (active) {
            val start = phase.value % 1f
            phase.snapTo(start)
            phase.animateTo(start + 1f, infiniteRepeatable(tween(periodMillis, easing = LinearEasing)))
        }
    }
    return remember { derivedStateOf { phase.value % 1f } }
}

/**
 * Where on the screen the next book page should grow from, as fractions of the screen: set by a tap on the mini
 * player so the Listen page rises out of it. Used once by the next opening, then cleared.
 */
internal object PageOpenOrigin {
    @Volatile var fraction: androidx.compose.ui.geometry.Offset? = null
    fun take(): androidx.compose.ui.geometry.Offset? = fraction.also { fraction = null }
}
