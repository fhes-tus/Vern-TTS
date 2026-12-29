package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OriginalPageFollowingTest {
    private val following = OriginalFollowing()

    @Test
    fun thePageTurnsWithTheVoice() {
        assertNull(following.turnTo(0, shown = 0))
        assertEquals(1, following.turnTo(1, shown = 0))
        assertNull(following.turnTo(1, shown = 1))
    }

    @Test
    fun aPageTurnedByHandStaysWhereverTheVoiceIs() {
        following.turnTo(1, shown = 1)
        following.turned()
        assertNull("the sentence of the old page is still the last one known", following.turnTo(1, shown = 2))
        assertNull("the voice reads on", following.turnTo(2, shown = 9))
        assertNull(following.turnTo(3, shown = 9))
    }

    @Test
    fun aLateAnswerForAnEarlierSwipeChangesNothing() {
        following.turned()
        assertNull(following.turnTo(5, shown = 6))
        assertNull(following.turnTo(6, shown = 6))
        assertEquals(7, following.turnTo(7, shown = 6))
    }

    @Test
    fun thePageFollowsAgainWhenReaderAndVoiceMeet() {
        following.turned()
        following.turnTo(8, shown = 9)
        following.turnTo(9, shown = 9)
        assertEquals(10, following.turnTo(10, shown = 9))
    }

    @Test
    fun askingForTheReadingPlaceBringsItBack() {
        following.turned()
        following.release()
        assertEquals(2, following.turnTo(2, shown = 9))
    }
}
