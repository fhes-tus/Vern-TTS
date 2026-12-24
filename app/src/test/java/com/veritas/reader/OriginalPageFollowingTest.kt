package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OriginalPageFollowingTest {
    private val sentences = List(40) { ReaderSentence(it, "Sentence number ${(it + 11) * 101} stands on its own page part.", it / 5 + 1) }
    private fun words(page: Int) = sentences.filter { it.index / 2 == page }.flatMap { it.text.split(' ') }.map { PdfPageChar(it, 0f, 0f, 1f, 1f) }
    private val index = OriginalPageIndex(sentences).apply { repeat(12) { set(it, words(it)) } }
    private val following = OriginalFollowing(index)

    @Test
    fun thePageTurnsOnceWithTheVoice() {
        assertNull(following.onSentence(1, 0))
        assertEquals(1, following.onSentence(2, 0))
        assertNull(following.onSentence(3, 1))
    }

    @Test
    fun aPageTurnedByHandStaysUntilTheVoiceReachesANewOne() {
        following.onSentence(2, 1)
        assertNull(following.onTurnedByHand(9, playing = true))
        assertNull(following.onSentence(3, 9))
        assertEquals(2, following.onSentence(4, 9))
    }

    @Test
    fun aPlaceThatIsNotLaidOutYetIsWaitedFor() {
        assertNull(following.onSentence(36, 0))
        index.set(18, words(18))
        assertEquals(18, following.onSentence(36, 0))
    }

    @Test
    fun withoutTheVoiceTheReadingPlaceComesAlong() {
        assertEquals(18, following.onTurnedByHand(9, playing = false))
        assertNull(following.onSentence(18, 9))
        index.set(10, emptyList())
        assertEquals("a page with only a picture stays", 19, following.onTurnedByHand(10, playing = false))
        assertNull(following.onSentence(19, 10))
    }
}
