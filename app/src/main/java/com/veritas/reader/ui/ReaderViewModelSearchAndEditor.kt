package com.veritas.reader.ui

import com.veritas.reader.VeritasScreen
import android.app.Application
import android.content.Intent
import androidx.lifecycle.viewModelScope
import com.veritas.reader.PlaybackStateStore
import com.veritas.reader.ReaderDocument
import com.veritas.reader.ReaderTextIndex
import com.veritas.reader.ReaderTextModelCache
import com.veritas.reader.PicturePlaces
import com.veritas.reader.PictureWordsRules
import com.veritas.reader.PictureWordsStore
import com.veritas.reader.R
import com.veritas.reader.SearchHit
import com.veritas.reader.addPictureText
import com.veritas.reader.searchHits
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
    val currentIndex = currentReaderIndex
    val hits = buildSearchHits(doc, cleanQuery)
    _uiState.update { it.copy(searchQuery = cleanQuery).withHits(hits, currentIndex) }
    if (doc?.id == null || cleanQuery.isBlank()) return
    // Pages opened or heard since the last search may have given more words.
    viewModelScope.launch {
        val lines = withContext(Dispatchers.IO) {
            val words = PictureWordsStore(getApplication<Application>()).all(doc.id)
            if (words.values.all { page -> page.none { it.shown } }) emptyMap() else
                PicturePlaces.bySentence(ReaderTextModelCache.get(doc.id, doc.rawText, doc.pageCount), words).mapValues { (_, found) -> found.flatMap { it.lines } }
        }
        if (lines == pictureLines[doc.id].orEmpty()) return@launch
        pictureLines = mapOf(doc.id to lines)
        if (uiState.value.searchQuery != cleanQuery || uiState.value.activeDocument !== doc) return@launch
        val fresh = buildSearchHits(doc, cleanQuery)
        _uiState.update { it.withHits(fresh, currentIndex) }
    }
}

/** The first place at or after sentence [from] is the one shown first. */
internal fun ReaderUiState.withHits(hits: List<SearchHit>, from: Int = 0): ReaderUiState = copy(
    searchMatches = hits.map { it.sentence },
    searchInPictures = hits.indices.filter { hits[it].inPicture }.toSet(),
    searchCursor = hits.indexOfFirst { it.sentence >= from }.coerceAtLeast(0))

fun ReaderViewModel.moveToNextSearchMatch() {
    moveToSearchMatch(offset = 1)
}

fun ReaderViewModel.moveToPreviousSearchMatch() {
    moveToSearchMatch(offset = -1)
}

internal fun ReaderViewModel.moveToSearchMatch(offset: Int) {
    val state = uiState.value
    val doc = state.activeDocument ?: return
    if (state.searchMatches.isEmpty()) _uiState.update { it.withHits(buildSearchHits(doc, state.searchQuery)) }
    val matches = uiState.value.searchMatches.ifEmpty { return }
    val currentIndex = currentReaderIndex
    // A sentence with the word in its text and in its picture is there twice.
    val currentMatchCursor = if (matches.getOrNull(state.searchCursor) == currentIndex) state.searchCursor else matches.indexOf(currentIndex)
    val nextCursor = when {
        currentMatchCursor >= 0 -> Math.floorMod(currentMatchCursor + offset, matches.size)
        offset > 0 -> matches.indexOfFirst { it > currentIndex }.takeIf { it >= 0 } ?: 0
        else -> matches.indexOfLast { it < currentIndex }.takeIf { it >= 0 } ?: matches.lastIndex
    }
    _uiState.update { it.copy(searchCursor = nextCursor) }
    moveTo(matches[nextCursor], autoPlay = false)
}

internal fun ReaderViewModel.buildSearchHits(document: ReaderDocument?, query: String): List<SearchHit> =
    if (document == null) emptyList() else searchHits(document.chunks, query, pictureLines[document.id].orEmpty())

/** What "Undo" needs after the words of a picture were added to page [page]. */
data class PictureTextUndo(val documentId: String, val page: Int, val picture: Int, val before: String, val after: String)

/** Writes the words of a picture into the book, after the sentence the picture belongs to. */
internal fun ReaderViewModel.addWordsOfPicture(page: Int, picture: Int) = changePictureText { doc, id, store ->
    val words = store.page(id, page)?.firstOrNull { it.picture == picture } ?: return@changePictureText null
    val sentence = PicturePlaces.sentences(ReaderTextModelCache.get(id, doc.rawText, doc.pageCount), page, listOf(picture), listOf(words.following))[picture]
        ?: return@changePictureText null
    val text = ReaderTextIndex.addPictureText(doc.rawText, doc.pageCount, sentence, PictureWordsRules.paragraphs(words)).trim()
    PictureTextUndo(id, page, picture, doc.rawText, text) to true
}

internal fun ReaderViewModel.undoPictureText() = changePictureText { _, id, _ ->
    uiState.value.pictureTextUndo?.takeIf { it.documentId == id }?.let { it to false }
}

private fun ReaderViewModel.changePictureText(change: (ReaderDocument, String, PictureWordsStore) -> Pair<PictureTextUndo, Boolean>?) {
    val doc = uiState.value.activeDocument ?: return
    val id = doc.id ?: return
    if (doc.partial) { _uiState.update { it.copy(importMessage = say(R.string.editor_wait_for_import)) }; return }
    if (PlaybackStateStore.activeDocumentId == id) stopServicePlayback()
    val place = currentReaderIndex
    viewModelScope.launch {
        try {
            val store = PictureWordsStore(getApplication<Application>())
            val (undo, adding) = withContext(Dispatchers.IO) { change(doc, id, store) } ?: return@launch
            val text = if (adding) undo.after else undo.before.trim()
            val saved = withContext(Dispatchers.IO) {
                repository.saveEditedDocumentText(id, if (adding) undo.before else undo.after, text)?.also {
                    store.save(id, undo.page, store.page(id, undo.page).orEmpty().map { if (it.picture == undo.picture) it.copy(added = adding) else it })
                }
            }
            if (saved == null) { _uiState.update { it.copy(importMessage = say(R.string.editor_book_changed)) }; return@launch }
            _uiState.update { it.copy(pictureTextUndo = undo.takeIf { adding }) }
            pictureLines = emptyMap()
            showChangedText(saved, text) { fresh -> com.veritas.reader.EditedSentences(doc.chunks, fresh.chunks).position(place) }
            val documents = withContext(Dispatchers.IO) { repository.loadDocuments() }
            _uiState.update { it.copy(documents = documents) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            android.util.Log.w("TextEditor", "Could not change the words of a picture in the book.", error)
            _uiState.update { it.copy(importMessage = say(R.string.editor_not_saved)) }
        }
    }
}

/** Puts the changed text of a book on the screen, if that book is still open. */
internal suspend fun ReaderViewModel.showChangedText(saved: com.veritas.reader.SavedDocument, text: String, place: (ReaderDocument) -> Int) {
    if (uiState.value.activeDocument?.id != saved.id) return
    val fresh = withContext(Dispatchers.IO) { buildReaderDocument(saved, text, repository.readTableLayouts(saved)) }
    val annotations = withContext(Dispatchers.IO) { repository.loadAnnotations(saved.id) }
    val count = withContext(Dispatchers.IO) { repository.loadAnnotationCount() }
    if (uiState.value.activeDocument?.id != saved.id) return
    _uiState.update { it.copy(activeDocument = fresh, annotations = annotations, annotationCount = count, documentOutline = emptyList())
        .withHits(buildSearchHits(fresh, it.searchQuery)) }
    syncPlaybackStateForDocument(fresh, place(fresh))
    loadOutlineInBackground(saved, fresh.chunks) // Reading the contents of a long PDF takes too long to wait for.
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
                val updatedDocument = buildReaderDocument(updated, updatedText, repository.readTableLayouts(updated))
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
                    pictureLines = emptyMap() // Their sentences may have other numbers now.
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
                            importMessage = say(R.string.editor_saved)
                        ).withHits(buildSearchHits(updatedDocument, it.searchQuery))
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
    com.veritas.reader.openTtsDataInstaller(getApplication())
}
