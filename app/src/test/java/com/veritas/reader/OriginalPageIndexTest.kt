package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OriginalPageIndexTest {
    private fun words(text: String) = text.split(' ').map { PdfPageChar(it, 0f, 0f, 1f, 1f) }
    private val said = listOf("The first page opens the letter.", "It names the people it is written to.", "Thank you all.", "The second part gives three reasons for the change that everybody asked for.",
        "Each of them has its own table.", "Thank you all.", "The last part says goodbye.")
    private val stored = listOf(1, 2, 2, 3, 4, 5, 5)
    private val sentences = said.mapIndexed { index, text -> ReaderSentence(index, text, stored[index]) }
    private val index = OriginalPageIndex(sentences).apply {
        set(0, words("The Letter ${said[0]} ${said[1]} ${said[2]} The second part gives three reasons for 1"))
        set(1, words("The Letter the change that everybody asked for. ${said[4]} ${said[5]} 2"))
        set(2, emptyList())
        set(3, words("The Letter ${said[6]} 4"))
    }

    @Test
    fun everySentenceIsOnThePageThatPrintsIt() {
        assertEquals(listOf(0, 0, 0, 0, 1, 1, 3), said.indices.map { index.pageOf(it, if (it < 4) 0 else 1) })
    }

    @Test
    fun theNearerOfTwoEqualSentencesWins() {
        assertEquals(0, index.pageOf(2, 0))
        assertEquals(1, index.pageOf(2, 1))
    }

    @Test
    fun aSentenceOnNoPageHasNoPageButItsNeighboursDo() {
        val more = OriginalPageIndex(sentences + ReaderSentence(7, "Notes that only the speaker sees.", 5)).apply { set(3, words(said[6])) }
        assertNull(more.pageOf(7, 0))
        assertEquals(3, more.pageAround(7, 0))
        assertNull(more.pageOf(99, 0))
        assertNull(more.pageOf(0, 0))
    }

    @Test
    fun aPageGivesItsFirstSentence() {
        assertEquals(0, index.firstSentenceOn(0))
        assertEquals(4, index.firstSentenceOn(1))
        assertEquals("a page with only a picture", 5, index.firstSentenceOn(2))
        assertEquals(6, index.firstSentenceOn(3))
        assertNull(index.firstSentenceOn(9))
        assertEquals(listOf(1, 4, 5), listOf(0, 1, 3).map { index.storedPageFor(it) })
    }

    @Test
    fun wordsFromTheMiddleOfASentenceNameIt() {
        assertEquals(1, index.sentenceSaying("written to. Thank you all. The second part", 0))
        assertEquals("the nearer one", 5, index.sentenceSaying("Thank you all.", 6))
        assertEquals("the page goes on with something else", 3, index.sentenceSaying("everybody asked for. 2 The Letter again", 0))
        assertNull(index.sentenceSaying("Not a word of this is there", 0))
    }

    @Test
    fun aLongDocumentIsSearchedQuickly() {
        val many = List(6_000) { ReaderSentence(it, "Sentence number $it speaks about topic ${it * 7919 % 10_007} and then ends.", it / 58 + 1) }
        val long = OriginalPageIndex(many).apply { many.chunked(58).forEachIndexed { page, part -> set(page, words(part.joinToString(" ") { it.text })) } }
        assertEquals(103, long.pageOf(5_999, 0))
        val start = System.nanoTime()
        repeat(60) { assertEquals(it * 100 / 58, long.pageOf(it * 100, 0)) }
        val each = (System.nanoTime() - start) / 60 / 1e6
        assertTrue("$each ms", each < 5)
        assertEquals(58 * 50, long.firstSentenceOn(50))
    }
}
