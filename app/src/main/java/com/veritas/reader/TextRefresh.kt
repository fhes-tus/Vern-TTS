package com.veritas.reader

/** What a freshly read text would change. [matched] and [unmatched] count the notes, highlights and bookmarks. */
internal data class TextRefreshPreview(val documentId: String, val previousText: String, val newText: String, val pageCount: Int,
    val matched: Int, val unmatched: Int, val mayHoldEdits: Boolean, val tableLayouts: String = "")

/** Raise it when imports get better: every book of the library is then read again once, when it is next opened. */
private const val TEXT_READER = 2
private const val KEY_TEXT_READER = "text_reader_version"
private const val KEY_READ_AGAIN = "books_to_read_again"
private const val KEY_OFFER = "books_to_offer_refresh"

/** The books that were added before the present [TEXT_READER] and were not read again since. */
internal fun DocumentRepository.booksToReadAgain(): Set<String> = synchronized(DocumentRepository.LIBRARY_WRITE_LOCK) {
    if (prefs.getInt(KEY_TEXT_READER, 1) < TEXT_READER)
        prefs.edit().putInt(KEY_TEXT_READER, TEXT_READER).putStringSet(KEY_READ_AGAIN, loadDocuments().map { it.id }.toSet()).apply()
    prefs.getStringSet(KEY_READ_AGAIN, emptySet()).orEmpty()
}

/** [offer]: the book still has its old text, so its details go on offering "Refresh text". */
internal fun DocumentRepository.bookWasReadAgain(documentId: String, offer: Boolean) = synchronized(DocumentRepository.LIBRARY_WRITE_LOCK) {
    val offered = prefs.getStringSet(KEY_OFFER, emptySet()).orEmpty()
    prefs.edit().putStringSet(KEY_READ_AGAIN, booksToReadAgain() - documentId)
        .putStringSet(KEY_OFFER, if (offer) offered + documentId else offered - documentId).apply()
}

/** Books are read again by themselves; the details offer it only where that left the old text, or where the text may hold edits. */
internal fun DocumentRepository.offersRefresh(document: SavedDocument): Boolean =
    mayHoldEdits(document.id, document.fileName) || document.id in prefs.getStringSet(KEY_OFFER, emptySet()).orEmpty()

internal val TextRefreshPreview.muchShorter: Boolean get() = newText.length < previousText.length * .6

/** The reader decides when the new text could cost them something: their own edits, the place of a note, or a good part of the book. */
internal fun needsAnswer(preview: TextRefreshPreview): Boolean =
    preview.mayHoldEdits || preview.unmatched > 0 || preview.muchShorter

internal enum class RefreshOutcome { NEW, SAME, EMPTY }

internal fun refreshOutcome(previousText: String, newText: String): RefreshOutcome = when {
    !ReaderTextIndex.hasText(newText) -> RefreshOutcome.EMPTY
    newText.trim() == previousText.trim() -> RefreshOutcome.SAME
    else -> RefreshOutcome.NEW
}

private const val FRESH = "fresh-"
internal fun freshFileName(): String = "$FRESH${java.util.UUID.randomUUID()}.txt"

/** The text editor saves under another name, and so does a restored backup. */
internal fun mayHoldEdits(documentId: String, fileName: String): Boolean = fileName != "$documentId.txt" && !fileName.startsWith(FRESH)

internal fun moveAnnotations(annotations: List<ReaderAnnotation>, places: List<PlacedSentence>, newSize: Int): List<ReaderAnnotation> =
    mergeOnSameSentence(annotations.map { it.copy(chunkIndex = (places.getOrNull(it.chunkIndex)?.index ?: it.chunkIndex).coerceIn(0, (newSize - 1).coerceAtLeast(0))) })

private val pageMarker = Regex("\\[\\[VERITAS_PAGE:(\\d+)]]")

/** The pages a book was imported from; null when its text names none. */
internal fun importedPages(previousText: String): IntRange? =
    pageMarker.findAll(previousText).mapNotNull { it.groupValues[1].toIntOrNull() }.toList().takeIf { it.isNotEmpty() }?.let { it.min()..it.max() }
