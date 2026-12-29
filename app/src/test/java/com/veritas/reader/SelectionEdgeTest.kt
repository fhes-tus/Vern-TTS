package com.veritas.reader

import com.veritas.reader.ui.screens.SelectionEdge
import org.junit.Assert.assertEquals
import org.junit.Test

/** A page seen from 100 to 1100, with lines 40 high. */
class SelectionEdgeTest {
    @Test fun theMiddleOfTheScreenDoesNotScroll() = assertEquals(0f, SelectionEdge.scrollBy(500f, 540f, 100f, 1100f))
    @Test fun theLastLineAndAHalfScrollsThreeLinesDown() = assertEquals(120f, SelectionEdge.scrollBy(1010f, 1050f, 100f, 1100f))
    @Test fun theFirstLineAndAHalfScrollsThreeLinesUp() = assertEquals(-120f, SelectionEdge.scrollBy(110f, 150f, 100f, 1100f))
    @Test fun aLineAlreadyPastTheEdgeStillScrolls() = assertEquals(120f, SelectionEdge.scrollBy(1200f, 1240f, 100f, 1100f))
    // Sentences 7 and 8 of a book, in a piece of a page that holds both and ends with a line break.
    private val piece = listOf(ReaderPartSentenceRange(7, 0, 10), ReaderPartSentenceRange(8, 11, 20))
    @Test fun aSelectionThatReachesTheEndOfItsPieceCanGoFurther() = assertEquals(8..8, SelectionEdge.furtherFrom(12, 20, 21, piece, 30))
    @Test fun aSelectionThatReachesTheStartOfItsPieceCanGoFurther() = assertEquals(7..7, SelectionEdge.furtherFrom(4, 0, 21, piece, 30))
    @Test fun aSelectionInsideItsPieceNeedsNoHelp() = assertEquals(null, SelectionEdge.furtherFrom(2, 15, 21, piece, 30))
    @Test fun nothingLiesPastTheEndsOfTheBook() {
        assertEquals(null, SelectionEdge.furtherFrom(12, 20, 21, piece, 9))
        assertEquals(null, SelectionEdge.furtherFrom(0, 4, 21, listOf(ReaderPartSentenceRange(0, 0, 10), ReaderPartSentenceRange(1, 11, 20)), 30))
    }
    @Test fun theEndOfAPageComesUpToShowTheNextOne() = assertEquals(440f, SelectionEdge.scrollPast(800f, 840f, 100f, 1000f, onwards = true))
    @Test fun aPageEndAlreadyHighStaysWhereItIs() = assertEquals(0f, SelectionEdge.scrollPast(200f, 240f, 100f, 1000f, onwards = true))
    @Test fun theStartOfAPageComesDownToShowTheOneBefore() = assertEquals(-500f, SelectionEdge.scrollPast(200f, 240f, 100f, 1000f, onwards = false))
    @Test fun aScreenTooShortForThreeLinesDoesNotScroll() = assertEquals(0f, SelectionEdge.scrollBy(110f, 150f, 100f, 200f))
}
