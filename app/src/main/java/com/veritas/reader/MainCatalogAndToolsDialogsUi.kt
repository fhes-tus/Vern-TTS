package com.veritas.reader

import androidx.lifecycle.viewModelScope
import com.veritas.reader.ui.saveNotesSettings
import com.veritas.reader.ui.currentReaderIndex

import com.veritas.reader.ui.withVisibility

import android.content.Intent
import android.net.Uri
import com.veritas.reader.VernAlertDialog as AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.veritas.reader.ui.ReaderUi
import com.veritas.reader.ui.ReaderViewModel
import com.veritas.reader.ui.addDocumentToReadingList
import com.veritas.reader.ui.archiveReadingList
import com.veritas.reader.ui.cancelAiStudyGeneration
import com.veritas.reader.ui.cancelAudioExport
import com.veritas.reader.ui.cancelPendingImport
import com.veritas.reader.ui.cancelSleepTimer
import com.veritas.reader.ui.cancelUpdateDownload
import com.veritas.reader.ui.createReadingList
import com.veritas.reader.ui.renameReadingList
import com.veritas.reader.ui.queueFromCollection
import com.veritas.reader.ui.transferCollectionDocument
import com.veritas.reader.ui.deleteGeneralNote
import com.veritas.reader.ui.deleteReadingList
import com.veritas.reader.ui.dismissReleaseNotes
import com.veritas.reader.ui.duplicateGeneralNote
import com.veritas.reader.ui.executePendingImport
import com.veritas.reader.ui.exportAudioToDevice
import com.veritas.reader.ui.generateInAppStudyAnswer
import com.veritas.reader.ui.generateInAppFlashcards
import com.veritas.reader.ui.generateInAppQuiz
import com.veritas.reader.ui.importDownloadedBook
import com.veritas.reader.ui.importFlashcards
import com.veritas.reader.ui.VERN_PLAY_LISTING
import com.veritas.reader.ui.loadStudyDocument
import com.veritas.reader.ui.moveReadingListDocument
import com.veritas.reader.ui.openGooglePlayStore
import com.veritas.reader.ui.recordAiPrompt
import com.veritas.reader.ui.recordQuizScore
import com.veritas.reader.ui.removeDocumentFromReadingList
import com.veritas.reader.ui.saveAskAiSettings
import com.veritas.reader.ui.createNoteLabel
import com.veritas.reader.ui.saveGeneralNote
import com.veritas.reader.ui.saveNarrationSettings
import com.veritas.reader.ui.saveQuiz
import com.veritas.reader.ui.saveAiStudyNote
import com.veritas.reader.ui.screens.BookCatalogBrowserDialog
import com.veritas.reader.ui.screens.GeneralNotesEditor
import com.veritas.reader.ui.screens.NarrationSheet
import com.veritas.reader.ui.screens.ReadingListsDialog
import com.veritas.reader.ui.screens.ReleaseNotesDialog
import com.veritas.reader.ui.screens.SleepTimerSheet
import com.veritas.reader.ui.screens.StudyBookPickerDialog
import com.veritas.reader.ui.screens.UpdateAvailableDialog
import com.veritas.reader.ui.screens.VeritasHomeTab
import com.veritas.reader.ui.setReadingListSortMode
import com.veritas.reader.ui.setSleepTimer
import com.veritas.reader.ui.shareExportedAudio
import com.veritas.reader.ui.startUpdateDownload
import com.veritas.reader.ui.kit.TextButton


@Composable
internal fun MainCatalogAndToolsDialogsHost(
    viewModel: ReaderViewModel,
    uiState: ReaderUi,
    pendingShareChooser: IncomingShare?,
    onDismissShareChooser: () -> Unit,
    onOpenInNotes: (IncomingShare) -> Unit,
    onImportToReader: (String, Uri?) -> Unit
) {
    val context = LocalContext.current
    var studySource by remember(uiState.showAiStudyTools) { mutableStateOf<SavedDocument?>(null) }
    var openedFromAiHub by remember { mutableStateOf(false) }
    LaunchedEffect(uiState.showAiStudyTools) {
        if (!uiState.showAiStudyTools) openedFromAiHub = false
    }
    val studySourceResult by produceState<Result<ReaderDocument>?>(null, studySource, uiState.showAiStudyTools) {
        value = null
        val source = studySource?.takeIf { uiState.showAiStudyTools } ?: return@produceState
        value = try {
            Result.success(kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { viewModel.loadStudyDocument(source) })
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            Result.failure(IllegalStateException(AppText.get(context, R.string.study_ai_book_load_failed)))
        }
    }

    fun closeStudyTools(returnToHub: Boolean = true) {
        viewModel.updateState {
            val closed = it.withVisibility(VeritasScreen.AI_STUDY_TOOLS, false)
            if (openedFromAiHub && returnToHub) closed.withVisibility(VeritasScreen.AI_CENTER, true) else closed
        }
        studySource = null
        openedFromAiHub = false
    }

    if (uiState.showNarrationStudio) {
        NarrationSheet(
            settings = uiState.narrationSettings,
            document = uiState.activeDocument,
            currentIndex = uiState.currentReaderIndex,
            availableVoices = uiState.ttsVoices,
            voiceSettings = uiState.voiceSettings,
            pronunciationRules = uiState.pronunciationRules,
            onSettingsChange = { settings -> viewModel.saveNarrationSettings(settings) },
            onGetVoices = { viewModel.updateState { it.withVisibility(VeritasScreen.VOICE_STUDIO, true) } },
            onDismiss = { viewModel.updateState { it.withVisibility(VeritasScreen.NARRATION_STUDIO, false) } }
        )
    }

    if (uiState.showAskAiSettings || uiState.showAiCenter) {
        fun closed(state: com.veritas.reader.ui.ReaderUiState) =
            state.withVisibility(VeritasScreen.AI_CENTER, false).withVisibility(VeritasScreen.ASK_AI_SETTINGS, false)
        com.veritas.reader.ui.screens.AiSettingsDialog(
            settings = uiState.askAiSettings,
            onSettingsChange = { settings -> viewModel.saveAskAiSettings(settings) },
            onInstallAssistant = { packageName -> openPlayStoreForPackage(context, packageName) },
            onOpenStudyTools = {
                studySource = null
                openedFromAiHub = true
                viewModel.updateState { closed(it).withVisibility(VeritasScreen.AI_STUDY_TOOLS, true) }
            },
            onDismiss = { viewModel.updateState(::closed) }
        )
    }

    val studyDocument = uiState.activeDocument ?: studySourceResult?.getOrNull()?.takeIf { it.id == studySource?.id }
    if (uiState.showAiStudyTools && studyDocument == null) {
        if (studySource == null) {
            StudyBookPickerDialog(
                documents = uiState.documents,
                title = com.veritas.reader.ui.screens.menuString(R.string.study_ai_choose_book),
                emptyDescription = com.veritas.reader.ui.screens.menuString(R.string.ui_add_a_reading_to_choose_a_passage),
                onSelect = { studySource = it },
                onGoToLibrary = {
                    closeStudyTools(returnToHub = false)
                    viewModel.navigateToHomeTab(VeritasHomeTab.LIBRARY)
                },
                onDismiss = { closeStudyTools() }
            )
        } else {
            val failed = studySourceResult?.isFailure == true
            AlertDialog(
                onDismissRequest = { closeStudyTools() },
                title = { Text(studySource?.title.orEmpty()) },
                text = {
                    if (failed) Text(com.veritas.reader.ui.screens.menuString(R.string.study_ai_book_load_failed))
                    else androidx.compose.material3.CircularProgressIndicator()
                },
                confirmButton = {
                    TextButton(onClick = { studySource = null }) {
                        Text(com.veritas.reader.ui.screens.menuString(R.string.ui_back))
                    }
                }
            )
        }
    }

    studyDocument?.let { document ->
        if (uiState.showAiStudyTools) {
            val studyIndex = if (uiState.activeDocument != null) uiState.currentReaderIndex else studySource?.currentIndex ?: 0
            com.veritas.reader.ui.screens.StudyWithAiScreen(
                document = document,
                currentIndex = studyIndex,
                askAiSettings = uiState.askAiSettings,
                onDismiss = { closeStudyTools() },
                onSendToAiApp = { type, customInstruction, scope, range, assistant ->
                    val prompt = AiPromptLauncher.buildPrompt(
                        title = document.title,
                        chunks = document.chunks,
                        currentIndex = studyIndex,
                        type = type,
                        customInstruction = customInstruction,
                        scope = scope
                    )
                    val launched = AiPromptLauncher.launch(
                        context = context,
                        document = document,
                        currentIndex = studyIndex,
                        type = type,
                        customInstruction = customInstruction,
                        scope = scope,
                        customPageRange = range,
                        settings = assistant,
                        wholeBook = if (scope == AiPromptScope.WHOLE_DOCUMENT) bookAttachment(context, document.id) else null,
                        // false: the study-tool prompt must be copied to the clipboard
                        // and prepended to the share body — noPrompt=true silently
                        // dropped the user's edited instructions entirely.
                        noPrompt = false
                    )
                    if (launched) viewModel.recordAiPrompt(document.title, type.label, scope.label, prompt)
                    launched
                },
                onCopyText = { label, text -> copyTextToClipboard(context, label, text) },
                onSaveAiResultAsNote = { result, onComplete ->
                    viewModel.saveAiStudyNote(AppText.get(context, R.string.study_ai_note_title, document.title), result, onComplete)
                },
                onImportFlashcards = { name, cards ->
                    viewModel.importFlashcards(document.id ?: "pasted", name, cards)
                },
                onCancelGeneration = { viewModel.cancelAiStudyGeneration() },
                onGenerateInAppFlashcards = { source, count, onFailure, onCards ->
                    viewModel.generateInAppFlashcards(document, count, source, onFailure, onCards)
                },
                onGenerateInAppQuiz = { source, count, title, onFailure, onQuiz ->
                    viewModel.generateInAppQuiz(document, count, source, title, onFailure, onQuiz)
                },
                onGenerateInAppText = { type, source, question, writtenSoFar, onPartial, onEnd ->
                    viewModel.generateInAppStudyAnswer(document, type, source, question, writtenSoFar, onPartial, onEnd)
                },
                onSaveQuiz = { quiz ->
                    viewModel.saveQuiz(quiz)
                },
                onRecordQuizScore = { quizId, score ->
                    viewModel.recordQuizScore(quizId, score)
                },
                onOpenStudyHub = {
                    viewModel.updateState { it.withVisibility(VeritasScreen.AI_STUDY_TOOLS, false).withVisibility(VeritasScreen.AI_CENTER, false) }
                    viewModel.navigateToHomeTab(VeritasHomeTab.STUDY)
                }
            )
        }
    }

    if ((uiState.exportInProgress || uiState.exportMessage != null || uiState.exportedAudioFile != null) && !uiState.recordMode && !uiState.recordAwaitingDecision) {
        ExportAudioStatusDialog(
            inProgress = uiState.exportInProgress,
            message = uiState.exportMessage,
            file = uiState.exportedAudioFile,
            onShare = { file -> viewModel.shareExportedAudio(file) },
            onSave = { file, uri -> viewModel.exportAudioToDevice(file, uri) },
            onCancel = { viewModel.cancelAudioExport() },
            onDismiss = {
                viewModel.updateState {
                    it.copy(
                        exportMessage = null,
                        exportedAudioFile = null
                    )
                }
            }
        )
    }

    pendingShareChooser?.let { share ->
        ShareTargetChooserDialog(
            sharedText = share.text,
            sharedUri = share.uris.firstOrNull(),
            onImportToReader = {
                onDismissShareChooser()
                onImportToReader(share.text, share.uris.firstOrNull())
            },
            onAddToNotes = {
                onDismissShareChooser()
                onOpenInNotes(share)
            },
            onDismiss = {
                onDismissShareChooser()
            }
        )
    }

    if (uiState.showSleepTimerDialog) {
        SleepTimerSheet(
            activeTimer = PlaybackStateStore.activeSleepTimerSnapshot(),
            onSetTimer = viewModel::setSleepTimer,
            onCancelTimer = viewModel::cancelSleepTimer,
            onDismiss = { viewModel.updateState { it.withVisibility(VeritasScreen.SLEEP_TIMER, false) } }
        )
    }

    if (uiState.showUpdateDialog) {
        val context = LocalContext.current
        UpdateAvailableDialog(
            versionName = uiState.updateVersionName,
            changelog = uiState.updateChangelog,
            isDownloading = uiState.isDownloadingUpdate,
            downloadProgress = uiState.updateDownloadProgress,
            downloadError = uiState.updateDownloadError,
            isGooglePlayUpdate = uiState.updateUrl == VERN_PLAY_LISTING,
            onUpdate = {
                if (uiState.updateApkUrl.isNotEmpty()) {
                    viewModel.startUpdateDownload(uiState.updateApkUrl)
                } else {
                    runCatching {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uiState.updateUrl))
                        context.startActivity(intent)
                    }
                    viewModel.updateState { it.copy(showUpdateDialog = false) }
                }
            },
            onOpenPlayStore = {
                openGooglePlayStore(context)
            },
            onCancelDownload = {
                viewModel.cancelUpdateDownload()
            },
            onDismiss = {
                viewModel.cancelUpdateDownload()
                viewModel.updateState { it.copy(showUpdateDialog = false) }
            }
        )
    }

    if (uiState.showReleaseNotesDialog) {
        ReleaseNotesDialog(
            versionName = uiState.releaseNotesVersionName,
            notes = uiState.releaseNotes,
            onDismiss = {
                viewModel.dismissReleaseNotes()
            }
        )
    }

    if (uiState.showBookBrowser || uiState.showOceanOfPdfBrowser) {
        val url = uiState.bookBrowserUrl.ifBlank { "https://oceanofpdf.com/" }
        val name = uiState.bookBrowserTitle.ifBlank { "Free Books" }
        val query = uiState.bookBrowserQuery.ifBlank { uiState.oceanOfPdfQuery }
        BookCatalogBrowserDialog(
            initialUrl = url,
            siteName = name,
            initialQuery = query,
            onImportDownloadedFile = { file, title ->
                viewModel.importDownloadedBook(file, title)
            },
            onDismiss = {
                viewModel.updateState {
                    it.copy(
                        showBookBrowser = false,
                        showOceanOfPdfBrowser = false,
                        bookBrowserUrl = "",
                        bookBrowserTitle = "",
                        bookBrowserQuery = "",
                        oceanOfPdfQuery = ""
                    )
                }
            }
        )
    }

    val pending = uiState.pendingImport
    if (pending != null) {
        VeritasImportPreviewDialog(
            pendingImport = pending,
            onConfirm = viewModel::executePendingImport,
            onCancel = viewModel::cancelPendingImport
        )
    }

    if (uiState.showReadingLists) {
        ReadingListsDialog(
            catalog = uiState.readingListCatalog,
            documents = uiState.documents,
            activeDocumentId = uiState.activeDocument?.id,
            onDismiss = { viewModel.updateState { it.withVisibility(VeritasScreen.READING_LISTS, false) } },
            onCreateList = { title -> viewModel.createReadingList(title) },
            onRenameList = viewModel::renameReadingList,
            onQueueList = viewModel::queueFromCollection,
            onTransferDocument = viewModel::transferCollectionDocument,
            onAddDocument = viewModel::addDocumentToReadingList,
            onRemoveDocument = viewModel::removeDocumentFromReadingList,
            onOpenDocument = { doc -> viewModel.openSavedDocument(doc) },
            onMoveDocument = viewModel::moveReadingListDocument,
            onSetSortMode = viewModel::setReadingListSortMode,
            onArchiveList = viewModel::archiveReadingList,
            onDeleteList = viewModel::deleteReadingList
        )
    }

    if (uiState.showGeneralNotesEditor) {
        androidx.compose.runtime.key(uiState.generalNoteEditorSession) {
        com.veritas.reader.ui.screens.BesideList(com.veritas.reader.ui.kit.hasTwoPanes() && uiState.activeDocument == null) {
        GeneralNotesEditor(
            notebooks = uiState.noteNotebooks,
            onCreateNotebook = { viewModel.createNoteLabel(it) },
            notesSettings = uiState.notesSettings,
            onSaveNotesSettings = { viewModel.saveNotesSettings(it) },
            note = uiState.generalNoteEditorTarget,
            saveStatus = uiState.generalNoteSaveStatus,
            onSaveWithAcknowledgment = { draft, acknowledge ->
                viewModel.saveGeneralNote(draft.title, draft.content, draft.color, draft.pinned, draft.isChecklist,
                    draft.imageUrl, draft.audioUrl, draft.reminderAt, closeEditor = false,
                    audioUrls = draft.audioUrls, notebookIds = draft.labelIds, onComplete = acknowledge)
            },
            startAsChecklist = uiState.noteEditorChecklistOnStart,
            startWithReminder = uiState.noteEditorReminderOnStart,
            startWithImage = uiState.noteEditorImageOnStart,
            onStarted = { viewModel.updateState { it.copy(noteEditorChecklistOnStart = false, noteEditorReminderOnStart = false, noteEditorImageOnStart = false) } },
            onDelete = { noteId -> viewModel.deleteGeneralNote(noteId) },
            onCopyDraft = { title, content, color, pinned, checklist, image, audios, reminder, notebookIds ->
                val draft = GeneralNote(id = uiState.generalNoteEditorTarget?.id.orEmpty(), title = title, content = content,
                    updatedAt = System.currentTimeMillis(), color = color, pinned = pinned, isChecklist = checklist,
                    imageUrl = image, audioUrl = audios.firstOrNull(), audioUrls = audios, reminderAt = reminder).withLabels(notebookIds)
                viewModel.duplicateGeneralNote(draft)
            },
            onDismiss = {
                viewModel.updateState { it.withVisibility(VeritasScreen.GENERAL_NOTES_EDITOR, false).copy(generalNoteEditorTarget = null) }
                val next = com.veritas.reader.ui.screens.OpenNote.next
                com.veritas.reader.ui.screens.OpenNote.next = null
                next?.invoke()
            }
        )
        }
        }
    }

    uiState.activeDocument?.let { document ->
        if (uiState.showTranslationTools) {
            com.veritas.reader.ui.screens.TranslateSheet(
                document = document,
                currentIndex = uiState.currentReaderIndex,
                selection = uiState.translationSelection,
                run = viewModel.translation,
                runScope = viewModel.viewModelScope,
                onSaveNote = { title, text, onComplete -> viewModel.saveAiStudyNote(title, text, onComplete) },
                onCopyText = { label, text -> copyTextToClipboard(context, label, text) },
                onDismiss = {
                    viewModel.updateState {
                        it.withVisibility(VeritasScreen.TRANSLATION_TOOLS, false).copy(translationSelection = null)
                    }
                }
            )
        }
    }


}
