package com.veritas.reader

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.veritas.reader.ui.ReaderUi
import com.veritas.reader.ui.ReaderUiState
import com.veritas.reader.ui.screens.LibraryScreen
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.Before
import org.junit.After

class TabSwipeStabilityUiTest {
    @get:Rule val rule = createComposeRule()
    private var previousAudioId: String? = null
    @Before fun rememberPlaybackIdentity() { previousAudioId = PlaybackStateStore.activeDocumentId }
    @After fun restorePlaybackIdentity() { PlaybackStateStore.activeDocumentId = previousAudioId }

    @Test fun headersPillsAndNavigationFollowTheDragTogetherAndInterruptedNavigationRecovers() {
        val docs = (1..60).map { SavedDocument("swipe-$it", "Reading $it", "missing-$it.txt", "TXT", 0, 0, 0, 40, 500, "Reading preview") }
        val notes = (1..40).map { GeneralNote("swipe-note-$it", "Note $it", "Thoughts from today's reading.", 0) }
        PlaybackStateStore.activeDocumentId = docs.first().id
        rule.setContent {
            MaterialTheme {
                LibraryScreen(
                    uiState = ReaderUi(ReaderUiState(documents = docs, generalNotes = notes)), onDraftTextChange = {}, onCreateFromDraft = {},
                    onImportWebArticle = {}, onImportFile = {}, onImportImage = {}, onAdvancedPdfImport = {}, onOpenFileBrowser = {},
                    onBrowseClassicArchive = { _, _, _ -> },
                    onOpenReadingLists = {}, onOpenReadingHistory = {}, onOpenDocument = {}, onOpenDocumentAt = { _, _ -> },
                    onClearContinueDocument = {}, onDeleteDocument = {}, onToggleQueue = {}, onToggleFavorite = {}, onRenameDocument = {},
                    onSetCollection = {}, onShowDetails = {}, isQueued = { false }, onPlayQueue = {}, onMoveQueueUp = {}, onMoveQueueDown = {},
                    onMoveQueueBy = { _, _ -> }, onRemoveFromQueue = {}, onClearQueue = {}, onOpenSyncCenter = {}, onOpenSettingsHub = {},
                    onRefreshMainPage = {}, onBatchDeleteDocuments = {}, onBatchFavoriteDocuments = {}, onBatchQueueDocuments = {},
                    onBatchSetCollectionDocuments = { _, _ -> }, onDeleteAnnotations = {}, onWriteGeneralNote = {}, onEditGeneralNote = {}
                )
            }
        }
        val restingViewport = rule.onNodeWithTag("home_pager").fetchSemanticsNode().boundsInRoot
        fun assertStableViewport() {
            val viewport = rule.onNodeWithTag("home_pager").fetchSemanticsNode().boundsInRoot
            assertEquals("Pager top should stay fixed as the header switches", restingViewport.top, viewport.top, 1f)
            assertEquals("Pager height should stay fixed while changing tabs", restingViewport.height, viewport.height, 1f)
        }
        fun dragToNext(forward: Boolean, expected: String) {
            val pager = rule.onNodeWithTag("home_pager")
            val libraryToolbar = rule.onAllNodesWithTag("library_section_indicator").fetchSemanticsNodes().isNotEmpty()
            // Between Study and Notes, the pinned header intentionally does not initiate a swipe.
            val crossesPinnedStudyHeader = (forward && expected == "Notes") || (!forward && expected == "Study")
            pager.performTouchInput {
                val density = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
                    .targetContext.resources.displayMetrics.density
                val toolbarHeight = if (libraryToolbar) com.veritas.reader.ui.screens.LibrarySectionPickerHeight.value else 0f
                val y = if (crossesPinnedStudyHeader) height * .4f else
                    ((110f + toolbarHeight) * density).coerceAtMost(height * .4f)
                val startX = if (forward) width * .88f else width * .12f
                val endX = if (forward) width * .12f else width * .88f
                down(androidx.compose.ui.geometry.Offset(startX, y))
                moveTo(androidx.compose.ui.geometry.Offset(endX, y), delayMillis = 400)
            }
            // Assert the new destination BEFORE lifting the finger: a settled-
            // page-only header can pass endpoint tests while visibly lagging.
            assertStableViewport()
            rule.onNodeWithContentDescription(expected).assertIsSelected()
            val header = when (expected) {
                "Library" -> "My Library"
                "Study" -> "Study Hub"
                "Notes" -> "Notes & Annotations"
                else -> "ern"
            }
            rule.onNodeWithText(header).assertIsDisplayed()
            if (expected == "Notes") {
                rule.onNodeWithContentDescription("Write note").assertExists()
                rule.onNodeWithTag("live_playback_floater").assertDoesNotExist()
            } else {
                rule.onNodeWithTag("live_playback_floater").assertIsDisplayed()
            }
            pager.performTouchInput { up() }
            rule.waitForIdle()
            assertStableViewport()
            rule.onNodeWithContentDescription(expected).assertIsSelected()
        }
        repeat(2) {
            listOf("Library", "Library", "Study", "Notes").forEach { dragToNext(true, it) }
            listOf("Study", "Library", "Library", "Home").forEach { dragToNext(false, it) }
        }
        val pager = rule.onNodeWithTag("home_pager")
        pager.performTouchInput {
            down(androidx.compose.ui.geometry.Offset(width * .85f, 12f))
            moveTo(androidx.compose.ui.geometry.Offset(width * .65f, 12f), delayMillis = 200)
            moveTo(androidx.compose.ui.geometry.Offset(width * .85f, 12f), delayMillis = 200)
            advanceEventTime(100)
            up()
        }
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Home").assertIsSelected()
        rule.mainClock.autoAdvance = false
        rule.onNodeWithContentDescription("Notes").performClick()
        rule.mainClock.advanceTimeByFrame()
        rule.onNodeWithContentDescription("Notes").assertIsSelected()
        rule.onNodeWithText("Notes & Annotations").assertIsDisplayed()
        rule.onNodeWithContentDescription("Library").performClick()
        rule.mainClock.advanceTimeByFrame()
        rule.onNodeWithContentDescription("Library").assertIsSelected()
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Library").assertIsSelected()
        rule.onNodeWithText("Added").assertIsSelected()
    }
}
