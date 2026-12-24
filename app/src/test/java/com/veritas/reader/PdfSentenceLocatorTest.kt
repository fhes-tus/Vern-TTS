package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PdfSentenceLocatorTest {
    /** Lays [lines] out as printed letters, 10 points wide and 12 tall, one line under the other. */
    private fun page(vararg lines: String): List<PdfPageChar> = lines.flatMapIndexed { row, line ->
        line.mapIndexed { col, c -> PdfPageChar(c.toString(), col * 10f, row * 20f, col * 10f + 10f, row * 20f + 12f) }
    }

    private fun text(chars: List<PdfPageChar>, range: IntRange) = range.joinToString("") { chars[it].text }

    @Test
    fun findsTheWholeSentenceAcrossALineBreakAndAHyphen() {
        val chars = page("He sat down. The question was barely out of my", "mouth when he started to tell me about snow-", "boarding and the time we missed.")
        val sentence = "The question was barely out of my mouth when he started to tell me about snowboarding and the time we missed."
        val range = PdfSentenceLocator.find(chars, sentence)
        assertNotNull(range)
        assertEquals("The", text(chars, range!!).take(3))
        assertEquals("missed", text(chars, range).takeLast(6))
        assertEquals(3, PdfSentenceLocator.lineBoxes(chars, range).size)
    }

    @Test
    fun curlyQuotesLigaturesAndSpacingDoNotMatter() {
        val chars = page("\u201CHow willing they are to change their mind about what they \uFB01nd,\u201D he said.")
        assertNotNull(PdfSentenceLocator.find(chars, "\"How willing they are to change their  mind about what they find,\" he said."))
    }

    @Test
    fun aSentenceNotOnThePageIsNotFound() {
        val chars = page("Champions don't create the standards of excellence.")
        assertNull(PdfSentenceLocator.find(chars, "The standards of excellence create champions, and the best teachers expect more."))
    }

    @Test
    fun aSentenceRunningOntoTheNextPageIsFoundOnBoth() {
        val sentence = "The most valuable people were not the ones with the best initial ideas but the ones who changed their minds."
        val first = page("Something else came first. The most valuable people were not", "the ones with the best initial")
        val second = page("ideas but the ones who changed their minds. Then more text follows here.")
        val (start, end) = requireNotNull(PdfSentenceLocator.findAcross(first, second, sentence))
        assertNotNull(end)
        assertEquals("initial", text(first, start).takeLast(7))
        assertEquals("minds", text(second, end!!).takeLast(5))
    }

    @Test
    fun pageNumbersAndAShortEndDoNotHideASentenceOverTwoPages() {
        val sentence = "The most valuable people were not the ones with the best initial ideas."
        val first = page("Something else. The most valuable people were not", "the ones with the best initial", "12")
        val second = page("Valuable People", "ideas. Then more text follows here.")
        val (start, end) = requireNotNull(PdfSentenceLocator.findAcross(first, second, sentence))
        assertEquals("initial", text(first, start).takeLast(7))
        assertEquals("ideas", text(second, end!!))
        assertNull(PdfSentenceLocator.findAcross(first, second, "Nothing on these two pages says anything of the kind."))
    }

    @Test
    fun theNextOfTwoEqualSentencesIsFound() {
        val chars = page("Thank you. Heat moves up. Thank you.")
        assertEquals(0, PdfSentenceLocator.find(chars, "Thank you.")!!.first)
        assertEquals(26, PdfSentenceLocator.find(chars, "Thank you.", after = 12)!!.first)
        assertEquals(0, PdfSentenceLocator.find(chars, "Thank you.", after = 30)!!.first)
    }
}
