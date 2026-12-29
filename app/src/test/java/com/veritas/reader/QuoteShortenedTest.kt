package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QuoteShortenedTest {
    private val book = "You do not rise to the level of your goals. You fall to the level of your **systems**."

    @Test fun wordsMayBeLeftOutAndTheGapIsShown() {
        assertEquals(book, QuoteSelection.shortened(book, book))
        assertEquals("You do … rise to the level …", QuoteSelection.shortened(book, "You do rise to the level"))
        assertEquals("… You fall to the level of your **systems**.", QuoteSelection.shortened(book, "You fall to the level of your **systems**."))
        // Shortening twice does not pile up the marks.
        assertEquals("You do … rise …", QuoteSelection.shortened(book, "You do … rise …"))
        val parts = QuoteSelection.text(listOf("One two.", "Not this.", "Well… three.", "Four."), listOf(3, 0, 2))
        assertEquals("One two. … Well… three. Four.", parts)
        assertEquals(parts, QuoteSelection.shortened(parts, parts))
        assertEquals("我…书".replace("…", " … "), QuoteSelection.shortened("我喜欢书", "我书"))
    }

    @Test fun wordsMayNotBeAddedChangedOrMoved() {
        assertNull(QuoteSelection.shortened(book, "You do rise to the level of my goals."))
        assertNull(QuoteSelection.shortened(book, "goals You do"))
        assertNull(QuoteSelection.shortened(book, " … "))
    }
}
