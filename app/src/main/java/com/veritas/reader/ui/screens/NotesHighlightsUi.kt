package com.veritas.reader.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.veritas.reader.DocumentRepository
import com.veritas.reader.R
import com.veritas.reader.ReaderAnnotation
import com.veritas.reader.ReaderSentence
import com.veritas.reader.ReaderTextIndex
import com.veritas.reader.SavedDocument
import com.veritas.reader.VernAlertDialog as AlertDialog
import com.veritas.reader.ui.kit.TextButton
import com.veritas.reader.ui.kit.dangerTextColors
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async

/**
 * The commonplace book: every marked passage with the book and page it came from, book by book in
 * reading order, the most recently marked book first. Projects the existing annotations; no duplicate records are created.
 */
@Composable
internal fun NotesHighlights(
    documents: List<SavedDocument>, documentTitles: Map<String, String>, annotations: List<ReaderAnnotation>, query: String,
    onOpenAt: (SavedDocument, Int) -> Unit, onDelete: (Set<String>) -> Unit
) {
    val context = LocalContext.current.applicationContext
    val repository = remember(context) { DocumentRepository(context) }
    val scope = rememberCoroutineScope()
    val sentenceCache = remember(documents, annotations) { mutableMapOf<String, Deferred<Map<Int, ReaderSentence>>>() }
    val selectedIndexes = remember(annotations) { annotations.groupBy { it.documentId }.mapValues { (_, values) -> values.map { it.chunkIndex }.toSet() } }
    val books = remember(documents, documentTitles, annotations, query) {
        val byDocument = annotations.groupBy { it.documentId }
        val deleted = (byDocument.keys - documents.map { it.id }.toSet()).map { missingBook(it, documentTitles[it]) }
        (documents + deleted).map { doc ->
            doc to groupNotes(doc, byDocument[doc.id].orEmpty())
                .filter { query.isBlank() || doc.title.contains(query.trim(), true) || it.noteText.contains(query.trim(), true) }
        }.filter { (_, passages) -> passages.isNotEmpty() }
            .sortedByDescending { (_, passages) -> passages.maxOf { passage -> passage.annotations.maxOf { it.updatedAt } } }
    }
    var deleteKeys by remember { mutableStateOf<Set<String>?>(null) }
    LazyColumn(Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = PageMargin, end = PageMargin, bottom = LocalHomeBottomPadding.current + 92.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (books.isEmpty()) item {
            if (query.isBlank()) NotesEmptyState(menuString(R.string.notes_highlights_empty_title), menuString(R.string.notes_highlights_empty_detail))
            else NotesEmptyState(menuString(R.string.ui_no_matching_highlights), menuString(R.string.ui_try_searching_for_a_different_keyword))
        }
        books.forEach { (book, passages) ->
            items(passages, key = { "${book.id}:${it.id}" }, contentType = { "passage" }) { group ->
                var sentences by remember(book.id) { mutableStateOf<Map<Int, ReaderSentence>>(emptyMap()) }
                LaunchedEffect(book.id, book.updatedAt, selectedIndexes) {
                    // Share one background read per book; retain only the annotated sentences.
                    sentences = sentenceCache.getOrPut(book.id) {
                        scope.async(Dispatchers.IO) {
                            val all = ReaderTextIndex.build(repository.readText(book), book.pageCount).sentences
                            selectedIndexes[book.id].orEmpty().mapNotNull { index -> all.getOrNull(index)?.let { index to it } }.toMap()
                        }
                    }.await()
                }
                NoteGroupCard(group, { sentences[it]?.text }, { onOpenAt(book, it) }, { deleteKeys = group.annotations.map { it.stableKey }.toSet() }) {
                    val page = sentences[group.startSentence]?.pageNumber
                    PassageSource(book, if (page != null) menuString(R.string.study_with_page, localizedUiValue(page)) else sentenceLabel(group.startSentence, group.endSentence)) {
                        onOpenAt(book, group.startSentence)
                    }
                }
            }
        }
    }
    deleteKeys?.let { keys ->
        AlertDialog(onDismissRequest = { deleteKeys = null }, title = { Text(menuString(R.string.ui_delete_highlight)) },
            text = { Text(menuString(R.string.ui_this_removes_the_selected_annotation_from_the_book_and_study_too)) },
            confirmButton = { TextButton({ onDelete(keys); deleteKeys = null }, colors = dangerTextColors()) { Text(menuString(R.string.ui_delete)) } },
            dismissButton = { TextButton({ deleteKeys = null }) { Text(menuString(R.string.ui_cancel)) } })
    }
}
