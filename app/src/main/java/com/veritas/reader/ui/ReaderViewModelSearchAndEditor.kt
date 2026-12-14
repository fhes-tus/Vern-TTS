package com.veritas.reader.ui

import com.veritas.reader.VeritasScreen
import android.app.Application
import android.content.Intent
import androidx.lifecycle.viewModelScope
import com.veritas.reader.PlaybackStateStore
import com.veritas.reader.ReaderDocument
import com.veritas.reader.ReaderTextIndex
import com.veritas.reader.ReaderTextModelCache
import com.veritas.reader.R
import com.veritas.reader.VeritasTextEditTarget
import com.veritas.reader.buildReaderDocument
import com.veritas.reader.loadAnnotationCount
import com.veritas.reader.loadAnnotations
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

fun ReaderViewModel.updateSearchQuery(query: String) {
    val doc = uiState.value.activeDocument
    val cleanQuery = query.take(120)
    val matches = buildSearchMatches(doc, cleanQuery)
    val currentIndex = currentReaderIndex
    val cursor = if (matches.isEmpty()) {
        0
    } else {
        matches.indexOfFirst { it >= currentIndex }.takeIf { it >= 0 } ?: 0
    }
    _uiState.update {
        it.copy(
            searchQuery = cleanQuery,
            searchMatches = matches,
            searchCursor = cursor
        )
    }
}

fun ReaderViewModel.moveToNextSearchMatch() {
    moveToSearchMatch(offset = 1)
}

fun ReaderViewModel.moveToPreviousSearchMatch() {
    moveToSearchMatch(offset = -1)
}

internal fun ReaderViewModel.moveToSearchMatch(offset: Int) {
    val state = uiState.value
    val doc = state.activeDocument ?: return
    val matches = state.searchMatches.ifEmpty { buildSearchMatches(doc, state.searchQuery) }
    if (matches.isEmpty()) {
        _uiState.update { it.copy(searchMatches = emptyList(), searchCursor = 0) }
        return
    }
    val currentIndex = currentReaderIndex
    val currentMatchCursor = matches.indexOf(currentIndex)
    val nextCursor = when {
        currentMatchCursor >= 0 -> Math.floorMod(currentMatchCursor + offset, matches.size)
        offset > 0 -> matches.indexOfFirst { it > currentIndex }.takeIf { it >= 0 } ?: 0
        else -> matches.indexOfLast { it < currentIndex }.takeIf { it >= 0 } ?: matches.lastIndex
    }
    _uiState.update {
        it.copy(
            searchMatches = matches,
            searchCursor = nextCursor
        )
    }
    moveTo(matches[nextCursor], autoPlay = false)
}

internal fun ReaderViewModel.buildSearchMatches(document: ReaderDocument?, query: String): List<Int> {
    val needle = query.trim()
    if (document == null || needle.isBlank()) return emptyList()
    return document.chunks.mapIndexedNotNull { index, chunk ->
        index.takeIf { chunk.contains(needle, ignoreCase = true) }
    }
}

/** Opens the page being read. One page at a time keeps typing quick in a long book. */
fun ReaderViewModel.openCurrentPageTextEditor() {
    val doc = uiState.value.activeDocument ?: return
    val documentId = doc.id ?: return
    val model = ReaderTextModelCache.get(doc.id, doc.rawText, doc.pageCount)
    val page = (model.sentences.getOrNull(currentReaderIndex) ?: model.sentences.firstOrNull())?.pageNumber ?: return
    _uiState.update {
        it.withVisibility(VeritasScreen.TEXT_EDITOR, true).copy(
            editorText = ReaderTextIndex.editorText(model.sentences.filter { it.pageNumber == page }),
            editorDocumentId = documentId,
            editorSaving = false,
            editorSaveError = null,
            editorTarget = VeritasTextEditTarget.Page(pageNumber = page, label = "page $page")
        )
    }
}

fun ReaderViewModel.openSelectionTextEditor(indexes: List<Int>) {
    val doc = uiState.value.activeDocument ?: return
    val documentId = doc.id ?: return
    val sorted = indexes
        .filter { it in doc.chunks.indices }
        .distinct()
        .sorted()
    if (sorted.isEmpty()) return
    val start = sorted.first()
    val endExclusive = sorted.last() + 1
    val label = if (endExclusive - start == 1) {
        "sentence ${start + 1}"
    } else {
        "sentences ${start + 1}-$endExclusive"
    }
    _uiState.update {
        it.withVisibility(VeritasScreen.TEXT_EDITOR, true).copy(
            // Shown with the gaps the book has, so saving a few sentences never splits their paragraph.
            editorText = ReaderTextIndex.editorText(ReaderTextModelCache.get(doc.id, doc.rawText, doc.pageCount)
                .sentences.subList(start, endExclusive)),
            editorDocumentId = documentId,
            editorSaving = false,
            editorSaveError = null,
            editorTarget = VeritasTextEditTarget.SentenceRange(
                startSentenceIndex = start,
                endSentenceIndexExclusive = endExclusive,
                label = label
            )
        )
    }
}

/** [pages] holds every page changed while the editor was open; a sentence edit uses [text]. */
fun ReaderViewModel.saveTextEditorChanges(pages: Map<Int, String> = emptyMap(), text: String? = null) {
    viewModelScope.launch {
        val state = uiState.value
        val doc = state.activeDocument ?: return@launch
        val docId = doc.id ?: return@launch
        val owner = state.editorTarget ?: return@launch
        if (!state.ownsTextEdit(doc, owner) || state.editorSaving) return@launch
        val replacement = (text ?: state.editorText).trim()
        if (doc.partial) {
            _uiState.update { it.copy(editorSaveError = say(R.string.editor_wait_for_import)) }
            return@launch
        }
        val previousIndex = currentReaderIndex
        _uiState.update { it.copy(editorSaving = true, editorSaveError = null) }
        try {
            if (PlaybackStateStore.activeDocumentId == docId) stopServicePlayback()
            withContext(Dispatchers.IO) persist@{
                val updatedText = when (owner) {
                    is VeritasTextEditTarget.Page -> ReaderTextIndex.replacePages(doc.rawText, doc.pageCount, pages)
                    is VeritasTextEditTarget.SentenceRange -> ReaderTextIndex.replaceSentenceRange(
                        doc.rawText, doc.pageCount, owner.startSentenceIndex, owner.endSentenceIndexExclusive, replacement
                    )
                }.trim()
                val updated = repository.saveEditedDocumentText(docId, doc.rawText, updatedText)
                if (updated == null) {
                    withContext(Dispatchers.Main) {
                        _uiState.update {
                            if (it.ownsTextEdit(doc, owner)) it.copy(editorSaving = false,
                                editorSaveError = say(R.string.editor_book_changed))
                            else if (it.editorTarget === owner) it.copy(editorSaving = false) else it
                        }
                    }
                    return@persist
                }
                val updatedDocument = buildReaderDocument(updated, updatedText)
                val annotations = repository.loadAnnotations(docId)
                val documents = repository.loadDocuments()
                val annotationCount = repository.loadAnnotationCount()
                val outline = repository.loadDocumentOutline(updated, updatedDocument.chunks)
                // Stay on the sentence being read, wherever the edit moved it.
                val startIndex = when (owner) {
                    is VeritasTextEditTarget.Page -> com.veritas.reader.EditedSentences(doc.chunks, updatedDocument.chunks).position(previousIndex)
                    is VeritasTextEditTarget.SentenceRange -> owner.startSentenceIndex
                }.coerceIn(0, (updatedDocument.chunks.size - 1).coerceAtLeast(0))
                withContext(Dispatchers.Main) publish@{
                    if (!uiState.value.ownsTextEdit(doc, owner)) {
                        _uiState.update { if (it.editorTarget === owner) it.copy(editorSaving = false) else it }
                        refreshAll()
                        return@publish
                    }
                    _uiState.update {
                        it.withVisibility(VeritasScreen.TEXT_EDITOR, false).copy(
                            documents = documents,
                            activeDocument = updatedDocument,
                            annotations = annotations,
                            annotationCount = annotationCount,
                            documentOutline = outline,
                            editorText = "",
                            editorTarget = null,
                            editorDocumentId = null,
                            editorSaving = false,
                            editorSaveError = null,
                            searchMatches = buildSearchMatches(updatedDocument, it.searchQuery),
                            searchCursor = 0,
                            importMessage = say(R.string.editor_saved)
                        )
                    }
                    syncPlaybackStateForDocument(updatedDocument, startIndex)
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            android.util.Log.w("TextEditor", "Could not finish saving the extracted-text edit.", error)
            _uiState.update {
                if (it.ownsTextEdit(doc, owner)) it.copy(editorSaving = false,
                    editorSaveError = say(R.string.editor_not_saved))
                else if (it.editorTarget === owner) it.copy(editorSaving = false) else it
            }
        }
    }
}

private fun ReaderViewModel.say(message: Int): String = getApplication<Application>().getString(message)

internal fun ReaderUiState.ownsTextEdit(document: ReaderDocument, target: VeritasTextEditTarget): Boolean =
    showTextEditor && !isOpeningDocument && editorDocumentId == document.id && activeDocument === document && editorTarget === target

fun ReaderViewModel.dismissTextEditor() {
    _uiState.update { it.withVisibility(VeritasScreen.TEXT_EDITOR, false).copy(
        editorText = "",
        editorTarget = null,
        editorDocumentId = null,
        editorSaving = false,
        editorSaveError = null
    ) }
}

fun ReaderViewModel.openTtsDataInstaller() {
    val intent = Intent(android.speech.tts.TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA)
    intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK
    runCatching { getApplication<Application>().startActivity(intent) }
}
