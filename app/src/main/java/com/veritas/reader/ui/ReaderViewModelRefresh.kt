package com.veritas.reader.ui

import android.app.Application
import com.veritas.reader.PlaybackStateStore
import com.veritas.reader.R
import com.veritas.reader.SavedDocument
import com.veritas.reader.TextRefreshPreview
import com.veritas.reader.TextRefreshWorker
import com.veritas.reader.WaitingText
import com.veritas.reader.buildReaderDocument
import com.veritas.reader.loadAnnotationCount
import com.veritas.reader.loadAnnotations
import com.veritas.reader.bookWasReadAgain
import com.veritas.reader.booksToReadAgain
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.await
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun ReaderViewModel.refreshText(document: SavedDocument) {
    WaitingText(getApplication(), document.id).discard()
    TextRefreshWorker.enqueue(getApplication(), document.id)
}

/**
 * For a book from before the last improvement of imports: reads it again, unless its new text already waits, and returns true when
 * that is done and a new text waits. False when there is nothing to do for this book now.
 */
internal suspend fun ReaderViewModel.readOldBookAgain(documentId: String): Boolean {
    val app = getApplication<Application>()
    val ready = withContext(Dispatchers.IO) {
        if (documentId !in repository.booksToReadAgain()) return@withContext null
        val document = repository.findDocument(documentId)?.takeUnless { it.partial } ?: return@withContext null
        if (repository.originalFile(document) == null && (repository.originalUri(document) == null || repository.originalIsMissing(document))) return@withContext null
        WaitingText(app, documentId).read() != null
    } ?: return false
    if (isBeingRead(documentId)) return false
    if (!ready) {
        TextRefreshWorker.enqueue(app, documentId).await()
        val work = WorkManager.getInstance(app).getWorkInfosForUniqueWorkFlow(TextRefreshWorker.uniqueName(documentId))
            .first { work -> work.isNotEmpty() && work.all { it.state.isFinished } }
        val same = work.any { it.outputData.getBoolean(TextRefreshWorker.SAME, false) }
        if (same || work.any { it.state != WorkInfo.State.SUCCEEDED }) {
            withContext(Dispatchers.IO) { repository.bookWasReadAgain(documentId, offer = !same) }
            return false
        }
    }
    return true
}

internal fun isBeingRead(documentId: String): Boolean =
    PlaybackStateStore.isPreparingFor(documentId) || PlaybackStateStore.activeDocumentId == documentId && PlaybackStateStore.isPlaying

/** Puts the new text in place at the sentence that is on the screen now, which may not be the saved one. */
internal suspend fun ReaderViewModel.useRefreshedTextHere(preview: TextRefreshPreview) {
    uiState.value.activeDocument?.takeIf { it.id == preview.documentId }?.let { open ->
        val place = currentReaderIndex
        withContext(Dispatchers.IO) { repository.updateProgress(preview.documentId, place, open.chunks.size) }
    }
    useRefreshedText(preview).join()
}

/** The new text that waits for an answer, or null. */
internal suspend fun ReaderViewModel.waitingRefresh(documentId: String): TextRefreshPreview? = withContext(Dispatchers.IO) {
    runCatching {
        WaitingText(getApplication(), documentId).read()?.let { (text, pages, layouts) ->
            repository.findDocument(documentId)?.let { repository.previewRefresh(it, text, pages) }?.copy(tableLayouts = layouts)
        }
    }.getOrNull()
}

internal fun ReaderViewModel.keepOldText(documentId: String) {
    WaitingText(getApplication(), documentId).discard()
    repository.bookWasReadAgain(documentId, offer = true)
}

internal fun ReaderViewModel.useRefreshedText(preview: TextRefreshPreview): kotlinx.coroutines.Job {
    val id = preview.documentId
    if (PlaybackStateStore.activeDocumentId == id) stopAndForgetPlayback()
    return viewModelScope.launch {
        val saved = try {
            withContext(Dispatchers.IO) { repository.saveRefreshedText(preview) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            android.util.Log.w("TextRefresh", "Could not save the new text.", error)
            null
        }
        WaitingText(getApplication(), id).discard()
        withContext(Dispatchers.IO) { repository.bookWasReadAgain(id, offer = saved == null) }
        val say = { message: Int -> getApplication<Application>().getString(message) }
        if (saved == null) { _uiState.update { it.copy(importMessage = say(R.string.refresh_text_failed)) }; return@launch }
        pictureLines = emptyMap()
        showChangedText(saved, preview.newText) { saved.currentIndex }
        refreshAll()
        _uiState.update { it.copy(importMessage = say(R.string.refresh_text_done), detailsTarget = it.detailsTarget?.let { open -> if (open.id == id) saved else open }) }
    }
}
