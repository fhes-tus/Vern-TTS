package com.veritas.reader.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.veritas.reader.CardImport
import com.veritas.reader.VernAlertDialog as AlertDialog
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection
import com.veritas.reader.VernDialog as Dialog
import androidx.compose.ui.window.DialogProperties
import com.veritas.reader.Flashcard
import com.veritas.reader.FlashcardProgress
import com.veritas.reader.FlashcardSet
import com.veritas.reader.GeneralNote
import com.veritas.reader.restoreStreak
import kotlinx.coroutines.launch
import com.veritas.reader.QuizSet
import com.veritas.reader.ReaderSettings
import com.veritas.reader.ReaderTrackerSnapshot
import com.veritas.reader.SavedDocument
import com.veritas.reader.VeritasPackStyle
import com.veritas.reader.VeritasReadingListCatalog
import com.veritas.reader.VocabularyEntry
import com.veritas.reader.ui.ReaderUi
import com.veritas.reader.ui.VeritasMotion
import kotlinx.coroutines.launch
import com.veritas.reader.ui.kit.Button
import com.veritas.reader.ui.kit.Card
import com.veritas.reader.ui.kit.LinearProgressIndicator
import com.veritas.reader.ui.kit.ModalBottomSheet
import com.veritas.reader.ui.kit.OutlinedTextField
import com.veritas.reader.ui.kit.TextButton
import com.veritas.reader.ui.kit.dangerTextColors
import com.veritas.reader.ui.kit.dangerButtonColors
import com.veritas.reader.ui.kit.VernMaterial


@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LibraryDialogsAndSheetsHost(
    activePlayingQuiz: QuizSet?,
    onDismissActivePlayingQuiz: () -> Unit,
    onRecordQuizScore: (String, Int) -> Unit,
    showGeminiApiKeyDialog: Boolean,
    onDismissGeminiApiKeyDialog: () -> Unit,
    showQuizLabMetrics: Boolean,
    onDismissQuizLabMetrics: () -> Unit,
    onPlayQuiz: (QuizSet) -> Unit,
    onShowPasteQuiz: () -> Unit,
    quizToDelete: QuizSet?,
    onDismissQuizToDelete: () -> Unit,
    onDeleteQuiz: (String) -> Unit,
    showPasteQuiz: Boolean,
    onDismissPasteQuiz: () -> Unit,
    onSaveQuiz: (QuizSet) -> Unit,
    showContentSearchResults: Boolean,
    onDismissContentSearchResults: () -> Unit,
    showPasteFlashcards: Boolean,
    onDismissPasteFlashcards: () -> Unit,
    onImportFlashcards: (CardImport) -> Unit,
    onRestoreFlashcard: (FlashcardProgress) -> Unit,
    onOpenBookPage: (String, Int) -> Unit,
    flashcardSets: List<FlashcardSet>,
    onOpenDocumentAt: (SavedDocument, Int) -> Unit,
    // Bottom dialogs & sheets
    showImportSheet: Boolean,
    onDismissImportSheet: () -> Unit,
    importSheetMode: ImportSheetMode,
    onImportSheetModeChange: (ImportSheetMode) -> Unit,
    draftText: String,
    onDraftTextChange: (String) -> Unit,
    onCreateFromDraft: () -> Unit,
    onImportWebArticle: (String) -> Unit,
    onImportFile: () -> Unit,
    onImportImage: () -> Unit,
    onOpenFileBrowser: () -> Unit,
    onOpenClassicsCatalog: () -> Unit,
    onWriteGeneralNote: () -> Unit,
    manageListsDocument: SavedDocument?,
    onDismissManageLists: () -> Unit,
    readingListCatalog: VeritasReadingListCatalog,
    onCreateReadingList: (String, String?) -> Unit,
    onAddDocumentToReadingList: (String, String) -> Unit,
    onRemoveDocumentFromReadingList: (String, String) -> Unit,
    showQueue: Boolean,
    onDismissQueue: () -> Unit,
    queuedDocuments: List<SavedDocument>,
    onMoveQueueBy: (SavedDocument, Int) -> Unit,
    onRemoveFromQueue: (SavedDocument) -> Unit,
    onClearQueue: () -> Unit,
    onPlayQueue: () -> Unit,
    confirmBatchDelete: Boolean,
    onDismissConfirmBatchDelete: () -> Unit,
    selectedDocumentIds: Set<String>,
    onClearSelectedDocuments: () -> Unit,
    onBatchDeleteDocuments: (Set<String>) -> Unit,
    confirmAnnotationDelete: Boolean,
    onDismissConfirmAnnotationDelete: () -> Unit,
    selectedAnnotationKeys: Set<String>,
    onClearSelectedAnnotations: () -> Unit,
    onDeleteAnnotations: (Set<String>) -> Unit,
    showHomeSidebar: Boolean,
    onDismissHomeSidebar: () -> Unit,
    welcomeName: String,
    readerTrackerSnapshot: ReaderTrackerSnapshot,
    onNavigateToTab: (VeritasHomeTab) -> Unit,
    showReadingStatsHome: Boolean,
    onDismissReadingStatsHome: () -> Unit,
    onOpenStats: () -> Unit,
    onOpenSettingsHub: () -> Unit,
    onOpenReadingLists: () -> Unit,
    onOpenReadingHistory: () -> Unit,
    onOpenSyncCenter: () -> Unit = {},
    documents: List<SavedDocument>,
    documentReadingTimes: Map<String, Long>,
    readerSettings: ReaderSettings,
    onSaveReaderSettings: (ReaderSettings) -> Unit,
    viewerCards: List<FlashcardProgress>?,
    viewerSetName: String,
    onDismissViewerCards: () -> Unit,
    onRateFlashcardRecall: (String, String, (Boolean) -> Unit) -> Unit,
    onDeleteFlashcard: (String) -> Unit,
    renameSetTarget: FlashcardSet?,
    onDismissRenameSetTarget: () -> Unit,
    onRenameFlashcardSet: (String, String) -> Unit,
    showBatchCollectionDialog: Boolean,
    onDismissBatchCollectionDialog: () -> Unit,
    batchCollectionDraft: String,
    onBatchCollectionDraftChange: (String) -> Unit,
    onBatchSetCollectionDocuments: (Set<String>, String) -> Unit,
    confirmDeleteVocabDocId: String?,
    onDismissConfirmDeleteVocabDocId: () -> Unit,
    vocabDocs: List<Triple<SavedDocument, GeneralNote, List<VocabularyEntry>>>,
    onRemoveVocabularyWord: (String, String) -> Unit,
    isOpeningDocument: Boolean,
    onDismissOpeningDocument: () -> Unit = {},
    uiState: ReaderUi
) {
    LocalContext.current

    val playingQuiz = activePlayingQuiz
    if (playingQuiz != null) {
        QuizPlayerDialog(
            questions = playingQuiz.questions,
            quizTitle = playingQuiz.title,
            quizId = playingQuiz.id,
            book = documents.firstOrNull { it.id == playingQuiz.documentId },
            lastTry = uiState.quizzes.firstOrNull { it.id == playingQuiz.id }?.tries?.lastOrNull(),
            onOpenPage = onOpenBookPage,
            onMakeCards = { cards -> onImportFlashcards(CardImport(playingQuiz.title, cards, playingQuiz.documentId.ifBlank { "pasted" }, "quiz:${playingQuiz.id}")) },
            onQuestionsChange = { questions -> onSaveQuiz(playingQuiz.copy(questions = questions)) },
            onSaveScore = { score -> onRecordQuizScore(playingQuiz.id, score) },
            onDismiss = { onDismissActivePlayingQuiz() }
        )
    }
    if (showGeminiApiKeyDialog) {
        GeminiApiKeyDialog(onDismiss = { onDismissGeminiApiKeyDialog() })
    }
    if (showQuizLabMetrics) {
        QuizLabMetricsDialog(
            quizzes = uiState.quizzes,
            documents = uiState.documents,
            onPlayQuiz = { onPlayQuiz(it) },
            onNewQuiz = { onShowPasteQuiz() },
            onDismiss = { onDismissQuizLabMetrics() }
        )
    }
    val deletingQuiz = quizToDelete
    if (deletingQuiz != null) {
        AlertDialog(
            onDismissRequest = { onDismissQuizToDelete() },
            title = { Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_delete_quiz)) },
            text = { Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.l10n_dynamic_094, com.veritas.reader.ui.screens.localizedUiValue(deletingQuiz.title))) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteQuiz(deletingQuiz.id)
                        onDismissQuizToDelete()
                    }
                , colors = dangerButtonColors()) {
                    Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { onDismissQuizToDelete() }) { Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_cancel)) }
            }
        )
    }

    if (showPasteQuiz || showPasteFlashcards) {
        val close = { onDismissPasteQuiz(); onDismissPasteFlashcards() }
        PasteStudySheet(showPasteQuiz, flashcardSets, documents, onImportFlashcards, onStartQuiz = { onSaveQuiz(it); close(); onPlayQuiz(it) }, onDismiss = close)
    }
    if (showContentSearchResults) {
        AlertDialog(
            onDismissRequest = { onDismissContentSearchResults() },
            confirmButton = {
                TextButton(onClick = { onDismissContentSearchResults() }) { Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_close)) }
            },
            title = { Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_in_your_documents)) },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 480.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    when {
                        uiState.librarySearchInProgress -> {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_searching_every_document), style = MaterialTheme.typography.bodySmall)
                        }
                        uiState.librarySearchHits.isEmpty() ->
                            Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_no_matches_inside_any_document), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        else -> uiState.librarySearchHits.forEach { hit ->
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onDismissContentSearchResults()
                                        onOpenDocumentAt(hit.document, hit.sentenceIndex)
                                    },
                                shape = VeritasPackStyle.compactShape(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                            ) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(hit.document.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(hit.snippet, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                    Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.l10n_dynamic_095, com.veritas.reader.ui.screens.localizedUiValue(hit.sentenceIndex + 1)), style = MaterialTheme.typography.labelSmall, color = VernMaterial.ink())
                                }
                            }
                        }
                    }
                }
            }
        )
    }


    if (showImportSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val sheetScope = rememberCoroutineScope()
        var closingSheet by remember { mutableStateOf(false) }
        ModalBottomSheet(
            shape = VeritasPackStyle.sheetShape(),
            onDismissRequest = {
                onDismissImportSheet()
                onImportSheetModeChange(ImportSheetMode.MENU)
            },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface
        ) {
            val motion = VeritasMotion.scheme
            val focus = LocalFocusManager.current
            val keyboard = LocalSoftwareKeyboardController.current
            val forward = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
            val travel = if (motion.reduceMotion) 0 else with(LocalDensity.current) { 14.dp.roundToPx() } * forward
            val backToOptions = {
                focus.clearFocus()
                keyboard?.hide()
                onImportSheetModeChange(ImportSheetMode.MENU)
            }
            AnimatedContent(
                targetState = importSheetMode,
                modifier = Modifier.fillMaxWidth(),
                transitionSpec = {
                    val offset = if (targetState == ImportSheetMode.MENU) -travel else travel
                    val enter = fadeIn(motion.fastEffects()) + slideInHorizontally(motion.fastSpatial()) { offset }
                    (enter togetherWith fadeOut(motion.fastEffects()))
                        .using(SizeTransform { _, _ -> motion.fastSpatial() })
                },
                label = "importSheetMode"
            ) { mode ->
                val active = mode == importSheetMode && !closingSheet
                when (mode) {
                    ImportSheetMode.MENU -> ImportSheetMenu(
                        enabled = active,
                        onSelectOption = { option ->
                            when (option) {
                                ImportOption.FILE -> {
                                    onDismissImportSheet()
                                    onImportFile()
                                }
                                ImportOption.WEB -> onImportSheetModeChange(ImportSheetMode.WEB)
                                ImportOption.PASTE -> onImportSheetModeChange(ImportSheetMode.PASTE)
                                ImportOption.SCAN -> {
                                    onDismissImportSheet()
                                    onImportImage()
                                }
                                ImportOption.BROWSE -> {
                                    onDismissImportSheet()
                                    onOpenFileBrowser()
                                }
                                ImportOption.CLASSICS -> {
                                    onDismissImportSheet()
                                    onOpenClassicsCatalog()
                                }
                                ImportOption.WRITE_NOTE -> {
                                    onDismissImportSheet()
                                    onWriteGeneralNote()
                                }
                            }
                        },
                        onDismiss = {
                            closingSheet = true
                            sheetScope.launch {
                                try {
                                    sheetState.hide()
                                    if (!sheetState.isVisible) onDismissImportSheet()
                                } finally {
                                    closingSheet = false
                                }
                            }
                        }
                    )
                    ImportSheetMode.WEB -> ImportSheetWeb(
                        urlText = draftText,
                        onUrlChange = onDraftTextChange,
                        enabled = active,
                        onImport = { url ->
                            onImportWebArticle(url)
                            onDismissImportSheet()
                            onImportSheetModeChange(ImportSheetMode.MENU)
                        },
                        onBack = backToOptions
                    )
                    ImportSheetMode.PASTE -> ImportSheetPaste(
                        pastedText = draftText,
                        onTextChange = onDraftTextChange,
                        enabled = active,
                        onSave = {
                            onCreateFromDraft()
                            onDismissImportSheet()
                            onImportSheetModeChange(ImportSheetMode.MENU)
                        },
                        onBack = backToOptions
                    )
                }
            }
        }
    }

    // Filter dialog removed — filters are handled inline via chip row and
    // the LibraryControlsCard. No modal needed.

    manageListsDocument?.let { doc ->
        ManageDocumentListsDialog(
            document = doc,
            catalog = readingListCatalog,
            onDismiss = { onDismissManageLists() },
            onCreateReadingList = { title ->
                onCreateReadingList(title, doc.id)
            },
            onAddDocumentToReadingList = onAddDocumentToReadingList,
            onRemoveDocumentFromReadingList = onRemoveDocumentFromReadingList
        )
    }

    if (showQueue) {
        VeritasQueueSheet(
            queue = queuedDocuments,
            onMove = onMoveQueueBy,
            onRemove = onRemoveFromQueue,
            onClear = { onClearQueue(); onDismissQueue() },
            onPlay = { onPlayQueue() },
            onDismiss = { onDismissQueue() }
        )
    }

    if (confirmBatchDelete) {
        AlertDialog(
            onDismissRequest = { onDismissConfirmBatchDelete() },
            confirmButton = {
                TextButton(
                    onClick = {
                        onBatchDeleteDocuments(selectedDocumentIds)
                        onClearSelectedDocuments()
                        onDismissConfirmBatchDelete()
                    }
                , colors = dangerTextColors()) { Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { onDismissConfirmBatchDelete() }) { Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_cancel)) }
            },
            title = { Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_delete_selected_readings)) },
            text = { Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.l10n_dynamic_209, com.veritas.reader.ui.screens.localizedUiValue(selectedDocumentIds.size))) }
        )
    }

    if (confirmAnnotationDelete) {
        AlertDialog(
            onDismissRequest = { onDismissConfirmAnnotationDelete() },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteAnnotations(selectedAnnotationKeys)
                        onClearSelectedAnnotations()
                        onDismissConfirmAnnotationDelete()
                    }
                , colors = dangerTextColors()) { Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { onDismissConfirmAnnotationDelete() }) { Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_cancel)) }
            },
            title = { Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_delete_selected_marks)) },
            text = { Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.l10n_dynamic_210, com.veritas.reader.ui.screens.localizedUiValue(selectedAnnotationKeys.size))) }
        )
    }

    if (showHomeSidebar) {
        val sidebarContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
        HomeSidebarDialog(
            name = welcomeName,
            snapshot = readerTrackerSnapshot,
            libraryCount = uiState.documents.size,
            collectionsCount = uiState.readingListCatalog.lists.size,
            historyCount = uiState.readingHistory.size,
            onRestoreStreak = {
                kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                    runCatching { com.veritas.reader.DocumentRepository(sidebarContext).restoreStreak() }
                    com.veritas.reader.ReadingSessionTracker.get(sidebarContext).flush()
                }
            },
            onDismiss = { onDismissHomeSidebar() },
            onOpenLibrary = {
                onNavigateToTab(VeritasHomeTab.LIBRARY)
                onDismissHomeSidebar()
            },
            onOpenStats = {
                onOpenStats()
                onDismissHomeSidebar()
            },
            onOpenSettings = {
                onDismissHomeSidebar()
                onOpenSettingsHub()
            },
            onOpenReadingLists = {
                onDismissHomeSidebar()
                onOpenReadingLists()
            },
            onOpenReadingHistory = {
                onDismissHomeSidebar()
                onOpenReadingHistory()
            },
            onOpenSyncCenter = {
                onDismissHomeSidebar()
                onOpenSyncCenter()
            },
        )
    }

    if (showReadingStatsHome) {
        ReadingStatsDashboardDialog(
            snapshot = readerTrackerSnapshot,
            documents = documents,
            documentReadingTimes = documentReadingTimes,
            onOpenDocument = { onOpenDocumentAt(it, it.currentIndex) },
            readerSettings = readerSettings,
            onGoalMinutesChange = { minutes ->
                onSaveReaderSettings(readerSettings.copy(dailyGoalMinutes = minutes))
            },
            onDismiss = { onDismissReadingStatsHome() }
        )
    }

    viewerCards?.let { deck ->
        FlashcardViewerDialog(
            setName = viewerSetName,
            cards = deck,
            onRate = onRateFlashcardRecall,
            onDeleteCard = onDeleteFlashcard,
            library = uiState.flashcards,
            documents = documents,
            onRestoreCard = onRestoreFlashcard,
            onOpenPage = onOpenBookPage,
            onDismiss = { onDismissViewerCards() }
        )
    }

    renameSetTarget?.let { target ->
        var draft by remember(target.setId) { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { onDismissRenameSetTarget() },
            title = { Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_rename_set)) },
            confirmButton = {
                Button(onClick = { onRenameFlashcardSet(target.setId, draft); onDismissRenameSetTarget() }) { Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_save)) }
            },
            dismissButton = { TextButton(onClick = { onDismissRenameSetTarget() }) { Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_cancel)) } },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    singleLine = true,
                    label = { Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_set_name)) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        )
    }

    if (showBatchCollectionDialog) {
        AlertDialog(
            onDismissRequest = { onDismissBatchCollectionDialog() },
            confirmButton = {
                TextButton(
                    enabled = batchCollectionDraft.isNotBlank(),
                    onClick = {
                        onBatchSetCollectionDocuments(selectedDocumentIds, batchCollectionDraft)
                        onClearSelectedDocuments()
                        onBatchCollectionDraftChange("")
                        onDismissBatchCollectionDialog()
                    }
                ) { Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_add)) }
            },
            dismissButton = {
                TextButton(onClick = { onDismissBatchCollectionDialog() }) { Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_cancel)) }
            },
            title = { Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.collection_add_selected)) },
            text = {
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    readingListCatalog.activeLists.forEach { list ->
                        TextButton(onClick = { onBatchCollectionDraftChange(list.title) }) { Text(list.title) }
                    }
                OutlinedTextField(
                    value = batchCollectionDraft,
                    onValueChange = { onBatchCollectionDraftChange(it) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_collection)) },
                    placeholder = { Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_new_collection_name)) },
                    singleLine = true
                )
                }
            }
        )
    }

    confirmDeleteVocabDocId?.let { delDocId ->
        AlertDialog(
            onDismissRequest = { onDismissConfirmDeleteVocabDocId() },
            title = { Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_delete_all_vocabulary)) },
            text = { Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_this_will_permanently_remove_all_vocabulary_words_saved_for_this)) },
            confirmButton = {
                Button(
                    onClick = {
                        vocabDocs.firstOrNull { it.first.id == delDocId }?.third?.forEach { entry ->
                            onRemoveVocabularyWord(delDocId, entry.word)
                        }
                        onDismissConfirmDeleteVocabDocId()
                    }
                , colors = dangerButtonColors()) {
                    Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_delete_all))
                }
            },
            dismissButton = {
                TextButton(onClick = { onDismissConfirmDeleteVocabDocId() }) {
                    Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_cancel))
                }
            }
        )
    }

    if (isOpeningDocument) {
        Dialog(
            onDismissRequest = onDismissOpeningDocument,
            properties = DialogProperties(dismissOnBackPress = true, dismissOnClickOutside = false)
        ) {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Row(
                    modifier = Modifier.padding(24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    val bookTitle = uiState.importSourceName.takeIf { it.isNotBlank() }
                    Text(
                        text = if (!bookTitle.isNullOrBlank()) com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.l10n_dynamic_096, com.veritas.reader.ui.screens.localizedUiValue(bookTitle)) else com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_opening_document),
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }

}
