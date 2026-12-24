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
    @Test fun aScreenTooShortForThreeLinesDoesNotScroll() = assertEquals(0f, SelectionEdge.scrollBy(110f, 150f, 100f, 200f))
}
