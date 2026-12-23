package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** One utterance for a sentence cut by a page edge, with every word mapped back to its own numbered piece. */
class SpeechRunOnTest {
    private fun runOn(first: String, second: String, spoken: SpokenText = SpokenText.identity(second)) =
        SpeechRunOn(first, 8, second, spoken)

    private fun SpeechRunOn.sourceOf(word: String) = spoken.sourceOffset(text.indexOf(word) - shift)

    @Test fun bothPiecesAreOneSentenceAndTheSecondKeepsItsNumber() {
        val joined = runOn("She walked slowly toward the", "door and opened it.")
        assertEquals("She walked slowly toward the door and opened it.", joined.text)
        assertEquals(8, joined.index)
        assertEquals("door and opened it.", joined.source)
    }

    @Test fun theHighlightMovesAtTheFirstWordOfTheSecondPiece() {
        val joined = runOn("She walked slowly toward the", "door and opened it.")
        assertFalse(joined.reachedBy(joined.text.indexOf("the")))
        assertTrue(joined.reachedBy(joined.text.indexOf("door")))
        assertEquals(0, joined.sourceOf("door"))
        assertEquals("door and opened it.".indexOf("opened"), joined.sourceOf("opened"))
    }

    @Test fun spacesAtThePageEdgeDoNotMoveTheWords() {
        val second = "  door and opened it."
        val joined = runOn("toward the  ", second)
        assertEquals("toward the door and opened it.", joined.text)
        assertEquals(second.indexOf("door"), joined.sourceOf("door"))
        assertEquals(second.indexOf("it."), joined.sourceOf("it."))
    }

    @Test fun aWordBrokenByAHyphenIsSpokenWholeAndTheNextWordCrosses() {
        val joined = runOn("It was a won-", "derful day.")
        assertEquals("It was a wonderful day.", joined.text)
        assertFalse(joined.reachedBy(joined.text.indexOf("wonderful")))
        assertTrue(joined.reachedBy(joined.text.indexOf("day")))
        assertEquals("derful day.".indexOf("day"), joined.sourceOf("day"))
    }

    @Test fun spokenReplacementsInTheSecondPieceStillPointAtThePrintedWords() {
        val second = "met Dr. Hale at noon."
        val joined = runOn("Then she", second, ReadingSymbols.prepare(second))
        assertEquals("Then she met Doctor Hale at noon.", joined.text)
        assertEquals(second.indexOf("Dr."), joined.sourceOf("Doctor"))
        assertEquals(second.indexOf("Hale"), joined.sourceOf("Hale"))
        assertEquals(second.indexOf("noon"), joined.sourceOf("noon"))
    }
}
