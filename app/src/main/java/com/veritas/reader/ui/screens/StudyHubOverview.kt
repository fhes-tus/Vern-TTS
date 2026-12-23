package com.veritas.reader.ui.screens

import com.veritas.reader.ui.coverClick
import com.veritas.reader.ui.animateVeritasItem
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Quiz
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Style
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.veritas.reader.AnnotationType
import com.veritas.reader.FlashcardSet
import com.veritas.reader.R
import com.veritas.reader.SavedDocument
import com.veritas.reader.StudyReviewSummary
import com.veritas.reader.normalizeCustomAccent
import com.veritas.reader.ui.ReaderUi
import com.veritas.reader.ui.kit.Button
import com.veritas.reader.ui.kit.VernMaterial
import com.veritas.reader.veritasHeroColors
import com.veritas.reader.vernScatteredCard

/** A book with something saved from it to study: decks, quizzes, words, bookmarks or notes. */
internal data class StudyBook(val document: SavedDocument, val saved: Int)

/*
 * The Study tab's first page (owner approved, 2026-12-15):
 *
 *   the next review, with the book it comes from
 *   Study a book         covers of the books with study material
 *   Make something       Study with AI, dictionary, paste and export
 *   Your study material  two columns of counts, each opening its own page
 */
@Composable
internal fun StudyHubOverview(
    state: ReaderUi,
    sets: List<FlashcardSet>,
    vocabularyCount: Int,
    review: StudyReviewSummary,
    onSelectSection: (String) -> Unit,
    onStartReview: () -> Unit,
    onOpenDeck: (FlashcardSet) -> Unit,
    onImportFlashcards: () -> Unit,
    onImportQuiz: () -> Unit,
    onCreateWithAi: () -> Unit,
    onSetupAi: () -> Unit,
    onExportStudyGuide: () -> Unit = {},
    books: List<StudyBook> = emptyList(),
    onOpenBook: (SavedDocument) -> Unit = {}
) {
    val material = listOf(
        "Flashcards" to state.flashcards.size,
        "Quizzes" to state.quizzes.size,
        "Vocab" to vocabularyCount,
        "Bookmarks" to state.allAnnotations.count { it.type == AnnotationType.BOOKMARK },
        "Booknotes" to state.allAnnotations.count { it.type == AnnotationType.NOTE } + state.documentNotes.values.count { it.isNotBlank() },
        "History" to state.readingHistory.size
    )
    val byId = state.documents.associateBy { it.id }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val density = LocalDensity.current
        val usePanels = maxWidth >= 840.dp && density.fontScale < 1.3f
        val panelWidth = if (usePanels) with(density) { ((constraints.maxWidth - 24.dp.roundToPx()) / 2).toDp() } else maxWidth
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp), maxItemsInEachRow = if (usePanels) 2 else 1) {
            val reviewPanel = Modifier.width(panelWidth).testTag("study-review-panel")
            if (state.flashcards.isEmpty()) StudyEmptyState(
                title = menuString(R.string.l10n_no_flashcards_yet),
                description = menuString(R.string.ui_start_with_your_own_cards_or_questions_or_build_a_set_from_a_book),
                action = menuString(R.string.study_ai_choose_book), onAction = onCreateWithAi, modifier = reviewPanel
            ) else StudyDailyReviewHeroCard(
                review.dueCards.size, onStartReview, reviewPanel,
                document = review.dueCards.firstNotNullOfOrNull { byId[it.documentId] },
                decks = review.dueCards.map { it.setName }.filter { it.isNotBlank() }.distinct().joinToString(", "),
                heroColors = veritasHeroColors(MaterialTheme.colorScheme, state.readerSettings.vibrantHero,
                    preserveAccent = normalizeCustomAccent(state.readerSettings.customAccentColor).isNotEmpty() &&
                        !state.readerSettings.themeId.contains("high_contrast"))
            )
            if (books.isNotEmpty()) Column(Modifier.width(panelWidth).testTag("study-books-panel")) {
                SectionHeader(menuString(R.string.study_hub_study_a_book))
                LazyRow(Modifier.pageBleed(), contentPadding = PaddingValues(horizontal = PageMargin),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    items(books, key = { it.document.id }, contentType = { "book" }) { book ->
                        Column(animateVeritasItem().width(96.dp).coverClick { onOpenBook(book.document) }
                            .testTag("study-book-${book.document.id}"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            BookCover(book.document, Modifier.fillMaxWidth(), elevation = 4.dp)
                            Text(book.document.title, style = MaterialTheme.typography.bodyMedium.asBookTitle(), color = MaterialTheme.colorScheme.onBackground,
                                minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(menuString(R.string.study_hub_saved_count, localizedUiValue(book.saved)), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                    }
                }
            }
            Column(Modifier.width(panelWidth), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeader(menuString(R.string.study_hub_make))
                SheetGroup {
                    SheetItem(menuString(R.string.study_ai_workspace), menuString(R.string.study_ai_workspace_description),
                        Modifier.testTag("study-ai-workspace"), enabled = !state.isGeneratingAiStudy,
                        leading = { ColourfulIcon(Icons.Outlined.AutoAwesome, 1) }, onClick = onCreateWithAi) {
                        IconButton(onClick = onSetupAi) { Icon(Icons.Outlined.Settings, menuString(R.string.ui_ai_settings), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    SheetItem(menuString(R.string.dict_title), modifier = Modifier.testTag("study-dictionary-entry"),
                        leading = { ColourfulIcon(painterResource(R.drawable.ic_m3_dictionary), 0) }, onClick = { onSelectSection("Dictionary") })
                    SheetItem(menuString(R.string.ui_paste_cards), leading = { ColourfulIcon(Icons.Outlined.Style, 2) }, onClick = onImportFlashcards)
                    SheetItem(menuString(R.string.ui_paste_quiz), leading = { ColourfulIcon(Icons.Outlined.Quiz, 4) }, onClick = onImportQuiz)
                    SheetItem(menuString(R.string.ui_export_study_guide_pdf), leading = { ColourfulIcon(Icons.Outlined.PictureAsPdf, 3) }, onClick = onExportStudyGuide)
                }
            }
            Column(Modifier.width(panelWidth).testTag("study-materials-panel"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeader(menuString(R.string.ui_your_study_material))
                // Two to a row while the names still fit; one under the other with large text or a narrow pane.
                val perRow = if (panelWidth >= 320.dp && density.fontScale < 1.3f) 2 else 1
                SheetGroup {
                    material.chunked(perRow).forEach { row ->
                        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(SheetGroupSeam)) {
                            row.forEach { (section, count) ->
                                Row(Modifier.weight(1f).fillMaxHeight().sheetRow()
                                    .clickable(role = Role.Button, onClickLabel = localizedCatalogLabel(section)) { onSelectSection(section) }
                                    .heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp).testTag("study-material-$section"),
                                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(localizedCatalogLabel(section), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text(localizedUiValue(count), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
}



/** Cards pasted in by hand belong to no book. */
internal fun FlashcardSet.book(books: Map<String, SavedDocument>): SavedDocument? = cards.firstNotNullOfOrNull { books[it.documentId] }

@Composable
internal fun DeckDue(set: FlashcardSet) {
    val due = set.dueCount
    if (due > 0) Text(menuString(R.string.study_ui_due, localizedUiValue(due)), style = MaterialTheme.typography.labelLarge,
        color = VernMaterial.ink())
}

/** Something made from a book, as a row: the book's cover, a name in the book face and a line about it. */
@Composable
internal fun StudyRow(
    document: SavedDocument?, title: String, detail: String, modifier: Modifier = Modifier, note: String? = null,
    /** How far through the book, 0 to 1, as a line under the words. */
    progress: Float? = null,
    trailing: @Composable RowScope.() -> Unit = {}
) {
    val scheme = MaterialTheme.colorScheme
    Row(modifier.fillMaxWidth().heightIn(min = 64.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        if (document != null) BookCover(document, Modifier.width(46.dp), elevation = 3.dp)
        else Box(Modifier.width(46.dp), contentAlignment = Alignment.Center) { Icon(Icons.Outlined.Style, null, tint = scheme.onSurfaceVariant) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium.asBookTitle(), color = scheme.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            // The words above say the same, so it is silent.
            if (progress != null) com.veritas.reader.ui.kit.LinearProgressIndicator({ progress }, Modifier.padding(top = 3.dp).fillMaxWidth().height(4.dp).clearAndSetSemantics {})
        }
        // Buttons on the right sit together, not spread by the row's spacing.
        Row(verticalAlignment = Alignment.CenterVertically, content = trailing)
    }
}

@Composable
internal fun StudyBookPickerDialog(documents: List<SavedDocument>, onSelect: (SavedDocument) -> Unit, onGoToLibrary: () -> Unit, onDismiss: () -> Unit,
    title: String = menuString(R.string.study_choose_flashcard_book),
    emptyDescription: String = menuString(R.string.study_flashcard_picker_empty)) {
    // A bottom sheet, like Vern's other choices; the list is lazy because a library can hold hundreds of books.
    PagedSheet("study-book-picker", Unit, onBack = null, onDismiss = onDismiss, scrolls = false, footer = if (documents.isEmpty()) ({
        Button(onClick = onGoToLibrary, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(menuString(R.string.ui_open_library)) }
    }) else null) {
        SheetHeader(title, trailing = {
            IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, menuString(R.string.ui_cancel)) }
        })
        if (documents.isEmpty()) Text(emptyDescription, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        else LazyColumn(Modifier.fillMaxWidth()) {
            items(documents, key = { it.id }, contentType = { "document" }) { document ->
                StudyRow(document, document.title, document.sourceLabel, Modifier.clickable(role = Role.Button) { onSelect(document) })
            }
        }
    }
}
