package com.veritas.reader

import java.util.Locale

internal fun isLibraryDocumentCompleted(document: SavedDocument): Boolean =
    document.chunkCount > 0 && document.currentIndex >= document.chunkCount - 1

internal fun canReorderLibraryDocuments(document: SavedDocument, target: SavedDocument): Boolean =
    isLibraryDocumentCompleted(document) == isLibraryDocumentCompleted(target)

/** The order the reader made by dragging. */
internal const val CUSTOM_ORDER = "Custom"

/** Every book after a drag: the dragged ones fill the places they held, the others keep theirs. */
internal fun libraryOrderAfterDrag(all: List<String>, dragged: List<String>): List<String> {
    val moved = dragged.toSet()
    val next = dragged.iterator()
    return all.map { if (it in moved) next.next() else it }
}

/** Completion is the first library sort key; each group keeps the chosen order. */
internal fun sortLibraryDocuments(
    documents: List<SavedDocument>,
    sortMode: String,
    queueOrder: List<String>? = null,
    customOrder: List<String> = emptyList()
): List<SavedDocument> {
    val ordered = if (queueOrder != null) {
        val positions = queueOrder.withIndex().associate { (index, id) -> id to index }
        documents.sortedBy { positions[it.id] ?: Int.MAX_VALUE }
    } else when (sortMode) {
        "Title" -> documents.sortedBy { it.title.lowercase(Locale.getDefault()) }
        "Progress" -> documents.sortedByDescending { progressFraction(it) }
        "Type" -> documents.sortedWith(compareBy<SavedDocument> { it.sourceLabel }.thenBy { it.title.lowercase(Locale.getDefault()) })
        "Newest" -> documents.sortedByDescending { it.createdAt }
        CUSTOM_ORDER -> {
            val positions = customOrder.withIndex().associate { (index, id) -> id to index }
            // A book added after the last drag comes first.
            documents.sortedBy { positions[it.id] ?: -1 }
        }
        else -> documents
    }
    return ordered.sortedBy(::isLibraryDocumentCompleted)
}
