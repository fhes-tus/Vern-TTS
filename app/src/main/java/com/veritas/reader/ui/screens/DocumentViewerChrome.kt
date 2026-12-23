package com.veritas.reader.ui.screens

import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import com.veritas.reader.next
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.StayCurrentLandscape
import androidx.compose.material.icons.filled.StayCurrentPortrait
import androidx.compose.material.icons.outlined.Pending
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.veritas.reader.PaperToneMode
import com.veritas.reader.R
import com.veritas.reader.labelRes
import com.veritas.reader.PlaybackControlIcon
import com.veritas.reader.ui.VeritasMotion
import com.veritas.reader.ui.kit.FilterChip
import com.veritas.reader.ui.kit.Slider
import com.veritas.reader.ui.kit.Surface
import com.veritas.reader.ui.kit.TextButton

/*
 * The bars of the two document viewers, the original view and the PDF viewer (owner approved, 15 December 2026).
 * They are drawn like the reader's: the same header, the same dock pieces (DockCircle, dockSurface), the same sheets.
 *
 *   [ ← ] [ ≡ ]  Title / Page 9 of 533 · PDF        [ Tt ] [ 🔍 ] [ ⋯ ]
 *   [ ▶ ] [ Original | Listen ] [ Text ] [ ↻ ]     (a slim ‹ page › bar above while playing)
 */

/**
 * The viewer's top bar; [onSearch] is null where the document cannot be searched. Its buttons are the round buttons of
 * the active look, as on the Listen page (owner, 15 December 2026): raised, glass or tonal.
 */
@Composable
internal fun ViewerTopBar(
    title: String,
    subtitle: String,
    onBack: () -> Unit,
    onContents: () -> Unit,
    isLandscape: Boolean,
    onToggleOrientation: () -> Unit,
    onSearch: (() -> Unit)?,
    onMore: () -> Unit,
    onText: () -> Unit,
    onTextSettings: () -> Unit,
    modifier: Modifier = Modifier,
    /** The page's colour; in Liquid Glass the bar is glass tinted from it (see [tintedGlassBar]). */
    pageColor: Color = Color.Unspecified
) {
    val glassBar = tintedGlassBar(pageColor)
    val base = MaterialTheme.colorScheme
    val scheme = if (glassBar == null) base else base.copy(onSurface = glassBar.second, onSurfaceVariant = glassBar.second.copy(alpha = .72f))
    val chrome = rememberDockChrome()
    Surface(modifier.fillMaxWidth().testTag("viewer-top-bar"), color = glassBar?.first ?: com.veritas.reader.VeritasPackStyle.headerColor(scheme),
        shadowElevation = if (glassBar == null) 3.dp else 0.dp) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            Row(Modifier.widthIn(max = 760.dp).fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BarCircle(chrome, menuString(R.string.ui_back), "viewer-back", onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, null, Modifier.size(20.dp), tint = scheme.onSurface)
                }
                BarCircle(chrome, menuString(R.string.ui_contents), "viewer-contents", onContents) {
                    Icon(painterResource(R.drawable.ic_m3_toc), null, Modifier.size(20.dp), tint = scheme.onSurface)
                }
                Column(Modifier.weight(1f).padding(horizontal = 2.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, color = scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("viewer-title"))
                    if (subtitle.isNotBlank()) Text(subtitle, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("viewer-subtitle"))
                }
                // Orientation sits in the top bar and Tt in the dock, as in the reader (owner, 21 December 2026).
                BarCircle(chrome, menuString(if (isLandscape) R.string.ui_switch_to_portrait else R.string.ui_switch_to_landscape),
                    "viewer-orientation", onToggleOrientation) {
                    Icon(if (isLandscape) Icons.Filled.StayCurrentPortrait else Icons.Filled.StayCurrentLandscape, null,
                        Modifier.size(20.dp), tint = scheme.onSurface)
                }
                if (onSearch != null) BarCircle(chrome, menuString(R.string.ui_search), "viewer-search", onSearch) {
                    Icon(Icons.Outlined.Search, null, Modifier.size(20.dp), tint = scheme.onSurface)
                }
                BarCircle(chrome, menuString(R.string.ui_more), "viewer-more", onMore) {
                    Icon(Icons.Outlined.Pending, null, Modifier.size(20.dp), tint = scheme.onSurface)
                }
                // Landscape only, set a little apart, as in the reader (owner, 23 December 2026).
                if (isLandscape) {
                    androidx.compose.foundation.layout.Spacer(Modifier.width(4.dp))
                    BarCircle(chrome, menuString(R.string.ui_text), "viewer-text", onText) {
                        Icon(painterResource(R.drawable.ic_m3_book), null, Modifier.size(20.dp), tint = scheme.onSurface)
                    }
                    BarCircle(chrome, menuString(R.string.reader_dock_tools), "viewer-tt", onTextSettings) {
                        Icon(Icons.Outlined.TextFields, null, Modifier.size(20.dp), tint = scheme.onSurface)
                    }
                }
            }
        }
    }
}

/**
 * Liquid Glass top bars (owner, 21 December 2026): the bar was clear glass with the app theme's text colour, so on a
 * light page under a dark theme the title vanished, and the status bar showed as a black strip. The bar is now glass
 * tinted from the page and a touch of the theme's accent, and its ink is whichever of near-black or near-white reads
 * on that tint. Null outside Liquid Glass or when the page colour is not known.
 */
@Composable
internal fun tintedGlassBar(pageColor: Color): Pair<Color, Color>? {
    if (!com.veritas.reader.ui.kit.VernMaterial.glass() || pageColor == Color.Unspecified) return null
    val tint = androidx.compose.ui.graphics.lerp(pageColor.copy(alpha = 1f), MaterialTheme.colorScheme.primary, .10f)
    val ink = if (tint.luminance() > .45f) Color(0xFF1B1B1F) else Color(0xFFF2F1F6)
    return tint.copy(alpha = .86f) to ink
}

/** A header button: the dock's round button in the active look (raised, glass or tonal), a little smaller. */
@Composable
internal fun BarCircle(chrome: DockChrome, label: String, tag: String?, onClick: () -> Unit, modifier: Modifier = Modifier,
    content: @Composable () -> Unit) =
    DockCircle(onClick, chrome, label, modifier.size(42.dp).then(if (tag != null) Modifier.testTag(tag) else Modifier), content)

/**
 * The viewer's dock (owner, 15 December 2026): play, the Original | Listen pill (Listen opens the Listen page), the
 * reader's text, and Tt (orientation is in the top bar). Full screen is a tap on the page, so it has no button.
 */
@Composable
internal fun ViewerDock(
    isPlaying: Boolean,
    isPreparing: Boolean,
    pageLabel: String,
    canGoPrevious: Boolean,
    canGoNext: Boolean,
    isLandscape: Boolean,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onListen: () -> Unit,
    onText: () -> Unit,
    onTextSettings: () -> Unit,
    modifier: Modifier = Modifier,
    /** Landscape: the dock stands upright at the right edge, with Text and Tt in the top bar ([ViewerTopBar]). */
    vertical: Boolean = false,
    /** "12/40" for the upright dock's narrow page capsule. */
    compactPageLabel: String = pageLabel
) {
    val scheme = MaterialTheme.colorScheme
    val chrome = rememberDockChrome()
    val onDock = scheme.onSurface
    if (vertical) {
        DockRail(isPlaying || isPreparing, compactPageLabel, canGoPrevious, canGoNext, onPrevious, onNext, chrome,
            modifier.testTag("viewer-dock")) {
            UprightModePill(
                position = 0f,
                first = Triple(androidx.compose.ui.graphics.vector.rememberVectorPainter(androidx.compose.material.icons.Icons.Outlined.Description),
                    menuString(R.string.ui_original), true),
                second = Triple(androidx.compose.ui.graphics.vector.rememberVectorPainter(androidx.compose.material.icons.Icons.Filled.Headphones),
                    menuString(R.string.ui_listen), false),
                onFirst = {}, onSecond = onListen, chrome = chrome,
                modifier = Modifier.width(48.dp).height(112.dp),
                tags = "viewer-mode-original" to "viewer-mode-listen"
            )
            DockPlayButton(isPlaying, isPreparing, chrome, onPlayPause, Modifier.testTag("viewer-play"))
        }
        return
    }
    val insets = WindowInsets.navigationBars.union(WindowInsets.displayCutout.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
    Box(modifier.fillMaxWidth().windowInsetsPadding(insets).padding(horizontal = 16.dp, vertical = 10.dp).testTag("viewer-dock"),
        contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 440.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AnimatedVisibility(isPlaying || isPreparing,
                enter = fadeIn(VeritasMotion.effectsFast()) + slideInVertically(VeritasMotion.spatialFast()) { it / 2 },
                exit = fadeOut(VeritasMotion.effectsFast()) + slideOutVertically(VeritasMotion.spatialFast()) { it / 2 }) {
                Row(Modifier.fillMaxWidth(.62f).height(40.dp).dockSurface(CircleShape, chrome).padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onPrevious, enabled = canGoPrevious) {
                        Icon(painterResource(R.drawable.ic_m3_chevron_left), menuString(R.string.ui_previous),
                            tint = onDock.copy(alpha = if (canGoPrevious) 1f else .35f), modifier = Modifier.size(20.dp))
                    }
                    Text(pageLabel, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = onDock.copy(alpha = .85f),
                        maxLines = 1, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    IconButton(onClick = onNext, enabled = canGoNext) {
                        Icon(painterResource(R.drawable.ic_m3_chevron_right), menuString(R.string.ui_next),
                            tint = onDock.copy(alpha = if (canGoNext) 1f else .35f), modifier = Modifier.size(20.dp))
                    }
                }
            }
            Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DockPlayButton(isPlaying, isPreparing, chrome, onPlayPause, Modifier.testTag("viewer-play"))
                OriginalListenPill(onListen, chrome, Modifier.weight(1f).fillMaxHeight())
                DockCircle(onText, chrome, menuString(R.string.ui_text), Modifier.testTag("viewer-text")) {
                    Icon(painterResource(R.drawable.ic_m3_book), null, tint = onDock, modifier = Modifier.size(20.dp))
                }
                DockCircle(onTextSettings, chrome, menuString(R.string.reader_dock_tools), Modifier.testTag("viewer-tt")) {
                    Icon(Icons.Outlined.TextFields, null, tint = onDock, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

/** Original | Listen, as the reader's Read | Listen pill: Original is where you are, Listen opens the Listen page. */
@Composable
private fun OriginalListenPill(onListen: () -> Unit, chrome: DockChrome, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    BoxWithConstraints(modifier.dockSurface(CircleShape, chrome).padding(4.dp)) {
        Box(Modifier.width(maxWidth / 2).fillMaxHeight().clip(CircleShape).background(scheme.primary))
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                Text(menuString(R.string.ui_original), color = scheme.onPrimary, style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
            Box(Modifier.weight(1f).fillMaxHeight().clip(CircleShape).clickable(onClick = onListen).testTag("viewer-mode-listen"),
                contentAlignment = Alignment.Center) {
                Text(menuString(R.string.ui_listen), color = scheme.onSurface.copy(alpha = .75f), style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
        }
    }
}

/** What the viewer's Tt sheet can change; a null section is not shown for this document. */
internal class ViewerSettings(
    val paperTone: PaperToneMode,
    val onPaperTone: (PaperToneMode) -> Unit,
    /** Pages one under the other instead of side by side. */
    val scrolling: Boolean,
    val onScrolling: (Boolean) -> Unit,
    /** Null where pages cannot have effects (the PDF viewer draws its own pages). */
    val pageEffect: String?,
    val onPageEffect: (String) -> Unit = {},
    val onBookmarks: () -> Unit,
    val onBookNotes: () -> Unit,
    val zoomPercent: Int? = null,
    val onZoomOut: () -> Unit = {},
    val onZoomIn: () -> Unit = {},
    val onFitWidth: () -> Unit = {},
    val rate: Float,
    val pitch: Float,
    val onRate: (Float) -> Unit,
    val onPitch: (Float) -> Unit,
    val onOpenVoices: () -> Unit,
    val voiceLabel: String = ""
)

/**
 * The viewer's Tt sheet, laid out as the reader's (owner, 15 December 2026): the icon row (paper tone, bookmarks, book
 * notes), Scrolling beside Page effects, zoom for documents, speed and pitch, and the voice list.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun ViewerTextSheet(settings: ViewerSettings, onDismiss: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    fun closeThen(action: () -> Unit) {
        scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss(); action() }
    }
    com.veritas.reader.ui.kit.ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = scheme.surface) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 20.dp)
            .testTag("viewer-tt-sheet"), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                SheetIcon(Icons.Outlined.BookmarkBorder, hueIndex = 3, label = menuString(R.string.ui_bookmarks)) { closeThen(settings.onBookmarks) }
                SheetIcon(Icons.Outlined.EditNote, hueIndex = 2, label = menuString(R.string.reader_dock_book_notes)) { closeThen(settings.onBookNotes) }
            }
            PaperToneSwatches(settings.paperTone, settings.onPaperTone)
            SheetGroup {
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(SheetGroupSeam)) {
                    SheetRow(menuString(R.string.reader_dock_scrolling), Modifier.weight(1f).fillMaxHeight(),
                        onClick = { settings.onScrolling(!settings.scrolling) }) {
                        com.veritas.reader.ui.kit.Switch(checked = settings.scrolling, onCheckedChange = settings.onScrolling,
                            modifier = Modifier.testTag("viewer-sheet-scrolling"))
                    }
                    var effectsOpen by remember { mutableStateOf(false) }
                    val effect = settings.pageEffect
                    if (effect != null) SheetRow(menuString(R.string.reader_dock_page_effects), Modifier.weight(1f).fillMaxHeight(),
                        enabled = !settings.scrolling, onClick = { effectsOpen = true }) {
                        Box {
                            SheetChevron()
                            com.veritas.reader.ui.kit.DropdownMenu(expanded = effectsOpen, onDismissRequest = { effectsOpen = false }) {
                                pageEffects.forEach { (id, title) ->
                                    com.veritas.reader.ui.kit.DropdownMenuItem(
                                        text = { Text(localizedUiValue(title)) },
                                        trailingIcon = if (effect == id) ({ Icon(Icons.Filled.Check, contentDescription = null) }) else null,
                                        onClick = { effectsOpen = false; settings.onPageEffect(id) }
                                    )
                                }
                            }
                        }
                    }
                }
                settings.zoomPercent?.let { zoom ->
                    Row(Modifier.fillMaxWidth().sheetRow().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(menuString(R.string.vw_zoom), Modifier.weight(1f).padding(start = 8.dp), style = MaterialTheme.typography.bodyLarge)
                        IconButton(onClick = settings.onZoomOut) { Icon(Icons.Filled.Remove, menuString(R.string.vw_zoom_out)) }
                        Text("$zoom%", style = MaterialTheme.typography.titleSmall)
                        IconButton(onClick = settings.onZoomIn) { Icon(Icons.Filled.Add, menuString(R.string.vw_zoom_in)) }
                        TextButton(onClick = settings.onFitWidth) { Text(menuString(R.string.vw_fit_width)) }
                    }
                }
            }
            SpeedPitchGroup(settings.rate, settings.pitch, settings.onRate, settings.onPitch)
            TextButton(onClick = { closeThen(settings.onOpenVoices) }, modifier = Modifier.align(Alignment.CenterHorizontally).testTag("viewer-open-voice-list")) {
                Icon(Icons.Outlined.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(18.dp))
                androidx.compose.foundation.layout.Spacer(Modifier.width(8.dp))
                Text(menuString(R.string.reader_dock_voice_list))
                if (settings.voiceLabel.isNotBlank()) Text("  ·  ${settings.voiceLabel}", color = scheme.onSurfaceVariant, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 160.dp))
            }
        }
    }
}

/** One line of the viewer's ⋯ sheet. */
internal class ViewerAction(val label: String, val icon: Int, val tag: String, val detail: String? = null, val onClick: () -> Unit)

/** The viewer's ⋯ sheet: jumping, contents, sync, details and opening elsewhere. */
@Composable
internal fun ViewerMoreSheet(actions: List<ViewerAction>, onDismiss: () -> Unit) {
    PagedSheet("viewer-more-sheet", Unit, onBack = null, onDismiss = onDismiss) {
        SheetHeader(menuString(R.string.ui_more))
        SheetGroup {
            actions.forEach { action ->
                SheetItem(action.label, action.detail, Modifier.testTag(action.tag),
                    leading = { Icon(painterResource(action.icon), null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                    onClick = { onDismiss(); action.onClick() })
            }
        }
    }
}

/** Slides a bar off its edge when hidden, as the reader's bars do. */
@Composable
internal fun Modifier.viewerBarSlide(visible: Boolean, fromTop: Boolean, fromEnd: Boolean = false): Modifier {
    val offset by animateFloatAsState(if (visible) 0f else 1f, VeritasMotion.spatial(), label = "viewerBar")
    val alpha by animateFloatAsState(if (visible) 1f else 0f, VeritasMotion.effectsFast(), label = "viewerBarAlpha")
    // The upright dock (landscape) leaves to the right, the others up or down.
    return graphicsLayer {
        if (fromEnd) translationX = offset * size.width else translationY = offset * size.height * (if (fromTop) -1f else 1f)
        this.alpha = alpha
    }
}
