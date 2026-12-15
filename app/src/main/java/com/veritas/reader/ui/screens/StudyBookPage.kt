package com.veritas.reader.ui.screens

import androidx.compose.foundation.layout.Box
import com.veritas.reader.ui.animateVeritasItem
import com.veritas.reader.ui.expandTurn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.veritas.reader.AnnotationType
import com.veritas.reader.FlashcardProgress
import com.veritas.reader.FlashcardSet
import com.veritas.reader.QuizSet
import com.veritas.reader.R
import com.veritas.reader.ReaderAnnotation
import com.veritas.reader.SavedDocument
import com.veritas.reader.VocabularyEntry
import com.veritas.reader.ui.kit.FilterChip
import com.veritas.reader.ui.kit.TextButton

/** The Study page that shows one section, such as "Bookmarks", or one book ("book:<id>"). */
internal const val STUDY_BOOK_PAGE = "book:"
internal const val STUDY_ALL = "all"
private const val STUDY_BY_BOOK = "book"

/** Everything together ([first], newest first or A to Z), or grouped by book. */
@Composable
internal fun StudyGrouping(first: String, grouping: String, onChange: (String) -> Unit) {
    Row(Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(grouping == STUDY_ALL, { onChange(STUDY_ALL) }, { Text(first) }, Modifier.testTag("study-grouping-all"))
        FilterChip(grouping == STUDY_BY_BOOK, { onChange(STUDY_BY_BOOK) }, { Text(menuString(R.string.study_hub_by_book)) },
            Modifier.testTag("study-grouping-book"))
    }
}

/**
 * Everything saved from one book, opened from "Study a book": its decks, quizzes, bookmarks, notes and words,
 * each under its own heading and only when there is some.
 */
internal fun LazyListScope.studyBookPage(
    document: SavedDocument,
    sets: List<FlashcardSet>,
    quizzes: List<QuizSet>,
    annotations: List<ReaderAnnotation>,
    documentNote: String,
    words: List<VocabularyEntry>,
    sentenceText: (Int) -> String?,
    onOpenDocument: (SavedDocument) -> Unit,
    onOpenDocumentAt: (SavedDocument, Int) -> Unit,
    onOpenFlashcardViewer: (String, List<FlashcardProgress>) -> Unit,
    onPlayQuiz: (QuizSet) -> Unit,
    onDeleteAnnotations: (Set<String>) -> Unit,
    onRemoveVocabularyWord: (String, String) -> Unit,
    onRefreshVocabularyMeaning: (String, VocabularyEntry) -> Unit,
    toggled: Set<String> = emptySet(),
    onToggle: (String) -> Unit = {}
) {
    // A short section starts open and a long one closed, so fifty bookmarks never stand between you and the words.
    fun open(section: String, count: Int) = (section in toggled) != (count <= SHORT_SECTION)
    item(key = "study-book-${document.id}") {
        // The page's title already names the book; beside the cover goes what it is and how far you are.
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp).testTag("study-book-page"), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            BookCover(document, Modifier.width(64.dp), elevation = 4.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(document.sourceLabel, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                ReadingProgress(document)
            }
            TextButton(onClick = { onOpenDocument(document) }) { Text(menuString(R.string.ui_open)) }
        }
    }
    fun section(key: String, title: Int, count: Int, rows: LazyListScope.() -> Unit) {
        if (count == 0) return
        val shown = open(key, count)
        item(key = "study-book-$key") { StudySection(menuString(title), count, shown, Modifier.testTag("study-book-section-$key")) { onToggle(key) } }
        if (shown) rows()
    }
    section("decks", R.string.ui_flashcards, sets.size) {
        items(sets, key = { "study-book-deck-${it.setId}" }) { set ->
            Box(animateVeritasItem()) {
            StudyRow(document, set.name, menuString(R.string.l10n_dynamic_093, localizedUiValue(set.cards.size)),
                Modifier.clickable(role = Role.Button) { onOpenFlashcardViewer(set.name, set.cards) }) { DeckDue(set) }
            }
        }
    }
    section("quizzes", R.string.ui_quizzes, quizzes.size) {
        items(quizzes, key = { "study-book-quiz-${it.id}" }) { quiz -> QuizRow(quiz, document, { onPlayQuiz(quiz) }) {} }
    }
    val bookmarks = groupBookmarks(document, annotations.filter { it.type == AnnotationType.BOOKMARK })
    section("bookmarks", R.string.ui_bookmarks, bookmarks.size) {
        items(bookmarks, key = { "study-book-bookmark-${it.id}" }) { group ->
            Box(animateVeritasItem()) {
            BookmarkGroupCard(group, sentenceText, { onOpenDocumentAt(document, it) },
                { onDeleteAnnotations(group.annotations.map { it.stableKey }.toSet()) })
            }
        }
    }
    val notes = groupNotes(document, annotations.filter { it.type == AnnotationType.NOTE })
    section("notes", R.string.ui_booknotes, notes.size + if (documentNote.isBlank()) 0 else 1) {
        if (documentNote.isNotBlank()) item(key = "study-book-document-note") {
            SheetGroup {
                SheetItem(menuString(R.string.ui_general_document_note), documentNote,
                    onClick = { onOpenDocumentAt(document, document.currentIndex.coerceAtLeast(0)) })
            }
        }
        items(notes, key = { "study-book-note-${it.id}" }) { group ->
            Box(animateVeritasItem()) {
            NoteGroupCard(group, sentenceText, { onOpenDocumentAt(document, it) },
                { onDeleteAnnotations(group.annotations.map { it.stableKey }.toSet()) })
            }
        }
    }
    section("words", R.string.ui_vocabulary, words.size) {
        itemsIndexed(words.sortedBy { it.word.lowercase() }, key = { index, entry -> "study-book-word-$index-${entry.word}" }) { _, entry ->
            Box(animateVeritasItem()) {
            VocabularyEntryRow(entry, document, onOpenDocumentAt, onRemoveVocabularyWord, onRefreshVocabularyMeaning)
            }
        }
    }
}

private const val SHORT_SECTION = 3

/** A heading that folds its section away: the name, how many there are, and an arrow. The whole row is the switch. */
@Composable
private fun StudySection(title: String, count: Int, open: Boolean, modifier: Modifier = Modifier, onToggle: () -> Unit) {
    val state = menuString(if (open) R.string.voice_list_expanded else R.string.voice_list_collapsed)
    Row(modifier.fillMaxWidth().padding(top = 16.dp).clickable(onClick = onToggle).semantics(mergeDescendants = true) { stateDescription = state }
        .heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.semantics { heading() })
        Text(localizedUiValue(count), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f))
        Icon(Icons.Filled.KeyboardArrowDown, null, Modifier.expandTurn(open), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
