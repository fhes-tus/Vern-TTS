package com.veritas.reader

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri

/** A widget must have a valid, durable document even after its process was reclaimed. */
internal data class WidgetReadingState(
    val document: SavedDocument?,
    val index: Int = 0,
    val isPlaying: Boolean = false,
    val isPreparing: Boolean = false,
    val reduceMotion: Boolean = false,
    val isFinished: Boolean = false
) {
    val progress: Float get() = document?.let {
        when {
            isFinished -> 1f
            it.chunkCount > 0 -> (index.toFloat() / it.chunkCount).coerceIn(0f, 1f)
            else -> 0f
        }
    } ?: 0f
}

internal fun DocumentRepository.widgetReadingState(): WidgetReadingState {
    val liveId = PlaybackStateStore.activeDocumentId
    val resume = loadPersistedResumePoint()
    val live = liveId?.let(::findDocument)
    val persisted = resume?.documentId?.let(::findDocument)
    val document = live ?: persisted ?: loadDocuments().maxByOrNull { it.updatedAt }
    val index = when {
        document == null -> 0
        document.id == live?.id -> PlaybackStateStore.currentIndex
        document.id == persisted?.id -> resume?.chunkIndex ?: document.currentIndex
        else -> document.currentIndex
    }.coerceIn(0, document?.chunkCount?.coerceAtLeast(1)?.minus(1) ?: 0)
    val finished = document != null && loadTrackerCompletions().any { it.documentId == document.id }
    return WidgetReadingState(document, index, live != null && PlaybackStateStore.isPlaying,
        document != null && PlaybackStateStore.isPreparingFor(document.id), loadReaderSettings().reduceMotion, finished)
}

internal fun widgetActivityIntent(context: Context, action: String? = null, documentId: String? = null, noteId: String? = null): Intent =
    Intent(context, MainActivity::class.java).apply {
        // Extras don't distinguish PendingIntents. Give each destination/item an identity.
        data = Uri.Builder().scheme("vern-widget").authority("open")
            .appendPath(action ?: "home").appendPath(documentId ?: noteId ?: "root").build()
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        action?.let { putExtra(MainActivity.EXTRA_WIDGET_ACTION, it) }
        documentId?.let { putExtra(MainActivity.EXTRA_DOCUMENT_ID, it) }
        noteId?.let { putExtra(MainActivity.EXTRA_NOTE_ID, it) }
    }

/** Scaled once per cover: a new picture on every refresh would be sent to the launcher again each time. */
private var lastCover: Pair<Bitmap, Bitmap>? = null

internal fun widgetCover(context: Context, document: SavedDocument?): Bitmap? {
    if (document == null) return null
    return runCatching {
        val source = BookCoverLoader.forDocument(context, document)
        lastCover?.takeIf { it.first === source }?.let { return it.second }
        val scale = minOf(1f, 384f / maxOf(source.width, source.height))
        val small = if (scale == 1f) source else Bitmap.createScaledBitmap(source,
            (source.width * scale).toInt().coerceAtLeast(1), (source.height * scale).toInt().coerceAtLeast(1), true)
        small.also { lastCover = source to it }
    }.getOrNull()
}
