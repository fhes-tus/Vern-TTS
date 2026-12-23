package com.veritas.reader.ui.screens

import com.veritas.reader.ui.animateVeritasItem
import com.veritas.reader.ui.expandTurn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import com.veritas.reader.R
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
    // Bookmarks, booknotes and words show everything together first, newest first or A to Z; "By book" groups them.
    var grouping by rememberSaveable { mutableStateOf(STUDY_ALL) }
    val bookPageId = annotationFilter.takeIf { it.startsWith(STUDY_BOOK_PAGE) }?.removePrefix(STUDY_BOOK_PAGE)
    // Sections of a book's page the reader opened or closed, reset for each book.
    var bookSections by remember(bookPageId) { mutableStateOf<Set<String>>(emptySet()) }
    val booksById = remember(documents) { documents.associateBy { it.id } }
    val studyBooks = remember(booksById, flashcardSets, uiState.quizzes, vocabDocs, annotatedDocuments) {
        val saved = mutableMapOf<String, Int>()
        fun add(id: String?, count: Int) { if (id != null && id in booksById && count > 0) saved[id] = (saved[id] ?: 0) + count }
        flashcardSets.forEach { add(it.book(booksById)?.id, it.cards.size) }
        uiState.quizzes.forEach { add(it.documentId, 1) }
        vocabDocs.forEach { (doc, _, entries) -> add(doc.id, entries.size) }
        annotatedDocuments.forEach { add(it.document.id, it.annotations.size + if (it.documentNote.isBlank()) 0 else 1) }
        saved.map { (id, count) -> StudyBook(booksById.getValue(id), count) }.sortedByDescending { it.document.updatedAt }
    }
    val allBookmarkGroups = remember(bookmarksOnly) {
        bookmarksOnly.flatMap { marked -> groupBookmarks(marked.document, marked.annotations.filter { it.type == AnnotationType.BOOKMARK }) }
            .sortedByDescending { group -> group.annotations.maxOf { it.updatedAt } }
    }
    val allNoteGroups = remember(notesOnly) {
        notesOnly.flatMap { marked -> groupNotes(marked.document, marked.annotations.filter { it.type == AnnotationType.NOTE }) }
            .sortedByDescending { group -> group.annotations.maxOf { it.updatedAt } }
    }
    val allWords = remember(vocabDocs) {
        vocabDocs.flatMap { (doc, _, entries) -> entries.map { doc to it } }.sortedBy { it.second.word.lowercase() }
    }
    fun sentenceOf(document: SavedDocument): (Int) -> String? = { index -> loadedDocSentences[document.id]?.second?.getOrNull(index) }

                                BoxWithConstraints(modifier.fillMaxSize()) {
                                // Decks are rows, so a phone shows one column of them.
                                val gutter = com.veritas.reader.ui.kit.contentGutter(maxWidth, PageMargin)
                                val columns = vernCollectionColumns((maxWidth - gutter * 2).value, 236f, LocalDensity.current.fontScale, gapDp = 24f)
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
                                        },
                                    state = studyListState,
                                    contentPadding = PaddingValues(start = gutter, end = gutter, top = 8.dp, bottom = floatingBottomPadding + 24.dp),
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

                                    // Every section is its own page under the overview, with a way back.
                                    if (annotationFilter != "Overview") item(key = "study-page-title") {
                                        val title = bookPageId?.let { id -> documents.firstOrNull { it.id == id }?.title }
                                            ?: localizedCatalogLabel(annotationFilter)
                                        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                            IconButton(onClick = { onAnnotationFilterChange("Overview") }, modifier = Modifier.offset(x = (-12).dp).testTag("study-page-back")) {
                                                Icon(Icons.AutoMirrored.Filled.ArrowBack, menuString(R.string.ui_back))
                                            }
                                            Text(title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground,
                                                maxLines = 2, overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f).offset(x = (-4).dp).semantics { heading() }.testTag("study-page-title"))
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
                                                onExportStudyGuide = { showStudyGuideBookPicker = true },
                                                books = studyBooks,
                                                onOpenBook = { onAnnotationFilterChange(STUDY_BOOK_PAGE + it.id) }
                                            )
                                        }
                                    }

                                    when (annotationFilter) {
                STUDY_BOOK_PAGE + bookPageId -> bookPageId?.let { id ->
                    val doc = booksById[id]
                    if (doc == null) item(key = "study-book-missing") {
                        StudyBookEmptyState(menuString(R.string.study_ui_removed_book), "", documents.isNotEmpty(),
                            onGoToLibrary = { onNavigateToTab(VeritasHomeTab.LIBRARY) }, onImportFile = onImportFile)
                    } else {
                        val marked = annotatedDocuments.firstOrNull { it.document.id == id }
                        studyBookPage(
                            document = doc,
                            sets = flashcardSets.filter { it.book(booksById)?.id == id },
                            quizzes = uiState.quizzes.filter { it.documentId == id },
                            annotations = marked?.annotations.orEmpty(),
                            documentNote = marked?.documentNote.orEmpty(),
                            words = vocabDocs.firstOrNull { it.first.id == id }?.third.orEmpty(),
                            sentenceText = sentenceOf(doc),
                            onOpenDocument = onOpenDocument,
                            onOpenDocumentAt = onOpenDocumentAt,
                            onOpenFlashcardViewer = onOpenFlashcardViewer,
                            onPlayQuiz = onPlayQuiz,
                            onDeleteAnnotations = onDeleteAnnotations,
                            onRemoveVocabularyWord = onRemoveVocabularyWord,
                            onRefreshVocabularyMeaning = onRefreshVocabularyMeaning,
                            toggled = bookSections,
                            onToggle = { key -> bookSections = if (key in bookSections) bookSections - key else bookSections + key }
                        )
                    }
                }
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
                        item(key = "study-grouping") { StudyGrouping(menuString(R.string.ui_all), grouping) { grouping = it } }
                        if (grouping == STUDY_ALL) items(allBookmarkGroups, key = { "all-bookmark-${it.document.id}-${it.id}" }) { group ->
                            Box(animateVeritasItem()) {
                            BookmarkGroupCard(group, sentenceOf(group.document), { onOpenDocumentAt(group.document, it) },
                                { onDeleteAnnotations(group.annotations.map { it.stableKey }.toSet()) }) {
                                PassageSource(group.document, sentenceLabel(group.startSentence, group.endSentence)) {
                                    onOpenDocumentAt(group.document, group.startSentence)
                                }
                            }
                            }
                        } else bookmarksOnly.forEach { markedDocument ->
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
                        item(key = "study-grouping") { StudyGrouping(menuString(R.string.ui_all), grouping) { grouping = it } }
                        if (grouping == STUDY_ALL) {
                            items(notesOnly.filter { it.documentNote.isNotBlank() }, key = { "all-document-note-${it.document.id}" }, contentType = { "document-note" }) { marked ->
                                Box(animateVeritasItem()) {
                                val doc = marked.document
                                StudyRow(doc, doc.title, menuString(R.string.ui_general_document_note),
                                    Modifier.clickable(role = Role.Button) { onOpenDocumentAt(doc, doc.currentIndex.coerceAtLeast(0)) },
                                    note = marked.documentNote.take(240))
                                }
                            }
                            items(allNoteGroups, key = { "all-note-${it.document.id}-${it.id}" }, contentType = { "note-group" }) { group ->
                                Box(animateVeritasItem()) {
                                NoteGroupCard(group, sentenceOf(group.document), { onOpenDocumentAt(group.document, it) },
                                    { onDeleteAnnotations(group.annotations.map { it.stableKey }.toSet()) }) {
                                    PassageSource(group.document, sentenceLabel(group.startSentence, group.endSentence)) {
                                        onOpenDocumentAt(group.document, group.startSentence)
                                    }
                                }
                                }
                            }
                        } else notesOnly.forEach { markedDocument ->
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
                        item(key = "study-grouping") { StudyGrouping(menuString(R.string.study_hub_a_to_z), grouping) { grouping = it } }
                        if (grouping == STUDY_ALL) itemsIndexed(allWords, key = { index, (doc, entry) -> "word-$index-${doc.id}-${entry.word}" }) { _, (doc, entry) ->
                            Box(animateVeritasItem()) {
                            VocabularyEntryRow(entry, doc, onOpenDocumentAt, onRemoveVocabularyWord, onRefreshVocabularyMeaning)
                            }
                        } else {
                        // Words from books that were removed are kept together, under one heading, instead of one "Deleted Book" each.
                        val (keptVocab, removedVocab) = vocabDocs.partition { (doc, _, _) -> doc.id == com.veritas.reader.DICTIONARY_VOCAB_ID || doc.id in booksById }
                        keptVocab.forEach { (doc, _, entries) ->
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
                        if (removedVocab.isNotEmpty()) item(key = "vocab-removed") {
                            val open = "removed" in toggledVocabDocIds
                            val toggle = { toggledVocabDocIds = if (open) toggledVocabDocIds - "removed" else toggledVocabDocIds + "removed" }
                            StudyRow(null, menuString(R.string.study_ui_removed_book),
                                menuString(R.string.l10n_dynamic_213, localizedUiValue(removedVocab.sumOf { it.third.size })),
                                Modifier.clickable(onClick = toggle)) { ExpandIcon(open, toggle) }
                            if (open) Column(Modifier.padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                removedVocab.forEach { (doc, _, entries) ->
                                    entries.forEach { VocabularyEntryRow(it, doc, onOpenDocumentAt, onRemoveVocabularyWord, onRefreshVocabularyMeaning) }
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
                        items(flashcardSets.chunked(columns), key = { row -> row.first().setId }, contentType = { "flashcard-row" }) { row ->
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
        Icon(Icons.Filled.KeyboardArrowDown, menuString(if (expanded) R.string.ui_collapse else R.string.ui_expand),
            Modifier.expandTurn(expanded), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
