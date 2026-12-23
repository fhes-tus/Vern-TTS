package com.veritas.reader

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.veritas.reader.ui.ReaderUi
import com.veritas.reader.ui.ReaderUiState
import com.veritas.reader.ui.screens.*
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class HomeAndAddedUiTest {
    @get:Rule val rule = createComposeRule()

    @Test fun todayLineSetsChangesAndDisablesTheGoalAndShowsAStreakFromTwoDays() {
        var goal by mutableIntStateOf(0)
        var streak by mutableIntStateOf(1)
        var picking by mutableStateOf(false)
        var insightsOpened = false
        rule.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, 1.5f)) {
                MaterialTheme {
                    Column(Modifier.width(320.dp)) {
                        HomeTodayLine(60_000, goal, streak, { picking = true }, { insightsOpened = true })
                        if (picking) HomeReadingGoalDialog(goal, { goal = it }) { picking = false }
                    }
                }
            }
        }
        val resources = InstrumentationRegistry.getInstrumentation().targetContext.resources
        fun streakLabel() = rule.onNodeWithText(resources.getString(R.string.home_day_streak, "2"))
        streakLabel().assertDoesNotExist()
        rule.onNodeWithText("Set a goal").performClick()
        rule.onNodeWithText("15 minutes a day").performClick()
        assertEquals(15, goal)
        rule.onNodeWithText(resources.getString(R.string.home_today_minutes_of_goal, "1", "15")).performClick()
        rule.onNodeWithText("No goal").performClick()
        assertEquals(0, goal)
        rule.runOnIdle { streak = 2 }
        streakLabel().assertIsDisplayed().performClick()
        assertEquals(true, insightsOpened)
    }

    @Test fun addedSearchCanBeEditedAndClearedWithLargeText() {
        var query by mutableStateOf("")
        rule.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, 1.5f)) {
                MaterialTheme {
                    Column(Modifier.width(320.dp)) {
                        LibrarySearchField(query, { query = it }, "Search added books", Modifier.fillMaxWidth())
                    }
                }
            }
        }
        rule.onNode(hasSetTextAction()).performTextInput("A very long book title")
        assertEquals("A very long book title", query)
        rule.onNodeWithContentDescription("Clear search").assertIsDisplayed().performClick()
        assertEquals("", query)
        rule.onNodeWithText("Search added books").assertIsDisplayed()
    }

    @Test fun addedResetRestoresBooksFromCombinedFilters() {
        var query by mutableStateOf("missing")
        var status by mutableStateOf("Favorites")
        var source by mutableStateOf("PDF")
        var collection by mutableStateOf("Study")
        var readingList by mutableStateOf("missing-list")
        val book = SavedDocument("polish-test", "A book without a cover", "missing.txt", "TXT", 1, 1, 0, 10, 100, "")
        rule.setContent {
            MaterialTheme {
                LibraryBooksTab(
                    documents = listOf(book), queuedDocuments = emptyList(), uiState = ReaderUi(ReaderUiState()),
                    libraryListState = rememberLazyListState(), libraryQuery = query, onLibraryQueryChange = { query = it },
                    statusFilter = status, onStatusFilterChange = { status = it },
                    sourceFilter = source, onSourceFilterChange = { source = it },
                    collectionFilter = collection, onCollectionFilterChange = { collection = it },
                    readingListFilter = readingList, onReadingListFilterChange = { readingList = it },
                    sortMode = "Newest", onSortModeChange = {}, columnCount = 2, libraryViewMode = LibraryViewMode.LIST,
                    onLibraryViewModeChange = {}, selectedDocumentIds = emptySet(), onSelectedDocumentIdsChange = {},
                    onBatchFavoriteDocuments = {}, onBatchQueueDocuments = {}, onShowBatchCollectionDialog = {}, onConfirmBatchDelete = {},
                    onOpenDocument = {}, onDeleteDocument = {}, onToggleQueue = {}, onMoveQueueUp = {}, onMoveQueueDown = {},
                    onToggleFavorite = {}, onRenameDocument = {}, onSetCollection = {}, onShowDetails = {}, onManageLists = {},
                    onImportFile = {}, onOpenReadingLists = {}, onOpenReadingHistory = {}, onSearchLibraryContent = {},
                    onRefreshMainPage = {}, isQueued = { false }
                )
            }
        }
        rule.onNodeWithText("0 of 1 items").assertExists()
        rule.onNodeWithText("No results for “missing”").assertExists()
        rule.onNodeWithText("Reset").performClick()
        rule.onNodeWithText(InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.l10n_dynamic_204, "1")).assertExists()
        rule.onNodeWithText(book.title).assertExists()
        assertEquals(listOf("", "All", "All", "All", "All"), listOf(query, status, source, collection, readingList))
    }
}
