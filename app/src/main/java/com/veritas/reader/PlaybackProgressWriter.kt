package com.veritas.reader

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Saves the reading place for playback. Every spoken sentence moves the place, so the write
 * runs off the main thread. One thread keeps the saves in order, and the scope belongs to the
 * process, not the service, so the last save still lands after the service stops.
 */
internal object PlaybackProgressWriter {
    @OptIn(ExperimentalCoroutinesApi::class)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    fun save(repository: DocumentRepository, document: SavedDocument, index: Int) {
        scope.launch { runCatching { repository.saveProgress(document.id, index, document) } }
    }
}
