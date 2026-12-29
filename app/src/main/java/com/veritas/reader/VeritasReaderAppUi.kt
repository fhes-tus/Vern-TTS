package com.veritas.reader
import androidx.compose.runtime.SideEffect
import com.veritas.reader.ui.restoreFlashcard
import com.veritas.reader.ui.openPcBook
import com.veritas.reader.ui.openBookPage
import com.veritas.reader.ui.givesWayToPages
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

import com.veritas.reader.ui.loadVoicesForEngine
import com.veritas.reader.ui.previewVoice
import com.veritas.reader.ui.refreshVoiceEngines
import com.veritas.reader.ui.useSystemDefaultVoice
import com.veritas.reader.ui.selectVoiceEngine
import com.veritas.reader.ui.selectVoice
import com.veritas.reader.ui.cancelAiStudyGeneration
import com.veritas.reader.ui.openBookArchive
import com.veritas.reader.ui.currentReaderIndex
import com.veritas.reader.ui.isReaderPlaying


import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.veritas.reader.ui.KeptScreen
import com.veritas.reader.ui.VeritasMotion
import com.veritas.reader.ui.rememberReaderUi
import androidx.lifecycle.viewmodel.compose.viewModel
import com.veritas.reader.ui.OnboardingController
import com.veritas.reader.ui.OnboardingStep
import com.veritas.reader.ui.screens.NoteCollectionActions
import com.veritas.reader.ui.ReaderViewModel
import com.veritas.reader.ui.setDraftNoteLabels
import com.veritas.reader.ui.createNoteLabel
import com.veritas.reader.ui.setGeneralNoteLabels
import com.veritas.reader.ui.restoreGeneralNoteRevision
import com.veritas.reader.ui.noteRevisions
import com.veritas.reader.ui.permanentlyDeleteTrashedGeneralNote
import com.veritas.reader.ui.restoreTrashedGeneralNote
import com.veritas.reader.ui.deleteNoteNotebook
import com.veritas.reader.ui.renameNoteNotebook
import com.veritas.reader.ui.moveGeneralNoteToNotebook
import com.veritas.reader.ui.createNoteNotebook
import com.veritas.reader.ui.saveNotesSettings
import com.veritas.reader.ui.addDocumentToReadingList
import com.veritas.reader.ui.appendVocabularyWord
import com.veritas.reader.ui.beginSentenceNote
import com.veritas.reader.ui.addBookmarkGroup
import com.veritas.reader.ui.changeGeneralNoteColor
import com.veritas.reader.ui.clearQueue
import com.veritas.reader.ui.clearReadingHistory
import com.veritas.reader.ui.createAndOpenDocument
import com.veritas.reader.ui.createReadingList
import com.veritas.reader.ui.createWelcomeDocumentSilently
import com.veritas.reader.ui.deleteAnnotations
import com.veritas.reader.ui.deleteDocuments
import com.veritas.reader.ui.deleteFlashcard
import com.veritas.reader.ui.deleteFlashcardSet
import com.veritas.reader.ui.deleteGeneralNote
import com.veritas.reader.ui.deleteQuiz
import com.veritas.reader.ui.discardRecordedSoundFile
import com.veritas.reader.ui.dismissQuestChecklist
import com.veritas.reader.ui.downloadClassicBook
import com.veritas.reader.ui.exportActiveDocumentToAudio
import com.veritas.reader.ui.applySettingsProfile
import com.veritas.reader.ui.exportStudyGuidePdf
import com.veritas.reader.ui.favoriteDocuments
import com.veritas.reader.ui.withVisibility
import com.veritas.reader.ui.importFlashcards
import com.veritas.reader.ui.importWebArticle
import com.veritas.reader.ui.moveQueueItem
import com.veritas.reader.ui.moveToNextSearchMatch
import com.veritas.reader.ui.moveToPreviousSearchMatch
import com.veritas.reader.ui.openCurrentPageTextEditor
import com.veritas.reader.ui.openDocumentNotes
import com.veritas.reader.ui.openFileBrowser
import com.veritas.reader.ui.addWordsOfPicture
import com.veritas.reader.ui.openSelectionTextEditor
import com.veritas.reader.ui.undoPictureText
import com.veritas.reader.ui.prepareImport
import com.veritas.reader.ui.queueDocuments
import com.veritas.reader.ui.rateFlashcardRecall
import com.veritas.reader.ui.recordQuizScore
import com.veritas.reader.ui.removeDocumentFromReadingList
import com.veritas.reader.ui.removeReadingHistoryEntry
import com.veritas.reader.ui.removeVocabularyWord
import com.veritas.reader.ui.refreshVocabularyMeaning
import com.veritas.reader.ui.renameFlashcardSet
import com.veritas.reader.ui.reorderDocuments
import com.veritas.reader.ui.saveAskAiSettings
import com.veritas.reader.ui.saveQuiz
import com.veritas.reader.ui.saveReaderSettings
import com.veritas.reader.ui.saveRecordedSoundFile
import com.veritas.reader.ui.saveVoiceSettings
import com.veritas.reader.ui.screens.LibraryScreen
import com.veritas.reader.ui.screens.OnboardingQuestChecklist
import com.veritas.reader.ui.screens.FirstChapterPrompt
import com.veritas.reader.ui.screens.ReaderScreen
import com.veritas.reader.ui.screens.ReaderScreenState
import com.veritas.reader.ui.searchLibraryContent
import com.veritas.reader.ui.setCollectionForDocuments
import com.veritas.reader.ui.startRecordSoundFile
import com.veritas.reader.ui.stopRecordSoundFile
import com.veritas.reader.ui.toggleBookmark
import com.veritas.reader.ui.toggleFavorite
import com.veritas.reader.ui.toggleGeneralNotePin
import com.veritas.reader.ui.toggleQueue
import com.veritas.reader.ui.importSharedNote
import com.veritas.reader.ui.updateSearchQuery
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File


internal const val MAIN_ACTIVITY_TAG = "MainActivity"


@Composable
internal fun VeritasReaderApp(
    initialShare: IncomingShare?,
    widgetAction: String? = null,
    noteId: String? = null
) {
    val context = LocalContext.current
    val viewModel: ReaderViewModel = viewModel()
    val views = rememberReaderUi(viewModel)
    val uiState = views.app
    var showAudioExportOptions by rememberSaveable(uiState.activeDocument?.id, uiState.activeDocument?.title) {
        mutableStateOf(false)
    }
    val coroutineScope = rememberCoroutineScope()
    var showStorageTools by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }
    var showUnrestrictedBatteryDialog by remember { mutableStateOf(false) }
    var pendingSettingsUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    TrackReaderOverlay(if (PlaybackStateStore.readerMode == ReaderMode.LISTEN && !uiState.showCanvasView) "listen" else "main",
        showAboutDialog || showUnrestrictedBatteryDialog || showAudioExportOptions || pendingSettingsUri != null)
    var pendingShareChooser by remember { mutableStateOf<IncomingShare?>(null) }

    val batteryPrefs = remember { context.getSharedPreferences("veritas_reader_library", Context.MODE_PRIVATE) }
    // Someone new meets the welcome first and is asked the next time they open the app.
    var batteryAsked by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(uiState.hasCompletedOnboarding, uiState.showTutorial) {
        if (batteryAsked || !uiState.hasCompletedOnboarding && !uiState.showTutorial) return@LaunchedEffect
        batteryAsked = true
        if (uiState.showTutorial) return@LaunchedEffect
        if (!isBatteryOptimizationIgnored(context) && !batteryPrefs.getBoolean("battery_unrestricted_never_ask", false)) {
            showUnrestrictedBatteryDialog = true
        }
    }

    fun openInNotes(share: IncomingShare) {
        viewModel.importSharedNote(share)
    }

    fun routeIncomingShare(share: IncomingShare) {
        if (share.toNotes) {
            openInNotes(share)
            return
        }
        coroutineScope.launch {
            val settingsUri = share.settingsFile(context.applicationContext)
            if (settingsUri != null) {
                pendingShareChooser = null
                pendingSettingsUri = settingsUri
            } else {
                pendingShareChooser = share
            }
        }
    }

    fun importToReader(text: String, uri: Uri?) {
        if (uri != null) {
            viewModel.prepareImport(uri)
        } else if (text.isNotBlank()) {
            if (WebArticleExtractor.looksLikeUrl(text)) {
                viewModel.importWebArticle(text.trim())
            } else {
                viewModel.updateState { it.copy(draftText = text) }
            }
        }
    }

    DisposableEffect(context) {
        val activity = context as? MainActivity
        activity?.onIncomingShare = ::routeIncomingShare
        onDispose {
            activity?.onIncomingShare = null
        }
    }
    val documentRepository = remember(context) { DocumentRepository(context.applicationContext) }
    val originalPdfLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            val documentId = result.data?.getStringExtra(VeritasPdfViewerActivity.EXTRA_DOCUMENT_ID)
            val index = result.data?.getIntExtra(VeritasPdfViewerActivity.EXTRA_READER_INDEX, -1) ?: -1
            if (documentId != null && documentId == viewModel.uiState.value.activeDocument?.id &&
                index >= 0 && !viewModel.isReaderPlaying && index != viewModel.currentReaderIndex) {
                viewModel.moveTo(index, autoPlay = false)
            }
        }
    }
    val importFileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.prepareImport(uri)
        }
    }
    // Find the file (owner, 21 December 2026): a book read in place whose file was moved or deleted.
    var missingOriginal by remember { mutableStateOf<SavedDocument?>(null) }
    var relinkFailed by remember { mutableStateOf(false) }
    lateinit var openOriginalAgain: (SavedDocument) -> Unit
    val findFileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val book = missingOriginal
        if (uri == null || book == null) return@rememberLauncherForActivityResult
        runCatching { context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        coroutineScope.launch {
            val relinked = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                documentRepository.relinkOriginal(book, uri, getDisplayName(context, uri))
            }
            relinked.onSuccess { updated ->
                missingOriginal = null
                viewModel.refreshAll()
                openOriginalAgain(updated)
            }.onFailure { relinkFailed = true }
        }
    }
    missingOriginal?.let { book ->
        VernAlertDialog(
            onDismissRequest = { missingOriginal = null; relinkFailed = false },
            title = { androidx.compose.material3.Text(com.veritas.reader.ui.screens.menuString(R.string.original_missing_title)) },
            text = { androidx.compose.material3.Text(com.veritas.reader.ui.screens.menuString(
                if (relinkFailed) R.string.original_missing_failed else R.string.original_missing_message, book.title)) },
            confirmButton = { com.veritas.reader.ui.kit.Button(onClick = { relinkFailed = false; findFileLauncher.launch(arrayOf("*/*")) },
                modifier = Modifier.testTag("original-find-file")) {
                androidx.compose.material3.Text(com.veritas.reader.ui.screens.menuString(R.string.original_find_file)) } },
            dismissButton = { com.veritas.reader.ui.kit.TextButton(onClick = { missingOriginal = null; relinkFailed = false }) {
                androidx.compose.material3.Text(com.veritas.reader.ui.screens.menuString(R.string.ui_not_now)) } }
        )
    }
    /** The table whose original is looked at, by its first sentence. The reader stays loaded under it and keeps its place. */
    var originalTable by rememberSaveable(uiState.activeDocument?.id) { mutableStateOf<Int?>(null) }
    fun openOriginalView(metadata: SavedDocument, table: Int? = null) {
        if (documentRepository.originalIsMissing(metadata)) {
            missingOriginal = metadata
            return
        }
        val isPdf = metadata.originalMimeType.contains("pdf", ignoreCase = true) ||
            metadata.originalFileName.endsWith(".pdf", ignoreCase = true) ||
            documentRepository.originalFile(metadata)?.takeIf { it.isFile }?.let { file ->
                runCatching {
                    java.io.DataInputStream(file.inputStream()).use { input ->
                        ByteArray(4).also(input::readFully).decodeToString() == "%PDF"
                    }
                }.getOrDefault(false)
            } == true
        if (isPdf) {
            originalPdfLauncher.launch(VeritasPdfViewerActivity.intent(context, metadata.id, table ?: viewModel.currentReaderIndex, atTable = table != null))
        } else {
            originalTable = table
            viewModel.updateState { it.copy(showCanvasView = true) }
        }
    }
    openOriginalAgain = { openOriginalView(it) }

    LaunchedEffect(uiState.recordMode, uiState.recordAwaitingDecision, uiState.recordStartedAt) {
        while (uiState.recordMode && !uiState.recordAwaitingDecision && uiState.recordStartedAt > 0L) {
            val elapsed =
                ((System.currentTimeMillis() - uiState.recordStartedAt) / 1000L).coerceAtLeast(0L)
            viewModel.updateState { it.copy(recordElapsedSeconds = elapsed) }
            delay(1_000L)
        }
    }

    val activeDocId = uiState.activeDocument?.id
    val launcherSystemDark = androidx.compose.foundation.isSystemInDarkTheme()
    LaunchedEffect(
        launcherSystemDark,
        uiState.readerSettings.themeId,
        uiState.readerSettings.themePackId,
        uiState.readerSettings.customAccentColor,
        uiState.readerSettings.wallpaperColors,
        uiState.readerSettings.adaptiveCover,
        uiState.readerSettings.amoledMode,
        uiState.readerSettings.reduceMotion,
        uiState.readerSettings.reduceTransparency,
        uiState.readerSettings.glassFloatingControls,
        uiState.readerSettings.uiFontId,
        uiState.readerSettings.launcherPalette,
        uiState.readerSettings.splashAnimation,
        uiState.readerSettings.scatteredCards,
        activeDocId
    ) {
        VeritasThemeState.themeId = uiState.readerSettings.themeId
        VeritasThemeState.themePackId = uiState.readerSettings.themePackId
        VeritasThemeState.customAccentColor = uiState.readerSettings.customAccentColor
        VeritasThemeState.wallpaperColors = uiState.readerSettings.wallpaperColors
        VeritasThemeState.adaptiveCover = uiState.readerSettings.adaptiveCover
        VeritasThemeState.uiFontId = uiState.readerSettings.uiFontId
        VeritasThemeState.reduceMotion = uiState.readerSettings.reduceMotion
        VeritasThemeState.reduceTransparency = uiState.readerSettings.reduceTransparency
        VeritasThemeState.glassFloatingControls = uiState.readerSettings.glassFloatingControls
        VeritasThemeState.amoledMode = uiState.readerSettings.amoledMode
        VeritasThemeState.launcherPalette = uiState.readerSettings.launcherPalette
        VeritasThemeState.splashAnimation = uiState.readerSettings.splashAnimation
        VeritasThemeState.scatteredCards = uiState.readerSettings.scatteredCards
        VeritasThemeState.activeDocumentId = activeDocId
        VernCustomization.queueLauncherPalette(uiState.readerSettings)
    }




    // Saved, so turning the phone does not count as opening the app again.
    androidx.compose.runtime.saveable.rememberSaveable { com.veritas.reader.ui.screens.VernTips.appOpened(); true }
    // Read here and not in the effect, which would not run again when the prompt goes.
    val tourDone = uiState.hasCompletedOnboarding && !uiState.showFirstChapterPrompt
    SideEffect { com.veritas.reader.ui.screens.VernTips.tourDone = tourDone }
    val showSetup = uiState.showTutorial && !uiState.hasCompletedOnboarding && OnboardingController.activeStep == null
    VeritasTheme(systemBarColor = com.veritas.reader.ui.screens.OnboardingPaper.takeIf { showSetup }) {
        // Inside the theme: it also hosts the exit prompt and the widget's Reading Insights page.
        MainIntentAndRoutingEffects(
            context = context,
            viewModel = viewModel,
            uiState = uiState,
            initialShare = initialShare,
            widgetAction = widgetAction,
            noteId = noteId,
            onOpenInNotes = ::openInNotes,
            onPendingShareChooserChange = { share -> if (share != null) routeIncomingShare(share) else pendingShareChooser = null }
        )

        val scanImport = rememberScanImportAction(
            onImageSelected = { viewModel.prepareImport(it) },
            onError = { message -> viewModel.updateState { it.copy(importMessage = message) } }
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                // The setup opens as Settings closes over it; pushed aside with the app, it slid in from a quarter off screen.
                .then(if (showSetup) Modifier else Modifier.givesWayToPages())
                .background(MaterialTheme.colorScheme.background)
        ) {
            val readerTransition = updateTransition(uiState.activeDocument, label = "reader_transition")
            val readerOpen = uiState.activeDocument != null
            com.veritas.reader.ui.screens.BookOrientationEffect(readerOpen)
            // The library stays loaded under an open book and waits with what it last showed.
            // It is first built when it is first needed, so opening straight into a book costs nothing extra.
            // The library gives way a little as a book slides over it and comes back with it, so the two move as one stack.
            // Not when the Listen page rises out of the mini player: that opens over the library, not beside it.
            // Nor when the book opens behind a page, which then slides off it.
            val slides = remember(readerOpen) { com.veritas.reader.ui.PageOpenOrigin.fraction == null && !com.veritas.reader.ui.pageCoversApp() }
            val pageMotion = VeritasMotion.scheme
            val behind = readerTransition.animateFloat({ pageMotion.page() }, label = "libraryBehind") { book ->
                if (book != null && slides && !pageMotion.reduceMotion) 1f else 0f
            }
            var libraryNeeded by remember { mutableStateOf(false) }
            if (!readerOpen && uiState.libraryLoaded) libraryNeeded = true
            // A slow start shows the plain paper, and the library comes up on it.
            val arriving = remember { androidx.compose.animation.core.Animatable(if (libraryNeeded || readerOpen) 1f else 0f) }
            LaunchedEffect(libraryNeeded) { if (libraryNeeded) if (pageMotion.reduceMotion) arriving.snapTo(1f) else arriving.animateTo(1f, pageMotion.page()) }
            if (libraryNeeded) KeptScreen(
                covered = readerOpen || showSetup,
                hidden = { readerTransition.currentState != null && readerTransition.targetState != null }
            ) {
                    val uiState = views.library
                    // On a tablet the list stays in reach beside an open note, which must save itself before anything else opens.
                    fun afterNote(action: () -> Unit) {
                        val open = { viewModel.updateState { it.copy(detailsTarget = null) }; action() }
                        if (uiState.showGeneralNotesEditor) com.veritas.reader.ui.screens.OpenNote.next = open else open()
                    }
                    val towardsStart = if (LocalLayoutDirection.current == LayoutDirection.Rtl) 1f else -1f
                    Box(modifier = Modifier.fillMaxSize().graphicsLayer {
                        translationX = towardsStart * com.veritas.reader.ui.PageGiveWay * size.width * behind.value
                        alpha = arriving.value.coerceIn(0f, 1f)
                        translationY = (1f - arriving.value) * 24.dp.toPx()
                    }) {
                        var chapterCardBounds by remember { mutableStateOf<Rect?>(null) }
                        var chapterSheetOpen by rememberSaveable { mutableStateOf(false) }
                        val promptTarget = chapterCardBounds?.takeIf {
                            !readerOpen && it.width > 0 && it.height > 0 && uiState.showFirstChapterPrompt &&
                                !uiState.showTutorial && uiState.activeDocument == null &&
                                OnboardingController.activeStep == null && !chapterSheetOpen
                        }
                        val dismissChapterPrompt = {
                            viewModel.updateState { it.copy(showFirstChapterPrompt = false) }
                        }
                        Box(
                            Modifier.fillMaxSize().then(
                                if (promptTarget != null) Modifier.clearAndSetSemantics {} else Modifier
                            )
                        ) {
                        LibraryScreen(
                            uiState = uiState,
                            onRefreshInsights = viewModel::refreshReadingInsights,
                                onDismissOpeningDocument = { viewModel.dismissOpeningDocument() },
                    onDraftTextChange = { text -> viewModel.updateState { it.copy(draftText = text) } },
                    widgetAction = uiState.pendingWidgetAction ?: widgetAction,
                    onCreateFromDraft = {
                        if (WebArticleExtractor.looksLikeUrl(uiState.draftText)) viewModel.importWebArticle(
                            uiState.draftText
                        )
                        else viewModel.createAndOpenDocument(
                            "Pasted text",
                            uiState.draftText,
                            "Pasted"
                        )
                    },
                    onImportWebArticle = { viewModel.importWebArticle(it) },
                    onExportStudyGuidePdf = { document -> viewModel.exportStudyGuidePdf(document) },
                    onImportFile = { importFileLauncher.launch(readableImportMimeTypes()) },
                    onImportImage = scanImport,
                    onAdvancedPdfImport = { viewModel.updateState { it.copy(showPdfImportTools = true) } },
                    onOpenFileBrowser = { viewModel.openFileBrowser() },
                    onOpenClassicsCatalog = { viewModel.updateState { it.copy(showClassicsCatalog = true) } },
                    onDownloadClassicBook = { viewModel.downloadClassicBook(it) },
                    onBrowseClassicArchive = viewModel::openBookArchive,
                    onOpenReadingLists = { viewModel.updateState { it.copy(showReadingLists = true) } },
                    onCreateReadingList = { title, docId -> viewModel.createReadingList(title, docId) },
                    onAddDocumentToReadingList = viewModel::addDocumentToReadingList,
                    onRemoveDocumentFromReadingList = viewModel::removeDocumentFromReadingList,
                    onOpenReadingHistory = { viewModel.updateState { it.copy(showReadingHistory = true) } },
                    onOpenDocument = { afterNote { viewModel.openSavedDocument(it) } },
                    onOpenDocumentAt = { document, sentenceIndex -> afterNote { viewModel.openSavedDocument(document, sentenceIndex) } },
                    onClearContinueDocument = { viewModel.clearContinueReading(it) },
                    onPlayPauseContinue = { viewModel.playOrPauseSavedDocument(it) },
                    onDeleteDocument = { doc -> viewModel.updateState { it.copy(deleteTarget = doc) } },
                    onToggleQueue = { viewModel.toggleQueue(it) },
                    onToggleFavorite = { viewModel.toggleFavorite(it) },
                    onRenameDocument = { doc ->
                        viewModel.updateState {
                            it.copy(
                                renameTarget = doc,
                                renameDraft = doc.title
                            )
                        }
                    },
                    onSetCollection = { doc ->
                        viewModel.updateState {
                            it.copy(
                                collectionTarget = doc,
                                collectionDraft = doc.collection
                            )
                        }
                    },
                    onShowDetails = { doc -> afterNote { viewModel.updateState { it.copy(detailsTarget = doc) } } },
                    isQueued = { doc -> uiState.queuedDocuments.any { it.id == doc.id } },
                    onPlayQueue = { viewModel.playQueue() },
                    onMoveQueueUp = { viewModel.moveQueueItem(it, -1) },
                    onMoveQueueDown = { viewModel.moveQueueItem(it, 1) },
                    onMoveQueueBy = { document, offset -> viewModel.moveQueueItem(document, offset) },
                    onRemoveFromQueue = { viewModel.toggleQueue(it) },
                    onClearQueue = { viewModel.clearQueue() },
                    onReorderDocuments = { viewModel.reorderDocuments(it) },
                    onOpenPcBook = { viewModel.openPcBook(it) },
                    onHidePcBook = { SyncCenter.hide(context.applicationContext, it) },
                    onOpenSyncCenter = { viewModel.updateState { it.copy(showSyncCenter = true) } },
                    onOpenSettingsHub = { viewModel.updateState { it.copy(showSettingsHub = true) } },
                    onRefreshMainPage = { viewModel.refreshAll() },
                    onBatchDeleteDocuments = { viewModel.deleteDocuments(it) },
                    onBatchFavoriteDocuments = { viewModel.favoriteDocuments(it) },
                    onBatchQueueDocuments = { viewModel.queueDocuments(it) },
                    onBatchSetCollectionDocuments = { ids, collection ->
                        viewModel.setCollectionForDocuments(
                            ids,
                            collection
                        )
                    },
                    onDeleteAnnotations = { keys -> viewModel.deleteAnnotations(keys) },
                    onClearTargetHomeTab = { viewModel.clearTargetHomeTab() },
                    onWriteGeneralNote = { afterNote {
                        viewModel.updateState { it.copy(showGeneralNotesEditor = true, generalNoteEditorTarget = null, detailsTarget = null,
                            generalNoteEditorSession = it.generalNoteEditorSession + 1) }
                    } },
                    onEditGeneralNote = { note ->
                        if (!uiState.showGeneralNotesEditor || uiState.generalNoteEditorTarget?.id != note.id) afterNote {
                            viewModel.updateState { it.copy(showGeneralNotesEditor = true, generalNoteEditorTarget = note, detailsTarget = null,
                                generalNoteEditorSession = it.generalNoteEditorSession + 1) }
                        }
                    },
                    onRemoveVocabularyWord = { docId, word -> viewModel.removeVocabularyWord(docId, word) },
                    onRefreshVocabularyMeaning = { docId, entry -> viewModel.refreshVocabularyMeaning(docId, entry) },
                    onClearReadingHistory = { viewModel.clearReadingHistory() },
                    onRemoveReadingHistoryEntry = viewModel::removeReadingHistoryEntry,
                    onToggleGeneralNotePin = viewModel::toggleGeneralNotePin,
                    onChangeGeneralNoteColor = viewModel::changeGeneralNoteColor,
                    onDeleteGeneralNote = viewModel::deleteGeneralNote,
                    onRateFlashcardRecall = { id, recall, complete -> viewModel.rateFlashcardRecall(id, recall, complete) },
                    onDeleteFlashcard = viewModel::deleteFlashcard,
                    onImportFlashcards = { viewModel.importFlashcards(it.documentId, it.name, it.cards, it.setId) },
                    onRestoreFlashcard = viewModel::restoreFlashcard,
                    onOpenBookPage = { id, page -> afterNote { viewModel.openBookPage(id, page) } },
                    onRenameFlashcardSet = viewModel::renameFlashcardSet,
                    onDeleteFlashcardSet = viewModel::deleteFlashcardSet,
                    onSaveReaderSettings = { viewModel.saveReaderSettings(it) },
                    notesSettings = uiState.notesSettings,
                    onSaveNotesSettings = viewModel::saveNotesSettings,
                    noteCollectionActions = NoteCollectionActions(
                        createNotebook = viewModel::createNoteNotebook,
                        moveNote = viewModel::moveGeneralNoteToNotebook,
                        setLabels = viewModel::setGeneralNoteLabels,
                        createLabel = viewModel::createNoteLabel,
                        setDraftLabels = viewModel::setDraftNoteLabels,
                        renameNotebook = viewModel::renameNoteNotebook,
                        deleteNotebook = viewModel::deleteNoteNotebook,
                        restoreNote = viewModel::restoreTrashedGeneralNote,
                        permanentlyDeleteNote = viewModel::permanentlyDeleteTrashedGeneralNote,
                        revisionsFor = viewModel::noteRevisions,
                        restoreRevision = viewModel::restoreGeneralNoteRevision
                    ),
                    onSearchLibraryContent = viewModel::searchLibraryContent,
                    onSaveQuiz = viewModel::saveQuiz,
                    onDeleteQuiz = viewModel::deleteQuiz,
                    onRecordQuizScore = viewModel::recordQuizScore,
                    onOpenAiStudyTools = { viewModel.updateState { it.withVisibility(VeritasScreen.AI_STUDY_TOOLS, true) } },
                    onCancelAiStudyGeneration = { viewModel.cancelAiStudyGeneration() },
                    firstChapter = if (uiState.hasCompletedOnboarding && !uiState.questChecklistDismissed) {
                        { openImport ->
                            val reading = uiState.documents.firstOrNull {
                                it.sourceLabel == "System" && it.title == "Vern Welcome Guide"
                            } ?: uiState.documents.firstOrNull { it.chunkCount > 0 }
                            OnboardingQuestChecklist(
                                state = uiState,
                                hasReading = reading != null,
                                onAddReading = openImport,
                                onOpenReading = {
                                    if (reading != null) viewModel.openSavedDocument(reading)
                                    else openImport()
                                },
                                onWriteNote = {
                                    viewModel.updateState { it.copy(showGeneralNotesEditor = true, generalNoteEditorTarget = null) }
                                },
                                onStartTour = {
                                    OnboardingController.activeStep = OnboardingStep.ADD
                                },
                                onDismissQuests = viewModel::dismissQuestChecklist,
                                showSheet = chapterSheetOpen,
                                onShowSheetChange = { shown ->
                                    if (shown && uiState.showFirstChapterPrompt) dismissChapterPrompt()
                                    chapterSheetOpen = shown
                                },
                                onCardPositioned = { chapterCardBounds = it }
                            )
                        }
                    } else null
                )
                        }
                        FirstChapterPrompt(
                            target = promptTarget,
                            onOpen = {
                                dismissChapterPrompt()
                                chapterSheetOpen = true
                            },
                            onDismiss = dismissChapterPrompt,
                            modifier = Modifier.matchParentSize()
                        )
                    }
            }
            val motion = VeritasMotion.scheme
            val fromEnd = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
            readerTransition.AnimatedContent(
                transitionSpec = {
                    when {
                        // One book to another: keep the outgoing page behind the arriving one so the canvas never flashes through.
                        motion.reduceMotion || (initialState != null && targetState != null) ->
                            fadeIn(tween(190, easing = LinearOutSlowInEasing)) togetherWith fadeOut(tween(65, delayMillis = 145))
                        // From the mini player the Listen page rises out of the spot that was tapped.
                        initialState == null && com.veritas.reader.ui.PageOpenOrigin.fraction != null -> {
                            val origin = com.veritas.reader.ui.PageOpenOrigin.take()!!
                            (scaleIn(motion.page(), initialScale = .6f, transformOrigin = TransformOrigin(origin.x, origin.y)) +
                                fadeIn(tween(160, easing = LinearOutSlowInEasing))) togetherWith ExitTransition.None
                        }
                        // Opened from a page, such as the book's details: it is already there when that page leaves.
                        initialState == null && com.veritas.reader.ui.pageCoversApp() -> EnterTransition.None togetherWith ExitTransition.None
                        // The book slides over the library and off it again. Fading a whole page is slower to draw.
                        initialState == null -> slideInHorizontally(motion.page()) { it * fromEnd } togetherWith ExitTransition.None
                        else -> EnterTransition.None togetherWith slideOutHorizontally(motion.page()) { it * fromEnd }
                    }.using(null)
                },
                contentKey = { it?.id }
            ) { activeDoc ->
        if (activeDoc == null) {
            Box(Modifier.fillMaxSize())
        } else {
            val activeDocument = activeDoc
            val readerIndex = uiState.currentReaderIndex
            val readerPlaying = uiState.isReaderPlaying
            val readerOwnsAudio = PlaybackStateStore.activeDocumentId == activeDocument.id
                val activeMetadata = activeDocument.id?.let { activeId ->
                    uiState.documents.firstOrNull { it.id == activeId }
                }
                /** Whether the file of the book is there, and whether Vern can show it; null until that is known. */
                val originalState by produceState<Pair<Boolean, Boolean>?>(null, activeMetadata?.id, activeMetadata?.originalFileName, activeMetadata?.originalMimeType) {
                    value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        val there = activeMetadata != null && documentRepository.originalUri(activeMetadata) != null
                        there to (there && detectOriginalKind(activeMetadata, documentRepository, context) != OriginalKind.OTHER)
                    }
                }
                val hasOriginal = originalState?.second == true
                val realPages = remember(activeDocument.id) { com.veritas.reader.ui.screens.RealPagesKeeper() }
                DisposableEffect(realPages) { onDispose { realPages.close() } }
                if (!uiState.showCanvasView && activeMetadata != null && hasOriginal) com.veritas.reader.ui.screens.WarmRealPages(realPages, activeMetadata, documentRepository,
                    activeDocument.rawText, readerIndex, !readerPlaying, uiState.readerSettings.uiFontId)
                val visitedTable = originalTable.takeIf { uiState.showCanvasView && activeMetadata != null }
                if (uiState.showCanvasView && activeMetadata != null) {
                    val shownIndex = visitedTable ?: readerIndex
                    // Looking around at a table's original never moves the reading place; reading from there does.
                    fun turnTo(index: Int) { if (visitedTable != null) originalTable = index else viewModel.moveTo(index, autoPlay = false) }
                    // Same cache key ReaderScreen uses, so both views read one parse of the
                    // document rather than each deriving pages their own way.
                    val readerModel = remember(
                        activeDocument.rawText,
                        activeDocument.pageCount,
                        activeDocument.chunks.size
                    ) {
                        ReaderTextModelCache.get(
                            activeDocument.id,
                            activeDocument.rawText,
                            activeDocument.pageCount
                        )
                    }
                    val activeSentence = readerModel.sentences
                        .getOrNull(shownIndex)
                    ActualDocumentView(
                        document = activeMetadata,
                        repository = documentRepository,
                        readerDocument = activeDoc,
                        keeper = realPages,
                        readerSettings = uiState.readerSettings,
                        animatedVisibilityScope = this@AnimatedContent,
                        activeSentencePage = activeSentence?.pageNumber ?: 0,
                        activeSentenceText = activeSentence?.text.orEmpty(),
                        activeSentenceIndex = shownIndex,
                        isPlaying = readerPlaying,
                        statusMessage = PlaybackStateStore.statusMessage,
                        queueCount = PlaybackStateStore.queueCount,
                        rate = PlaybackStateStore.rate,
                        pitch = PlaybackStateStore.pitch,
                        fontSizeSp = uiState.readerSettings.fontSizeSp,
                        canGoPrevious = readerIndex > 0,
                        canGoNext = readerIndex < activeDocument.chunks.lastIndex || PlaybackStateStore.queueCount > 0,
                        onPrevious = {
                            originalTable = null
                            viewModel.moveTo(
                                (readerIndex - 1).coerceAtLeast(0),
                                false
                            )
                        },
                        onPlayPause = {
                            if (!readerPlaying) originalTable = null
                            viewModel.playOrPause()
                        },
                        onNext = {
                            originalTable = null
                            viewModel.moveTo(
                                (readerIndex + 1).coerceAtMost(
                                    activeDocument.chunks.size - 1
                                ),
                                false
                            )
                        },
                        onPageChanged = { pageIndex, _ ->
                            // Eyes don't move the voice: while TTS is playing, browsing pages
                            // in Original view must never jump playback (moveTo notifies the
                            // service mid-utterance and it re-reads from the viewed page).
                            val targetPageNumber = pageIndex + 1
                            if (!readerPlaying && activeSentence?.pageNumber != targetPageNumber) {
                                // Original View emits settled page changes. Update before a quick switch to Text.
                                val targetIndex = readerModel.sentences.indices.minByOrNull {
                                    kotlin.math.abs(readerModel.sentences[it].pageNumber - targetPageNumber)
                                }
                                if (targetIndex != null && targetIndex != shownIndex) turnTo(targetIndex)
                            }
                        },
                        onOpenExternal = {
                            openOriginalDocument(
                                context,
                                documentRepository,
                                activeMetadata
                            )
                        },
                        onRateChange = {
                            viewModel.saveVoiceSettings(
                                uiState.voiceSettings.copy(
                                    preferredRate = it
                                )
                            )
                        },
                        onPitchChange = {
                            viewModel.saveVoiceSettings(
                                uiState.voiceSettings.copy(
                                    preferredPitch = it
                                )
                            )
                        },
                        onFontSizeChange = {
                            viewModel.saveReaderSettings(
                                uiState.readerSettings.copy(
                                    fontSizeSp = it
                                )
                            )
                        },
                        onSectionSpacingChange = {
                            viewModel.saveReaderSettings(
                                uiState.readerSettings.copy(
                                    sectionSpacingDp = it
                                )
                            )
                        },
                        onOpenVoiceStudio = { viewModel.updateState { it.copy(showVoiceStudio = true) } },
                        voices = uiState.ttsVoices,
                        voiceSettings = uiState.voiceSettings,
                        onVoiceSelected = { voice ->
                            val detectedEngine = VoiceManager.engineForVoice(voice.name)
                            val targetEngine = if (detectedEngine != null) {
                                detectedEngine
                            } else if (VoiceManager.isVeritasEngine(uiState.voiceSettings.enginePackage)) {
                                ""
                            } else {
                                uiState.voiceSettings.enginePackage
                            }
                            val targetEngineLabel = when (targetEngine) {
                                VoiceManager.VERITAS_LITE -> "Vern Lite"
                                VoiceManager.KITTEN -> "Kitten"
                                "" -> "System default"
                                else -> uiState.voiceSettings.engineLabel
                            }
                            viewModel.saveVoiceSettings(
                                uiState.voiceSettings.copy(
                                    voiceName = voice.name,
                                    voiceLabel = voice.label.ifBlank { voice.name },
                                    localeTag = voice.localeTag,
                                    enginePackage = targetEngine,
                                    engineLabel = targetEngineLabel
                                )
                            )
                        },
                        onSelectionAction = { action, text, page ->
                            if (action == ReaderSelectionAction.READ_FROM_HERE) originalTable = null
                            viewModel.handleOriginalSelection(context, OriginalSelectionRequest(activeMetadata.id, action, text, page))
                        },
                        onReadFromSentence = { selectedText, selectionPage ->
                            val cleanText = selectedText.trim()
                            if (cleanText.isNotBlank()) {
                                // This used to score every chunk in the document by word overlap
                                // with no notion of which page the tap came from, so a phrase that
                                // recurs anywhere earlier won, and a miss fell back to sentence 0 —
                                // "continue from here" would start the book over. PdfSelectionLocator
                                // searches the tapped page first, widens to its neighbours, and only
                                // then considers the whole document.
                                val match = PdfSelectionLocator.findMatch(
                                    selectedText = cleanText,
                                    model = readerModel,
                                    currentPage = selectionPage,
                                    preferredSentenceIndex = shownIndex
                                )
                                if (match != null) {
                                    originalTable = null
                                    viewModel.moveTo(match.chunkIndex, autoPlay = true, forcePlaybackStart = true, charOffset = match.charOffset)
                                } else android.widget.Toast.makeText(context, com.veritas.reader.AppText.get(context, com.veritas.reader.R.string.toast_selection_not_found), android.widget.Toast.LENGTH_SHORT).show()
                            }
                        },
                        initialPaperToneMode = PaperToneMode.fromString(uiState.readerSettings.paperToneMode),
                        onPaperToneModeChange = { newMode ->
                            viewModel.saveReaderSettings(
                                uiState.readerSettings.copy(paperToneMode = newMode.name.lowercase())
                            )
                        },
                        annotations = uiState.annotations,
                        onJumpToSentence = { turnTo(it) },
                        onOpenBookNotes = { viewModel.openDocumentNotes() },
                        onReaderSettingsUpdate = { change -> viewModel.saveReaderSettings(uiState.readerSettings.change()) },
                        search = ViewerSearch(uiState.searchQuery, uiState.searchMatches.size, if (uiState.searchMatches.isEmpty()) 0 else uiState.searchCursor + 1,
                            uiState.searchCursor in uiState.searchInPictures, onQuery = viewModel::updateSearchQuery,
                            onPrevious = { originalTable = null; viewModel.moveToPreviousSearchMatch() }, onNext = { originalTable = null; viewModel.moveToNextSearchMatch() }),
                        onListen = {
                            PlaybackStateStore.readerMode = ReaderMode.LISTEN
                            viewModel.updateState { it.copy(showCanvasView = false) }
                        },
                        onText = {
                            PlaybackStateStore.readerMode = ReaderMode.TEXT
                            viewModel.updateState { it.copy(showCanvasView = false) }
                        },
                        onClose = { viewModel.updateState { it.copy(showCanvasView = false) } }
                    )
                    // The reader is still loaded below; without this its own Back would leave the book.
                    if (visitedTable != null) androidx.activity.compose.BackHandler { viewModel.updateState { it.copy(showCanvasView = false) } }
                }
                if (!uiState.showCanvasView || activeMetadata == null || visitedTable != null) KeptScreen(visitedTable != null, { visitedTable != null }) {
                    ReaderScreen(
                        state = ReaderScreenState(
                            document = activeDocument,
                            currentIndex = readerIndex,
                            isPlaying = readerPlaying,
                            isBackgroundActive = readerOwnsAudio && PlaybackStateStore.isForegroundActive,
                            rate = PlaybackStateStore.rate,
                            pitch = PlaybackStateStore.pitch,
                            statusMessage = PlaybackStateStore.statusMessage,
                            queueCount = PlaybackStateStore.queueCount,
                            isQueued = uiState.queuedDocuments.any { it.id == activeDocument.id },
                            annotations = uiState.annotations,
                            pronunciationRuleCount = uiState.pronunciationRules.size,
                            readerSettings = uiState.readerSettings,
                            voiceSettings = uiState.voiceSettings,
                            narrationSettings = uiState.narrationSettings,
                            askAiSettings = uiState.askAiSettings,
                            searchQuery = uiState.searchQuery,
                            searchMatches = uiState.searchMatches,
                            searchCursor = uiState.searchCursor,
                            searchInPictures = uiState.searchInPictures,
                            addedPicture = uiState.pictureTextUndo?.takeIf { it.documentId == activeDocument.id }?.let { it.page to it.picture },
                            outlineEntries = uiState.documentOutline,
                            hasCanvas = activeMetadata?.originalFileName?.isNotBlank() == true || activeDocument.chunks.any {
                                it.trim().startsWith("[CANVAS")
                            },
                            sleepTimerDurationMillis = PlaybackStateStore.sleepTimerDurationMillis,
                            sleepTimerEndsAtMillis = PlaybackStateStore.sleepTimerEndsAtMillis,
                            sleepTimerAction = PlaybackStateStore.sleepTimerAction,
                            readingListCount = uiState.readingListCatalog.activeLists.size,
                            activeDocumentReadingListCount = activeDocument.id?.let { activeId ->
                                uiState.readingListCatalog.listsContaining(activeId)
                                    .count { !it.archived }
                            } ?: 0,
                            voices = uiState.ttsVoices,
                            readerMode = PlaybackStateStore.readerMode,
                            hasOriginal = originalState?.first != false
                        ),
                        sharedTransitionScope = null,
                        animatedVisibilityScope = this@AnimatedContent,
                        listState = rememberLazyListState(),
                        hasCanvas = activeMetadata?.originalFileName?.isNotBlank() == true || activeDocument.chunks.any {
                            it.trim().startsWith("[CANVAS")
                        },
                        onBackToLibrary = { viewModel.returnToLibrary() },
                        onSentenceClick = { viewModel.moveTo(it, false) },
                        onSentenceDoubleTap = {
                            viewModel.moveTo(
                                it,
                                autoPlay = true,
                                forcePlaybackStart = true
                            )
                        },
                        onPlayPause = { viewModel.playOrPause() },
                        onStop = { viewModel.stopAndForgetPlayback() },
                        onPrevious = {
                            viewModel.moveTo(
                                (readerIndex - 1).coerceAtLeast(
                                    0
                                ), false
                            )
                        },
                        onNext = {
                            viewModel.moveTo(
                                (readerIndex + 1).coerceAtMost(
                                    activeDocument.chunks.size - 1
                                ), false
                            )
                        },
                        onRateChange = {
                            viewModel.saveVoiceSettings(
                                uiState.voiceSettings.copy(
                                    preferredRate = it
                                )
                            )
                        },
                        onPitchChange = {
                            viewModel.saveVoiceSettings(
                                uiState.voiceSettings.copy(
                                    preferredPitch = it
                                )
                            )
                        },
                        onFontSizeChange = {
                            viewModel.saveReaderSettings(
                                uiState.readerSettings.copy(
                                    fontSizeSp = it
                                )
                            )
                        },
                        onSectionSpacingChange = {
                            viewModel.saveReaderSettings(
                                uiState.readerSettings.copy(
                                    sectionSpacingDp = it
                                )
                            )
                        },
                        onToggleQueue = {
                            uiState.documents.firstOrNull { it.id == uiState.activeDocument?.id }
                                ?.let(viewModel::toggleQueue)
                        },
                        onToggleBookmark = viewModel::toggleBookmark,
                        onEditNote = { idx -> viewModel.beginSentenceNote(listOf(idx)) },
                        onEditNotes = { idxs -> viewModel.beginSentenceNote(idxs) },
                        onSearchQueryChange = { query -> viewModel.updateSearchQuery(query) },
                        onNextSearchMatch = { viewModel.moveToNextSearchMatch() },
                        onPreviousSearchMatch = { viewModel.moveToPreviousSearchMatch() },
                        onReadingSettingsChange = { viewModel.saveReaderSettings(it) },
                        onOpenReaderSettings = { viewModel.updateState { it.copy(showReaderSettings = true) } },
                        onOpenPronunciationRules = {
                            viewModel.updateState {
                                it.copy(
                                    showPronunciationRules = true
                                )
                            }
                        },
                        onOpenVoiceStudio = { viewModel.updateState { it.copy(showVoiceStudio = true) } },
                        onOpenNarrationStudio = {
                            viewModel.updateState {
                                it.copy(
                                    showNarrationStudio = true
                                )
                            }
                        },
                        onOpenDocumentNotes = { viewModel.openDocumentNotes() },
                        onExportStudyGuidePdf = { viewModel.exportStudyGuidePdf() },
                        onOpenCanvas = { activeMetadata?.let { openOriginalView(it) } },
                        onOpenOriginalTable = { sentence: Int -> activeMetadata?.let { openOriginalView(it, sentence) }; Unit }.takeIf { hasOriginal },
                        onOpenStudyTools = { viewModel.updateState { it.copy(showAiStudyTools = true) } },
                        onOpenTranslationTools = {
                            viewModel.openTranslation()
                        },
                        onOpenSleepTimer = { viewModel.updateState { it.copy(showSleepTimerDialog = true) } },
                        onOpenReadingLists = { viewModel.updateState { it.copy(showReadingLists = true) } },
                        onOpenReadingHistory = { viewModel.updateState { it.copy(showReadingHistory = true) } },
                        onAskCurrentSection = {
                            uiState.activeDocument?.let { document ->
                                shareToAi(
                                    context = context,
                                    document = document,
                                    scope = ShareScope.CURRENT_SECTION,
                                    selection = null,
                                    customPageRange = null,
                                    settings = uiState.askAiSettings
                                )
                            }
                        },
                        onSelectAskAiAssistant = { option, installedPackage ->
                            viewModel.saveAskAiSettings(
                                uiState.askAiSettings.copy(
                                    assistantId = option.id,
                                    assistantLabel = option.label,
                                    packageName = installedPackage
                                )
                            )
                        },
                        onOpenTextEditor = { viewModel.openCurrentPageTextEditor() },
                        onStartRecord = { viewModel.startRecordSoundFile() },
                        onExportAudio = { showAudioExportOptions = true },
                        onCopySelection = { copyTextToClipboard(context, "Vern selection", it) },
                        onShareSelection = { sharePlainText(context, "Vern selection", it) },
                        onDefineSelection = { selection ->
                            showDictionaryLookup(context, selection.text, DictionaryLookupAnchor(
                                uiState.activeDocument?.id, selection.firstSentenceIndex,
                                uiState.activeDocument?.chunks?.getOrNull(selection.firstSentenceIndex)))
                        },
                        onTranslateSelection = {
                            viewModel.appendVocabularyWord(it.text, "Looked up translation.", selectedSentenceIndex = it.firstSentenceIndex)
                            viewModel.openTranslation(it.text)
                        },
                        onAskAiSelection = {
                            viewModel.appendVocabularyWord(it, "Asked AI for explanation.")
                            askAiWithSelection(
                                context,
                                uiState.askAiSettings,
                                it
                            )
                        },
                        onEditSpeechSelection = { selection ->
                            viewModel.updateState {
                                it.copy(
                                    showPronunciationRules = true,
                                    newRuleFind = pronunciationFindText(selection),
                                    newRuleReplaceWith = "", editingRuleId = null,
                                    newRuleKind = SpeechRuleKind.LITERAL,
                                    newRuleCaseSensitive = false, newRuleSkip = false, newRuleError = null
                                )
                            }
                        },
                        onReadSelection = { sendSelectionSpeechIntent(context, it) },
                        onAddPictureText = { page, picture -> viewModel.addWordsOfPicture(page, picture) },
                        onUndoPictureText = { viewModel.undoPictureText() },
                        onEditExtractedSelection = { selection ->
                            viewModel.openSelectionTextEditor(
                                selection.sentenceIndexes
                            )
                        },
                        onPlayQueue = { viewModel.playQueue() },
                        onVoiceSelected = { voice -> viewModel.selectVoice(voice) },
                        voiceEngineControls = com.veritas.reader.ui.screens.VoiceEngineControls(
                            engines = uiState.ttsEngines,
                            onEngineSelected = { engine -> viewModel.selectVoiceEngine(engine) },
                            onUseSystemDefault = { viewModel.useSystemDefaultVoice() },
                            onRefreshEngines = { viewModel.refreshVoiceEngines() }
                        ),
                        onAddBookmarkGroup = { indexes, colorHex ->
                            viewModel.addBookmarkGroup(indexes, colorHex)
                        },
                        onShareToAi = { scope, selection, range, noPrompt ->
                            uiState.activeDocument?.let { doc ->
                                val mappedSelection = selection?.let {
                                    ReaderTextSelection(
                                        partIndex = it.partIndex,
                                        start = it.start,
                                        endExclusive = it.endExclusive,
                                        text = it.text,
                                        sentenceIndexes = it.sentenceIndexes
                                    )
                                }
                                shareToAi(context, doc, scope, mappedSelection, range, uiState.askAiSettings, noPrompt)
                            }
                        },
                        showShareToAi = false,
                        onDismissShareToAi = {
                            viewModel.updateState { it.copy(showAiStudyTools = false) }
                        },
                        onPreviewVoice = { voice -> viewModel.previewVoice(voice) },
                        onLoadVoices = { viewModel.loadVoicesForEngine() },
                        voicesLoading = uiState.voiceLoadInProgress,
                        onReaderModeChange = { mode ->
                            // A file that was moved can be found again (openOriginalView asks); a book that never had one says so.
                            if (mode == ReaderMode.ORIGINAL) {
                                if (activeMetadata != null && (originalState?.first != false || documentRepository.originalIsMissing(activeMetadata))) openOriginalView(activeMetadata)
                                else android.widget.Toast.makeText(context, com.veritas.reader.AppText.get(context, R.string.ov_no_original), android.widget.Toast.LENGTH_LONG).show()
                            } else PlaybackStateStore.readerMode = mode
                        },
                        onPaperToneModeChange = { newTone ->
                            viewModel.saveReaderSettings(
                                uiState.readerSettings.copy(
                                    paperToneMode = newTone.name.lowercase()
                                )
                            )
                        },
                        onAddGeneralNote = {
                            viewModel.updateState { it.copy(showGeneralNotesEditor = true, generalNoteEditorTarget = null) }
                        }
                    )
                }
            }
        }
    }

        if (showAudioExportOptions) {
            uiState.activeDocument?.let { document ->
                AudioExportOptions(
                    chunks = document.chunks,
                    rate = PlaybackStateStore.rate,
                    onExport = { format ->
                        showAudioExportOptions = false
                        viewModel.exportActiveDocumentToAudio(format)
                    },
                    onDismiss = { showAudioExportOptions = false }
                )
            }
        }

        OldBookRefresh(viewModel, uiState.activeDocument?.id)

        if (uiState.recordMode || uiState.recordAwaitingDecision) {
            FloatingRecordOverlay(
                inProgress = uiState.exportInProgress,
                fileReady = uiState.exportedAudioFile != null,
                awaitingDecision = uiState.recordAwaitingDecision,
                elapsedSeconds = uiState.recordElapsedSeconds,
                onStopRecording = { viewModel.stopRecordSoundFile() },
                onSave = { viewModel.saveRecordedSoundFile() },
                onDiscard = { viewModel.discardRecordedSoundFile() }
            )
        }






        // ── Extracted Dialog & Tool Hosts ────────────────────────────────────
        MainSettingsDialogsHost(
            viewModel = viewModel,
            uiState = uiState,
            showUnrestrictedBatteryDialog = showUnrestrictedBatteryDialog,
            onDismissUnrestrictedBatteryDialog = { showUnrestrictedBatteryDialog = false }
        )

        MainCatalogAndToolsDialogsHost(
            viewModel = viewModel,
            uiState = uiState,
            pendingShareChooser = pendingShareChooser,
            onDismissShareChooser = { pendingShareChooser = null },
            onOpenInNotes = ::openInNotes,
            onImportToReader = ::importToReader
        )

        MainDialogsHost(
            viewModel = viewModel,
            uiState = uiState,
            onReviewSettings = { pendingSettingsUri = it },
            onOpenFilePicker = { importFileLauncher.launch(readableImportMimeTypes()) }
        )

        com.veritas.reader.ui.screens.StudyPdfHost()
        MainOnboardingAndTourHost(
            viewModel = viewModel,
            uiState = uiState
        )

        pendingSettingsUri?.let { uri ->
            androidx.compose.runtime.key(uri) {
                VernSettingsReviewDialog(
                    uri = uri,
                    current = uiState.readerSettings,
                    busy = uiState.backupInProgress,
                    onApply = { profile ->
                        pendingSettingsUri = null
                        viewModel.applySettingsProfile(profile)
                    },
                    onDismiss = { pendingSettingsUri = null }
                )
            }
        }

    }
}
