package com.veritas.reader.ui.screens

import android.content.Context
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.veritas.reader.PlaybackStateStore
import com.veritas.reader.R
import com.veritas.reader.VeritasPackStyle
import com.veritas.reader.vernActivity
import com.veritas.reader.ui.OnboardingController
import com.veritas.reader.ui.VeritasMotion
import com.veritas.reader.ui.kit.Surface
import com.veritas.reader.ui.kit.TextButton
import com.veritas.reader.ui.kit.VernMaterial

/** The part of the app a tip belongs to: each shows three tips every time the app is opened, until all are done. */
internal enum class TipScreen { HOME, LIBRARY, DISCOVER, READER, ORIGINAL, LISTEN, NOTES, STUDY, INSIGHTS, SETTINGS }

/**
 * First-visit tips, each shown once; the most useful of a screen come first. The ones without a card of their own point
 * at a button ([TeachButton]). [oldKeys] are the cards a tip replaced: hiding one of those for good still counts.
 */
internal enum class VernTip(val screen: TipScreen, @StringRes val title: Int, @StringRes val words: Int, vararg val oldKeys: String) {
    DAILY_GOAL(TipScreen.HOME, R.string.ui_daily_goal, R.string.tip_daily_goal),

    LIBRARY(TipScreen.LIBRARY, R.string.tip_library_title, R.string.tip_library),
    ARRANGE(TipScreen.LIBRARY, R.string.tip_arrange_title, R.string.tip_arrange),
    SORT(TipScreen.LIBRARY, R.string.ui_sort_by, R.string.tip_sort),
    COLLECTIONS(TipScreen.LIBRARY, R.string.ui_collections, R.string.tip_collections),

    DISCOVER_SEARCH(TipScreen.DISCOVER, R.string.tip_discover_title, R.string.tip_discover),

    READER(TipScreen.READER, R.string.tip_reader_title, R.string.tip_reader),
    RETURN_PILL(TipScreen.READER, R.string.tip_return_title, R.string.tip_return),
    PAGE_CURL(TipScreen.READER, R.string.tip_curl_title, R.string.tip_curl),
    TOOLS(TipScreen.READER, R.string.tip_tools_title, R.string.tip_tools),
    READ_LISTEN(TipScreen.READER, R.string.tip_read_listen_title, R.string.tip_read_listen),
    PLAY(TipScreen.READER, R.string.ui_play, R.string.tip_play),
    CONTENTS(TipScreen.READER, R.string.ui_outline, R.string.tip_contents),
    SEARCH(TipScreen.READER, R.string.ui_search, R.string.tip_search),
    ROTATE(TipScreen.READER, R.string.tip_rotate_title, R.string.tip_rotate),
    ORIGINAL_BUTTON(TipScreen.READER, R.string.ui_original, R.string.tip_original_button),
    FONTS(TipScreen.READER, R.string.ui_font, R.string.tip_fonts),
    PAGE_EFFECTS(TipScreen.READER, R.string.reader_dock_page_effects, R.string.tip_page_effects),
    SLEEP_TIMER(TipScreen.READER, R.string.ui_sleep_timer, R.string.tip_sleep_timer),
    TRANSLATE(TipScreen.READER, R.string.translate_title, R.string.tip_translate),
    JUMP(TipScreen.READER, R.string.ui_jump_to_page_c8b54ed, R.string.tip_jump),
    FIX_TEXT(TipScreen.READER, R.string.ui_edit_extracted_text, R.string.tip_fix_text),
    EXPORT_AUDIO(TipScreen.READER, R.string.ui_export_audio, R.string.tip_export_audio),
    SPEED_READER(TipScreen.READER, R.string.ui_rsvp_speed_reader, R.string.tip_speed_reader),

    ORIGINAL(TipScreen.ORIGINAL, R.string.tip_original_title, R.string.tip_original, "actual_doc_gestures_hint", "pdf_gestures_hint"),

    LISTEN(TipScreen.LISTEN, R.string.tip_listen_title, R.string.tip_listen),
    VOICE_LIST(TipScreen.LISTEN, R.string.l10n_voice_language, R.string.tip_voice_list),
    LISTEN_SPEED(TipScreen.LISTEN, R.string.l10n_playback_speed, R.string.tip_listen_speed),
    FULL_SCREEN(TipScreen.LISTEN, R.string.ui_full_screen_reading, R.string.tip_full_screen),
    QUOTE(TipScreen.LISTEN, R.string.ui_share_quote, R.string.tip_quote),
    LISTEN_LOOK(TipScreen.LISTEN, R.string.listen_look_title, R.string.tip_listen_look),

    NOTES(TipScreen.NOTES, R.string.tip_notes_title, R.string.tip_notes, "notes_menu_hint"),
    REMINDERS(TipScreen.NOTES, R.string.filter_reminders, R.string.tip_reminders),

    STUDY(TipScreen.STUDY, R.string.tip_study_title, R.string.tip_study),
    SWIPE_HISTORY(TipScreen.STUDY, R.string.recently_opened, R.string.tip_swipe_history),

    STREAK(TipScreen.INSIGHTS, R.string.ui_streaks, R.string.tip_streak),
    FIX_SESSION(TipScreen.INSIGHTS, R.string.tip_fix_session_title, R.string.tip_fix_session),

    BACKUP(TipScreen.SETTINGS, R.string.tip_backup_title, R.string.tip_backup),
    PRONUNCIATION(TipScreen.SETTINGS, R.string.ui_pronunciation, R.string.tip_pronunciation)
}

internal object VernTips {
    private const val PER_SCREEN = 3

    private fun prefs(context: Context) = context.getSharedPreferences("vern_action_page_hints", Context.MODE_PRIVATE)

    private fun oldListenPrefs(context: Context) = context.getSharedPreferences("vern_listening_nav_hints", Context.MODE_PRIVATE)

    /** Tips stay away until the welcome tour is over. */
    var tourDone by mutableStateOf(false)

    /** Goes up when a mark changes, so open screens read theirs again. */
    var round by mutableIntStateOf(0)
        private set

    /** The one tip on show. */
    var current by mutableStateOf<VernTip?>(null)
        private set

    /** Tips that could show now, and those shown since the app was opened. */
    private val waiting = mutableStateListOf<VernTip>()
    private val shown = mutableStateListOf<VernTip>()

    /** The app was opened afresh, so every screen has its three again. */
    fun appOpened() = shown.clear()

    fun next(): VernTip? = if (current != null) null else waiting.filter { mayShow(it, shown) }.minOrNull()

    /** A tip that was cut short may come back; it was counted already. */
    fun mayShow(tip: VernTip, shown: List<VernTip>): Boolean = tip in shown || shown.count { it.screen == tip.screen } < PER_SCREEN

    fun wait(tip: VernTip) { waiting.add(tip) }

    fun stopWaiting(tip: VernTip) {
        waiting.remove(tip)
        if (current == tip) current = null
    }

    fun show(tip: VernTip) {
        if (tip !in shown) shown.add(tip)
        current = tip
    }

    fun seen(context: Context, tip: VernTip): Boolean =
        prefs(context).let { marks -> marks.getBoolean(tip.name, false) || tip.oldKeys.any { marks.getBoolean(it, false) } } ||
            tip == VernTip.LISTEN && oldListenPrefs(context).getBoolean("hide_cover_tap_hint_permanently", false)

    /** After "Got it", or once the reader has used the thing. */
    fun markSeen(context: Context, tip: VernTip) {
        if (seen(context, tip)) return
        prefs(context).edit().putBoolean(tip.name, true).apply()
        round++
    }

    fun showAgain(context: Context) {
        prefs(context).edit().clear().apply()
        oldListenPrefs(context).edit().clear().apply()
        shown.clear()
        round++
    }
}

/** Whether [tip] is on show. A tip that was shown is done for good once its place leaves the screen ([here] turns false). */
@Composable
private fun tipShowing(tip: VernTip, here: Boolean, used: Boolean = false): Boolean {
    val context = LocalContext.current
    val seen = remember(tip, VernTips.round) { VernTips.seen(context, tip) }
    var shown by remember(tip) { mutableStateOf(false) }
    val present = here && com.veritas.reader.ui.rememberPageOnTop() && !com.veritas.reader.ui.LocalScreenCovered.current &&
        LocalLibraryPageVisible.current
    val wants = present && !seen && VernTips.tourDone && OnboardingController.activeStep == null &&
        !PlaybackStateStore.isPlaying && !PlaybackStateStore.isPreparing
    LifecycleResumeEffect(tip, wants) {
        if (wants) VernTips.wait(tip)
        onPauseOrDispose { if (wants) VernTips.stopWaiting(tip) }
    }
    val turn = wants && VernTips.next() == tip
    LaunchedEffect(turn) {
        // The screen settles first, so a tip never points at a button that is still moving.
        if (turn) { kotlinx.coroutines.delay(700); VernTips.show(tip) }
    }
    val visible = wants && VernTips.current == tip
    LaunchedEffect(visible) { if (visible) shown = true }
    LaunchedEffect(here, used) { if (used || shown && !here) VernTips.markSeen(context, tip) }
    DisposableEffect(tip) {
        onDispose { if (shown && context.vernActivity()?.isChangingConfigurations != true) VernTips.markSeen(context, tip) }
    }
    return visible
}

/**
 * [content] is a button with something to teach: its turn come, one of [tips] grows out of it in a bubble. Pressing the
 * button closes the bubble. Pressing it also counts as knowing the first tip, unless [menu] says the tips are about
 * things inside its menu or sheet; those are marked where they are used.
 */
@Composable
internal fun TeachButton(vararg tips: VernTip, modifier: Modifier = Modifier, here: Boolean = true, menu: Boolean = false, content: @Composable () -> Unit) {
    val context = LocalContext.current
    // A row further down a scrolling page cannot be pointed at.
    var inView by remember { mutableStateOf(false) }
    var showing: VernTip? = null
    tips.forEach { tip -> key(tip) { if (tipShowing(tip, here && inView)) showing = tip } }
    val onShow by rememberUpdatedState(showing)
    Box(modifier.onGloballyPositioned { inView = it.boundsInWindow().height >= it.size.height - 1f && it.size.height > 0 }.pointerInput(menu) {
        awaitPointerEventScope {
            while (true) {
                if (awaitPointerEvent(PointerEventPass.Initial).changes.none { it.changedToDownIgnoreConsumed() }) continue
                onShow?.let { VernTips.markSeen(context, it) }
                if (!menu) VernTips.markSeen(context, tips.first())
            }
        }
    }, propagateMinConstraints = true) {
        content()
        TipBubble(showing)
    }
}

/** Room around the bubble for its shadow: a popup cuts off what lies outside it. */
private val BubbleMargin = 12.dp

@Composable
private fun TipBubble(tip: VernTip?) {
    val state = remember { MutableTransitionState(false) }
    state.targetState = tip != null
    val last = remember { arrayOfNulls<VernTip>(1) }
    if (tip != null) last[0] = tip
    val shown = last[0] ?: return
    if (!state.currentState && !state.targetState) return
    val context = LocalContext.current
    val margin = with(LocalDensity.current) { BubbleMargin.roundToPx() }
    var pointX by remember { mutableFloatStateOf(0f) }
    var below by remember { mutableStateOf(true) }
    var width by remember { mutableIntStateOf(1) }
    val place = remember(margin) {
        object : PopupPositionProvider {
            override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
                val x = (anchorBounds.center.x - popupContentSize.width / 2).coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
                below = anchorBounds.center.y < windowSize.height / 2
                pointX = (anchorBounds.center.x - x - margin).toFloat()
                width = popupContentSize.width
                return IntOffset(x, if (below) anchorBounds.bottom - margin * 2 / 3 else anchorBounds.top - popupContentSize.height + margin * 2 / 3)
            }
        }
    }
    Popup(place) {
        // It grows out of its button and shrinks back into it.
        val origin = TransformOrigin((pointX + margin) / width, if (below) 0f else 1f)
        AnimatedVisibility(state,
            enter = fadeIn(VeritasMotion.effects()) + scaleIn(VeritasMotion.spatial(), .6f, origin),
            exit = fadeOut(VeritasMotion.effectsFast()) + scaleOut(VeritasMotion.spatialFast(), .6f, origin)) {
            BubbleCard(PointerShape(VeritasPackStyle.cardShape(), pointX, below), Modifier.padding(BubbleMargin).widthIn(max = 300.dp).testTag("vern-tip-${shown.name}")) {
                TipWords(shown) { VernTips.markSeen(context, shown) }
            }
        }
    }
}

private val PointHeight = 9.dp

/** A card with a point at [x] pixels from its left edge, on its top edge when the card lies [below] what it points at. */
internal class PointerShape(private val base: Shape, private val x: Float, private val below: Boolean) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val high = with(density) { PointHeight.toPx() }
        val corner = with(density) { 32.dp.toPx() }
        val at = x.coerceIn(corner, (size.width - corner).coerceAtLeast(corner))
        val card = Path().apply {
            addOutline(base.createOutline(Size(size.width, (size.height - high).coerceAtLeast(0f)), layoutDirection, density))
            if (below) translate(Offset(0f, high))
        }
        val foot = if (below) high + 1f else size.height - high - 1f
        val point = Path().apply {
            moveTo(at - high, foot)
            lineTo(at, if (below) 0f else size.height)
            lineTo(at + high, foot)
            close()
        }
        return Outline.Generic(Path.combine(PathOperation.Union, card, point))
    }

    fun contentPadding() = PaddingValues(top = if (below) PointHeight else 0.dp, bottom = if (below) 0.dp else PointHeight)
}

/**
 * The card of the tips and the tour. Solid, never glass: over a page of text, glass let the words through and made the
 * tip unreadable. Shaped here, so the kit draws the colour as given.
 */
@Composable
internal fun BubbleCard(shape: Shape, modifier: Modifier = Modifier, content: @Composable () -> Unit) = Surface(
    // The card's own colour is close to the page's in the dark looks.
    modifier.shadow(8.dp, shape).clip(shape).border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
        .semantics { liveRegion = LiveRegionMode.Polite },
    color = MaterialTheme.colorScheme.surfaceContainerHigh, contentColor = MaterialTheme.colorScheme.onSurfaceVariant
) { Box(Modifier.padding((shape as? PointerShape)?.contentPadding() ?: PaddingValues())) { content() } }

@Composable
private fun TipWords(tip: VernTip, onGotIt: () -> Unit) {
    Row(Modifier.padding(start = 16.dp, top = 14.dp, end = 8.dp, bottom = 4.dp)) {
        Icon(Icons.Outlined.Lightbulb, null, Modifier.size(22.dp), tint = VernMaterial.ink())
        Column(Modifier.weight(1f, fill = false).padding(start = 12.dp)) {
            Text(menuString(tip.title).removeSuffix("…"), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            // A tip with more than one thing to do has a line for each (owner, 23 December 2026).
            val lines = menuString(tip.words).split('\n')
            lines.forEach { line ->
                Row(Modifier.padding(top = if (lines.size > 1) 4.dp else 2.dp, end = 8.dp)) {
                    if (lines.size > 1) Text("•", Modifier.width(16.dp).clearAndSetSemantics {}, style = MaterialTheme.typography.bodyMedium)
                    Text(line, style = MaterialTheme.typography.bodyMedium)
                }
            }
            TextButton(onGotIt, Modifier.align(Alignment.End).testTag("vern-tip-got-it")) {
                Text(menuString(R.string.ui_got_it), color = VernMaterial.ink())
            }
        }
    }
}

/**
 * [tip] at the bottom of its screen, for the things that have no button. It goes for good with "Got it", once [used] says
 * the reader found the thing by themselves, or when they leave the screen ([here] turns false, or the screen closes).
 */
@Composable
internal fun VernTipCard(tip: VernTip, here: Boolean, modifier: Modifier = Modifier, used: Boolean = false) {
    val context = LocalContext.current
    AnimatedVisibility(tipShowing(tip, here, used), modifier,
        enter = fadeIn(VeritasMotion.effectsFast()) + slideInVertically(VeritasMotion.spatial()) { it / 2 },
        exit = fadeOut(VeritasMotion.effectsFast()) + slideOutVertically(VeritasMotion.spatialFast()) { it / 2 }) {
        BubbleCard(VeritasPackStyle.cardShape(), Modifier.padding(horizontal = 16.dp, vertical = 8.dp).widthIn(max = 420.dp).fillMaxWidth()
            .testTag("vern-tip-${tip.name}")) { TipWords(tip) { VernTips.markSeen(context, tip) } }
    }
}
