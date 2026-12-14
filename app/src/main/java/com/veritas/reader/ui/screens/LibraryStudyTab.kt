package com.veritas.reader.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material3.CircularProgressIndicator
import com.veritas.reader.ui.kit.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.veritas.reader.AnnotationType
import com.veritas.reader.DocumentRepository
import com.veritas.reader.Flashcard
import com.veritas.reader.FlashcardProgress
import com.veritas.reader.FlashcardSet
import com.veritas.reader.QuizSet
import com.veritas.reader.SavedDocument
import com.veritas.reader.StudyGuidePdfExporter
import com.veritas.reader.StudyReviewSummary
import com.veritas.reader.TextChunker
import com.veritas.reader.VocabularyEntry
import com.veritas.reader.copyTextToClipboard
import com.veritas.reader.documentNoteStableKey
import com.veritas.reader.parseVocabularyNoteContent
import com.veritas.reader.ui.ReaderUi
import com.veritas.reader.ui.kit.DropdownMenu
import com.veritas.reader.ui.kit.FilterChip
import com.veritas.reader.R
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onGloballyPositioned
import com.veritas.reader.ui.kit.TextButton

/** Stands in for a book whose notes or words outlived it. */
internal fun missingBook(id: String, title: String?, label: String = "Deleted") = SavedDocument(
    id = id, title = title ?: "Deleted Book", fileName = "", sourceLabel = label, createdAt = 0, updatedAt = 0,
    currentIndex = 0, chunkCount = 0, charCount = 0, preview = ""
)

@Composable
internal fun LibraryStudyTab(
    documents: List<SavedDocument>,
    uiState: ReaderUi,
    flashcardSets: List<FlashcardSet>,
    studyListState: LazyListState,
    onRefreshMainPage: () -> Unit,
    annotationFilter: String,
    onAnnotationFilterChange: (String) -> Unit,
    selectedAnnotationKeys: Set<String>,
    onSelectedAnnotationKeysChange: (Set<String>) -> Unit,
    onOpenDocument: (SavedDocument) -> Unit,
    onOpenDocumentAt: (SavedDocument, Int) -> Unit,
    onOpenAiStudyTools: () -> Unit,
    onShowGeminiApiKeyDialog: () -> Unit,
    onShowQuizLabMetrics: () -> Unit,
    onShowPasteQuiz: () -> Unit,
    onShowPasteFlashcards: () -> Unit,
    onPlayQuiz: (QuizSet) -> Unit,
    onDeleteQuiz: (QuizSet) -> Unit,
    onCancelAiStudyGeneration: () -> Unit,
    onImportFlashcards: (String, List<Flashcard>) -> Unit,
    onSaveQuiz: (QuizSet) -> Unit,
    onDeleteAnnotations: (Set<String>) -> Unit,
    onRemoveVocabularyWord: (String, String) -> Unit,
    onRefreshVocabularyMeaning: (String, VocabularyEntry) -> Unit,
    onConfirmDeleteVocabDocId: (String) -> Unit,
    onClearReadingHistory: () -> Unit,
    onRemoveReadingHistoryEntry: (String) -> Unit,
    onDeleteFlashcardSet: (String) -> Unit,
    onOpenFlashcardViewer: (String, List<FlashcardProgress>) -> Unit,
    onRenameFlashcardSet: (FlashcardSet) -> Unit,
    onNavigateToTab: (VeritasHomeTab) -> Unit,
    onImportFile: () -> Unit,
    onExportStudyGuidePdf: (SavedDocument) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val floatingBottomPadding = LocalHomeBottomPadding.current
    var reviewNowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            reviewNowMillis = System.currentTimeMillis()
            kotlinx.coroutines.delay(60_000)
        }
    }

    var lastMainPageRefreshAt by remember { mutableLongStateOf(0L) }
    val context = LocalContext.current
    // Word lists start closed, unless there is only one.
    var toggledVocabDocIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    val annotationSelectionMode = selectedAnnotationKeys.isNotEmpty()

    var showStudyGuideBookPicker by remember { mutableStateOf(false) }
    if (showStudyGuideBookPicker) {
        StudyBookPickerDialog(
            documents = documents,
            onSelect = { document -> showStudyGuideBookPicker = false; onExportStudyGuidePdf(document) },
            onGoToLibrary = { showStudyGuideBookPicker = false; onNavigateToTab(VeritasHomeTab.LIBRARY) },
            onDismiss = { showStudyGuideBookPicker = false },
            title = menuString(R.string.l10n_choose_a_book_for_your_study_guide),
            emptyDescription = menuString(R.string.study_guide_picker_empty)
        )
    }
    LaunchedEffect(annotationFilter) { studyListState.requestScrollToItem(0) }
    val repository = remember(context) { lazy { DocumentRepository(context) } }
    var loadedDocSentences by remember { mutableStateOf(emptyMap<String, Pair<String, List<String>>>()) }
    val docIdsWithAnnotations = remember(uiState.allAnnotations) {
        uiState.allAnnotations.map { it.documentId }.toSet()
    }
    LaunchedEffect(docIdsWithAnnotations, uiState.documents) {
        val previous = loadedDocSentences
        val metadata = uiState.documents.associateBy { it.id }
        loadedDocSentences = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            docIdsWithAnnotations.associateWith { docId ->
                val doc = metadata[docId]
                if (doc == null) "missing" to emptyList()
                else {
                    val file = java.io.File(context.filesDir, "reader_documents/${doc.fileName}")
                    val revision = "${doc.fileName}:${file.lastModified()}:${file.length()}:${doc.sentenceIndexVersion}"
                    previous[docId]?.takeIf { it.first == revision }
                        ?: (revision to TextChunker.chunk(repository.value.readText(doc), doc.pageCount))
                }
            }
        }
    }

    val vocabDocs = remember(uiState.generalNotes, uiState.documents, uiState.documentTitles) {
        uiState.generalNotes
            .filter { it.title.startsWith("__vocab__") }
            .mapNotNull { note ->
                val docId = note.title.removePrefix("__vocab__")
                val doc = uiState.documents.firstOrNull { it.id == docId } ?:
                    if (docId == com.veritas.reader.DICTIONARY_VOCAB_ID) missingBook(docId, "Dictionary", "Dictionary")
                    else missingBook(docId, uiState.documentTitles[docId])
                val entries = parseVocabularyNoteContent(note.content)
                if (entries.isNotEmpty()) {
                    Triple(doc, note, entries)
                } else {
                    null
                }
            }
    }


    val annotatedDocuments = remember(documents, uiState.allAnnotations, uiState.documentNotes, uiState.documentTitles) {
        val annotationsByDocument = uiState.allAnnotations
            .filter { it.type == AnnotationType.BOOKMARK || it.type == AnnotationType.NOTE }
            .groupBy { it.documentId }
        val markedDocumentIds = annotationsByDocument.keys + uiState.documentNotes.keys
        markedDocumentIds.mapNotNull { documentId ->
            val document = documents.firstOrNull { it.id == documentId } ?: missingBook(documentId, uiState.documentTitles[documentId])
            val annotations = annotationsByDocument[documentId].orEmpty().sortedBy { annotation -> annotation.chunkIndex }
            val documentNote = uiState.documentNotes[documentId].orEmpty()
            if (annotations.isEmpty() && documentNote.isBlank()) {
                null
            } else {
                MarkedDocument(
                    document = document,
                    annotations = annotations,
                    documentNote = documentNote,
                    updatedAt = maxOf(
                        annotations.maxOfOrNull { it.updatedAt } ?: 0L,
                        if (documentNote.isBlank()) 0L else document.updatedAt
                    )
                )
            }
        }.sortedByDescending { it.updatedAt }
    }

    val filteredAnnotatedDocuments = remember(annotatedDocuments, annotationFilter) {
        annotatedDocuments.map { markedDoc ->
            val bookmarks = markedDoc.annotations.filter { it.type == AnnotationType.BOOKMARK }
            val notes = markedDoc.annotations.filter { it.type == AnnotationType.NOTE }
            markedDoc.copy(
                annotations = when (annotationFilter) {
                    "Bookmarks" -> bookmarks
                    "Booknotes" -> notes
                    else -> markedDoc.annotations
                },
                documentNote = if (annotationFilter == "Bookmarks") "" else markedDoc.documentNote
            )
        }.filter {
            (annotationFilter == "All") || it.annotations.isNotEmpty() || it.documentNote.isNotBlank()
        }
    }

    val bookmarksOnly = remember(filteredAnnotatedDocuments) {
        filteredAnnotatedDocuments.filter { markedDoc -> markedDoc.annotations.any { it.type == AnnotationType.BOOKMARK } }
    }
    val notesOnly = remember(filteredAnnotatedDocuments) {
        filteredAnnotatedDocuments.filter { markedDoc -> markedDoc.annotations.any { it.type == AnnotationType.NOTE } || markedDoc.documentNote.isNotBlank() }
    }

                                BoxWithConstraints(modifier.fillMaxSize()) {
                                // Decks are rows, so a phone shows one column of them.
                                val columns = vernCollectionColumns(maxWidth.value - PageMargin.value * 2, 236f, LocalDensity.current.fontScale, gapDp = 24f)
                                LazyColumn(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .testTag("study-layout-$columns")
                                        .pointerInput(studyListState) {
                                            var pullDistance = 0f
                                            detectVerticalDragGestures(
                                                onDragStart = { pullDistance = 0f },
                                                onVerticalDrag = { _, dragAmount ->
                                                    val atTop = studyListState.firstVisibleItemIndex == 0 && studyListState.firstVisibleItemScrollOffset == 0
                                                    if (atTop && dragAmount > 0f) pullDistance += dragAmount
                                                },
                                                onDragEnd = {
                                                    val now = System.currentTimeMillis()
                                                    if (pullDistance > 120f && now - lastMainPageRefreshAt > 1500L) {
                                                        lastMainPageRefreshAt = now
                                                        onRefreshMainPage()
                                                    }
                                                    pullDistance = 0f
                                                },
                                                onDragCancel = { pullDistance = 0f }
                                            )
                                        }
                                        .padding(horizontal = PageMargin),
                                    state = studyListState,
                                    contentPadding = PaddingValues(top = 8.dp, bottom = floatingBottomPadding + 24.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (uiState.isGeneratingAiStudy) {
                                        item(key = "study-generating-banner") {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                                            ) {
                                                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                                                Text(uiState.aiStudyStatusMessage ?: menuString(R.string.ui_ai_is_preparing_study_materials),
                                                    style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                                TextButton(onClick = onCancelAiStudyGeneration) { Text(menuString(R.string.ui_cancel)) }
                                            }
                                        }
                                    }

                                    item(key = "study-category-filter-chips") {
                                        val chipScroll = rememberScrollState()
                                        // Where the selected chip sits in the row. A section opened from the overview may be off the edge.
                                        var selectedChip by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
                                        LaunchedEffect(annotationFilter, selectedChip, chipScroll.viewportSize) {
                                            val chip = selectedChip ?: return@LaunchedEffect
                                            if (chipScroll.viewportSize > 0) chipScroll.animateScrollTo((chip.center.x - chipScroll.viewportSize / 2f).toInt().coerceIn(0, chipScroll.maxValue))
                                        }
                                        Row(
                                            modifier = Modifier.pageBleed().horizontalScroll(chipScroll).padding(horizontal = PageMargin).padding(bottom = 8.dp),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            val filterOptions = listOf("Overview", "Bookmarks", "Booknotes", "Vocab", "Dictionary", "Flashcards", "Quizzes", "History")
                                            filterOptions.forEach { option ->
                                                FilterChip(
                                                    selected = annotationFilter == option,
                                                    onClick = { onAnnotationFilterChange(option) },
                                                    label = { Text(localizedCatalogLabel(option)) },
                                                    modifier = if (annotationFilter == option) Modifier.onGloballyPositioned { selectedChip = it.boundsInParent() } else Modifier)
                                            }
                                        }
                                    }

                                    if (annotationFilter == "Overview") {
                                        item(key = "study-overview") {
                                            val review = remember(uiState.flashcards, reviewNowMillis) {
                                                StudyReviewSummary.from(uiState.flashcards, reviewNowMillis)
                                            }
                                            StudyHubOverview(
                                                state = uiState,
                                                sets = flashcardSets,
                                                vocabularyCount = vocabDocs.sumOf { it.third.size },
                                                review = review,
                                                onSelectSection = onAnnotationFilterChange,
                                                onStartReview = {
                                                    val due = StudyReviewSummary.from(uiState.flashcards, System.currentTimeMillis()).dueCards
                                                    if (due.isNotEmpty()) onOpenFlashcardViewer("Due flashcards", due)
                                                    else onAnnotationFilterChange("Flashcards")
                                                },
                                                onOpenDeck = { onOpenFlashcardViewer(it.name, it.cards) },
                                                onImportFlashcards = onShowPasteFlashcards,
                                                onImportQuiz = onShowPasteQuiz,
                                                onCreateWithAi = onOpenAiStudyTools,
                                                onSetupAi = onShowGeminiApiKeyDialog,
                                                onExportStudyGuide = { showStudyGuideBookPicker = true }
                                            )
                                        }
                                    }

                                    when (annotationFilter) {
                "Dictionary" -> item(key = "study-dictionary") {
                    OfflineDictionaryPanel(onSaved = { onRefreshMainPage() })
                }
                "Bookmarks" -> {
                    if (bookmarksOnly.isEmpty()) {
                        item {
                            StudyBookEmptyState(menuString(R.string.ui_no_bookmarks_yet), menuString(R.string.l10n_bookmark_key_passages_while_reading_your_bookmarked_sentences_wil), documents.isNotEmpty(),
                                onGoToLibrary = { onNavigateToTab(VeritasHomeTab.LIBRARY) }, onImportFile = onImportFile)
                        }
                    } else {
                        bookmarksOnly.forEach { markedDocument ->
                            val doc = markedDocument.document
                            val docBookmarks = markedDocument.annotations.filter { it.type == AnnotationType.BOOKMARK }
                            val groups = groupBookmarks(doc, docBookmarks)
                            if (groups.isNotEmpty()) {
                                item(key = "marks-bookmarks-${doc.id}") {
                                    BookmarkDocumentCard(
                                        document = doc,
                                        groups = groups,
                                        sentenceTextLookup = { chunkIndex ->
                                            loadedDocSentences[doc.id]?.second?.getOrNull(chunkIndex)
                                        },
                                        onOpenAt = { index -> onOpenDocumentAt(doc, index) },
                                        onDeleteAnnotations = onDeleteAnnotations
                                    )
                                }
                            }
                        }
                    }
                }
                "Booknotes" -> {
                    if (notesOnly.isEmpty()) {
                        item {
                            StudyBookEmptyState(menuString(R.string.l10n_no_booknotes_yet), menuString(R.string.l10n_add_notes_to_sentences_or_write_general_document_notes_while_read), documents.isNotEmpty(),
                                onGoToLibrary = { onNavigateToTab(VeritasHomeTab.LIBRARY) }, onImportFile = onImportFile)
                        }
                    } else {
                        notesOnly.forEach { markedDocument ->
                            val doc = markedDocument.document
                            item(key = "marks-notes-${doc.id}") {
                                AnnotationDocumentCard(
                                    document = doc,
                                    annotations = markedDocument.annotations.filter { it.type == AnnotationType.NOTE },
                                    documentNote = markedDocument.documentNote,
                                    selectedKeys = selectedAnnotationKeys,
                                    selectionMode = annotationSelectionMode,
                                    onToggleDocumentNoteSelected = {
                                        val key = documentNoteStableKey(doc.id)
                                        onSelectedAnnotationKeysChange(if (key in selectedAnnotationKeys) selectedAnnotationKeys - key else selectedAnnotationKeys + key)
                                    },
                                    onLongPressDocumentNote = {
                                        onSelectedAnnotationKeysChange(selectedAnnotationKeys + documentNoteStableKey(doc.id))
                                    },
                                    onToggleSelected = { annotation ->
                                        onSelectedAnnotationKeysChange(if (annotation.stableKey in selectedAnnotationKeys) selectedAnnotationKeys - annotation.stableKey else selectedAnnotationKeys + annotation.stableKey)
                                    },
                                    onLongPressAnnotation = { annotation -> onSelectedAnnotationKeysChange(selectedAnnotationKeys + annotation.stableKey) },
                                    onOpenDocumentNote = { onOpenDocumentAt(doc, doc.currentIndex.coerceAtLeast(0)) },
                                    onOpenAt = { index -> onOpenDocumentAt(doc, index) },
                                    sentenceTextLookup = { chunkIndex ->
                                        loadedDocSentences[doc.id]?.second?.getOrNull(chunkIndex)
                                    },
                                    onDeleteAnnotations = onDeleteAnnotations
                                )
                            }
                        }
                    }
                }
                "Vocab" -> {
                    if (vocabDocs.isEmpty()) {
                        item {
                            StudyBookEmptyState(menuString(R.string.l10n_no_vocabulary_words_yet), menuString(R.string.study_ui_no_words_detail), documents.isNotEmpty(),
                                onGoToLibrary = { onNavigateToTab(VeritasHomeTab.LIBRARY) }, onImportFile = onImportFile)
                        }
                    } else {
                        vocabDocs.forEach { (doc, _, entries) ->
                            val isExpanded = (doc.id in toggledVocabDocIds) != (vocabDocs.size == 1)
                            item(key = "vocab-doc-${doc.id}") {
                                val toggle = {
                                    toggledVocabDocIds = if (doc.id in toggledVocabDocIds) toggledVocabDocIds - doc.id else toggledVocabDocIds + doc.id
                                }
                                StudyRow(doc, doc.title, menuString(R.string.l10n_dynamic_213, localizedUiValue(entries.size)),
                                    Modifier.clickable(onClick = toggle)) {
                                    var showBatchMenu by remember { mutableStateOf(false) }
                                    Box {
                                        IconButton(onClick = { showBatchMenu = true }) {
                                            Icon(
                                                imageVector = Icons.Filled.MoreVert,
                                                contentDescription = menuString(R.string.ui_batch_actions),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        DropdownMenu(
                                            expanded = showBatchMenu,
                                            onDismissRequest = { showBatchMenu = false }
                                        ) {
                                            DropdownMenuItem(
                                                text = { Text(menuString(R.string.ui_share_as_pdf)) },
                                                onClick = {
                                                    showBatchMenu = false
                                                    val pdf = StudyGuidePdfExporter.generateVocabularyBatchPdf(context, doc.title, entries)
                                                    if (pdf != null) {
                                                        StudyGuidePdfExporter.sharePdfFile(context, pdf, "Share Vocabulary PDF")
                                                    }
                                                },
                                                leadingIcon = { Icon(Icons.Outlined.Book, contentDescription = null) }
                                            )
                                            DropdownMenuItem(
                                                text = { Text(menuString(R.string.ui_copy_all)) },
                                                onClick = {
                                                    showBatchMenu = false
                                                    val allText = entries.joinToString("\n\n") { e ->
                                                        buildString {
                                                            append(e.word)
                                                            if (!e.pronunciation.isNullOrBlank()) append(" (${e.pronunciation})")
                                                            append("\n").append(e.explanation)
                                                            if (!e.contextSentence.isNullOrBlank()) append("\n\"${e.contextSentence}\"")
                                                        }
                                                    }
                                                    copyTextToClipboard(context, "Vocabulary Batch", allText)
                                                },
                                                leadingIcon = { Icon(Icons.Filled.ContentPaste, contentDescription = null) }
                                            )
                                            DropdownMenuItem(
                                                text = { Text(menuString(R.string.ui_delete_all_0817058), color = MaterialTheme.colorScheme.error) },
                                                onClick = {
                                                    showBatchMenu = false
                                                    onConfirmDeleteVocabDocId(doc.id)
                                                },
                                                leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) }
                                            )
                                        }
                                    }
                                    ExpandIcon(isExpanded, toggle)
                                }
                                if (isExpanded) Column(Modifier.padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                    entries.forEach { entry ->
                                        VocabularyEntryRow(
                                            entry = entry,
                                            document = doc,
                                            onOpenDocumentAt = onOpenDocumentAt,
                                            onRemoveVocabularyWord = onRemoveVocabularyWord,
                                            onRefreshVocabularyMeaning = onRefreshVocabularyMeaning
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                "Quizzes" -> {
                    studyQuizSection(
                        quizzes = uiState.quizzes,
                        documents = documents,
                        onOpenAiStudyTools = onOpenAiStudyTools,
                        onShowPasteQuiz = { onShowPasteQuiz() },
                        onShowQuizLabMetrics = { onShowQuizLabMetrics() },
                        onPlayQuiz = { onPlayQuiz(it) },
                        onDeleteQuiz = { onDeleteQuiz(it) }
                    )
                }
                "History" -> {
                    studyHistorySection(
                        readingHistory = uiState.readingHistory,
                        documents = documents,
                        onClearReadingHistory = onClearReadingHistory,
                        onRemoveReadingHistoryEntry = onRemoveReadingHistoryEntry,
                        onOpenDocumentAt = onOpenDocumentAt,
                        onGoToLibrary = { onNavigateToTab(VeritasHomeTab.LIBRARY) },
                        onImportFile = onImportFile
                    )
                }
                "Flashcards" -> {
                    if (flashcardSets.isEmpty()) {
                        item {
                            StudyEmptyState(
                                title = menuString(R.string.l10n_no_flashcards_yet),
                                description = menuString(R.string.ui_start_with_your_own_cards_or_questions_or_build_a_set_from_a_book),
                                action = menuString(R.string.study_ai_choose_book), onAction = onOpenAiStudyTools,
                                otherAction = menuString(R.string.ui_paste_cards), onOtherAction = onShowPasteFlashcards
                            )
                        }
                    } else {
                        item {
                            SectionHeader(menuString(R.string.ui_your_decks), action = menuString(R.string.ui_paste_cards), onAction = onShowPasteFlashcards)
                        }
                        val books = documents.associateBy { it.id }
                        // Tile width follows the available pane and text size.
                        items(flashcardSets.chunked(columns), key = { row -> row.first().setId }) { row ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(24.dp)
                            ) {
                                row.forEach { set ->
                                    FlashcardSetTile(
                                        set = set,
                                        document = set.book(books),
                                        modifier = Modifier.weight(1f).testTag("study-deck-${set.setId}"),
                                        onOpen = {
                                            onOpenFlashcardViewer(set.name, set.cards)
                                        },
                                        onViewBucket = { bucket ->
                                            onOpenFlashcardViewer("${set.name} · ${bucket.replaceFirstChar { it.uppercase() }}", set.cards.filter { it.recall == bucket })
                                        },
                                        onRename = { onRenameFlashcardSet(set) },
                                        onDelete = { onDeleteFlashcardSet(set.setId) }
                                    )
                                }
                                repeat(columns - row.size) { Spacer(modifier = Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            }
                }

}
}

@Composable
internal fun ExpandIcon(expanded: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
            menuString(if (expanded) R.string.ui_collapse else R.string.ui_expand), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
