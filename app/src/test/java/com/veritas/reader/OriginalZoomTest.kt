package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Test

class OriginalZoomTest {
    /** A list that stands at [at] of [end], and takes what it can. */
    private class Pages(var at: Float, val end: Float) {
        fun scrollBy(by: Float): Float { val from = at; at = (at + by).coerceIn(0f, end); return at - from }
    }

    @Test
    fun aLargerListScrollsOnUnderTheFinger() {
        val pages = Pages(500f, 5000f)
        assertEquals(0f, OriginalZoom.moveList(0f, -300f, 2f, 800f, pages::scrollBy), .01f)
        assertEquals("a finger moves half as much of a page twice the size", 650f, pages.at, .01f)
    }

    @Test
    fun atTheLastPageThePictureMovesOnToItsEnd() {
        val pages = Pages(4950f, 5000f)
        assertEquals(-200f, OriginalZoom.moveList(0f, -300f, 2f, 800f, pages::scrollBy), .01f)
        assertEquals(5000f, pages.at, .01f)
        assertEquals("not past its end", -800f, OriginalZoom.moveList(-700f, -300f, 2f, 800f, pages::scrollBy), .01f)
        // Back again: first the picture, then the list.
        assertEquals(0f, OriginalZoom.moveList(-200f, 300f, 2f, 800f, pages::scrollBy), .01f)
        assertEquals(4950f, pages.at, .01f)
    }

    @Test
    fun afterAPinchTheListStandsWhereThePictureWas() {
        val pages = Pages(1000f, 5000f)
        assertEquals(0f, OriginalZoom.moveList(0f, 240f, 3f, 800f, pages::scrollBy), .01f)
        assertEquals(920f, pages.at, .01f)
    }

    @Test
    fun aPagePulledPastItsSideTurns() {
        assertEquals(1, OriginalZoom.turn(-70f, 64f, false))
        assertEquals(-1, OriginalZoom.turn(70f, 64f, false))
        assertEquals(0, OriginalZoom.turn(50f, 64f, false))
        assertEquals(-1, OriginalZoom.turn(-70f, 64f, true))
    }

    @Test
    fun aPageMovesOnlyAsFarAsItReachesOut() {
        assertEquals(500f, OriginalZoom.reach(1000f, 1000f, 2f), .01f)
        assertEquals("a slide twice the size is still lower than the screen", 0f, OriginalZoom.reach(600f, 2000f, 2f), .01f)
    }
}
