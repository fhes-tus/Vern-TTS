package com.veritas.reader

/** What a freshly read text would change. [matched] and [unmatched] count the notes, highlights and bookmarks. */
internal data class TextRefreshPreview(val documentId: String, val previousText: String, val newText: String, val pageCount: Int,
    val matched: Int, val unmatched: Int, val mayHoldEdits: Boolean, val tableLayouts: String = "")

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
