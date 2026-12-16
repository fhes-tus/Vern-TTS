package com.veritas.reader

import com.veritas.reader.tts.kittenSentenceGapMs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KittenSentenceGapTest {
    @Test fun sentencesBreatheMoreThanClausesAndWordsNotAtAll() {
        assertEquals(340L, kittenSentenceGapMs("That was all.", 1f))
        assertEquals(340L, kittenSentenceGapMs("“Is he married?”", 1f))
        assertEquals(150L, kittenSentenceGapMs("She moved to the city,", 1f))
        assertEquals(0L, kittenSentenceGapMs("and then", 1f))
        assertTrue(kittenSentenceGapMs("That was all.", 2f) < kittenSentenceGapMs("That was all.", 1f))
    }
}
