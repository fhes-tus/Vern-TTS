package com.veritas.reader.ui.screens

import androidx.compose.foundation.layout.Row
import com.veritas.reader.ui.animateVeritasItem
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.veritas.reader.SavedDocument
import com.veritas.reader.trackerDateKey
import com.veritas.reader.ui.OnboardingController
import com.veritas.reader.ui.OnboardingStep
import com.veritas.reader.ui.ReaderUi
import java.util.Calendar
import kotlinx.coroutines.delay
import com.veritas.reader.ui.kit.Card
import com.veritas.reader.ui.kit.TextButton

@Composable
internal fun LibraryHomeTab(
    documents: List<SavedDocument>,
    uiState: ReaderUi,
    continueDocument: SavedDocument?,
    homeListState: LazyListState,
    onRefreshMainPage: () -> Unit,
    onOpenDocument: (SavedDocument) -> Unit,
    onClearContinueDocument: (SavedDocument) -> Unit,
    onShowImportSheet: () -> Unit,
    onOpenClassicsCatalog: () -> Unit,
    onDownloadClassicBook: (ClassicBookEntry) -> Unit,
    onBrowseClassicArchive: (String, String, String) -> Unit,
    onCancelClassicBook: (ClassicBookEntry) -> Unit,
    onNavigateToTab: (VeritasHomeTab) -> Unit,
    onShowReadingStatsHome: () -> Unit,
    onGoalMinutesChange: (Int) -> Unit,
    isQueued: (SavedDocument) -> Boolean,
    onToggleFavorite: (SavedDocument) -> Unit,
    onToggleQueue: (SavedDocument) -> Unit,
    onMoveQueueUp: (SavedDocument) -> Unit,
    onMoveQueueDown: (SavedDocument) -> Unit,
    onSetCollection: (SavedDocument) -> Unit,
    onManageLists: (SavedDocument) -> Unit,
    onRenameDocument: (SavedDocument) -> Unit,
    onShowDetails: (SavedDocument) -> Unit,
    onDeleteDocument: (SavedDocument) -> Unit,
    modifier: Modifier = Modifier,
    firstChapter: (@Composable () -> Unit)? = null
) {
    val floatingBottomPadding = LocalHomeBottomPadding.current
    val recentBooks = remember(documents, continueDocument?.id) {
        documents.filterNot { it.id == continueDocument?.id }.sortedByDescending { it.updatedAt }.take(8)
    }
    val tracker = uiState.readerTrackerSnapshot
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val homeVisible = LocalLibraryPageVisible.current
    val context = LocalContext.current
    val greetingPrefs = remember(context) { context.getSharedPreferences("vern_home_greeting", android.content.Context.MODE_PRIVATE) }
    val previousVisit = remember { greetingPrefs.getLong("last_visit", 0L) }
    val welcomeBack = previousVisit > 0 && now - previousVisit >= 36 * 60 * 60 * 1000L
    LaunchedEffect(homeVisible) {
        if (!homeVisible) return@LaunchedEffect
        now = System.currentTimeMillis()
        greetingPrefs.edit().putLong("last_visit", now).apply()
        while (true) {
            delay(60_000)
            val timestamp = System.currentTimeMillis()
            val dateChanged = trackerDateKey(timestamp) != trackerDateKey(now)
            now = timestamp
            if (dateChanged) onRefreshMainPage()
        }
    }
    val todayKey = trackerDateKey(now)
    val weeklyBook = remember(todayKey) { getBookOfTheWeek() }
    var previewClassicBook by remember { mutableStateOf<ClassicBookEntry?>(null) }
    var classicExplorerQuery by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    var showGoalPicker by remember { mutableStateOf(false) }
    val todayMillis = (tracker.readingMillisByDate[todayKey] ?: 0L).coerceAtLeast(0L)
    val weekReadingMillis = remember(todayKey, tracker.readingMillisByDate) {
        val today = Calendar.getInstance().apply { timeInMillis = now }
        val dayIndex = (today.get(Calendar.DAY_OF_WEEK) + 5) % 7
        val monday = (today.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -dayIndex) }
        List(7) { offset ->
            val day = (monday.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, offset) }
            if (offset > dayIndex) 0L else
                (tracker.readingMillisByDate[trackerDateKey(day.timeInMillis)] ?: 0L).coerceAtLeast(0L)
        }
    }
    val readingDaysThisWeek = weekReadingMillis.count { it > 0L }
    val weeklyMillis = weekReadingMillis.sum()
    val goalMinutes = uiState.readerSettings.dailyGoalMinutes
    val hasRecordedActivity = tracker.readingMillisByDate.values.any { it > 0L } || tracker.activeDateKeys.isNotEmpty()
    val showTodayCard = goalMinutes > 0 || hasRecordedActivity
    val showWeeklyPick = documents.isNotEmpty() || uiState.hasCompletedOnboarding ||
            uiState.isHeroContinueDismissed || hasRecordedActivity

    val scheme = MaterialTheme.colorScheme
    val heroColors = com.veritas.reader.veritasHeroColors(
        scheme,
        uiState.readerSettings.vibrantHero,
        preserveAccent = com.veritas.reader.normalizeCustomAccent(uiState.readerSettings.customAccentColor).isNotEmpty() &&
                !uiState.readerSettings.themeId.contains("high_contrast")
    )

    var lastRefreshAt by remember { mutableLongStateOf(0L) }
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val baseGutter = com.veritas.reader.ui.kit.contentGutter(maxWidth, PageMargin, com.veritas.reader.ui.kit.homeWidth())
        val twoCards = maxWidth >= 840.dp && showTodayCard

        LaunchedEffect(firstChapter != null, homeVisible, uiState.showFirstChapterPrompt) {
            if (homeVisible && uiState.showFirstChapterPrompt && firstChapter != null) homeListState.scrollToItem(0)
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(homeListState) {
                    var pull = 0f
                    detectVerticalDragGestures(
                        onDragStart = { pull = 0f },
                        onVerticalDrag = { _, distance ->
                            if (homeListState.firstVisibleItemIndex == 0 && homeListState.firstVisibleItemScrollOffset == 0 && distance > 0) {
                                pull += distance
                            }
                        },
                        onDragEnd = {
                            val timestamp = System.currentTimeMillis()
                            if (pull > 96.dp.toPx() && timestamp - lastRefreshAt > 1200L) {
                                lastRefreshAt = timestamp
                                onRefreshMainPage()
                            }
                            pull = 0f
                        },
                        onDragCancel = { pull = 0f }
                    )
                },
            state = homeListState,
            // Room above the first card for its relief, which the list would otherwise cut off.
            contentPadding = PaddingValues(start = baseGutter, end = baseGutter, top = 16.dp, bottom = floatingBottomPadding + 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (firstChapter != null) {
                item(key = "first-chapter") {
                    firstChapter()
                }
            }

            item(key = "continue") {
                Row(Modifier.fillMaxWidth().staggeredEntrance(1), Arrangement.spacedBy(16.dp)) {
                    Column(Modifier.weight(1.5f)) { VeritasHomeHeroCard(
                        continueDocument,
                        weeklyBook.takeIf { showWeeklyPick },
                        heroColors,
                        onOpenDocument,
                        onClearContinueDocument,
                        onShowImportSheet,
                        onPreviewClassic = { previewClassicBook = it },
                        onShowDetails = onShowDetails
                    ) }
                    if (twoCards) Box(Modifier.weight(1f)) { ReaderTrackerSidebarCard(tracker, onShowReadingStatsHome, inset = false) }
                }
            }
            if (showTodayCard) {
                item(key = "today") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                    ) {
                        HomeTodayLine(
                            todayMillis = todayMillis,
                            goalMinutes = goalMinutes,
                            currentStreak = tracker.currentStreak,
                            onEditGoal = { showGoalPicker = true },
                            onOpenInsights = onShowReadingStatsHome,
                            modifier = Modifier.staggeredEntrance(2)
                        )
                    }
                }
            } else {
                item(key = "goal-prompt") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                    ) {
                        TeachButton(VernTip.DAILY_GOAL) {
                            TextButton(
                                onClick = { showGoalPicker = true },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_set_a_daily_reading_goal))
                            }
                        }
                    }
                }
            }

            if (recentBooks.isNotEmpty()) {
                item(key = "recent-books") {
                    Column(Modifier.fillMaxWidth()) {
                        SectionHeader(menuString(com.veritas.reader.R.string.ui_recent_books), action = menuString(com.veritas.reader.R.string.ui_see_all_2941c5c)) {
                            onNavigateToTab(VeritasHomeTab.LIBRARY)
                        }
                        // The shelf runs off the edge of the page, which shows there is more of it.
                        androidx.compose.foundation.lazy.LazyRow(
                            Modifier.staggeredEntrance(3).fillMaxWidth().layout { measurable, constraints ->
                                val bleed = baseGutter.roundToPx()
                                val placeable = measurable.measure(constraints.copy(maxWidth = constraints.maxWidth + bleed * 2, minWidth = constraints.maxWidth + bleed * 2))
                                layout(constraints.maxWidth, placeable.height) { placeable.place(-bleed, 0) }
                            },
                            state = com.veritas.reader.ui.rememberNewestFirstState(recentBooks.first().id),
                            contentPadding = PaddingValues(horizontal = baseGutter, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(18.dp)
                        ) {
                            items(recentBooks, key = { it.id }, contentType = { "recent-book" }) { doc -> HomeRecentBookGridItem(doc, { onOpenDocument(doc) }, animateVeritasItem().width(112.dp)) { onShowDetails(doc) } }
                        }
                    }
                }
            }

            item(key = "classics") {
                Box(Modifier.fillMaxWidth().staggeredEntrance(4)) {
                    SheetGroup {
                        SheetItem(menuString(com.veritas.reader.R.string.l10n_explore_the_classics), menuString(com.veritas.reader.R.string.l10n_find_your_next_read),
                            leading = { ColourfulIcon(Icons.AutoMirrored.Filled.LibraryBooks, 0) }, onClick = onOpenClassicsCatalog)
                        if (documents.isNotEmpty() || showWeeklyPick) SheetItem(menuString(com.veritas.reader.R.string.ui_add_a_book_or_document),
                            leading = { ColourfulIcon(Icons.Filled.Add, 2) }, onClick = onShowImportSheet)
                    }
                }
            }
        }
    }

    if (showGoalPicker) HomeReadingGoalDialog(goalMinutes, onGoalMinutesChange) { showGoalPicker = false }
    previewClassicBook?.let { book ->
        ClassicBookDetailSheet(
            book = book,
            existingDocuments = documents,
            editionDownloadStates = uiState.classicDownloads,
            downloadState = uiState.classicDownloads[book.id] ?: com.veritas.reader.ClassicDownloadState(),
            onDismiss = { previewClassicBook = null },
            onToggleFavorite = onToggleFavorite,
            onDownloadBook = { selected ->
                if (selected.useBookExplorer) {
                    previewClassicBook = null
                    classicExplorerQuery = "${selected.title} ${selected.author}"
                } else {
                    onDownloadClassicBook(selected)
                }
            },
            onCancelDownload = { onCancelClassicBook(book) },
            onCancelEdition = onCancelClassicBook,
            onOpenBook = { doc ->
                previewClassicBook = null
                onOpenDocument(doc)
            }
        )
    }
    classicExplorerQuery?.let { query ->
        BookExplorerSheet(query, { classicExplorerQuery = null }, onBrowseClassicArchive)
    }
}
