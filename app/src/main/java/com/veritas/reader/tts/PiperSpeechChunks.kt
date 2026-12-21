package com.veritas.reader.tts

import java.text.BreakIterator
import java.util.Locale

/**
 * Bound unusually long native calls without dropping text or cutting a grapheme. A cut falls where a reader would
 * breathe: after a comma, semicolon, colon or dash when one is in reach, else at a space (21 December 2026; it was
 * always the nearest space, sometimes mid-phrase). Used by Vern Lite (Piper) and Kitten.
 */
internal object PiperSpeechChunks {
    const val LIMIT = 320
    /** Kitten Nano's input is shorter than Piper's: long sentences lost their last words. */
    const val KITTEN_LIMIT = 220
    private val clauseEnds = setOf(',', ';', ':', '—', '–')
    fun split(text: String, limit: Int = LIMIT): List<String> {
        val LIMIT = limit
        if(text.length <= LIMIT) return listOf(text)
        val boundaries = BreakIterator.getCharacterInstance(Locale.ROOT).apply { setText(text) }
        val parts = mutableListOf<String>()
        var start = 0
        while(start < text.length) {
            var end = minOf(start+LIMIT,text.length)
            if(end < text.length) {
                val clause = (end-1 downTo start+LIMIT/3).firstOrNull { text[it] in clauseEnds && (it + 1 >= text.length || text[it + 1].isWhitespace()) }
                val space = (end-1 downTo start+LIMIT/2).firstOrNull { text[it].isWhitespace() }
                if(clause != null) end = minOf(clause + 2, text.length) // the space after it stays with the clause
                else if(space != null) end = space+1
                if(!boundaries.isBoundary(end)) end = boundaries.preceding(end)
                require(end > start) { "A text character exceeds the Piper input budget" }
            }
            parts += text.substring(start,end)
            start = end
        }
        // A stretch of blanks to fill in has no sound of its own.
        return parts.filter(NeuralSpeechText::isSpeakable).ifEmpty { parts }
    }
}
