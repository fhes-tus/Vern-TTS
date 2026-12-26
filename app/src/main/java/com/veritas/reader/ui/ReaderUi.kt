package com.veritas.reader.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.veritas.reader.PlaybackStateStore
import kotlinx.coroutines.delay

/**
 * [ReaderUiState] as the screens see it: one small state for every value in it.
 *
 * The view model still changes the whole state at once. A screen that reads [documents] runs again only when the
 * documents change, not when someone types in an unrelated box. Pass this object on and read a value where it is used;
 * copying many values out at the top of a screen ties that screen to all of them.
 */
@Stable
class ReaderUi(initial: ReaderUiState = ReaderUiState()) {
    private val parts = ArrayList<Part<*>>(173)
    private var first: ReaderUiState? = initial // Only while the values below are set up.

    private var latest = initial
    private val followers = ArrayList<PageFollower>()

    /** Writes only the values that changed, all in one step. */
    fun show(state: ReaderUiState): Unit = Snapshot.withMutableSnapshot {
        latest = state
        for (part in parts) part.show(state)
        for (follower in followers) follower.onNext(state)
    }

    /**
     * The same state for one page of several. While the page is out of sight the changes wait, so one change does not
     * rebuild every page in the same frame; they are applied at once when the page is needed.
     */
    internal inner class PageFollower {
        val ui = ReaderUi(latest)
        var waiting by mutableStateOf(false)
            private set
        var awake = true
            set(value) { field = value; if (value) catchUp() }

        fun catchUp() {
            if (!waiting) return
            waiting = false
            ui.show(latest)
        }

        internal fun onNext(state: ReaderUiState) { if (awake) ui.show(state) else waiting = true }
        fun start() { followers += this; ui.show(latest) }
        fun stop() { followers -= this }
    }

    private fun <T> part(read: (ReaderUiState) -> T): Part<T> = Part(read, checkNotNull(first)).also { parts += it }

    private class Part<T>(private val read: (ReaderUiState) -> T, first: ReaderUiState) : State<T> {
        private val state = mutableStateOf(read(first))
        override val value: T get() = state.value
        fun show(next: ReaderUiState) { state.value = read(next) } // An equal value is not a change.
    }

    val libraryLoaded by part { it.libraryLoaded }
    val documents by part { it.documents }
    val dismissedHeroDocId by part { it.dismissedHeroDocId }
    val dismissedHeroDocIds by part { it.dismissedHeroDocIds }
    val isHeroContinueDismissed by part { it.isHeroContinueDismissed }
    val generalNotes by part { it.generalNotes }
    val trashedGeneralNotes by part { it.trashedGeneralNotes }
    val noteNotebooks by part { it.noteNotebooks }
    val showGeneralNotesEditor by part { it.showGeneralNotesEditor }
    val generalNoteEditorTarget by part { it.generalNoteEditorTarget }
    val generalNoteEditorSession by part { it.generalNoteEditorSession }
    val generalNoteSaveStatus by part { it.generalNoteSaveStatus }
    val noteEditorChecklistOnStart by part { it.noteEditorChecklistOnStart }
    val noteEditorReminderOnStart by part { it.noteEditorReminderOnStart }
    val noteEditorImageOnStart by part { it.noteEditorImageOnStart }
    val queuedDocuments by part { it.queuedDocuments }
    val librarySearchHits by part { it.librarySearchHits }
    val librarySearchInProgress by part { it.librarySearchInProgress }
    val flashcards by part { it.flashcards }
    val quizzes by part { it.quizzes }
    val activeQuizSet by part { it.activeQuizSet }
    val isGeneratingAiStudy by part { it.isGeneratingAiStudy }
    val aiStudyStatusMessage by part { it.aiStudyStatusMessage }
    val draftText by part { it.draftText }
    val activeDocument by part { it.activeDocument }
    val deleteTarget by part { it.deleteTarget }
    val importMessage by part { it.importMessage }
    val importInProgress by part { it.importInProgress }
    val importAwaitingReadyPages by part { it.importAwaitingReadyPages }
    val isOpeningDocument by part { it.isOpeningDocument }
    val importSourceName by part { it.importSourceName }
    val handledInitialShare by part { it.handledInitialShare }
    val userName by part { it.userName }
    val hasCompletedOnboarding by part { it.hasCompletedOnboarding }
    val hasImportedOrOpenedDocument by part { it.hasImportedOrOpenedDocument }
    val questTourDone by part { it.questTourDone }
    val questImportDone by part { it.questImportDone }
    val questSpeedDone by part { it.questSpeedDone }
    val questBookmarkDone by part { it.questBookmarkDone }
    val questNoteDone by part { it.questNoteDone }
    val questChecklistDismissed by part { it.questChecklistDismissed }
    val showFirstChapterPrompt by part { it.showFirstChapterPrompt }
    val showConfetti by part { it.showConfetti }
    val annotations by part { it.annotations }
    val allAnnotations by part { it.allAnnotations }
    val documentNotes by part { it.documentNotes }
    val documentTitles by part { it.documentTitles }
    val annotationCount by part { it.annotationCount }
    val noteTargetIndex by part { it.noteTargetIndex }
    val noteTargetIndexes by part { it.noteTargetIndexes }
    val noteDraft by part { it.noteDraft }
    val noteAudioPath by part { it.noteAudioPath }
    val noteAudioDuration by part { it.noteAudioDuration }
    val documentNoteDraft by part { it.documentNoteDraft }
    val pronunciationRules by part { it.pronunciationRules }
    val voiceSettings by part { it.voiceSettings }
    val narrationSettings by part { it.narrationSettings }
    val ttsEngines by part { it.ttsEngines }
    val ttsVoices by part { it.ttsVoices }
    val voiceLoadInProgress by part { it.voiceLoadInProgress }
    val voiceMessage by part { it.voiceMessage }
    val readerSettings by part { it.readerSettings }
    val askAiSettings by part { it.askAiSettings }
    val notesSettings by part { it.notesSettings }
    val showNotesSettings by part { it.showNotesSettings }
    val showReaderSettings by part { it.showReaderSettings }
    val showAccessibilitySettings by part { it.showAccessibilitySettings }
    val showPronunciationRules by part { it.showPronunciationRules }
    val showVoiceStudio by part { it.showVoiceStudio }
    val showNarrationStudio by part { it.showNarrationStudio }
    val showAiStudyTools by part { it.showAiStudyTools }
    val showTranslationTools by part { it.showTranslationTools }
    val translationSelection by part { it.translationSelection }
    val showSleepTimerDialog by part { it.showSleepTimerDialog }
    val showBackupTools by part { it.showBackupTools }
    val showPdfImportTools by part { it.showPdfImportTools }
    val showSettingsHub by part { it.showSettingsHub }
    val showSyncCenter by part { it.showSyncCenter }
    val showAiCenter by part { it.showAiCenter }
    val showAppHealth by part { it.showAppHealth }
    val showAskAiSettings by part { it.showAskAiSettings }
    val showTutorial by part { it.showTutorial }
    val showTextEditor by part { it.showTextEditor }
    val aiPromptTemplates by part { it.aiPromptTemplates }
    val aiPromptHistory by part { it.aiPromptHistory }
    val readingListCatalog by part { it.readingListCatalog }
    val showReadingLists by part { it.showReadingLists }
    val readingHistory by part { it.readingHistory }
    val showReadingHistory by part { it.showReadingHistory }
    val showDocumentNotes by part { it.showDocumentNotes }
    val showCanvasView by part { it.showCanvasView }
    val advancedPdfOptions by part { it.advancedPdfOptions }
    val textImportOptions by part { it.textImportOptions }
    val showFileBrowser by part { it.showFileBrowser }
    val fileBrowserRoots by part { it.fileBrowserRoots }
    val fileBrowserFiles by part { it.fileBrowserFiles }
    val fileBrowserLocation by part { it.fileBrowserLocation }
    val fileBrowserBackStack by part { it.fileBrowserBackStack }
    val fileBrowserMessage by part { it.fileBrowserMessage }
    val fileBrowserScanning by part { it.fileBrowserScanning }
    val fileBrowserAllFilesGranted by part { it.fileBrowserAllFilesGranted }
    val backupInProgress by part { it.backupInProgress }
    val backupMessage by part { it.backupMessage }
    val newRuleFind by part { it.newRuleFind }
    val newRuleReplaceWith by part { it.newRuleReplaceWith }
    val newRuleKind by part { it.newRuleKind }
    val newRuleCaseSensitive by part { it.newRuleCaseSensitive }
    val newRuleSkip by part { it.newRuleSkip }
    val editingRuleId by part { it.editingRuleId }
    val newRuleError by part { it.newRuleError }
    val searchQuery by part { it.searchQuery }
    val searchMatches by part { it.searchMatches }
    val searchCursor by part { it.searchCursor }
    val searchInPictures by part { it.searchInPictures }
    val pictureTextUndo by part { it.pictureTextUndo }
    val documentOutline by part { it.documentOutline }
    val exportInProgress by part { it.exportInProgress }
    val exportMessage by part { it.exportMessage }
    val exportedAudioFile by part { it.exportedAudioFile }
    val recordMode by part { it.recordMode }
    val recordAwaitingDecision by part { it.recordAwaitingDecision }
    val recordStartedAt by part { it.recordStartedAt }
    val recordElapsedSeconds by part { it.recordElapsedSeconds }
    val renameTarget by part { it.renameTarget }
    val renameDraft by part { it.renameDraft }
    val collectionTarget by part { it.collectionTarget }
    val collectionDraft by part { it.collectionDraft }
    val detailsTarget by part { it.detailsTarget }
    val notificationPermissionRequested by part { it.notificationPermissionRequested }
    val editorText by part { it.editorText }
    val editorTarget by part { it.editorTarget }
    val editorDocumentId by part { it.editorDocumentId }
    val editorSaving by part { it.editorSaving }
    val editorSaveError by part { it.editorSaveError }
    val pendingTextDownload by part { it.pendingTextDownload }
    val pendingCropUri by part { it.pendingCropUri }
    val readerTrackerSnapshot by part { it.readerTrackerSnapshot }
    val pendingImport by part { it.pendingImport }
    val documentReadingTimes by part { it.documentReadingTimes }
    val navStack by part { it.navStack }
    val showUpdateDialog by part { it.showUpdateDialog }
    val isCheckingForUpdates by part { it.isCheckingForUpdates }
    val updateStatusMessage by part { it.updateStatusMessage }
    val updateVersionName by part { it.updateVersionName }
    val updateUrl by part { it.updateUrl }
    val updateApkUrl by part { it.updateApkUrl }
    val updateChangelog by part { it.updateChangelog }
    val isDownloadingUpdate by part { it.isDownloadingUpdate }
    val updateDownloadProgress by part { it.updateDownloadProgress }
    val updateDownloadError by part { it.updateDownloadError }
    val showReleaseNotesDialog by part { it.showReleaseNotesDialog }
    val releaseNotes by part { it.releaseNotes }
    val releaseNotesVersionName by part { it.releaseNotesVersionName }
    val pendingWidgetAction by part { it.pendingWidgetAction }
    val showWidgetReadingInsights by part { it.showWidgetReadingInsights }
    val pendingWidgetDocId by part { it.pendingWidgetDocId }
    val pendingWidgetNoteId by part { it.pendingWidgetNoteId }
    val pendingImportOnStart by part { it.pendingImportOnStart }
    val readingInterest by part { it.readingInterest }
    val showClassicsCatalog by part { it.showClassicsCatalog }
    val showOceanOfPdfBrowser by part { it.showOceanOfPdfBrowser }
    val oceanOfPdfQuery by part { it.oceanOfPdfQuery }
    val showBookBrowser by part { it.showBookBrowser }
    val bookBrowserUrl by part { it.bookBrowserUrl }
    val bookBrowserTitle by part { it.bookBrowserTitle }
    val bookBrowserQuery by part { it.bookBrowserQuery }
    val targetHomeTab by part { it.targetHomeTab }
    val targetLibrarySection by part { it.targetLibrarySection }
    val readerPosition by part { it.readerPosition }
    val classicDownloads by part { it.classicDownloads }
    val showExitConfirmationDialog by part { it.showExitConfirmationDialog }
    val isBatchImporting by part { it.isBatchImporting }
    val batchImportTotal by part { it.batchImportTotal }
    val batchImportCurrent by part { it.batchImportCurrent }
    val batchImportFailed by part { it.batchImportFailed }
    val batchImportFailedNames by part { it.batchImportFailedNames }

    init { first = null }
}

/** Reading another book has its own position until the user explicitly starts its audio. */
internal val ReaderUi.currentReaderIndex: Int
    get() = if (activeDocument?.id == PlaybackStateStore.activeDocumentId) PlaybackStateStore.currentIndex else readerPosition

internal val ReaderUi.isReaderPlaying: Boolean
    get() = PlaybackStateStore.isPlaying && activeDocument?.id == PlaybackStateStore.activeDocumentId

/** What the app shows now, and what the library last showed before a book covered it. */
internal class ReaderUiViews(initial: ReaderUiState) {
    val app = ReaderUi(initial)
    val library = ReaderUi(initial)
    fun show(state: ReaderUiState) = Snapshot.withMutableSnapshot {
        app.show(state)
        if (state.activeDocument == null) library.show(state)
    }
}

/** [source] for page number [page]. Pages out of sight take their changes a little later, one after another. */
@Composable
internal fun rememberPageUi(source: ReaderUi, page: Int, inSight: Boolean): ReaderUi {
    val follower = remember(source) { source.PageFollower() }
    DisposableEffect(follower) { follower.start(); onDispose { follower.stop() } }
    follower.awake = inSight
    if (follower.waiting) LaunchedEffect(follower) {
        delay(600L + page * 120L)
        follower.catchUp()
    }
    return follower.ui
}

@Composable
internal fun rememberReaderUi(viewModel: ReaderViewModel): ReaderUiViews {
    val views = remember(viewModel) { ReaderUiViews(viewModel.uiState.value) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(viewModel, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.uiState.collect(views::show) }
    }
    return views
}
