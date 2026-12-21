package com.veritas.reader

import com.veritas.reader.ui.screens.returnToPlaceTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReturnToPlaceTest {
    @Test
    fun whileListeningAnyOtherPageOffersTheSpokenPage() {
        assertEquals(12, returnToPlaceTarget(playing = true, visiblePage = 13, spokenPage = 12, restingPage = 3))
        assertNull(returnToPlaceTarget(playing = true, visiblePage = 12, spokenPage = 12, restingPage = 3))
    }

    @Test
    fun turningOnePageWhileReadingIsNotStraying() {
        assertNull(returnToPlaceTarget(playing = false, visiblePage = 41, spokenPage = 41, restingPage = 40))
    }

    @Test
    fun aRunOfPagesAwayOffersTheRestingPage() {
        assertEquals(40, returnToPlaceTarget(playing = false, visiblePage = 47, spokenPage = 47, restingPage = 40))
        assertEquals(40, returnToPlaceTarget(playing = false, visiblePage = 2, spokenPage = 2, restingPage = 40))
    }

    @Test
    fun nothingShowsBeforeAPlaceIsKnown() {
        assertNull(returnToPlaceTarget(playing = false, visiblePage = 13, spokenPage = 13, restingPage = null))
    }
}
