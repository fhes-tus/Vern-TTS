package com.veritas.reader.ui

import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.runtime.mutableStateListOf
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

/** A full-screen dialog that is open. [slides] is false for the side menu: it comes from the other side and pushes nothing. */
private class OpenPage(val slides: Boolean)

/**
 * The open pages, lowest first. Order, not nesting, says what covers what: Voice settings opens over Settings
 * without being inside it, and counting nesting took both of them for the lower page.
 */
private val openPages = mutableStateListOf<OpenPage>()
private val LocalOpenPage = staticCompositionLocalOf<OpenPage?> { null }

/** The pages above [page]; every open page is above the app's own screens, which have none. */
private fun pagesAbove(page: OpenPage?): List<OpenPage> =
    if (page == null) openPages else openPages.indexOf(page).let { if (it < 0) emptyList() else openPages.subList(it + 1, openPages.size) }

/** Wraps the content of a full-screen dialog, so the loops on the pages behind it can rest. */
@Composable
internal fun PageLayer(slides: Boolean = true, content: @Composable () -> Unit) {
    val page = remember(slides) { OpenPage(slides) }
    DisposableEffect(page) {
        openPages += page
        onDispose { openPages -= page }
    }
    CompositionLocalProvider(LocalOpenPage provides page) {
        Box(Modifier.givesWayToPages(), propagateMinConstraints = true) { content() }
    }
}

/** How far, as a part of the width, a page is pushed aside by the one that slides over it. */
internal const val PageGiveWay = .24f

/**
 * A page gives way a little as another slides over it and comes back as that one leaves, so the two move as one stack.
 * The times and curve are those of the page's window (vern_page_enter and vern_page_exit), or they would drift apart.
 */
@Composable
internal fun Modifier.givesWayToPages(): Modifier {
    if (VeritasMotion.scheme.reduceMotion) return this
    val under = rememberPageOver()
    val aside = animateFloatAsState(if (under) 1f else 0f, tween(if (under) 300 else 240, easing = VernEaseDrawer), label = "pageGivesWay")
    val towardsStart = if (LocalLayoutDirection.current == LayoutDirection.Rtl) 1f else -1f
    return graphicsLayer { translationX = towardsStart * PageGiveWay * size.width * aside.value }
}

/** True when a full-screen page hides the app's own screens, so one of them can change without being seen. */
internal fun pageCoversApp(): Boolean = openPages.any { it.slides }

/** True while a full-screen page that slides, so not the side menu or the contents, lies over this content. */
@Composable
internal fun rememberPageOver(): Boolean {
    val page = LocalOpenPage.current
    val over by remember(page) { derivedStateOf { pagesAbove(page).any { it.slides } } }
    return over
}

/** False while a full-screen page lies over this content. */
@Composable
internal fun rememberPageOnTop(): Boolean {
    val page = LocalOpenPage.current
    val onTop by remember(page) { derivedStateOf { pagesAbove(page).isEmpty() } }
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
