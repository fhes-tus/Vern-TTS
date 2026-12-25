package com.veritas.reader.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.veritas.reader.R
import com.veritas.reader.ReaderMode
import com.veritas.reader.ui.VeritasMotion
import com.veritas.reader.ui.kit.VernMaterial
import com.veritas.reader.ui.kit.glassTravel
import com.veritas.reader.ui.rememberVeritasHaptics
import kotlin.math.roundToInt

/*
 * How a book is looked at (owner, 25 December 2026): as Vern's text or as its original pages, which share one pill, or heard,
 * which has a button of its own. The same on the reading page, the PDF viewer, the original view and the Listen page.
 *
 *   [ > ] [ Text | Original ] [ headphones ] [ Tt ]
 */

/** The faintness of Original for a book without its file: it still answers, and says why. */
private const val NOT_THERE = .38f

private class Half(val label: String, val icon: Painter, val tag: String?, val selected: Boolean, val onClick: () -> Unit)

/**
 * Text | Original. The accent mark lies on the one that is [original] or not, and slides on the standard spring; a viewer
 * that opens over the text lets it come across ([rememberOriginalMark]).
 */
@Composable
internal fun TextOriginalPill(
    original: Boolean,
    onText: () -> Unit,
    onOriginal: () -> Unit,
    modifier: Modifier = Modifier,
    chrome: DockChrome = rememberDockChrome(),
    hasOriginal: Boolean = true,
    /** Upright, for the landscape dock: one above the other, as icons, since words do not fit. */
    vertical: Boolean = false,
    tags: Pair<String, String>? = null
) {
    val position by animateFloatAsState(if (original) 1f else 0f, VeritasMotion.spatial(), label = "textOriginalMark")
    if (vertical) return UprightModePill(
        position = position,
        first = Triple(painterResource(R.drawable.ic_m3_book), menuString(R.string.ui_text), !original),
        second = Triple(rememberVectorPainter(Icons.Outlined.Description), menuString(R.string.ui_original), original),
        onFirst = { if (original) onText() }, onSecond = { if (!original) onOriginal() },
        chrome = chrome, modifier = modifier, tags = tags, secondAlpha = if (hasOriginal) 1f else NOT_THERE)
    val scheme = MaterialTheme.colorScheme
    val haptics = rememberVeritasHaptics()
    Box(modifier.dockSurface(CircleShape, chrome).padding(4.dp)) {
        Box(Modifier.fillMaxSize().graphicsLayer { translationX = position * size.width / 2 }) {
            Box(Modifier.fillMaxHeight().then(HalfWide).then(if (VernMaterial.glass()) Modifier.glassTravel { position } else Modifier).clip(CircleShape).background(scheme.primary))
        }
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            for (half in halves(tags, original, onText, onOriginal)) {
                val ink by animateColorAsState(if (half.selected) scheme.onPrimary else scheme.onSurface.copy(alpha = .75f), VeritasMotion.effectsFast(), label = "textOriginalInk")
                Box(Modifier.weight(1f).fillMaxHeight().clip(CircleShape)
                    .clickable { if (!half.selected) { haptics.select(); half.onClick() } }
                    .semantics { selected = half.selected }
                    .then(if (half.tag != null) Modifier.testTag(half.tag) else Modifier), contentAlignment = Alignment.Center) {
                    Text(half.label, Modifier.graphicsLayer { alpha = if (hasOriginal || half.tag == tags?.first) 1f else NOT_THERE }, color = ink,
                        style = MaterialTheme.typography.labelLarge, fontWeight = if (half.selected) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1)
                }
            }
        }
    }
}

private val HalfWide = Modifier.fillMaxWidth(.5f)

@Composable
private fun halves(tags: Pair<String, String>?, original: Boolean?, onText: () -> Unit, onOriginal: () -> Unit) = listOf(
    Half(menuString(R.string.ui_text), painterResource(R.drawable.ic_m3_book), tags?.first, original == false, onText),
    Half(menuString(R.string.ui_original), rememberVectorPainter(Icons.Outlined.Description), tags?.second, original == true, onOriginal))

/** For a viewer that opens over the text: false for its first moment, so that the mark slides to Original as it opens. */
@Composable
internal fun rememberOriginalMark(): MutableState<Boolean> {
    val mark = remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { mark.value = true }
    return mark
}

/** The headphones button of a dock or a bar. */
@Composable
internal fun ListenCircle(onClick: () -> Unit, chrome: DockChrome, modifier: Modifier = Modifier) =
    DockCircle(onClick, chrome, menuString(R.string.ui_listen), modifier) {
        Icon(Icons.Filled.Headphones, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurface)
    }

/** How far the top of the Listen page has gone from the dock of the reader (0) to its own form (1), and the way it is left. */
@Stable
internal class ListenOpening(val at: Animatable<Float, AnimationVector1D>) {
    /** Where the reader goes from here, while the row turns back. */
    var leaving by mutableStateOf<ReaderMode?>(null)
    /** The half that lights up again on the way there. */
    var lit by mutableStateOf(ReaderMode.TEXT)
}

/** Lives as long as the page, so that full screen, which hides the row, does not play it again. */
@Composable
internal fun rememberListenOpening(onModeChange: (ReaderMode) -> Unit): ListenOpening {
    var opened by rememberSaveable { mutableStateOf(false) }
    val opening = remember { ListenOpening(Animatable(if (opened) 1f else 0f)) }
    val change by rememberUpdatedState(onModeChange)
    val spec = VeritasMotion.spatial<Float>()
    LaunchedEffect(opening.leaving) {
        val to = opening.leaving
        if (to != null) {
            // The page goes while the row is on the last of its way.
            opening.at.animateTo(0f, spec) { if (value < .12f && opening.leaving != null) { opening.leaving = null; change(to) } }
        } else { opened = true; opening.at.animateTo(1f, spec) }
    }
    return opening
}

/**
 * The top of the Listen page: Text | Original draws together into two icons, neither lit, while the headphones button grows into
 * a lit Listen. Tapping an icon plays it backwards on the way out.
 */
@Composable
internal fun ListenModeRow(opening: ListenOpening, hasOriginal: Boolean, modifier: Modifier = Modifier, chrome: DockChrome = rememberDockChrome()) {
    val scheme = MaterialTheme.colorScheme
    val haptics = rememberVeritasHaptics()
    val far = { opening.at.value }
    /** The words are gone before the icons come, so that they never lie over each other. */
    fun words() = (1 - far() * 2).coerceIn(0f, 1f)
    fun icons() = (far() * 2 - 1).coerceIn(0f, 1f)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val lit = if (opening.lit == ReaderMode.ORIGINAL) 1 else 0
    val leave = { mode: ReaderMode -> if (opening.leaving == null) { haptics.select(); opening.lit = mode; opening.leaving = mode } }
    Layout(content = {
        Box(Modifier.dockSurface(CircleShape, chrome).padding(4.dp)) {
            Box(Modifier.fillMaxHeight().then(HalfWide).graphicsLayer { alpha = 1 - far().coerceIn(0f, 1f); translationX = size.width * lit * if (rtl) -1 else 1 }.clip(CircleShape).background(scheme.primary))
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                halves("listen-text" to "listen-original", null, { leave(ReaderMode.TEXT) }, { leave(ReaderMode.ORIGINAL) }).forEachIndexed { index, half ->
                    Box(Modifier.weight(1f).fillMaxHeight().clip(CircleShape).clickable(onClickLabel = half.label, onClick = half.onClick)
                        .semantics(mergeDescendants = true) { contentDescription = half.label }.testTag(half.tag.orEmpty()), contentAlignment = Alignment.Center) {
                        val there = if (index == 0 || hasOriginal) 1f else NOT_THERE
                        Text(half.label, Modifier.graphicsLayer { alpha = words() * there }.clearAndSetSemantics { }, color = if (index == lit) scheme.onPrimary else scheme.onSurface.copy(alpha = .75f),
                            style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
                        Icon(half.icon, null, Modifier.size(20.dp).graphicsLayer { alpha = icons() * there; val s = .7f + .3f * icons(); scaleX = s; scaleY = s }, tint = scheme.onSurface)
                    }
                }
            }
        }
        Box(Modifier.dockSurface(CircleShape, chrome).clip(CircleShape).drawBehind { drawRect(scheme.primary, alpha = far().coerceIn(0f, 1f)) }
            .semantics(mergeDescendants = true) { selected = true }.testTag("listen-here"), contentAlignment = Alignment.Center) {
            Layout(content = {
                Box {
                    Icon(Icons.Filled.Headphones, null, Modifier.size(20.dp), tint = scheme.onSurface)
                    Icon(Icons.Filled.Headphones, null, Modifier.size(20.dp).graphicsLayer { alpha = far().coerceIn(0f, 1f) }, tint = scheme.onPrimary)
                }
                Text(menuString(R.string.ui_listen), Modifier.graphicsLayer { alpha = icons() }, color = scheme.onPrimary, style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
            }) { (icon, label), _ ->
                // The icon starts in the middle and makes room for its word.
                val sign = icon.measure(Constraints()); val word = label.measure(Constraints())
                val room = ((word.width + 8.dp.roundToPx()) * icons()).roundToInt()
                layout(sign.width + room, maxOf(sign.height, word.height)) {
                    sign.place(0, (maxOf(sign.height, word.height) - sign.height) / 2)
                    word.place(sign.width + 8.dp.roundToPx(), (maxOf(sign.height, word.height) - word.height) / 2)
                }
            }
        }
    }, modifier) { (pill, listen), constraints ->
        val gap = 8.dp.roundToPx(); val circle = 48.dp.roundToPx(); val high = 48.dp.roundToPx()
        val both = constraints.maxWidth - gap
        val wide = both - circle; val narrow = minOf(circle * 2, both - circle)
        val two = (wide + (narrow - wide) * far()).roundToInt().coerceIn(circle, both - circle)
        val first = pill.measure(Constraints.fixed(two, high)); val second = listen.measure(Constraints.fixed(both - two, high))
        layout(constraints.maxWidth, high) { first.placeRelative(0, 0); second.placeRelative(two + gap, 0) }
    }
}
