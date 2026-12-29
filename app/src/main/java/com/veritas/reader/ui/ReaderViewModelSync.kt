package com.veritas.reader.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.viewModelScope
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.veritas.reader.DocumentImportWorker
import com.veritas.reader.PlaybackStateStore
import com.veritas.reader.SavedDocument
import com.veritas.reader.SyncCenter
import com.veritas.reader.loadAllAnnotations
import com.veritas.reader.loadAllDocumentNotes
import com.veritas.reader.loadAnnotations
import com.veritas.reader.loadGeneralNotesSnapshot
import com.veritas.reader.loadNoteNotebooks
import com.veritas.reader.loadReaderTrackerSnapshot
import com.veritas.reader.loadReadingListCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** After a sync the screens show the library as it is now, and a book whose place moved is opened there. */
internal fun ReaderViewModel.followSync() = viewModelScope.launch(Dispatchers.IO) {
    SyncCenter.joined.collect { moved ->
        val documents = repository.loadDocuments()
        val tracker = repository.loadReaderTrackerSnapshot()
        val notes = repository.loadGeneralNotesSnapshot()
        val notebooks = repository.loadNoteNotebooks()
        val lists = repository.loadReadingListCatalog()
        val marks = repository.loadAllAnnotations()
        val bookNotes = repository.loadAllDocumentNotes()
        withContext(Dispatchers.Main) {
            _uiState.update {
                it.copy(documents = documents, readerTrackerSnapshot = tracker, generalNotes = notes.active, trashedGeneralNotes = notes.trashed, noteNotebooks = notebooks,
                    readingListCatalog = lists, allAnnotations = marks, documentNotes = bookNotes, annotationCount = marks.size + bookNotes.size,
                    annotations = it.activeDocument?.id?.let { id -> marks.filter { mark -> mark.documentId == id } }.orEmpty())
            }
            val open = uiState.value.activeDocument?.id
            if (!PlaybackStateStore.isPlaying) {
                if (PlaybackStateStore.activeDocumentId in moved) stopAndForgetPlayback("")
                documents.firstOrNull { it.id == open && it.id in moved }?.let { openSavedDocument(it, it.currentIndex) }
            }
        }
    }
}

/** Brings a book of the PC over and opens it at the place that was reached there. */
internal fun ReaderViewModel.openPcBook(book: SavedDocument) = viewModelScope.launch {
    val app = getApplication<Application>()
    SyncCenter.forgetProblem()
    val file = SyncCenter.bring(app, book) ?: return@launch
    val request = OneTimeWorkRequestBuilder<DocumentImportWorker>()
        .setInputData(workDataOf("uri" to Uri.fromFile(file).toString(), "title" to book.title)).build()
    val work = WorkManager.getInstance(app)
    work.enqueue(request)
    val end = work.getWorkInfoByIdFlow(request.id).first { it == null || it.state.isFinished }
    val id = end?.takeIf { it.state == WorkInfo.State.SUCCEEDED }?.outputData?.getString("documentId")
    SyncCenter.arrived(app, book, id)
    withContext(Dispatchers.IO) { file.delete() }
    refreshAll()
    val saved = withContext(Dispatchers.IO) { id?.let(repository::findDocument) }
    // Something else may have been opened while this one was read in.
    if (saved != null && uiState.value.activeDocument == null) openSavedDocument(saved, saved.currentIndex)
}
