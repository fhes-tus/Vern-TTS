package com.veritas.reader.ui.screens

import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import com.veritas.reader.ui.kit.flickLanding
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.draggable
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.res.painterResource
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.ui.graphics.luminance
import androidx.annotation.StringRes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.veritas.reader.BrandMark
import com.veritas.reader.R
import com.veritas.reader.ReaderTrackerSnapshot
import com.veritas.reader.VeritasPackStyle
import com.veritas.reader.VernDialog as Dialog
import com.veritas.reader.ui.VeritasMotion
import com.veritas.reader.ui.kit.VernBar

@Composable
internal fun HomeSidebarDialog(
    name: String,
    snapshot: ReaderTrackerSnapshot,
    onDismiss: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenStats: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenReadingLists: () -> Unit = {},
    onOpenReadingHistory: () -> Unit = {},
    onOpenSyncCenter: () -> Unit = {},
    // Used by the contents-page layout tried on 15 December 2026 (kept in the scratchpad); the old menu ignores them.
    @Suppress("UNUSED_PARAMETER") libraryCount: Int = 0,
    @Suppress("UNUSED_PARAMETER") collectionsCount: Int? = null,
    @Suppress("UNUSED_PARAMETER") historyCount: Int? = null,
    @Suppress("UNUSED_PARAMETER") onRestoreStreak: () -> Unit = {}
) {
    // 0 is away, 1 is open. One value moves the panel and its shade, so a finger can take hold of them at any moment.
    val open = remember { Animatable(0f).apply { updateBounds(0f, 1f) } }
    val scope = rememberCoroutineScope()
    val towardsStart = if (LocalLayoutDirection.current == LayoutDirection.Rtl) 1f else -1f
    val latestDismiss = rememberUpdatedState(onDismiss)
    val still = VeritasMotion.scheme.reduceMotion
    val arrive = if (still) tween<Float>(120) else VeritasMotion.spatial()
    // It ends on reaching the edge, so no spring settles unseen while this window still blocks Home.
    val leave = if (still) tween<Float>(120) else VeritasMotion.spatialFast()
    fun settle(toOpen: Boolean, velocity: Float = 0f) {
        scope.launch {
            open.animateTo(if (toOpen) 1f else 0f, if (toOpen) arrive else leave, velocity)
            if (!toOpen) latestDismiss.value()
        }
    }
    var panelWidth by remember { mutableIntStateOf(1) }
    val closeDrawer = { settle(false) }
    LaunchedEffect(Unit) { settle(true) }
    Dialog(
        onDismissRequest = closeDrawer,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
        animateWindow = false
    ) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            window?.setDimAmount(0f)
        }
        Box(modifier = Modifier.fillMaxSize()) {
            // Scrim backdrop
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = open.value }
                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.60f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { closeDrawer() }
            )

            // Animated Drawer Sheet
            Box(
                Modifier.align(Alignment.CenterStart)
                    .graphicsLayer { if (still) alpha = open.value else translationX = towardsStart * (1f - open.value) * size.width }
                    .onSizeChanged { panelWidth = it.width.coerceAtLeast(1) }
                    // Swiped away the way it came; let go early and it goes back.
                    .draggable(
                        rememberDraggableState { moved -> scope.launch { open.snapTo(open.value - moved * towardsStart / panelWidth) } },
                        Orientation.Horizontal,
                        onDragStopped = { speed ->
                            val pace = -speed * towardsStart / panelWidth
                            settle(flickLanding(open.value, pace, 1) == 1, pace)
                        }
                    )
            ) {
                VernBar(
                    shape = RoundedCornerShape(
                        topEnd = VeritasPackStyle.navigationCornerRadius(),
                        bottomEnd = VeritasPackStyle.navigationCornerRadius(),
                        topStart = 0.dp,
                        bottomStart = 0.dp
                    ),
                    glass = false,
                    ownWindow = true,
                    modifier = Modifier
                        .fillMaxHeight()
                        .widthIn(min = 320.dp, max = 340.dp)
                        .testTag("home-sidebar-sheet")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                            .verticalScroll(rememberScrollState())
                            .padding(vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(24.dp)
                    ) {
                        Row(Modifier.padding(start = PageMargin, end = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                            BrandMark(Modifier.clearAndSetSemantics {}, size = 40.dp)
                            Column(Modifier.weight(1f)) {
                                Text(menuString(R.string.ui_vern), style = MaterialTheme.typography.headlineMedium)
                                if (name.isNotBlank() && name != "Reader") Text(name, style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            IconButton(onClick = closeDrawer) { Icon(Icons.Filled.Close, menuString(R.string.ui_close)) }
                        }
                        ReaderTrackerSidebarCard(snapshot = snapshot, onOpenStats = onOpenStats)
                        Box(Modifier.padding(horizontal = PageMargin)) {
                            SheetGroup {
                                // The same mark as the Library tab in the navigation bar (owner, 16 December 2026).
                                SidebarItem(R.string.l10n_your_library, painterResource(R.drawable.vern_nav_newsstand_filled), 0, onOpenLibrary)
                                SidebarItem(R.string.ui_reading_insights, androidx.compose.ui.graphics.vector.rememberVectorPainter(Icons.Filled.Insights), 1, onOpenStats)
                                SidebarItem(R.string.l10n_reading_history, androidx.compose.ui.graphics.vector.rememberVectorPainter(Icons.Outlined.History), 2, onOpenReadingHistory)
                                SidebarItem(R.string.l10n_sync_backup, androidx.compose.ui.graphics.vector.rememberVectorPainter(Icons.Filled.Sync), 3, onOpenSyncCenter)
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        Row(Modifier.padding(horizontal = PageMargin), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Outlined.Lock, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(menuString(R.string.ui_your_library_stored_locally_vern),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                }
            }
        }
    }

/** What the tablet's rail holds below its tabs once it is widened. */
@Composable
internal fun TabletMenuLinks(snapshot: ReaderTrackerSnapshot, onOpenStats: () -> Unit, onOpenReadingHistory: () -> Unit, onOpenSyncCenter: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        SheetGroup {
            SidebarItem(R.string.ui_reading_insights, androidx.compose.ui.graphics.vector.rememberVectorPainter(Icons.Filled.Insights), 1, onOpenStats)
            SidebarItem(R.string.l10n_reading_history, androidx.compose.ui.graphics.vector.rememberVectorPainter(Icons.Outlined.History), 2, onOpenReadingHistory)
            SidebarItem(R.string.l10n_sync_backup, androidx.compose.ui.graphics.vector.rememberVectorPainter(Icons.Filled.Sync), 3, onOpenSyncCenter)
        }
        ReaderTrackerSidebarCard(snapshot, onOpenStats, inset = false)
    }
}

// The Settings hues (owner liked them, 15 December 2026), so the menu and Settings read as one set.
private val menuHues = listOf(0xFF1A5FD0, 0xFF7A4BE0, 0xFF0D8578, 0xFFC2336B).map { androidx.compose.ui.graphics.Color(it) }
private val menuHuesDark = listOf(0xFF6FA3FF, 0xFFB79BFF, 0xFF5FD0C2, 0xFFFF8DB5).map { androidx.compose.ui.graphics.Color(it) }

/** A menu row with its icon on a tile of its own colour. High Contrast keeps the theme's colours. */
@Composable
private fun SidebarItem(@StringRes title: Int, icon: androidx.compose.ui.graphics.painter.Painter, index: Int, onClick: () -> Unit) = SheetItem(
    menuString(title), leading = {
        val dark = MaterialTheme.colorScheme.background.luminance() < .5f
        val hue = if (com.veritas.reader.ui.kit.VernMaterial.highContrast) MaterialTheme.colorScheme.onSurface
            else (if (dark) menuHuesDark else menuHues)[index % menuHues.size]
        Box(Modifier.size(36.dp).background(hue.copy(alpha = if (dark) .18f else .12f), com.veritas.reader.VeritasPackStyle.compactShape()), Alignment.Center) {
            Icon(icon, null, Modifier.size(20.dp), tint = hue)
        }
    }, onClick = onClick)

/** The week's reading, drawn on the page: the streak, how many books, and the chart. */
@Composable
internal fun ReaderTrackerSidebarCard(snapshot: ReaderTrackerSnapshot, onOpenStats: () -> Unit, inset: Boolean = true) {
    val streak = snapshot.currentStreak
    val tier = when {
        streak >= 30 -> R.string.insights_master_reader
        streak >= 14 -> R.string.insights_habit_champion
        streak >= 7 -> R.string.insights_seven_day_flame
        streak >= 3 -> R.string.insights_consistency_pro
        else -> R.string.insights_daily_habit
    }
    // On a soft card of its own, so the week reads as one thing apart from the menu.
    Box(Modifier.padding(horizontal = if (inset) PageMargin else 0.dp)) { InsightsDetailCard(cardKey = "side-rhythm") {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionHeader(menuString(R.string.ui_reading_rhythm), action = menuString(R.string.ui_insights), onAction = onOpenStats)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (streak >= 2) StreakFlame()
            Text(listOfNotNull(
                if (streak >= 2) menuString(R.string.home_day_streak, localizedUiValue(streak)) else null, menuString(tier),
                menuString(R.string.l10n_dynamic_217, localizedUiValue(snapshot.documentsReadThisWeek))
            ).joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        // Reading and listening, which is what the heading promises; the time the app was open is in Insights.
        WeeklyReadingBarsPager(snapshot.readingWeeks.ifEmpty { snapshot.weeklyHistory }, barHeight = 50.dp, chartLabel = menuString(R.string.ui_reading_rhythm))
    }
    } }
}
