package com.veritas.reader.ui

import android.net.Uri
import com.veritas.reader.AiPromptHistoryEntry
import com.veritas.reader.AiPromptTemplate
import com.veritas.reader.AskAiSettings
import com.veritas.reader.FlashcardProgress
import com.veritas.reader.GeneralNote
import com.veritas.reader.NoteNotebook
import com.veritas.reader.LibrarySearchHit
import com.veritas.reader.NarrationSettings
import com.veritas.reader.PdfImportOptions
import com.veritas.reader.PptxImportOptions
import com.veritas.reader.PronunciationRule
import com.veritas.reader.QuizSet
import com.veritas.reader.ReaderAnnotation
import com.veritas.reader.ReaderDocument
import com.veritas.reader.ReaderSettings
import com.veritas.reader.ReaderTrackerSnapshot
import com.veritas.reader.ReadingHistoryEntry
import com.veritas.reader.SavedDocument
import com.veritas.reader.TextImportOptions
import com.veritas.reader.TtsEngineOption
import com.veritas.reader.TtsVoiceOption
import com.veritas.reader.VeritasBrowserFile
import com.veritas.reader.VeritasBrowserLocation
import com.veritas.reader.VeritasBrowserRoot
import com.veritas.reader.VeritasDocumentOutlineEntry
import com.veritas.reader.VeritasReadingListCatalog
import com.veritas.reader.VeritasScreen
import com.veritas.reader.VeritasTextEditTarget
import com.veritas.reader.VoiceSettings
import com.veritas.reader.ui.screens.VeritasHomeTab
import java.io.File

data class VeritasPendingImport(
    val uri: Uri,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val isPdf: Boolean,
    val pageCount: Int,
    val pdfOptions: PdfImportOptions,
    val textOptions: TextImportOptions,
    val isPptx: Boolean = false,
    val pptxOptions: PptxImportOptions = PptxImportOptions(),
    val sourceNameHint: String? = null
)

data class ReaderUiState(
    /** The books, notes and goals are read. Until then an empty library would be shown to someone who has one. */
    val libraryLoaded: Boolean = false,
    val documents: List<SavedDocument> = emptyList(),
    val dismissedHeroDocId: String? = null,
    val dismissedHeroDocIds: Set<String> = emptySet(),
    val isHeroContinueDismissed: Boolean = false,
    val generalNotes: List<GeneralNote> = emptyList(),
    val trashedGeneralNotes: List<GeneralNote> = emptyList(),
    val noteNotebooks: List<NoteNotebook> = emptyList(),
    val showGeneralNotesEditor: Boolean = false,
    val generalNoteEditorTarget: GeneralNote? = null,
    val generalNoteEditorSession: Long = 0,
    val generalNoteSaveStatus: String = "",
    val noteEditorChecklistOnStart: Boolean = false,
    val noteEditorReminderOnStart: Boolean = false,
    val noteEditorImageOnStart: Boolean = false,
    val queuedDocuments: List<SavedDocument> = emptyList(),
    val librarySearchHits: List<LibrarySearchHit> = emptyList(),
    val librarySearchInProgress: Boolean = false,
    val flashcards: List<FlashcardProgress> = emptyList(),
    val quizzes: List<QuizSet> = emptyList(),
    val activeQuizSet: QuizSet? = null,
    val isGeneratingAiStudy: Boolean = false,
    val aiStudyStatusMessage: String? = null,
    val draftText: String = "",
    val activeDocument: ReaderDocument? = null,
    val deleteTarget: SavedDocument? = null,
    val importMessage: String? = null,
    val importInProgress: Boolean = false,
    val importAwaitingReadyPages: Boolean = false,
    val isOpeningDocument: Boolean = false,
    val importSourceName: String = "",
    val handledInitialShare: Boolean = false,
    val userName: String = "",
    val hasCompletedOnboarding: Boolean = false,
    val hasImportedOrOpenedDocument: Boolean = false,
    val questTourDone: Boolean = false,
    val questImportDone: Boolean = false,
    val questSpeedDone: Boolean = false,
    val questBookmarkDone: Boolean = false,
    val questNoteDone: Boolean = false,
    val questChecklistDismissed: Boolean = false,
    val showFirstChapterPrompt: Boolean = false,
    val showConfetti: Boolean = false,
    val annotations: List<ReaderAnnotation> = emptyList(),
    val allAnnotations: List<ReaderAnnotation> = emptyList(),
    val documentNotes: Map<String, String> = emptyMap(),
    val documentTitles: Map<String, String> = emptyMap(),
    val annotationCount: Int = 0,
    val noteTargetIndex: Int? = null,
    val noteTargetIndexes: List<Int> = emptyList(),
    val noteDraft: String = "",
    val noteAudioPath: String? = null,
    val noteAudioDuration: Int = 0,
    val documentNoteDraft: String = "",
    val pronunciationRules: List<PronunciationRule> = emptyList(),
    val voiceSettings: VoiceSettings = VoiceSettings(),
    val narrationSettings: NarrationSettings = NarrationSettings(),
    val ttsEngines: List<TtsEngineOption> = emptyList(),
    val ttsVoices: List<TtsVoiceOption> = emptyList(),
    val voiceLoadInProgress: Boolean = false,
    val voiceMessage: String? = null,
    val readerSettings: ReaderSettings = ReaderSettings(),
    val askAiSettings: AskAiSettings = AskAiSettings(),
    val notesSettings: NotesSettings = NotesSettings(),
    val showNotesSettings: Boolean = false,
    val showReaderSettings: Boolean = false,
    val showAccessibilitySettings: Boolean = false,
    val showPronunciationRules: Boolean = false,
    val showVoiceStudio: Boolean = false,
    val showNarrationStudio: Boolean = false,
    val showAiStudyTools: Boolean = false,
    val showTranslationTools: Boolean = false,
    /** Selected text to translate, when Translate was opened from a selection. */
    val translationSelection: String? = null,
    val showSleepTimerDialog: Boolean = false,
    val showBackupTools: Boolean = false,
    val showPdfImportTools: Boolean = false,
    val showSettingsHub: Boolean = false,
    val showSyncCenter: Boolean = false,
    val showAiCenter: Boolean = false,
    val showAppHealth: Boolean = false,
    val showAskAiSettings: Boolean = false,
    val showTutorial: Boolean = false,
    val showTextEditor: Boolean = false,
    val aiPromptTemplates: List<AiPromptTemplate> = emptyList(),
    val aiPromptHistory: List<AiPromptHistoryEntry> = emptyList(),
    val readingListCatalog: VeritasReadingListCatalog = VeritasReadingListCatalog(),
    val showReadingLists: Boolean = false,
    val readingHistory: List<ReadingHistoryEntry> = emptyList(),
    val showReadingHistory: Boolean = false,
    val showDocumentNotes: Boolean = false,
    val showCanvasView: Boolean = false,
    val advancedPdfOptions: PdfImportOptions = PdfImportOptions(),
    val textImportOptions: TextImportOptions = TextImportOptions(),
    val showFileBrowser: Boolean = false,
    val fileBrowserRoots: List<VeritasBrowserRoot> = emptyList(),
    val fileBrowserFiles: List<VeritasBrowserFile> = emptyList(),
    val fileBrowserLocation: VeritasBrowserLocation? = null,
    val fileBrowserBackStack: List<VeritasBrowserLocation> = emptyList(),
    val fileBrowserMessage: String? = null,
    val fileBrowserScanning: Boolean = false,
    val fileBrowserAllFilesGranted: Boolean = false,
    val backupInProgress: Boolean = false,
    val backupMessage: String? = null,
    val newRuleFind: String = "",
    val newRuleReplaceWith: String = "",
    val newRuleKind: com.veritas.reader.SpeechRuleKind = com.veritas.reader.SpeechRuleKind.LITERAL,
    val newRuleCaseSensitive: Boolean = false,
    val newRuleSkip: Boolean = false,
    val editingRuleId: String? = null,
    val newRuleError: String? = null,
    val searchQuery: String = "",
    val searchMatches: List<Int> = emptyList(),
    val searchCursor: Int = 0,
    /** The places in [searchMatches] whose word stands in a picture beside the sentence. */
    val searchInPictures: Set<Int> = emptySet(),
    val pictureTextUndo: PictureTextUndo? = null,
    val documentOutline: List<VeritasDocumentOutlineEntry> = emptyList(),
    val exportInProgress: Boolean = false,
    val exportMessage: String? = null,
    val exportedAudioFile: File? = null,
    val recordMode: Boolean = false,
    val recordAwaitingDecision: Boolean = false,
    val recordStartedAt: Long = 0L,
    val recordElapsedSeconds: Long = 0L,
    val renameTarget: SavedDocument? = null,
    val renameDraft: String = "",
    val collectionTarget: SavedDocument? = null,
    val collectionDraft: String = "",
    val detailsTarget: SavedDocument? = null,
    val notificationPermissionRequested: Boolean = false,
    val editorText: String = "",
    val editorTarget: VeritasTextEditTarget? = null,
    val editorDocumentId: String? = null,
    val editorSaving: Boolean = false,
    val editorSaveError: String? = null,
    val pendingTextDownload: Pair<String, String>? = null,
    val pendingCropUri: Uri? = null,
    val readerTrackerSnapshot: ReaderTrackerSnapshot = ReaderTrackerSnapshot.empty(),
    val pendingImport: VeritasPendingImport? = null,
    val documentReadingTimes: Map<String, Long> = emptyMap(),
    val navStack: List<VeritasScreen> = emptyList(),
    val showUpdateDialog: Boolean = false,
    val isCheckingForUpdates: Boolean = false,
    val updateStatusMessage: String? = null,
    val updateVersionName: String = "",
    val updateUrl: String = "",
    val updateApkUrl: String = "",
    val updateChangelog: String = "",
    val isDownloadingUpdate: Boolean = false,
    val updateDownloadProgress: Float = 0f,
    val updateDownloadError: String? = null,
    val showReleaseNotesDialog: Boolean = false,
    val releaseNotes: List<String> = emptyList(),
    val releaseNotesVersionName: String = "",
    val pendingWidgetAction: String? = null,
    val showWidgetReadingInsights: Boolean = false,
    val pendingWidgetDocId: String? = null,
    val pendingWidgetNoteId: String? = null,
    val pendingImportOnStart: Boolean = false,
    val readingInterest: String = "Books & Novels",
    val showClassicsCatalog: Boolean = false,
    val showOceanOfPdfBrowser: Boolean = false,
    val oceanOfPdfQuery: String = "",
    val showBookBrowser: Boolean = false,
    val bookBrowserUrl: String = "",
    val bookBrowserTitle: String = "",
    val bookBrowserQuery: String = "",
    val targetHomeTab: VeritasHomeTab? = null,
    val targetLibrarySection: com.veritas.reader.ui.screens.LibrarySection? = null,
    val readerPosition: Int = 0,
    val classicDownloads: Map<String, com.veritas.reader.ClassicDownloadState> = emptyMap(),
    val showExitConfirmationDialog: Boolean = false,
    val isBatchImporting: Boolean = false,
    val batchImportTotal: Int = 0,
    val batchImportCurrent: Int = 0,
    val batchImportFailed: Int = 0,
    /** Files of a finished batch that were not added, until the reader has seen the list. */
    val batchImportFailedNames: List<String> = emptyList()
)
