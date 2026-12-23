package com.veritas.reader

import com.veritas.reader.ui.screens.leftPage
import com.veritas.reader.ui.screens.pagerPages
import com.veritas.reader.ui.screens.pairAfterTurn
import org.junit.Assert.assertEquals
import org.junit.Test

class TwoPagesTest {
    @Test fun `an odd book gets an empty last page and one page mode is untouched`() {
        assertEquals(listOf(2, 2, 4), listOf(1, 2, 3).map { pagerPages(it, true) })
        assertEquals(listOf(1, 1, 3), listOf(0, 1, 3).map { pagerPages(it, false) })
        assertEquals(listOf(0, 0, 2, 2), listOf(0, 1, 2, 3).map { leftPage(it, true) })
        assertEquals(3, leftPage(3, false))
    }

    @Test fun `a turn always ends on a whole pair inside the book`() {
        assertEquals(4, pairAfterTurn(2.3f, 900f, 400f, 10))
        assertEquals(2, pairAfterTurn(3.7f, -900f, 400f, 10))
        assertEquals(2, pairAfterTurn(2.9f, 0f, 400f, 10))
        assertEquals(4, pairAfterTurn(3.1f, 0f, 400f, 10))
        assertEquals(8, pairAfterTurn(8.2f, 900f, 400f, 10))
        assertEquals(0, pairAfterTurn(0f, -900f, 400f, 10))
    }
}
