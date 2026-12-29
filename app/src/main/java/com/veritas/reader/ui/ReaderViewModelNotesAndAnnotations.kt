package com.veritas.reader.ui

import com.veritas.reader.VeritasScreen
import android.app.Application
import androidx.lifecycle.viewModelScope
import com.veritas.reader.AnnotationType
import com.veritas.reader.VocabularyLookup
import com.veritas.reader.formatVocabularyEntry
import com.veritas.reader.resolveVocabularySource
import com.veritas.reader.VocabularyEntry
import com.veritas.reader.VocabularyLookupWorker
import com.veritas.reader.saveVocabularyLookup
import com.veritas.reader.mutateAnnotations
import com.veritas.reader.mutateGeneralNotes
import com.veritas.reader.GeneralNote
import com.veritas.reader.NoteNotebook
import com.veritas.reader.NoteRevision
import com.veritas.reader.archiveGeneralNoteRevision
import com.veritas.reader.deleteNoteNotebook
import com.veritas.reader.loadNoteNotebooks
import com.veritas.reader.loadNoteRevisions
import com.veritas.reader.loadTrashedGeneralNotes
import com.veritas.reader.moveGeneralNoteToNotebook
import com.veritas.reader.moveGeneralNoteToTrash
import com.veritas.reader.permanentlyDeleteTrashedNote
import com.veritas.reader.restoreGeneralNote
import com.veritas.reader.restoreNoteRevision
import com.veritas.reader.renameNoteNotebook
import com.veritas.reader.setGeneralNoteLabels
import com.veritas.reader.createNoteNotebook
import com.veritas.reader.NoteReminderScheduler
import com.veritas.reader.ReaderAnnotation
import com.veritas.reader.ReaderTextIndex
import com.veritas.reader.VoiceNoteRecorder
import com.veritas.reader.deleteDocumentNotes
import com.veritas.reader.documentIdFromDocumentNoteStableKey
import com.veritas.reader.documentNoteStableKey
import com.veritas.reader.loadAllAnnotations
import com.veritas.reader.loadAllDocumentNotes
import com.veritas.reader.loadAnnotations
import com.veritas.reader.loadDocumentNote
import com.veritas.reader.loadGeneralNotesSnapshot
import com.veritas.reader.parseVocabularyNoteContent
import com.veritas.reader.removeAnnotation
import com.veritas.reader.removeAnnotations
import com.veritas.reader.saveDocumentNote
import com.veritas.reader.upsertAnnotation
import com.veritas.reader.withManagedAttachments
import com.veritas.reader.ManagedMediaLeases
import com.veritas.reader.ui.screens.NoteSharing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/** [indexes] with every sentence of each group they touch, so a group is changed or removed as one. */
internal fun List<ReaderAnnotation>.wholeGroups(indexes: List<Int>, type: AnnotationType): List<Int> {
    val groups = filter { it.type == type && it.chunkIndex in indexes }.mapNotNullTo(HashSet()) { it.selectionGroupId?.ifBlank { null } }
    return (indexes + filter { it.type == type && it.selectionGroupId in groups }.map { it.chunkIndex }).distinct().sorted()
}

/** What the note window opens for [indexes]: the sentences it covers, and the words and recordings already on them. */
internal fun List<ReaderAnnotation>.noteFor(indexes: List<Int>): NoteForSentences {
    val sentences = wholeGroups(indexes, AnnotationType.NOTE)
    val notes = filter { it.type == AnnotationType.NOTE && it.chunkIndex in sentences }.sortedBy { it.chunkIndex }
    val recordings = notes.filter { it.audioPaths.isNotEmpty() }.distinctBy { it.audioPath }
    return NoteForSentences(sentences, notes.map { it.note.trim() }.filter { it.isNotEmpty() }.distinct().joinToString("\n\n"),
        recordings.flatMap { it.audioPaths }.distinct().joinToString("||").ifEmpty { null }, recordings.sumOf { it.audioDurationSeconds })
}

internal data class NoteForSentences(val indexes: List<Int>, val text: String, val audioPath: String?, val audioSeconds: Int)

fun ReaderViewModel.addBookmarkGroup(indexes: List<Int>, colorHex: String) {
    val docId = uiState.value.activeDocument?.id ?: return
    viewModelScope.launch(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val groupId = UUID.randomUUID().toString()
        repository.mutateAnnotations { existing ->
        val whole = existing.filter { it.documentId == docId }.wholeGroups(indexes, AnnotationType.BOOKMARK)
        val keysToRemove = whole.map { "$docId:$it:${AnnotationType.BOOKMARK.name}" }.toSet()
        val filtered = existing.filterNot { it.stableKey in keysToRemove }.toMutableList()

        whole.forEach { idx ->
            filtered.add(
                ReaderAnnotation(
                    documentId = docId,
                    chunkIndex = idx,
                    type = AnnotationType.BOOKMARK,
                    note = "",
                    createdAt = now,
                    updatedAt = now,
                    highlightColor = colorHex,
                    selectionGroupId = groupId
                )
            )
        }

        filtered
        }
        val updated = repository.loadAnnotations(docId)
        val allAnnotations = repository.loadAllAnnotations()
        val documentNotes = repository.loadAllDocumentNotes()
        withContext(Dispatchers.Main) {
            _uiState.update {
                it.copy(
                    annotations = updated,
                    allAnnotations = allAnnotations,
                    documentNotes = documentNotes,
                    annotationCount = allAnnotations.size + documentNotes.size
                )
            }
            completeQuestBookmark()
        }
    }
}

/** Takes the bookmarks on these sentences away, each with its whole group. */
fun ReaderViewModel.removeBookmarks(indexes: List<Int>) {
    val here = uiState.value.annotations
    val whole = here.wholeGroups(indexes, AnnotationType.BOOKMARK)
    deleteAnnotations(here.filter { it.type == AnnotationType.BOOKMARK && it.chunkIndex in whole }.mapTo(HashSet()) { it.stableKey })
}

fun ReaderViewModel.toggleBookmark(index: Int = currentReaderIndex) {
    val docId = uiState.value.activeDocument?.id ?: return
    viewModelScope.launch(Dispatchers.IO) {
        val annots = repository.loadAllAnnotations()
        val target = annots.firstOrNull { it.documentId == docId && it.chunkIndex == index && it.type == AnnotationType.BOOKMARK }
        val updated = if (target != null) {
            if (!target.selectionGroupId.isNullOrBlank()) {
                val toRemove = annots.filter { it.documentId == docId && it.selectionGroupId == target.selectionGroupId }.map { it.stableKey }.toSet()
                repository.removeAnnotations(toRemove)
            } else {
                repository.removeAnnotation(docId, index, AnnotationType.BOOKMARK)
            }
            repository.loadAnnotations(docId)
        } else {
            repository.upsertAnnotation(docId, index, AnnotationType.BOOKMARK, highlightColor = "#FFE082")
        }
        val allAnnotations = repository.loadAllAnnotations()
        val documentNotes = repository.loadAllDocumentNotes()
        withContext(Dispatchers.Main) {
            _uiState.update {
                it.copy(
                    annotations = updated,
                    allAnnotations = allAnnotations,
                    documentNotes = documentNotes,
                    annotationCount = allAnnotations.size + documentNotes.size
                )
            }
            if (target == null) completeQuestBookmark()
        }
    }
}

fun ReaderViewModel.beginSentenceNote(indexes: List<Int>) {
    uiState.value.activeDocument?.id ?: return
    if (indexes.isEmpty()) return
    val existing = uiState.value.annotations.noteFor(indexes)
    _uiState.update {
        it.copy(
            noteTargetIndexes = existing.indexes,
            noteDraft = existing.text,
            noteAudioPath = existing.audioPath,
            noteAudioDuration = existing.audioSeconds
        )
    }
}

fun ReaderViewModel.saveSentenceNote(audioPath: String? = uiState.value.noteAudioPath, audioDuration: Int = uiState.value.noteAudioDuration) {
    val docId = uiState.value.activeDocument?.id ?: return
    val indexes = uiState.value.noteTargetIndexes.ifEmpty {
        uiState.value.noteTargetIndex?.let(::listOf).orEmpty()
    }
    val text = uiState.value.noteDraft
    viewModelScope.launch(Dispatchers.IO) {
        val annots = repository.loadAllAnnotations()
        val existingGroup = indexes.mapNotNull { idx ->
            annots.firstOrNull { it.documentId == docId && it.chunkIndex == idx && it.type == AnnotationType.NOTE }?.selectionGroupId
        }.firstOrNull { !it.isNullOrBlank() }
        val groupId = existingGroup ?: if (indexes.size >= 2) "note-group-${UUID.randomUUID()}" else null

        var lastUpdated: List<ReaderAnnotation> = emptyList()
        indexes.forEach { idx ->
            lastUpdated = repository.upsertAnnotation(
                documentId = docId,
                chunkIndex = idx,
                type = AnnotationType.NOTE,
                note = text,
                selectionGroupId = groupId,
                audioPath = audioPath,
                audioDurationSeconds = audioDuration,
                replaceAudio = true
            )
        }
        val allAnnotations = repository.loadAllAnnotations()
        val documentNotes = repository.loadAllDocumentNotes()
        withContext(Dispatchers.Main) {
            _uiState.update {
                it.copy(
                    annotations = lastUpdated,
                    allAnnotations = allAnnotations,
                    documentNotes = documentNotes,
                    annotationCount = allAnnotations.size + documentNotes.size,
                    noteTargetIndex = null,
                    noteTargetIndexes = emptyList(),
                    noteDraft = "",
                    noteAudioPath = null,
                    noteAudioDuration = 0
                )
            }
            if (indexes.isNotEmpty() && text.isNotBlank()) completeQuestNote()
        }
    }
}

fun ReaderViewModel.deleteSentenceNote() {
    val docId = uiState.value.activeDocument?.id ?: return
    val indexes = uiState.value.noteTargetIndexes.ifEmpty {
        uiState.value.noteTargetIndex?.let(::listOf).orEmpty()
    }
    // Remove associations first. Shared recordings are reclaimed only by reference-aware maintenance.
    viewModelScope.launch(Dispatchers.IO) {
        indexes.forEach { idx ->
            repository.removeAnnotation(docId, idx, AnnotationType.NOTE)
        }
        val lastUpdated = repository.loadAnnotations(docId)
        val allAnnotations = repository.loadAllAnnotations()
        val documentNotes = repository.loadAllDocumentNotes()
        withContext(Dispatchers.Main) {
            _uiState.update {
                it.copy(
                    annotations = lastUpdated,
                    allAnnotations = allAnnotations,
                    documentNotes = documentNotes,
                    annotationCount = allAnnotations.size + documentNotes.size,
                    noteTargetIndex = null,
                    noteTargetIndexes = emptyList(),
                    noteDraft = "",
                    noteAudioPath = null,
                    noteAudioDuration = 0
                )
            }
        }
    }
}

fun ReaderViewModel.dismissSentenceNote() {
    VoiceNoteRecorder.stopAll()
    _uiState.update {
        it.copy(
            noteTargetIndex = null,
            noteTargetIndexes = emptyList(),
            noteDraft = "",
            noteAudioPath = null,
            noteAudioDuration = 0
        )
    }
}

fun ReaderViewModel.deleteAnnotations(stableKeys: Set<String>) {
    if (stableKeys.isEmpty()) return
    viewModelScope.launch(Dispatchers.IO) {
        val documentNoteIds = stableKeys.mapNotNull(::documentIdFromDocumentNoteStableKey).toSet()
        val annotationKeys = stableKeys - documentNoteIds.map(::documentNoteStableKey).toSet()
        val allAnnotations = repository.removeAnnotations(annotationKeys)
        val documentNotes = repository.deleteDocumentNotes(documentNoteIds)
        val activeDocId = uiState.value.activeDocument?.id
        val currentAnnotations = activeDocId?.let { repository.loadAnnotations(it) }.orEmpty()
        val activeDocumentNote = activeDocId?.let { repository.loadDocumentNote(it) }.orEmpty()
        withContext(Dispatchers.Main) {
            _uiState.update {
                it.copy(
                    annotations = currentAnnotations,
                    allAnnotations = allAnnotations,
                    documentNotes = documentNotes,
                    annotationCount = allAnnotations.size + documentNotes.size,
                    documentNoteDraft = activeDocumentNote
                )
            }
        }
    }
}

fun ReaderViewModel.openDocumentNotes() {
    val docId = uiState.value.activeDocument?.id ?: return
    viewModelScope.launch(Dispatchers.IO) {
        val note = repository.loadDocumentNote(docId)
        withContext(Dispatchers.Main) {
            _uiState.update { it.withVisibility(VeritasScreen.DOCUMENT_NOTES, true).copy(
                documentNoteDraft = note
            ) }
        }
    }
}

fun ReaderViewModel.saveDocumentNoteDraft() {
    val docId = uiState.value.activeDocument?.id ?: return
    val draft = uiState.value.documentNoteDraft
    viewModelScope.launch(Dispatchers.IO) {
        val savedNote = repository.saveDocumentNote(docId, draft)
        val allAnnotations = repository.loadAllAnnotations()
        val documentNotes = repository.loadAllDocumentNotes()
        withContext(Dispatchers.Main) {
            _uiState.update {
                it.withVisibility(VeritasScreen.DOCUMENT_NOTES, false).copy(
                    documentNoteDraft = savedNote,
                    allAnnotations = allAnnotations,
                    documentNotes = documentNotes,
                    annotationCount = allAnnotations.size + documentNotes.size
                )
            }
            if (savedNote.isNotBlank()) completeQuestNote()
        }
    }
}

fun ReaderViewModel.saveGeneralNote(
    title: String,
    content: String,
    color: String? = null,
    pinned: Boolean = false,
    isChecklist: Boolean = false,
    imageUrl: String? = null,
    audioUrl: String? = null,
    reminderAt: Long? = null,
    closeEditor: Boolean = true,
    audioUrls: List<String> = emptyList(),
    notebookIds: List<String>? = null,
    onComplete: (Boolean) -> Unit = {}
) {
    val state = uiState.value
    val session = state.generalNoteEditorSession
    val target = state.generalNoteEditorTarget ?: GeneralNote(
        id = UUID.randomUUID().toString(), title = "", content = "", updatedAt = System.currentTimeMillis()
    )
    val revision = ++generalNoteSaveRevision
    _uiState.update { it.copy(generalNoteEditorTarget = target, generalNoteSaveStatus = "Saving…") }
    val savedNote = target.copy(
        title = title, content = content, updatedAt = System.currentTimeMillis(),
        color = color, pinned = pinned, isChecklist = isChecklist, imageUrl = imageUrl,
        audioUrl = audioUrls.firstOrNull() ?: audioUrl, audioUrls = audioUrls,
        reminderAt = reminderAt
    )
    val pendingMediaPaths = NoteSharing.blocks(savedNote).mapNotNull(NoteSharing::path).toSet()
    pendingMediaPaths.forEach(ManagedMediaLeases::acquire)
    val previousSave = generalNoteSaveJob
    generalNoteSaveJob = viewModelScope.launch {
        previousSave?.join()
        fun ownsEditor(current: ReaderUiState): Boolean = revision == generalNoteSaveRevision &&
            current.generalNoteEditorSession == session && current.generalNoteEditorTarget?.id == target.id

        val (updated, persisted, wroteThought) = try {
            withContext(Dispatchers.IO) {
                synchronized(com.veritas.reader.DocumentRepository.LIBRARY_WRITE_LOCK) {
                    val notesSnapshot = repository.loadGeneralNotesSnapshot()
                    check(notesSnapshot.trashed.none { it.id == target.id }) { "This note is in Trash." }
                    val existing = notesSnapshot.active.firstOrNull { it.id == target.id }
                    val availableLabels = repository.loadNoteNotebooks().map { it.id }.toSet()
                    val effective = savedNote.withLabels((notebookIds ?: existing?.allLabelIds ?: savedNote.allLabelIds)
                        .filter { it in availableLabels }).withManagedAttachments(getApplication())
                    val result = if (existing != null && effective.copy(updatedAt = existing.updatedAt) == existing) {
                        notesSnapshot
                    } else {
                        if (existing != null) repository.archiveGeneralNoteRevision(existing)
                        repository.mutateGeneralNotes { notes -> listOf(effective) + notes.filterNot { it.id == target.id } }
                        repository.loadGeneralNotesSnapshot()
                    }
                    val persistedNote = result.active.first { it.id == target.id }
                    val wroteThought = (persistedNote.title.isNotBlank() || persistedNote.content.isNotBlank()) &&
                        (existing == null || existing.title != persistedNote.title || existing.content != persistedNote.content)
                    Triple(result, persistedNote, wroteThought)
                }
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            android.util.Log.e("Notes", "Could not save note", failure)
            _uiState.update { if (ownsEditor(it)) it.copy(generalNoteSaveStatus = "Could not save. Tap Save to retry.") else it }
            onComplete(false)
            return@launch
        }
        withContext(Dispatchers.IO) {
            runCatching {
                val app = getApplication<Application>()
                val time = persisted.reminderAt
                if (time != null && time > System.currentTimeMillis()) {
                    NoteReminderScheduler.ensureChannel(app)
                    NoteReminderScheduler.schedule(app, persisted.id, persisted.title.ifBlank { "Vern note" },
                        persisted.title.ifBlank { persisted.content.take(80) }.ifBlank { "Note reminder" }, time)
                } else {
                    NoteReminderScheduler.cancel(app, persisted.id)
                }
            }.onFailure { android.util.Log.w("Notes", "Note saved, but its reminder could not be scheduled.", it) }
        }
        _uiState.update { current ->
            if (!ownsEditor(current)) return@update current
            val editor = if (closeEditor) current.withVisibility(VeritasScreen.GENERAL_NOTES_EDITOR, false) else current
            editor.copy(generalNotes = updated.active, trashedGeneralNotes = updated.trashed,
                generalNoteSaveStatus = "Saved", generalNoteEditorTarget = if (closeEditor) null else persisted)
        }
        if (wroteThought) completeQuestNote()
        onComplete(true)
    }.also { job -> job.invokeOnCompletion { pendingMediaPaths.forEach(ManagedMediaLeases::release) } }
}

fun ReaderViewModel.duplicateGeneralNote(note: GeneralNote) {
    viewModelScope.launch(Dispatchers.IO) {
        val newNote = note.copy(
            id = UUID.randomUUID().toString(),
            title = if (note.title.endsWith(" (Copy)")) note.title else note.title + " (Copy)",
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis()
        )
        val updated = repository.mutateGeneralNotes { listOf(newNote) + it }
        withContext(Dispatchers.Main) {
            _uiState.update {
                it.withVisibility(VeritasScreen.GENERAL_NOTES_EDITOR, false).copy(
                    generalNotes = updated,
                    generalNoteEditorTarget = null
                )
            }
        }
    }
}

fun ReaderViewModel.toggleGeneralNotePin(noteId: String) {
    viewModelScope.launch(Dispatchers.IO) {
        val updated = repository.mutateGeneralNotes { notes ->
            notes.map { note -> if (note.id == noteId) note.copy(pinned = !note.pinned, updatedAt = System.currentTimeMillis()) else note }
        }
        withContext(Dispatchers.Main) { _uiState.update { it.copy(generalNotes = updated) } }
    }
}

fun ReaderViewModel.changeGeneralNoteColor(noteId: String, colorHex: String?) {
    viewModelScope.launch(Dispatchers.IO) {
        val updated = repository.mutateGeneralNotes { notes ->
            notes.map { note -> if (note.id == noteId) note.copy(color = colorHex, updatedAt = System.currentTimeMillis()) else note }
        }
        withContext(Dispatchers.Main) { _uiState.update { it.copy(generalNotes = updated) } }
    }
}

private fun ReaderViewModel.launchNoteCollectionAction(action: suspend () -> Unit) {
    viewModelScope.launch(Dispatchers.IO) {
        try {
            noteCollectionMutex.withLock { action() }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            android.util.Log.e("Notes", "Note collection operation failed", failure)
            _uiState.update { it.copy(importMessage = failure.message ?: "Could not update notes. Please try again.") }
        }
    }
}

fun ReaderViewModel.deleteGeneralNote(noteId: String) {
    launchNoteCollectionAction {
        generalNoteSaveJob?.join()
        repository.moveGeneralNoteToTrash(noteId)
        NoteReminderScheduler.cancel(getApplication(), noteId)
        val notesSnapshot = repository.loadGeneralNotesSnapshot()
        withContext(Dispatchers.Main) {
            _uiState.update {
                it.withVisibility(VeritasScreen.GENERAL_NOTES_EDITOR, false).copy(
                    generalNotes = notesSnapshot.active,
                    trashedGeneralNotes = notesSnapshot.trashed,
                    generalNoteEditorTarget = null
                )
            }
        }
    }
}

fun ReaderViewModel.restoreTrashedGeneralNote(noteId: String) {
    launchNoteCollectionAction {
        repository.restoreGeneralNote(noteId)
        val notesSnapshot = repository.loadGeneralNotesSnapshot()
        val restored = notesSnapshot.active.firstOrNull { it.id == noteId }
        if (restored?.reminderAt != null && restored.reminderAt > System.currentTimeMillis()) {
            NoteReminderScheduler.ensureChannel(getApplication())
            NoteReminderScheduler.schedule(getApplication(), restored.id, restored.title.ifBlank { "Vern note" }, restored.content.take(80).ifBlank { "Note reminder" }, restored.reminderAt)
        }
        withContext(Dispatchers.Main) { _uiState.update { it.copy(generalNotes = notesSnapshot.active, trashedGeneralNotes = notesSnapshot.trashed) } }
    }
}

fun ReaderViewModel.renameNoteNotebook(notebookId: String, name: String) {
    launchNoteCollectionAction {
        val notebooks = repository.renameNoteNotebook(notebookId, name)
        withContext(Dispatchers.Main) { _uiState.update { it.copy(noteNotebooks = notebooks) } }
    }
}

fun ReaderViewModel.permanentlyDeleteTrashedGeneralNote(noteId: String) {
    launchNoteCollectionAction {
        repository.permanentlyDeleteTrashedNote(noteId)
        val trashed = repository.loadTrashedGeneralNotes()
        withContext(Dispatchers.Main) { _uiState.update { it.copy(trashedGeneralNotes = trashed) } }
    }
}

fun ReaderViewModel.createNoteNotebook(name: String) {
    launchNoteCollectionAction {
        val notebooks = repository.createNoteNotebook(name)
        _uiState.update { it.copy(noteNotebooks = notebooks) }
    }
}

fun ReaderViewModel.moveGeneralNoteToNotebook(noteId: String, notebookId: String?) {
    launchNoteCollectionAction {
        val active = repository.moveGeneralNoteToNotebook(noteId, notebookId)
        withContext(Dispatchers.Main) { _uiState.update { it.copy(generalNotes = active) } }
    }
}

fun ReaderViewModel.setGeneralNoteLabels(noteId: String, ids: List<String>) {
    launchNoteCollectionAction {
        generalNoteSaveJob?.join()
        val notes = repository.setGeneralNoteLabels(noteId, ids)
        _uiState.update { state -> state.copy(generalNotes = notes,
            generalNoteEditorTarget = state.generalNoteEditorTarget?.let { if (it.id == noteId) it.withLabels(ids) else it }) }
    }
}

fun ReaderViewModel.setDraftNoteLabels(ids: List<String>) {
    val target = uiState.value.generalNoteEditorTarget
        ?: GeneralNote(UUID.randomUUID().toString(), "", "", System.currentTimeMillis())
    _uiState.update { it.copy(generalNoteEditorTarget = it.generalNoteEditorTarget ?: target) }
    launchNoteCollectionAction {
        generalNoteSaveJob?.join()
        val available = repository.loadNoteNotebooks().map { it.id }.toSet()
        require(ids.all { it in available }) { "A selected label no longer exists." }
        val notes = repository.setGeneralNoteLabels(target.id, ids)
        _uiState.update { state -> state.copy(generalNotes = notes,
            generalNoteEditorTarget = state.generalNoteEditorTarget?.let { if (it.id == target.id) it.withLabels(ids) else it }) }
    }
}

suspend fun ReaderViewModel.createNoteLabel(name: String): NoteNotebook = withContext(Dispatchers.IO) {
    val labels = repository.createNoteNotebook(name)
    _uiState.update { it.copy(noteNotebooks = labels) }
    labels.first { it.name.equals(name.trim(), ignoreCase = true) }
}

fun ReaderViewModel.deleteNoteNotebook(notebookId: String) {
    launchNoteCollectionAction {
        repository.deleteNoteNotebook(notebookId)
        val notesSnapshot = repository.loadGeneralNotesSnapshot()
        val notebooks = repository.loadNoteNotebooks()
        _uiState.update { it.copy(noteNotebooks = notebooks, generalNotes = notesSnapshot.active, trashedGeneralNotes = notesSnapshot.trashed) }
    }
}

fun ReaderViewModel.noteRevisions(noteId: String): List<NoteRevision> = repository.loadNoteRevisions(noteId)

fun ReaderViewModel.restoreGeneralNoteRevision(revision: NoteRevision) {
    launchNoteCollectionAction {
        generalNoteSaveJob?.join()
        val active = repository.restoreNoteRevision(revision)
        active.firstOrNull { it.id == revision.noteId }?.let { note ->
            NoteReminderScheduler.cancel(getApplication(), note.id)
            note.reminderAt?.takeIf { it > System.currentTimeMillis() }?.let { time ->
                NoteReminderScheduler.ensureChannel(getApplication())
                NoteReminderScheduler.schedule(getApplication(), note.id, note.title.ifBlank { "Vern note" }, note.content.take(80).ifBlank { "Note reminder" }, time)
            }
        }
        withContext(Dispatchers.Main) { _uiState.update { it.copy(generalNotes = active) } }
    }
}

fun ReaderViewModel.appendVocabularyWord(word: String, explanation: String, selectedContext: String? = null, selectedSentenceIndex: Int? = null): kotlinx.coroutines.Job? {
    val activeDoc = uiState.value.activeDocument ?: return null
    val docId = activeDoc.id ?: return null
    val source = resolveVocabularySource(activeDoc.sentences, word, selectedSentenceIndex, selectedContext)
    return viewModelScope.launch(Dispatchers.IO) {
        val currentIndex = source.sentenceIndex
        val textModel = ReaderTextIndex.build(activeDoc.rawText, activeDoc.pageCount)
        val part = currentIndex?.let { textModel.partForSentence(it) }
        val sectionNum = (part?.index ?: 0) + 1
        val contextSentence = source.contextSentence

        val sourceLabel = if (currentIndex != null) "(looked up: Section $sectionNum, sentence ${currentIndex + 1})" else "(looked up: source location unavailable)"
        val updated = repository.saveVocabularyLookup(getApplication(), docId,
            VocabularyEntry(word.trim(), explanation, sourceLabel, currentIndex ?: -1, contextSentence))
        withContext(Dispatchers.Main) {
            _uiState.update { it.copy(generalNotes = updated) }
        }
    }
}

fun ReaderViewModel.refreshVocabularyMeaning(documentId: String, entry: VocabularyEntry) {
    viewModelScope.launch(Dispatchers.IO) {
        val lookupId = UUID.randomUUID().toString()
        var found = false
        val updated = repository.mutateGeneralNotes { notes -> notes.map { note ->
            if (note.title != "__vocab__$documentId") note else {
                val content = note.content.split("\n\n").joinToString("\n\n") { chunk ->
                    val saved = parseVocabularyNoteContent(chunk).singleOrNull()
                    if (saved != entry || found) chunk else {
                        found = true
                        val lines = chunk.lines().filterNot { it.trim().startsWith("lookup:", ignoreCase = true) }.toMutableList()
                        while (lines.size < 3) lines.add("")
                        if (VocabularyLookup.needsDefinition(entry.explanation)) lines[1] = "  ${VocabularyLookup.PENDING}"
                        lines.add("  lookup: $lookupId")
                        lines.joinToString("\n")
                    }
                }
                note.copy(content = content, updatedAt = System.currentTimeMillis())
            }
        } }
        if (found) VocabularyLookupWorker.enqueue(getApplication(), documentId, lookupId)
        _uiState.update { it.copy(generalNotes = updated) }
    }
}

fun ReaderViewModel.removeVocabularyWord(documentId: String, wordToRemove: String) {
    viewModelScope.launch(Dispatchers.IO) {
        val updated = repository.mutateGeneralNotes { notes ->
            val existing = notes.toMutableList()
            val index = existing.indexOfFirst { it.title == "__vocab__$documentId" }
            if (index != -1) {
                val note = existing[index]
                val filtered = parseVocabularyNoteContent(note.content).filterNot { it.word.equals(wordToRemove, ignoreCase = true) }
                val newContent = filtered.joinToString("\n\n") { formatVocabularyEntry(it) }.trim()
                if (newContent.isBlank()) existing.removeAt(index)
                else existing[index] = note.copy(content = newContent, updatedAt = System.currentTimeMillis())
            }
            existing
        }
        withContext(Dispatchers.Main) {
            _uiState.update { it.copy(generalNotes = updated) }
        }
    }
}
