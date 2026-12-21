package com.veritas.reader

import com.veritas.reader.tts.PageContinuation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PageContinuationTest {
    @Test fun sentenceCutAtPageEdgeContinues() {
        assertTrue(PageContinuation.continues("She walked slowly toward the", "door and opened it."))
        assertTrue(PageContinuation.continues("He paused,", "Then he spoke."))
        assertTrue(PageContinuation.continues("\"I never thought", "“you would come,” she said."))
    }

    @Test fun finishedSentencesAndHeadingsDoNotJoin() {
        assertFalse(PageContinuation.continues("It was over.", "the next day began."))
        assertFalse(PageContinuation.continues("“Go!”", "and so he went."))
        assertFalse(PageContinuation.continues("CHAPTER ONE", "It was a cold morning."))
        assertFalse(PageContinuation.continues("Ingredients:", "flour and water."))
        assertFalse(PageContinuation.continues("", "door"))
    }

    @Test fun joinMendsAWordBrokenAtThePageEdge() {
        assertEquals("a wonderful day.", PageContinuation.join("a won-", "derful day."))
        assertEquals("toward the door.", PageContinuation.join("toward the ", " door."))
        assertEquals("well- Known", PageContinuation.join("well-", "Known"))
    }

    @Test fun firstShareFollowsTheCharacters() {
        assertEquals(0.5, PageContinuation.firstShare("abcd", "efg."), 0.15)
    }

    @Test fun cutLandsInTheQuietGapNearTheEdge() {
        val rate = 1000
        // Loud speech, a 40 ms quiet gap at 520..560, loud again.
        val samples = ShortArray(1000) { i -> (if (i in 520 until 560) 0 else if (i % 2 == 0) 20000 else -20000).toShort() }
        val at = PageContinuation.cutPoint(samples, rate, 0.5)
        assertTrue("cut at $at", at in 520..560)
        val (head, tail) = PageContinuation.cut(samples, rate, at)
        assertEquals(samples.size, head.size + tail.size)
    }

    @Test fun cutSurvivesTinyBuffers() {
        assertEquals(1, PageContinuation.cutPoint(shortArrayOf(0, 1000), 22050, 0.5))
        val (head, tail) = PageContinuation.cut(shortArrayOf(1000, 1000), 22050, 0)
        assertEquals(0, head.size); assertEquals(2, tail.size)
    }
}
