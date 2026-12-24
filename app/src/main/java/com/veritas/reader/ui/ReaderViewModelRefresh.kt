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
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun ReaderViewModel.refreshText(document: SavedDocument) {
    WaitingText(getApplication(), document.id).discard()
    TextRefreshWorker.enqueue(getApplication(), document.id)
}

/** The new text that waits for an answer, or null. */
internal suspend fun ReaderViewModel.waitingRefresh(document: SavedDocument): TextRefreshPreview? = withContext(Dispatchers.IO) {
    runCatching {
        WaitingText(getApplication(), document.id).read()?.let { (text, pages) -> repository.previewRefresh(repository.findDocument(document.id) ?: document, text, pages) }
    }.getOrNull()
}

internal fun ReaderViewModel.keepOldText(document: SavedDocument) = WaitingText(getApplication(), document.id).discard()

internal fun ReaderViewModel.useRefreshedText(preview: TextRefreshPreview) {
    val id = preview.documentId
    if (PlaybackStateStore.activeDocumentId == id) stopAndForgetPlayback()
    viewModelScope.launch {
        val saved = try {
            withContext(Dispatchers.IO) { repository.saveRefreshedText(preview) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            android.util.Log.w("TextRefresh", "Could not save the new text.", error)
            null
        }
        WaitingText(getApplication(), id).discard()
        val say = { message: Int -> getApplication<Application>().getString(message) }
        if (saved == null) { _uiState.update { it.copy(importMessage = say(R.string.refresh_text_failed)) }; return@launch }
        if (uiState.value.activeDocument?.id == id) {
            val fresh = withContext(Dispatchers.IO) { buildReaderDocument(saved, preview.newText) }
            val annotations = withContext(Dispatchers.IO) { repository.loadAnnotations(id) }
            val count = withContext(Dispatchers.IO) { repository.loadAnnotationCount() }
            val outline = withContext(Dispatchers.IO) { repository.loadDocumentOutline(saved, fresh.chunks) }
            if (uiState.value.activeDocument?.id == id) {
                _uiState.update { it.copy(activeDocument = fresh, annotations = annotations, annotationCount = count, documentOutline = outline,
                    searchMatches = buildSearchMatches(fresh, it.searchQuery), searchCursor = 0) }
                syncPlaybackStateForDocument(fresh, saved.currentIndex)
            }
        }
        refreshAll()
        _uiState.update { it.copy(importMessage = say(R.string.refresh_text_done), detailsTarget = it.detailsTarget?.let { open -> if (open.id == id) saved else open }) }
    }
}
