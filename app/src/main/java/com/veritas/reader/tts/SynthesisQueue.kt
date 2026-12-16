package com.veritas.reader.tts

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import java.util.concurrent.ConcurrentHashMap

/**
 * Prefetch queue for TTS sentence synthesis.
 * Keeps 1-2 sentences pre-synthesized in background coroutines ahead of active playback
 * to ensure gapless audio playback across sentence boundaries.
 */
class SynthesisQueue(
    private val ttsEngine: TtsEngine,
    private val lookahead: Int = 2
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val cache = ConcurrentHashMap<Int, Deferred<ShortArray?>>()
    private var sentences: List<SentenceSpan> = emptyList()

    /**
     * Clears all pending prefetch tasks and releases cached audio buffers.
     */
    fun clear() {
        cache.values.forEach { it.cancel() }
        cache.clear()
    }

    /**
     * Shuts down the prefetch coroutine scope.
     */
    fun shutdown() {
        clear()
        scope.cancel()
    }
}
