package com.veritas.reader

import com.veritas.reader.tts.PageContinuation

/**
 * The rest of a sentence that runs over a page edge, spoken by the phone's own voice in the same utterance as
 * its first piece. The second piece keeps its own sentence [index], so saved places and highlights do not move.
 */
internal class SpeechRunOn(first: String, val index: Int, val source: String, val spoken: SpokenText) {
    /** What the voice is given: both pieces as one sentence. */
    val text: String = PageContinuation.join(first, spoken.text)
    private val boundary = PageContinuation.boundary(first, spoken.text)
    /** Taken from a position in [text], this leaves the position in the second piece's own spoken text. */
    val shift: Int = boundary - (spoken.text.length - spoken.text.trimStart().length)

    fun reachedBy(position: Int): Boolean = position >= boundary
}
