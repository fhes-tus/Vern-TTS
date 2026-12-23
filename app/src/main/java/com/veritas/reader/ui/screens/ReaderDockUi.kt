package com.veritas.reader.ui.screens

import com.veritas.reader.ui.kit.glassTravel
import com.veritas.reader.ui.kit.glassPane
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.ui.semantics.selected
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.StayCurrentLandscape
import androidx.compose.material.icons.filled.StayCurrentPortrait
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.WaterDrop
import com.veritas.reader.ui.kit.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veritas.reader.PaperToneMode
import com.veritas.reader.PlaybackControlIcon
import com.veritas.reader.R
import com.veritas.reader.vernActivity
import com.veritas.reader.ReaderMode
import com.veritas.reader.ReaderSettings
import com.veritas.reader.TtsVoiceOption
import com.veritas.reader.VoiceSettings
import com.veritas.reader.ui.OnboardingController
import com.veritas.reader.ui.VeritasUiFont
import com.veritas.reader.ui.fontFamily
import androidx.compose.runtime.produceState
import com.veritas.reader.VoiceManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.text.style.TextAlign
import com.veritas.reader.DOWNLOADED_FONT_PREFIX
import com.veritas.reader.FontPreviews
import com.veritas.reader.GitHubFontLibrary
import com.veritas.reader.ReaderFontStore
import com.veritas.reader.readerFontFamily
import com.veritas.reader.readerFontName
import com.veritas.reader.readerTextFontId
import kotlinx.coroutines.launch
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.layout.fillMaxSize
import com.veritas.reader.LocalVeritasBackdrop
import com.veritas.reader.VeritasPackStyle
import com.veritas.reader.isDeviceGlassCapable
import com.veritas.reader.veritasPlayerGlassBackdrop
import com.veritas.reader.ui.VeritasMotion
import com.veritas.reader.ui.animateVeritasItem
import androidx.compose.animation.togetherWith
import com.veritas.reader.labelRes
import com.veritas.reader.next
import androidx.compose.runtime.collectAsState
import java.util.Locale
import kotlin.math.roundToInt
import com.veritas.reader.ui.kit.DropdownMenu
import com.veritas.reader.ui.kit.ModalBottomSheet
import com.veritas.reader.ui.kit.OutlinedTextField
import com.veritas.reader.ui.kit.Slider
import com.veritas.reader.ui.kit.Surface
import com.veritas.reader.ui.kit.Switch
import com.veritas.reader.ui.kit.TextButton
import com.veritas.reader.ui.kit.vernCard
import com.veritas.reader.ui.kit.VernMaterial

/*
 * Reader bottom dock (design-refs/reader/02 + 04):
 *   [ Play ] [ Read | Listen ] [ Original ] [ Tt ]   (orientation is in the top bar, owner 21 December 2026)
 * While playing, a slim back / forward bar slides in directly above it.
 */
@Composable
internal fun ReaderDock(
    isPlaying: Boolean,
    isPreparing: Boolean,
    readerMode: ReaderMode,
    pageIndex: Int,
    pageCount: Int,
    sleepTimer: com.veritas.reader.VeritasSleepTimerSnapshot?,
    canGoPrevious: Boolean,
    canGoNext: Boolean,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onModeChange: (ReaderMode) -> Unit,
    onOpenTools: () -> Unit,
    modifier: Modifier = Modifier,
    /** Landscape: the same buttons stand upright at the right edge (owner, 16 December 2026). */
    vertical: Boolean = false
) {
    val scheme = MaterialTheme.colorScheme
    val chrome = rememberDockChrome()
    val onDock = scheme.onSurface
    if (vertical) {
        DockRail(
            playing = isPlaying || isPreparing,
            pageLabel = compactPageLabel(pageIndex, pageCount),
            canGoPrevious = canGoPrevious, canGoNext = canGoNext, onPrevious = onPrevious, onNext = onNext,
            chrome = chrome, modifier = modifier.testTag("reader-dock-rail")
        ) {
            // Owner, 22 December 2026: Play under Read | Listen; Original and Tt are in the top bar (ReaderTopAppBar).
            TeachButton(VernTip.READ_LISTEN) { ReadListenPill(readerMode, onModeChange, Modifier.width(48.dp).height(112.dp), chrome, vertical = true) }
            TeachButton(VernTip.PLAY) { DockPlayButton(isPlaying, isPreparing, chrome, onPlayPause, Modifier.testTag("reader-dock-play")) }
        }
        return
    }
    val safeInsets = WindowInsets.navigationBars.union(
        WindowInsets.displayCutout.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(safeInsets)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.widthIn(max = 440.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AnimatedVisibility(
                visible = isPlaying || isPreparing,
                enter = fadeIn(VeritasMotion.effectsFast()) + slideInVertically(VeritasMotion.spatialFast()) { it / 2 } +
                    androidx.compose.animation.scaleIn(VeritasMotion.spatialFast(), initialScale = .92f),
                exit = fadeOut(VeritasMotion.effectsFast()) + slideOutVertically(VeritasMotion.spatialFast()) { it / 2 } +
                    androidx.compose.animation.scaleOut(VeritasMotion.spatialFast(), targetScale = .92f)
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth(0.62f).height(40.dp)
                        .dockSurface(CircleShape, chrome)
                        .testTag("reader-playback-bar")
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onPrevious, enabled = canGoPrevious) {
                            Icon(
                                painterResource(R.drawable.ic_m3_chevron_left),
                                contentDescription = menuString(R.string.ui_previous),
                                tint = onDock.copy(alpha = if (canGoPrevious) 1f else .35f),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        // Page position, plus the sleep timer's time left while one is running.
                        var now by remember { mutableStateOf(System.currentTimeMillis()) }
                        LaunchedEffect(sleepTimer) {
                            while (sleepTimer != null && sleepTimer.isActive(now)) {
                                kotlinx.coroutines.delay(1_000)
                                now = System.currentTimeMillis()
                            }
                        }
                        val pageLabel = menuString(R.string.reader_dock_page, localizedUiValue(pageIndex + 1), localizedUiValue(pageCount.coerceAtLeast(1)))
                        val timerLabel = when {
                            sleepTimer == null || !sleepTimer.isActive(now) -> null
                            sleepTimer.stopAtEndOfSection -> menuString(R.string.reader_dock_timer_end_of_section)
                            else -> menuString(
                                R.string.reader_dock_timer_left,
                                com.veritas.reader.VeritasSleepTimerFormatter.formatRemaining(androidx.compose.ui.platform.LocalContext.current, sleepTimer.remainingMillis(now))
                            )
                        }
                        Text(
                            listOfNotNull(pageLabel, timerLabel).joinToString("  ·  "),
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            color = onDock.copy(alpha = .85f),
                            modifier = Modifier.weight(1f).padding(horizontal = 4.dp).testTag("reader-playback-label")
                        )
                        IconButton(onClick = onNext, enabled = canGoNext) {
                            Icon(
                                painterResource(R.drawable.ic_m3_chevron_right),
                                contentDescription = menuString(R.string.ui_next),
                                tint = onDock.copy(alpha = if (canGoNext) 1f else .35f),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Play is the dock's own circle with the icon in the theme's accent (owner, 15 December 2026;
                // it was an accent circle with a light icon).
                TeachButton(VernTip.PLAY) { DockPlayButton(isPlaying, isPreparing, chrome, onPlayPause, Modifier.testTag("reader-dock-play")) }

                TeachButton(VernTip.READ_LISTEN, modifier = Modifier.weight(1f).fillMaxHeight()) { ReadListenPill(readerMode, onModeChange, chrome = chrome) }

                // Owner, 21 December 2026: Original here, Tt in the last slot, orientation in the top bar.
                TeachButton(VernTip.ORIGINAL_BUTTON) {
                    DockCircle(
                        onClick = { onModeChange(ReaderMode.ORIGINAL) },
                        chrome = chrome,
                        contentDescription = menuString(R.string.ui_original),
                        modifier = Modifier.testTag("reader-dock-original")
                    ) {
                        Icon(Icons.Outlined.Description, contentDescription = null, tint = onDock, modifier = Modifier.size(20.dp))
                    }
                }

                TeachButton(VernTip.TOOLS, VernTip.FONTS, VernTip.PAGE_EFFECTS, VernTip.SPEED_READER) {
                    DockCircle(
                        onClick = onOpenTools,
                        chrome = chrome,
                        contentDescription = menuString(R.string.reader_dock_tools),
                        modifier = Modifier.testTag("reader-dock-tools")
                    ) {
                        Icon(Icons.Outlined.TextFields, contentDescription = null, tint = onDock, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}

/** (is landscape, switch to the other orientation) for the reader's orientation button. */
@Composable
internal fun rememberOrientationToggle(): Pair<Boolean, () -> Unit> {
    val now = LocalConfiguration.current.orientation
    return (now == android.content.res.Configuration.ORIENTATION_LANDSCAPE) to { bookOrientation = turnedOver(now) }
}

/** What a rotate button asks for when the screen stands as [now]. */
internal fun turnedOver(now: Int): Int {
    if (turnedFrom == null) turnedFrom = now
    return if (now == android.content.res.Configuration.ORIENTATION_LANDSCAPE)
        android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
}

/** How the reader turned the open book with its rotate button. */
private var bookOrientation by androidx.compose.runtime.mutableIntStateOf(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED)

/** How the screen stood before a rotate button here or in the PDF viewer turned it. */
private var turnedFrom: Int? = null

/**
 * The rotate button turns the open book only (owner, 23 December 2026). The phone's own rotation rules every other
 * screen: while a full page such as Settings lies over the book, and from the moment the book closes.
 */
@Composable
internal fun BookOrientationEffect(bookOpen: Boolean) {
    val activity = LocalContext.current.vernActivity() ?: return
    val covered = com.veritas.reader.ui.rememberPageOver()
    val free = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    // The PDF viewer is an activity of its own, so coming back from it counts too.
    val inFront = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState().value
        .isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
    LaunchedEffect(bookOpen, covered, bookOrientation, inFront) {
        if (!inFront) return@LaunchedEffect
        if (!bookOpen) bookOrientation = free
        if (!covered && bookOrientation != free) {
            activity.requestedOrientation = bookOrientation
            return@LaunchedEffect
        }
        // Only let go, a phone lying flat stays turned: Android has no direction to go by. So it is turned back first.
        val from = turnedFrom ?: return@LaunchedEffect
        activity.requestedOrientation = if (from == android.content.res.Configuration.ORIENTATION_LANDSCAPE)
            android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        kotlinx.coroutines.withTimeoutOrNull(1000) { while (activity.resources.configuration.orientation != from) kotlinx.coroutines.delay(50) }
        kotlinx.coroutines.delay(500)
        activity.requestedOrientation = free
        if (bookOrientation == free) turnedFrom = null
    }
}

/** True in landscape, where the docks stand upright at the right edge (owner, 16 December 2026). */
@Composable
internal fun dockAsRail(): Boolean =
    LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE

/** Room a page leaves at its right edge for the upright dock: the 48 dp buttons and their margins. */
internal val DockRailSpace = 76.dp

/** "12/40" in the language's digits, for the upright dock's narrow page capsule. */
@Composable
internal fun compactPageLabel(pageIndex: Int, pageCount: Int): String =
    localizedUiValue(pageIndex + 1) + "/" + localizedUiValue(pageCount.coerceAtLeast(1))

/**
 * The dock standing upright at the right edge, vertically centred: its buttons one under the other, and while
 * something plays a slim capsule beside them with previous, the page and next, as the horizontal dock's bar above.
 */
@Composable
internal fun DockRail(
    playing: Boolean,
    pageLabel: String,
    canGoPrevious: Boolean,
    canGoNext: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    chrome: DockChrome,
    modifier: Modifier = Modifier,
    buttons: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit
) {
    val onDock = MaterialTheme.colorScheme.onSurface
    val insets = WindowInsets.navigationBars.union(WindowInsets.displayCutout)
        .only(WindowInsetsSides.End + WindowInsetsSides.Vertical)
    Row(
        modifier.fillMaxHeight().windowInsetsPadding(insets).padding(end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        AnimatedVisibility(
            visible = playing,
            enter = fadeIn(VeritasMotion.effectsFast()) + androidx.compose.animation.slideInHorizontally(VeritasMotion.spatialFast()) { it / 2 },
            exit = fadeOut(VeritasMotion.effectsFast()) + androidx.compose.animation.slideOutHorizontally(VeritasMotion.spatialFast()) { it / 2 }
        ) {
            Column(
                Modifier.width(44.dp).dockSurface(CircleShape, chrome).padding(vertical = 4.dp).testTag("dock-rail-playback"),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                IconButton(onClick = onPrevious, enabled = canGoPrevious) {
                    Icon(painterResource(R.drawable.ic_m3_chevron_left), menuString(R.string.ui_previous),
                        tint = onDock.copy(alpha = if (canGoPrevious) 1f else .35f), modifier = Modifier.size(20.dp).graphicsLayer { rotationZ = 90f })
                }
                Text(pageLabel, style = MaterialTheme.typography.labelSmall, color = onDock.copy(alpha = .85f), maxLines = 1,
                    textAlign = TextAlign.Center, modifier = Modifier.padding(vertical = 2.dp))
                IconButton(onClick = onNext, enabled = canGoNext) {
                    Icon(painterResource(R.drawable.ic_m3_chevron_right), menuString(R.string.ui_next),
                        tint = onDock.copy(alpha = if (canGoNext) 1f else .35f), modifier = Modifier.size(20.dp).graphicsLayer { rotationZ = 90f })
                }
            }
        }
        Column(
            Modifier.width(48.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = buttons
        )
    }
}

/** Dock chrome: frosted glass where the pack and device allow it, otherwise a card in the current pack. */
internal data class DockChrome(
    val glass: Boolean,
    val fill: androidx.compose.ui.graphics.Color,
    val elevation: androidx.compose.ui.unit.Dp,
    /** Liquid Glass without a picture to blur (the PDF viewer draws its pages outside Compose): a glass pane instead. */
    val paneGlass: Boolean = false
)

@Composable
internal fun rememberDockChrome(): DockChrome {
    val glassPack = VeritasPackStyle.glassChromeEnabled() && isDeviceGlassCapable()
    val glass = glassPack && LocalVeritasBackdrop.current != null
    return DockChrome(
        glass = glass,
        paneGlass = glassPack && !glass,
        fill = VernCard.color(),
        elevation = if (glass) 0.dp else VeritasPackStyle.chromeElevation(VeritasPackStyle.currentPackId())
    )
}

@Composable
internal fun Modifier.dockSurface(shape: androidx.compose.ui.graphics.Shape, chrome: DockChrome): Modifier =
    if (chrome.glass) veritasPlayerGlassBackdrop(shape, true, outline = false)
    // No picture to blur (the PDF viewer draws its pages outside Compose): clear glass that lets the page show
    // through, with the pack's light rim, rather than the near-solid pane it was (owner, 16 December 2026).
    else if (chrome.paneGlass) glassPane(shape, strength = 1.15f, lift = 4.dp)
    else shadow(chrome.elevation, shape).vernCard(shape, chrome.fill, lift = 4.dp)

/** The dock's play button: a [DockCircle] whose play or pause icon is drawn in the theme's accent. */
@Composable
internal fun DockPlayButton(
    isPlaying: Boolean,
    isPreparing: Boolean,
    chrome: DockChrome,
    onPlayPause: () -> Unit,
    modifier: Modifier = Modifier
) {
    val label = menuString(if (isPlaying) R.string.ui_pause else R.string.ui_play)
    // Play and pause are the reader's main action: each has its feel (16 December 2026).
    val haptics = com.veritas.reader.ui.rememberVeritasHaptics()
    DockCircle({ haptics.toggle(!isPlaying); onPlayPause() }, chrome, label, modifier) {
        PlaybackControlIcon(isPlaying, isPreparing, tint = VernMaterial.ink(MaterialTheme.colorScheme.primary, on = chrome.fill), size = 24.dp)
    }
}

@Composable
internal fun DockCircle(
    onClick: () -> Unit,
    chrome: DockChrome,
    contentDescription: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .size(48.dp)
            .dockSurface(CircleShape, chrome)
            .clip(CircleShape)
            .clickable(onClickLabel = contentDescription, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center
    ) { content() }
}

/**
 * Read | Listen segmented pill shared by the reader dock and the Listen page's top bar.
 * The accent indicator slides between the halves on the standard spatial spring.
 */
@Composable
internal fun ReadListenPill(
    readerMode: ReaderMode,
    onModeChange: (ReaderMode) -> Unit,
    modifier: Modifier = Modifier,
    chrome: DockChrome = rememberDockChrome(),
    /** Upright, for the landscape dock: the halves one above the other, shown as icons, since words do not fit. */
    vertical: Boolean = false
) {
    val scheme = MaterialTheme.colorScheme
    val listen = readerMode == ReaderMode.LISTEN
    val position by animateFloatAsState(if (listen) 1f else 0f, VeritasMotion.spatial(), label = "readListenIndicator")
    if (vertical) {
        UprightModePill(
            position = position,
            first = Triple(painterResource(R.drawable.ic_m3_book), menuString(R.string.ui_read), !listen),
            second = Triple(androidx.compose.ui.graphics.vector.rememberVectorPainter(Icons.Filled.Headphones), menuString(R.string.ui_listen), listen),
            onFirst = { if (listen) onModeChange(ReaderMode.TEXT) },
            onSecond = { if (!listen) onModeChange(ReaderMode.LISTEN) },
            chrome = chrome,
            modifier = modifier,
            tags = "reader-dock-mode-${ReaderMode.TEXT.name}" to "reader-dock-mode-${ReaderMode.LISTEN.name}"
        )
        return
    }
    val pillHaptics = com.veritas.reader.ui.rememberVeritasHaptics()
    androidx.compose.foundation.layout.BoxWithConstraints(
        modifier = modifier.dockSurface(CircleShape, chrome).padding(4.dp)
    ) {
        val half = maxWidth / 2
        Box(
            Modifier
                .width(half)
                .fillMaxHeight()
                .graphicsLayer { translationX = position * half.toPx() }
                .then(if (com.veritas.reader.ui.kit.VernMaterial.glass()) Modifier.glassTravel { position } else Modifier)
                .clip(CircleShape)
                .background(scheme.primary)
        )
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            listOf(ReaderMode.TEXT to R.string.ui_read, ReaderMode.LISTEN to R.string.ui_listen).forEach { (mode, label) ->
                val selected = readerMode == mode
                val text by animateColorAsState(
                    if (selected) scheme.onPrimary else scheme.onSurface.copy(alpha = .75f),
                    VeritasMotion.effectsFast(), label = "readListenText"
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .clickable { if (!selected) { pillHaptics.select(); onModeChange(mode) } }
                        .testTag("reader-dock-mode-${mode.name}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        menuString(label),
                        color = text,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/** A two-way pill standing upright: the accent mark slides between the top and bottom halves, each an icon. */
@Composable
internal fun UprightModePill(
    position: Float,
    first: Triple<androidx.compose.ui.graphics.painter.Painter, String, Boolean>,
    second: Triple<androidx.compose.ui.graphics.painter.Painter, String, Boolean>,
    onFirst: () -> Unit,
    onSecond: () -> Unit,
    chrome: DockChrome,
    modifier: Modifier = Modifier,
    tags: Pair<String, String>? = null
) {
    val scheme = MaterialTheme.colorScheme
    val haptics = com.veritas.reader.ui.rememberVeritasHaptics()
    androidx.compose.foundation.layout.BoxWithConstraints(modifier.dockSurface(CircleShape, chrome).padding(4.dp)) {
        val half = maxHeight / 2
        Box(Modifier.height(half).fillMaxWidth().graphicsLayer { translationY = position * half.toPx() }
            .clip(CircleShape).background(scheme.primary))
        Column(Modifier.fillMaxSize()) {
            listOf(Triple(first, onFirst, tags?.first), Triple(second, onSecond, tags?.second)).forEach { (item, action, tag) ->
                val (painter, label, selected) = item
                val tint by animateColorAsState(if (selected) scheme.onPrimary else scheme.onSurface.copy(alpha = .75f),
                    VeritasMotion.effectsFast(), label = "uprightPillIcon")
                Box(
                    Modifier.weight(1f).fillMaxWidth().clip(CircleShape)
                        .clickable(onClickLabel = label) { if (!selected) haptics.select(); action() }
                        .semantics { contentDescription = label; this.selected = selected }
                        .then(if (tag != null) Modifier.testTag(tag) else Modifier),
                    contentAlignment = Alignment.Center
                ) { Icon(painter, null, tint = tint, modifier = Modifier.size(20.dp)) }
            }
        }
    }
}

/** Cycles the reading paper the same way the old top-bar drop did. */
internal fun nextPaperTone(current: PaperToneMode): PaperToneMode = current.next()

private fun paperToneLabel(tone: PaperToneMode): Int = tone.labelRes()

internal val pageEffects = listOf("slide" to "Slide", "flip" to "Page curl", "hinge" to "Light flip", "none" to "None")
private val spacingSteps = listOf(8, 10, 14, 18, 22)

/*
 * The Tt sheet (controls from design-refs/reader/02, filled joined cards from 06):
 *   RSVP · Appearance · Paper · Bookmarks · Book notes
 *   [ A-  |  A+ ]  [ line spacing ]
 *   [ Scrolling  (o) | Page effects > ]
 *   [ Font               Typewriter > ]
 *
 *   [ Speed ———●———                ]
 *   [ Pitch ———●———                ]
 *          Voice list
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReaderControlsSheet(
    readerSettings: ReaderSettings,
    rate: Float,
    pitch: Float,
    voiceSettings: VoiceSettings,
    onDismiss: () -> Unit,
    onReadingSettingsChange: (ReaderSettings) -> Unit,
    onFontSizeChange: (Int) -> Unit,
    onSectionSpacingChange: (Int) -> Unit,
    onPaperToneModeChange: (PaperToneMode) -> Unit,
    onRateChange: (Float) -> Unit,
    onPitchChange: (Float) -> Unit,
    onOpenRsvp: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenBookNotes: () -> Unit,
    onOpenVoiceList: () -> Unit,
    onOpenFonts: () -> Unit
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val sheetScope = rememberCoroutineScope()
    // Slide the sheet away first, then open what was tapped, so sheets hand over instead of popping.
    fun closeThen(action: () -> Unit) {
        sheetScope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss(); action() }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = scheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 20.dp)
                .testTag("reader-controls-sheet"),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                SheetIcon(Icons.Outlined.Bolt, hueIndex = 4, label = menuString(R.string.ui_rsvp_speed_reader)) { VernTips.markSeen(context, VernTip.SPEED_READER); closeThen(onOpenRsvp) }
                SheetIcon(Icons.Outlined.Palette, hueIndex = 1, label = menuString(R.string.ui_appearance)) { closeThen(onOpenAppearance) }
                SheetIcon(Icons.Outlined.BookmarkBorder, hueIndex = 3, label = menuString(R.string.ui_bookmarks)) { closeThen(onOpenBookmarks) }
                SheetIcon(Icons.Outlined.EditNote, hueIndex = 2, label = menuString(R.string.reader_dock_book_notes)) { closeThen(onOpenBookNotes) }
            }
            PaperToneSwatches(PaperToneMode.fromString(readerSettings.paperToneMode), onPaperToneModeChange)

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextSizePair(readerSettings.fontSizeSp, onFontSizeChange, Modifier.weight(1f))
                SheetTile(Modifier.width(72.dp), menuString(R.string.ui_line_spacing), onClick = {
                    val i = spacingSteps.indexOfFirst { it >= readerSettings.sectionSpacingDp }
                    onSectionSpacingChange(spacingSteps[if (i < 0) 0 else (i + 1) % spacingSteps.size])
                }) {
                    LineSpacingGlyph(readerSettings.sectionSpacingDp)
                }
            }

            SheetGroup {
                // Scrolling on the left, Page effects on the right, as the owner placed them.
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(SheetGroupSeam)) {
                    val scrolling = readerSettings.readingLayout == "scroll"
                    SheetRow(menuString(R.string.reader_dock_scrolling), Modifier.weight(1f).fillMaxHeight(), onClick = {
                        onReadingSettingsChange(readerSettings.copy(readingLayout = if (scrolling) "pages" else "scroll"))
                    }) {
                        Switch(
                            checked = scrolling,
                            onCheckedChange = { onReadingSettingsChange(readerSettings.copy(readingLayout = if (it) "scroll" else "pages")) },
                            modifier = Modifier.testTag("reader-sheet-scrolling")
                        )
                    }
                    // Page effects only apply to paged reading, so the card dims while scrolling.
                    var effectsOpen by remember { mutableStateOf(false) }
                    SheetRow(menuString(R.string.reader_dock_page_effects), Modifier.weight(1f).fillMaxHeight(),
                        enabled = !scrolling, onClick = { VernTips.markSeen(context, VernTip.PAGE_EFFECTS); effectsOpen = true }) {
                        Box {
                            SheetChevron()
                            DropdownMenu(expanded = effectsOpen, onDismissRequest = { effectsOpen = false }) {
                                pageEffects.forEach { (id, title) ->
                                    DropdownMenuItem(
                                        text = { Text(title) },
                                        trailingIcon = if (readerSettings.pageTurnStyle == id) {
                                            { Icon(Icons.Filled.Check, contentDescription = null) }
                                        } else null,
                                        onClick = {
                                            effectsOpen = false
                                            onReadingSettingsChange(readerSettings.copy(pageTurnStyle = id))
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
                if (canShowTwoPages()) {
                    val turnPair = { onReadingSettingsChange(readerSettings.copy(twoPages = !readerSettings.twoPages)) }
                    SheetRow(menuString(R.string.reader_two_pages), enabled = readerSettings.readingLayout != "scroll", onClick = turnPair) {
                        Switch(readerSettings.twoPages, { turnPair() }, enabled = readerSettings.readingLayout != "scroll")
                    }
                }
                FontSheetRow(readerSettings.readerTextFontId()) { VernTips.markSeen(context, VernTip.FONTS); closeThen(onOpenFonts) }
            }

            SpeedPitchGroup(rate, pitch, onRateChange, onPitchChange)

            TextButton(
                onClick = { closeThen(onOpenVoiceList) },
                modifier = Modifier.align(Alignment.CenterHorizontally).testTag("reader-open-voice-list")
            ) {
                Icon(Icons.Outlined.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(menuString(R.string.reader_dock_voice_list))
                val voice = voiceSettings.voiceLabel.ifBlank { voiceSettings.voiceName }
                if (voice.isNotBlank()) {
                    Text(
                        "  ·  $voice",
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 160.dp)
                    )
                }
            }
        }
    }
}

/** Three lines whose gaps open and close with the spacing step, so each tap shows its effect. */
@Composable
private fun LineSpacingGlyph(spacingDp: Int) {
    val step = spacingSteps.indexOfFirst { it >= spacingDp }.let { if (it < 0) spacingSteps.lastIndex else it }
    val gap by animateFloatAsState(
        targetValue = 3f + step * 1.6f,
        animationSpec = VeritasMotion.spatial(),
        label = "lineSpacingGap"
    )
    val color = MaterialTheme.colorScheme.onSurface
    Canvas(Modifier.size(width = 32.dp, height = 26.dp)) {
        val g = gap.dp.toPx()
        val stroke = 2.dp.toPx()
        val cy = size.height / 2f
        listOf(-g - stroke, 0f, g + stroke).forEach { dy ->
            drawLine(color, Offset(0f, cy + dy), Offset(size.width, cy + dy), stroke, StrokeCap.Round)
        }
    }
}

/*
 * Font sheet (design-refs/reader/05 + the owner's font list reference): downloads
 * first, then the built-in fonts, each name set in its own face, then "Add fonts",
 * which swaps the sheet to a searchable list of the google/fonts repo on GitHub.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReaderFontSheet(
    selectedFontId: String,
    onBack: () -> Unit,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme
    var revision by remember { mutableIntStateOf(0) }
    val installed = remember(revision) { ReaderFontStore.installed(context) }
    val downloading = remember { mutableStateMapOf<String, Boolean>() }
    var browsing by remember { mutableStateOf(false) }
    val failed = menuString(R.string.reader_fonts_download_failed)

    fun download(id: String, name: String, url: String, select: Boolean) {
        if (downloading[id] == true) return
        downloading[id] = true
        scope.launch {
            runCatching { ReaderFontStore.download(context, id, name, url) }
                .onSuccess { revision++; if (select) onSelect(DOWNLOADED_FONT_PREFIX + id) }
                .onFailure { Toast.makeText(context, failed, Toast.LENGTH_SHORT).show() }
            downloading.remove(id)
        }
    }

    val fontSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
    val fontScope = rememberCoroutineScope()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = fontSheetState,
        containerColor = scheme.surface
    ) {
        if (browsing) {
            GitHubFontBrowser(
                installedIds = installed.map { it.id }.toSet(),
                downloading = downloading,
                onBack = { browsing = false },
                onDownload = { id, name, url -> download(id, name, url, select = true) }
            )
            return@ModalBottomSheet
        }
        val suggestedIds = ReaderFontStore.suggested.map { it.id }.toSet()
        LazyColumn(Modifier.fillMaxWidth().testTag("reader-font-sheet")) {
            item {
                Row(Modifier.padding(horizontal = 12.dp).padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { fontScope.launch { fontSheetState.hide() }.invokeOnCompletion { onBack() } },
                        modifier = Modifier.testTag("reader-font-back")
                    ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = menuString(R.string.ui_back)) }
                    Text(menuString(R.string.ui_font), style = MaterialTheme.typography.titleLarge)
                }
            }
            items(ReaderFontStore.suggested, key = { "s-" + it.id }) { entry ->
                val have = installed.any { it.id == entry.id }
                val size by produceState<Long?>(null, entry.url, have) {
                    if (!have) value = ReaderFontStore.remoteSize(entry.url)
                }
                FontRow(
                    name = entry.name,
                    family = if (have) rememberInstalledFamily(entry.id, revision)
                        else rememberPreviewFamily(entry.name, entry.url.takeUnless { "google/fonts" in it }),
                    selected = selectedFontId == DOWNLOADED_FONT_PREFIX + entry.id,
                    onClick = {
                        if (have) onSelect(DOWNLOADED_FONT_PREFIX + entry.id)
                        else download(entry.id, entry.name, entry.url, select = true)
                    },
                    trailing = {
                        val state = when { downloading[entry.id] == true -> 1; have -> 2; else -> 0 }
                        val fade = VeritasMotion.effectsFast<Float>()
                        androidx.compose.animation.AnimatedContent(
                            targetState = state,
                            transitionSpec = { fadeIn(fade) togetherWith fadeOut(fade) },
                            label = "fontTrailing"
                        ) { st ->
                            when (st) {
                                1 -> Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                                }
                                2 -> DeleteAction {
                                    ReaderFontStore.delete(context, entry.id); revision++
                                    if (selectedFontId == DOWNLOADED_FONT_PREFIX + entry.id) onSelect("")
                                }
                                else -> DownloadAction(size) { download(entry.id, entry.name, entry.url, select = true) }
                            }
                        }
                    }
                )
            }
            items(installed.filter { it.id !in suggestedIds }, key = { "i-" + it.id }) { font ->
                FontRow(
                    name = font.name,
                    family = rememberInstalledFamily(font.id, revision),
                    selected = selectedFontId == DOWNLOADED_FONT_PREFIX + font.id,
                    onClick = { onSelect(DOWNLOADED_FONT_PREFIX + font.id) },
                    trailing = {
                        DeleteAction {
                            ReaderFontStore.delete(context, font.id); revision++
                            if (selectedFontId == DOWNLOADED_FONT_PREFIX + font.id) onSelect("")
                        }
                    }
                )
            }
            items(VeritasUiFont.entries, key = { "b-" + it.id }) { font ->
                FontRow(
                    name = localizedSettingsOption(font.label),
                    family = remember(font) { font.fontFamily() ?: androidx.compose.ui.text.font.FontFamily.Default },
                    selected = VeritasUiFont.fromId(selectedFontId) == font && !selectedFontId.startsWith(DOWNLOADED_FONT_PREFIX),
                    onClick = { onSelect(font.id) },
                    trailing = {}
                )
            }
            item {
                Surface(
                    shape = CircleShape,
                    color = scheme.surfaceContainerHigh,
                    modifier = Modifier
                        .padding(start = 56.dp, top = 12.dp, bottom = 24.dp)
                        .clickable { browsing = true }
                        .testTag("reader-font-add")
                ) {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.AddCircleOutline, contentDescription = null, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(menuString(R.string.reader_fonts_add), style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun FontRow(
    name: String,
    family: androidx.compose.ui.text.font.FontFamily?,
    selected: Boolean,
    onClick: () -> Unit,
    trailing: @Composable () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.width(40.dp), contentAlignment = Alignment.Center) {
            androidx.compose.animation.AnimatedVisibility(
                visible = selected,
                enter = fadeIn(VeritasMotion.effectsFast()) + androidx.compose.animation.scaleIn(VeritasMotion.spatialFast(), initialScale = .6f),
                exit = fadeOut(VeritasMotion.effectsFast())
            ) { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(22.dp)) }
        }
        Text(
            name,
            fontFamily = family,
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        trailing()
    }
}

/** The font's own face for its name, fetched as a tiny preview; null (app font) until it arrives. */
@Composable
private fun rememberPreviewFamily(name: String, fallbackUrl: String? = null): androidx.compose.ui.text.font.FontFamily? {
    val context = LocalContext.current
    val file by produceState<java.io.File?>(null, name) { value = FontPreviews.file(context, name, fallbackUrl) }
    return remember(file) { file?.let { androidx.compose.ui.text.font.FontFamily(androidx.compose.ui.text.font.Font(it)) } }
}

@Composable
private fun rememberInstalledFamily(id: String, revision: Int): androidx.compose.ui.text.font.FontFamily? {
    val context = LocalContext.current
    return remember(id, revision) { readerFontFamily(context, DOWNLOADED_FONT_PREFIX + id) }
}

@Composable
private fun DeleteAction(onClick: () -> Unit) {
    TextButton(onClick = onClick) {
        Text(menuString(R.string.reader_fonts_delete), fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun DownloadAction(sizeBytes: Long?, onClick: () -> Unit) {
    Row(
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(horizontalAlignment = Alignment.End) {
            Text(menuString(R.string.reader_fonts_download), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            if (sizeBytes != null) {
                Text(
                    android.text.format.Formatter.formatShortFileSize(LocalContext.current, sizeBytes),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Icon(Icons.Outlined.FileDownload, contentDescription = null, modifier = Modifier.size(24.dp))
    }
}

@Composable
private fun GitHubFontBrowser(
    installedIds: Set<String>,
    downloading: Map<String, Boolean>,
    onBack: () -> Unit,
    onDownload: (id: String, name: String, url: String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var attempt by remember { mutableIntStateOf(0) }
    var families by remember { mutableStateOf<List<GitHubFontLibrary.Family>?>(null) }
    var error by remember { mutableStateOf(false) }
    LaunchedEffect(attempt) {
        error = false
        runCatching { GitHubFontLibrary.families(context) }
            .onSuccess { families = it }
            .onFailure { error = true }
    }
    var query by remember { mutableStateOf("") }
    val failed = menuString(R.string.reader_fonts_download_failed)
    val shown = remember(families, query) {
        families.orEmpty().filter { query.isBlank() || it.label.contains(query.trim(), ignoreCase = true) }
    }
    LazyColumn(Modifier.fillMaxWidth().testTag("reader-font-browser")) {
        item {
            Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = menuString(R.string.ui_back))
                }
                Column {
                    Text(menuString(R.string.reader_fonts_add), style = MaterialTheme.typography.titleLarge)
                    Text(menuString(R.string.reader_fonts_source), style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                placeholder = { Text(menuString(R.string.reader_fonts_search)) },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)
            )
        }
        when {
            error -> item {
                Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(menuString(R.string.reader_fonts_offline), textAlign = TextAlign.Center)
                    TextButton(onClick = { attempt++ }) { Text(menuString(R.string.reader_fonts_retry)) }
                }
            }
            families == null -> item {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            }
        }
        items(shown, key = { it.path }) { family ->
            val have = family.id in installedIds
            var resolving by remember { mutableStateOf(false) }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = !have && !resolving && downloading[family.id] != true) {
                        resolving = true
                        scope.launch {
                            runCatching { GitHubFontLibrary.resolve(family) }
                                .onSuccess { (name, url) -> onDownload(family.id, name, url) }
                                .onFailure { Toast.makeText(context, failed, Toast.LENGTH_SHORT).show() }
                            resolving = false
                        }
                    }
                    .heightIn(min = 64.dp)
                    .padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    family.label,
                    fontFamily = rememberPreviewFamily(family.label),
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                when {
                    resolving || downloading[family.id] == true ->
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    have -> Icon(Icons.Filled.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    else -> Icon(Icons.Outlined.FileDownload, contentDescription = menuString(R.string.reader_fonts_download),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

/** Voice-type (engine) choices for the voice list, wired to the same view-model actions as Voice & language. */
data class VoiceEngineControls(
    val engines: List<com.veritas.reader.TtsEngineOption> = emptyList(),
    val onEngineSelected: (com.veritas.reader.TtsEngineOption) -> Unit = {},
    val onUseSystemDefault: () -> Unit = {},
    val onRefreshEngines: () -> Unit = {}
)

/** Listen page: speed and pitch, the same sliders as the reader's Tt sheet. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ListenSpeedPitchSheet(
    rate: Float,
    pitch: Float,
    onRateChange: (Float) -> Unit,
    onPitchChange: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 24.dp).testTag("listen-speed-sheet")
        ) {
            SpeedPitchGroup(rate, pitch, onRateChange, onPitchChange)
        }
    }
}

/** Listen page: text size and font, saved separately from the reader's. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ListenTextSheet(
    fontSizeSp: Int,
    fontId: String,
    onFontSizeChange: (Int) -> Unit,
    onOpenFonts: () -> Unit,
    onDismiss: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = scheme.surface) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 24.dp).testTag("listen-text-sheet"),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(menuString(R.string.ui_reading_text_size), style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.weight(1f))
                Text("${fontSizeSp} sp", style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
            }
            TextSizePair(fontSizeSp, onFontSizeChange, Modifier.fillMaxWidth())
            SheetGroup {
                FontSheetRow(fontId) {
                    scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss(); onOpenFonts() }
                }
            }
        }
    }
}

/**
 * Page tones as the pages themselves (owner, 21 December 2026): a row of small pages in each tone's own paper and ink,
 * Aged with its grain, instead of a drop icon that stepped through them with a toast. Tap one to use it.
 */
@Composable
internal fun PaperToneSwatches(current: PaperToneMode, onSelect: (PaperToneMode) -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Row(modifier.fillMaxWidth().testTag("paper-tone-swatches"), horizontalArrangement = Arrangement.SpaceEvenly) {
        PaperToneMode.entries.forEach { tone ->
            val (paper, ink) = com.veritas.reader.readerPaperColors(scheme, tone)
            val selected = tone == current
            val label = menuString(tone.labelRes())
            Column(Modifier.clip(RoundedCornerShape(12.dp)).selectable(selected, role = androidx.compose.ui.semantics.Role.RadioButton) { onSelect(tone) }
                .padding(4.dp).testTag("paper-tone-${tone.name.lowercase()}"),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(width = 46.dp, height = 58.dp)
                    .shadow(if (selected) 4.dp else 1.dp, RoundedCornerShape(8.dp))
                    .clip(RoundedCornerShape(8.dp))
                    .background(paper)
                    .paperTexture(tone)
                    .border(if (selected) 2.5.dp else 1.dp, if (selected) scheme.primary else scheme.outlineVariant, RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center) {
                    Text("Aa", color = ink, style = MaterialTheme.typography.titleMedium, fontFamily = androidx.compose.ui.text.font.FontFamily.Serif)
                }
                Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1,
                    color = if (selected) scheme.onSurface else scheme.onSurfaceVariant,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
            }
        }
    }
}

@Composable
internal fun SheetIcon(icon: ImageVector, label: String, hueIndex: Int = 0, onClick: () -> Unit) {
    // The reader tools in Settings' colourful style (owner, 16 December 2026): a tile of its own colour.
    Box(Modifier.size(52.dp).clip(com.veritas.reader.VeritasPackStyle.compactShape()).clickable(onClickLabel = label, onClick = onClick)
        .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        ColourfulIcon(icon, hueIndex, tile = 44.dp, glyph = 24.dp)
    }
}

/** Small A and large A as one card split down the middle. */
@Composable
private fun TextSizePair(fontSizeSp: Int, onFontSizeChange: (Int) -> Unit, modifier: Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(SheetSeam)) {
        SheetTile(Modifier.weight(1f), menuString(R.string.reader_dock_text_smaller),
            onClick = { onFontSizeChange((fontSizeSp - 1).coerceIn(10, 28)) },
            shape = RoundedCornerShape(
                topStart = SheetTileCorner, bottomStart = SheetTileCorner,
                topEnd = SheetTileInnerCorner, bottomEnd = SheetTileInnerCorner
            )) {
            Text("A", fontSize = 14.sp, fontWeight = FontWeight.Medium)
        }
        SheetTile(Modifier.weight(1f), menuString(R.string.reader_dock_text_larger),
            onClick = { onFontSizeChange((fontSizeSp + 1).coerceIn(10, 28)) },
            shape = RoundedCornerShape(
                topStart = SheetTileInnerCorner, bottomStart = SheetTileInnerCorner,
                topEnd = SheetTileCorner, bottomEnd = SheetTileCorner
            )) {
            Text("A", fontSize = 26.sp, fontWeight = FontWeight.Medium)
        }
    }
}

/** Font row: the current font's name set in its own face, opening the font sheet. */
@Composable
private fun FontSheetRow(fontId: String, onClick: () -> Unit) {
    val context = LocalContext.current
    SheetRow(menuString(R.string.ui_font), onClick = onClick) {
        Text(
            localizedSettingsOption(readerFontName(context, fontId)),
            fontFamily = remember(fontId) { readerFontFamily(context, fontId) },
            fontSize = 17.sp,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 200.dp)
        )
        SheetChevron()
    }
}

@Composable
internal fun SpeedPitchGroup(
    rate: Float,
    pitch: Float,
    onRateChange: (Float) -> Unit,
    onPitchChange: (Float) -> Unit
) {
    SheetGroup {
        SheetSlider(menuString(R.string.ui_speed), "${"%.2f".format(rate)}x", rate, onRateChange, 0.5f..2.5f)
        SheetSlider(menuString(R.string.ui_pitch), "%.2f".format(pitch), pitch, onPitchChange, 0.7f..1.4f)
    }
}

@Composable
private fun SheetSlider(
    label: String,
    valueLabel: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    range: ClosedFloatingPointRange<Float>
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(VernCard.color())
            .padding(start = 8.dp, end = 8.dp, top = 12.dp, bottom = 4.dp)
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Normal)
            Spacer(Modifier.weight(1f))
            Text(valueLabel, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        // Material 3 slider, tuned in 0.01 steps; the − / + buttons nudge by one step.
        fun snap(v: Float) = ((v * 100f).roundToInt() / 100f).coerceIn(range.start, range.endInclusive)
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { onValueChange(snap(value - 0.01f)) }, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Filled.Remove, contentDescription = "$label −0.01", modifier = Modifier.size(18.dp))
            }
            Slider(
                value = value.coerceIn(range.start, range.endInclusive),
                onValueChange = { onValueChange(snap(it)) },
                valueRange = range,
                modifier = Modifier.weight(1f).semantics { contentDescription = label }
            )
            IconButton(onClick = { onValueChange(snap(value + 0.01f)) }, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Filled.Add, contentDescription = "$label +0.01", modifier = Modifier.size(18.dp))
            }
        }
    }
}

/*
 * Voice list sheet. It is a view of the same state Voice & language edits:
 *  - voices = uiState.ttsVoices, the voices of the active voice model (engine),
 *    reloaded when the sheet opens and whenever the active engine changes;
 *  - the chip names that active model; picking a voice goes through the same
 *    onVoiceSelected / saveVoiceSettings path, so both screens stay in step.
 * Language order and the selected-voice test mirror VoiceStudioUi.
 */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun ReaderVoiceListSheet(
    voices: List<TtsVoiceOption>,
    voiceSettings: VoiceSettings,
    loading: Boolean,
    onLoadVoices: () -> Unit,
    onBack: () -> Unit,
    onDismiss: () -> Unit,
    onVoiceSelected: (TtsVoiceOption) -> Unit,
    onPreviewVoice: (TtsVoiceOption) -> Unit,
    onOpenAdvanced: () -> Unit,
    engineControls: VoiceEngineControls = VoiceEngineControls()
) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val displayLocale = LocalConfiguration.current.locales[0]
    val scope = rememberCoroutineScope()
    LaunchedEffect(voiceSettings.enginePackage) { onLoadVoices() }
    LaunchedEffect(Unit) { engineControls.onRefreshEngines() }

    val activeEngine = VoiceManager.engineForVoice(voiceSettings.voiceName) ?: voiceSettings.enginePackage
    val models = remember { com.veritas.reader.tts.VoiceModelManager.availableVoices.associateBy { it.id } }
    val downloads by com.veritas.reader.tts.VoiceModelManager.downloadState.collectAsState()
    var installRevision by remember { mutableIntStateOf(0) }

    // Voice types, in the same order as Voice & language's engine picker.
    val engineOptions = remember(engineControls.engines) {
        listOf(
            com.veritas.reader.TtsEngineOption(VoiceManager.KITTEN, "Kitten"),
            com.veritas.reader.TtsEngineOption(VoiceManager.VERITAS_LITE, "Vern Lite")
        ) + engineControls.engines.filterNot { VoiceManager.isVeritasEngine(it.packageName) }
    }
    // A Vern type with nothing downloaded is browsed here (to download a voice) without
    // switching the active voice away from one that works.
    var browsingEngine by remember { mutableStateOf<String?>(null) }
    val shownEngine = browsingEngine ?: activeEngine
    val browsedVoices by produceState<List<TtsVoiceOption>?>(null, shownEngine, activeEngine, installRevision) {
        value = if (shownEngine != activeEngine && VoiceManager.isVeritasEngine(shownEngine)) {
            withContext(Dispatchers.IO) { VoiceManager.loadVeritasVoices(context.applicationContext, shownEngine) }
        } else null
    }
    fun installed(v: TtsVoiceOption): Boolean =
        models[v.name]?.let { com.veritas.reader.tts.VoiceModelManager.isVoiceInstalled(context, it.id) } ?: true
    val usable = remember(voices, browsedVoices, voiceSettings.showNetworkVoices, installRevision, downloads) {
        (browsedVoices ?: voices)
            .filter { voiceSettings.showNetworkVoices || !it.requiresNetwork }
            .sortedWith(
                compareBy<TtsVoiceOption>(
                    { if (it.localeTag.startsWith("en", ignoreCase = true)) 0 else 1 },
                    { when (it.localeTag.uppercase(Locale.ROOT)) { "EN-US" -> 0; "EN-GB" -> 1; else -> 2 } },
                    { it.localeTag.lowercase(Locale.ROOT) },
                    { if (installed(it)) 0 else 1 },
                    { it.label.lowercase(displayLocale) }
                )
            )
    }
    var pendingDownload by remember { mutableStateOf<com.veritas.reader.tts.OfflineVoiceDescriptor?>(null) }
    pendingDownload?.let { model ->
        com.veritas.reader.VernAlertDialog(
            onDismissRequest = { pendingDownload = null },
            title = { Text(model.name) },
            text = {
                Text(menuString(R.string.settings_get_voice_size,
                    com.veritas.reader.tts.VoiceModelManager.downloadSizeMb(model).toInt()))
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingDownload = null
                    scope.launch {
                        if (com.veritas.reader.tts.VoiceModelManager.downloadVoice(context, model)) {
                            installRevision++
                            engineControls.onRefreshEngines()
                            onLoadVoices()
                        }
                    }
                }) { Text(menuString(R.string.ui_download)) }
            },
            dismissButton = { TextButton(onClick = { pendingDownload = null }) { Text(menuString(R.string.ui_cancel)) } }
        )
    }
    val languages = remember(usable) { usable.map { it.localeTag }.distinct() }
    var browsing by remember { mutableStateOf<String?>(null) }
    val language = listOfNotNull(browsing, voiceSettings.localeTag.takeIf { it.isNotBlank() }, displayLocale.toLanguageTag())
        .firstOrNull { it in languages } ?: languages.firstOrNull().orEmpty()
    val shown = remember(usable, language) { usable.filter { language.isBlank() || it.localeTag == language } }
    val modelLabel = engineOptions.firstOrNull { it.packageName == shownEngine }?.label
        ?: if (shownEngine.isBlank()) menuString(R.string.reader_dock_system_voice)
        else voiceSettings.engineLabel.ifBlank { shownEngine }

    val voiceSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
    val voiceScope = rememberCoroutineScope()
    fun closeThen(action: () -> Unit) {
        voiceScope.launch { voiceSheetState.hide() }.invokeOnCompletion { action() }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = voiceSheetState,
        containerColor = scheme.surface
    ) {
        LazyColumn(Modifier.fillMaxWidth().testTag("reader-voice-list-sheet")) {
            // Pinned: back, the active model and the language stay put while the voices scroll.
            stickyHeader {
                Column(
                    modifier = Modifier.fillMaxWidth().background(scheme.surface).padding(horizontal = 12.dp).padding(bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { closeThen(onBack) }, modifier = Modifier.testTag("reader-voice-list-back")) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = menuString(R.string.ui_back))
                        }
                        Text(menuString(R.string.reader_dock_voice_list), style = MaterialTheme.typography.titleLarge)
                    }
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        var typesOpen by remember { mutableStateOf(false) }
                        Box(Modifier.weight(1f)) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = scheme.secondaryContainer,
                                modifier = Modifier.fillMaxWidth().clickable { typesOpen = true }.testTag("reader-voice-model")
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        modelLabel,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = scheme.onSecondaryContainer,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Icon(Icons.Filled.ArrowDropDown, contentDescription = null, tint = scheme.onSecondaryContainer)
                                }
                            }
                            DropdownMenu(expanded = typesOpen, onDismissRequest = { typesOpen = false }) {
                                DropdownMenuItem(
                                    text = { Text(menuString(R.string.reader_dock_system_voice)) },
                                    trailingIcon = if (shownEngine.isBlank()) { { Icon(Icons.Filled.Check, null) } } else null,
                                    onClick = { typesOpen = false; browsingEngine = null; engineControls.onUseSystemDefault() }
                                )
                                engineOptions.forEach { engine ->
                                    DropdownMenuItem(
                                        text = { Text(engine.label) },
                                        trailingIcon = if (engine.packageName == shownEngine) { { Icon(Icons.Filled.Check, null) } } else null,
                                        onClick = {
                                            typesOpen = false
                                            browsing = null
                                            val nothingInstalled = VoiceManager.isVeritasEngine(engine.packageName) &&
                                                VoiceManager.loadVeritasVoices(context, engine.packageName).none {
                                                    com.veritas.reader.tts.VoiceModelManager.isVoiceInstalled(context, it.name)
                                                }
                                            if (nothingInstalled) {
                                                browsingEngine = engine.packageName
                                            } else {
                                                browsingEngine = null
                                                if (engine.packageName != activeEngine) engineControls.onEngineSelected(engine)
                                            }
                                        }
                                    )
                                }
                            }
                        }
                        var open by remember { mutableStateOf(false) }
                        Box {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = scheme.surfaceContainerHigh,
                                modifier = Modifier.clickable(enabled = languages.isNotEmpty()) { open = true }
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        if (language.isBlank()) menuString(R.string.ui_language) else languageName(language, displayLocale),
                                        style = MaterialTheme.typography.labelLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.widthIn(max = 150.dp)
                                    )
                                    Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
                                }
                            }
                            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                                languages.forEach { tag ->
                                    DropdownMenuItem(
                                        text = { Text(languageName(tag, displayLocale)) },
                                        trailingIcon = if (tag == language) {
                                            { Icon(Icons.Filled.Check, contentDescription = null) }
                                        } else null,
                                        onClick = { browsing = tag; open = false }
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (shown.isEmpty()) {
                item {
                    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        if (loading) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                        else Text(
                            menuString(R.string.reader_dock_no_voices),
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurfaceVariant
                        )
                    }
                }
            }
            items(shown, key = { it.enginePackage + "/" + it.name }) { voice ->
                val selected = activeEngine == voice.enginePackage && voiceSettings.voiceName == voice.name
                val model = models[voice.name]
                val ready = installed(voice)
                val progress = model?.let { com.veritas.reader.tts.VoiceModelManager.stateFor(it.id, downloads) }
                    as? com.veritas.reader.tts.DownloadState.Downloading
                Row(
                    modifier = animateVeritasItem()
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable { if (ready) onVoiceSelected(voice) else if (model != null && progress == null) pendingDownload = model }
                        .padding(start = 20.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            model?.name ?: voice.label.ifBlank { voice.name },
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = when {
                                selected -> scheme.primary
                                ready -> scheme.onSurface
                                else -> scheme.onSurfaceVariant
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        when {
                            progress != null -> Text(
                                if (progress.queued || progress.installing) progress.label else "${progress.percent}%",
                                style = MaterialTheme.typography.labelSmall, color = VernMaterial.ink()
                            )
                            !ready && model != null -> Text(
                                menuString(R.string.settings_get_voice_size, com.veritas.reader.tts.VoiceModelManager.downloadSizeMb(model).toInt()),
                                style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant
                            )
                            voice.requiresNetwork -> Text(menuString(R.string.vc_online), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                        }
                    }
                    when {
                        progress != null -> Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(
                                progress = { (progress.percent / 100f).coerceIn(0f, 1f) },
                                modifier = Modifier.size(22.dp), strokeWidth = 2.dp
                            )
                        }
                        !ready && model != null -> IconButton(onClick = { pendingDownload = model }) {
                            Icon(Icons.Outlined.FileDownload, contentDescription = menuString(R.string.ui_download), tint = scheme.primary)
                        }
                        else -> {
                            if (selected) {
                                Icon(Icons.Filled.Check, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(20.dp))
                            }
                            IconButton(onClick = { onPreviewVoice(voice) }) {
                                Icon(
                                    Icons.Outlined.GraphicEq,
                                    contentDescription = menuString(R.string.reader_dock_preview_voice),
                                    tint = scheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
            item {
                Box(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 16.dp), contentAlignment = Alignment.Center) {
                    TextButton(onClick = { closeThen { onDismiss(); onOpenAdvanced() } }) {
                        Text(menuString(R.string.reader_dock_advanced_voice_settings))
                    }
                }
            }
        }
    }
}

private fun languageName(tag: String, displayLocale: Locale): String =
    Locale.forLanguageTag(tag).getDisplayName(displayLocale).ifBlank { tag }
