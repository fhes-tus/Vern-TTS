package com.veritas.reader

import com.veritas.reader.tts.PiperSpeechChunks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Long sentences are split where a reader would breathe (21 December 2026). */
class SpeechChunksTest {
    private val clause = "When the lamps were lit along the harbour and the boats came slowly home through the rain"
    private val long = "$clause, the children ran down to the water to see who had returned and who was still out at sea; " +
        "their mothers followed with blankets and bread, calling out the names of fathers and brothers one by one."

    @Test fun aLongSentenceBreaksAtAClauseNotMidPhrase() {
        val parts = PiperSpeechChunks.split(long, limit = 160)
        assertTrue(parts.size >= 2)
        parts.dropLast(1).forEach { assertTrue("'$it' should end at a clause", it.trimEnd().last() in ",;:—–") }
        assertEquals(long, parts.joinToString(""))
    }

    @Test fun shortTextStaysWhole() {
        assertEquals(listOf("A short sentence."), PiperSpeechChunks.split("A short sentence.", limit = 160))
    }

    @Test fun withoutPunctuationItFallsBackToASpace() {
        val words = (1..80).joinToString(" ") { "word$it" }
        val parts = PiperSpeechChunks.split(words, limit = 120)
        assertTrue(parts.all { it.length <= 120 })
        assertEquals(words, parts.joinToString(""))
    }
}
