package com.veritas.reader
import androidx.test.platform.app.InstrumentationRegistry

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.veritas.reader.ui.ReaderUi
import com.veritas.reader.ui.ReaderUiState
import com.veritas.reader.ui.screens.StudyBookPickerDialog
import com.veritas.reader.ui.screens.StudyHubOverview
import com.veritas.reader.ui.screens.StudyBook
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class StudyHubOverviewUiTest {
    @get:Rule val rule = createComposeRule()

    @Test fun overviewShowsSavedCountsAndOpensEveryCollection() {
        var selected = ""
        val cards = listOf(FlashcardProgress("one", front = "Q", back = "A"))
        rule.setContent {
            MaterialTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    StudyHubOverview(
                        state = ReaderUi(ReaderUiState(flashcards = cards)), sets = emptyList(), vocabularyCount = 5,
                        review = StudyReviewSummary.from(cards, 100), onSelectSection = { selected = it },
                        onStartReview = {}, onOpenDeck = {}, onImportFlashcards = {}, onImportQuiz = {},
                        onCreateWithAi = {}, onSetupAi = {}
                    )
                }
            }
        }
        rule.onNodeWithText(InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.l10n_dynamic_208, "1")).assertExists()
        rule.onNodeWithTag("study-material-Flashcards").assertTextContains("1")
        rule.onNodeWithTag("study-material-Vocab").assertTextContains("5")
        listOf("Flashcards", "Quizzes", "Vocab", "Bookmarks", "Booknotes", "History").forEach { section ->
            rule.onNodeWithTag("study-material-$section").performScrollTo().performClick()
            assertEquals(section, selected)
        }
        rule.onNodeWithText("Your decks").assertDoesNotExist()
    }

    @Test fun studyABookOpensThatBooksPage() {
        val book = SavedDocument("shelf", "Shelf book", "shelf.txt", "TXT", 1, 1, 0, 1, 10, "")
        var opened: SavedDocument? = null
        rule.setContent { MaterialTheme {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                StudyHubOverview(ReaderUi(ReaderUiState(documents = listOf(book))), emptyList(), 0, StudyReviewSummary.from(emptyList(), 100),
                    {}, {}, {}, {}, {}, {}, {}, books = listOf(StudyBook(book, 3)), onOpenBook = { opened = it })
            }
        } }
        rule.onNodeWithText("Study a book").assertExists()
        rule.onNodeWithText("3 saved").assertExists()
        rule.onNodeWithTag("study-book-shelf").performScrollTo().performClick()
        assertEquals(book, opened)
    }

    @Test fun aiBookPickerUsesTheExplicitlySelectedBook() {
        fun book(id: String, title: String) = SavedDocument(id, title, "$id.txt", "TXT", 1, 1, 0, 1, 10, "")
        val first = book("one", "First book")
        val second = book("two", "Chosen book")
        var selected: SavedDocument? = null
        rule.setContent {
            MaterialTheme { StudyBookPickerDialog(listOf(first, second), { selected = it }, {}, {}) }
        }
        rule.onNodeWithText("Chosen book").performClick()
        assertEquals(second, selected)
    }

    @Test fun studyGuideExportChoosesABookWithoutAnActiveReader() {
        val book = SavedDocument("study-guide", "Selected guide source", "guide.txt", "TXT", 1, 1, 0, 1, 30, "")
        var showPicker by mutableStateOf(false)
        var selected: SavedDocument? = null
        rule.setContent { MaterialTheme {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                StudyHubOverview(ReaderUi(ReaderUiState()), emptyList(), 0, StudyReviewSummary.from(emptyList(), 100),
                    {}, {}, {}, {}, {}, {}, {}, onExportStudyGuide = { showPicker = true })
            }
            if (showPicker) StudyBookPickerDialog(listOf(book), { selected = it; showPicker = false }, {}, { showPicker = false },
                title = "Choose a book for your study guide")
        } }
        rule.onNodeWithText("Export study guide PDF").performScrollTo().performClick()
        rule.onNodeWithText("Choose a book for your study guide").assertIsDisplayed()
        rule.onNodeWithText(book.title).performClick()
        assertEquals(book, selected)
    }
}
