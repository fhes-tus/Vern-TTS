package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PdfSelectionRangeTest {
    @Test
    fun resolvesShortCrossSentenceSelectionsOnTheSourcePage() {
        val model = model(1 to "You can go.", 1 to "Come back.")
        assertEquals(PdfSelectionRange(PdfSelectionMatch(0, 8), 1),
            PdfSelectionLocator.findExactRange("go. Come", model, 1))
    }

    @Test
    fun repeatedTailDoesNotExtendTheRange() {
        val model = model(1 to "A passage starts here.", 1 to "It ends here.",
            1 to "Another thought.", 1 to "It ends here.")
        assertEquals(PdfSelectionRange(PdfSelectionMatch(0, 0), 1),
            PdfSelectionLocator.findExactRange("A passage starts here. It ends here.", model, 1))
    }

    @Test
    fun rejectsNonContiguousTextAndAmbiguousMatches() {
        val model = model(1 to "A passage starts here.", 1 to "Unselected text.",
            1 to "It ends here.", 1 to "It ends here.")
        assertNull(PdfSelectionLocator.findExactRange("A passage starts here. It ends here.", model, 1))
        assertNull(PdfSelectionLocator.findExactRange("It ends here.", model, 1))
    }

    @Test
    fun authoritativePageDoesNotMatchElsewhereButRangeCanCrossPages() {
        val model = model(1 to "Starting page.", 2 to "The next page.", 3 to "Other text.")
        assertEquals(PdfSelectionRange(PdfSelectionMatch(0, 0), 1),
            PdfSelectionLocator.findExactRange("Starting page. The next page.", model, 1, allowAdjacentPages = false))
        assertNull(PdfSelectionLocator.findExactRange("The next page.", model, 1, allowAdjacentPages = false))
        assertEquals(PdfSelectionRange(PdfSelectionMatch(1, 0), 1),
            PdfSelectionLocator.findExactRange("The next page.", model, 1))
    }

    @Test
    fun usesTheSelectedPageAndMapsFoldedTextToTheOriginalOffset() {
        val model = model(1 to "The final word.", 2 to "The ﬁnal word.")
        assertEquals(PdfSelectionRange(PdfSelectionMatch(1, 4), 1),
            PdfSelectionLocator.findExactRange("final", model, 2, allowAdjacentPages = false))
        assertNull(PdfSelectionLocator.findExactRange("he", model, 2))
    }

    @Test
    fun approximatePageRejectsTheSameSelectionOnANeighbor() {
        val model = model(1 to "Repeated phrase.", 2 to "Repeated phrase.")
        assertNull(PdfSelectionLocator.findExactRange("Repeated phrase.", model, 1))
    }

    @Test
    fun partOfAWordStandsForTheWholeWord() {
        val model = model(1 to "Reading makes a full man.")
        assertEquals(PdfSelectionRange(PdfSelectionMatch(0, 8), 0), PdfSelectionLocator.findExactRange("ak", model, 1))
        assertEquals(PdfSelectionRange(PdfSelectionMatch(0, 0), 0), PdfSelectionLocator.findExactRange("eading ma", model, 1))
        assertEquals(PdfSelectionRange(PdfSelectionMatch(0, 11), 0),
            PdfSelectionLocator.findExactRange("title", model(1 to "A long <u>underlined title</u> here."), 1)?.let { it.copy(start = it.start.copy(charOffset = it.start.charOffset - 10)) })
    }

    @Test
    fun aWordSplitOverTwoLinesIsFound() {
        val model = model(1 to "New information came “today”.")
        assertEquals(PdfSelectionRange(PdfSelectionMatch(0, 4), 0), PdfSelectionLocator.findExactRange("infor-\nmation came", model, 1))
    }

    @Test
    fun whatIsPrintedBesideARepeatTellsWhichOneItIs() {
        val model = model(1 to "First it ends here.", 1 to "Then more is said.", 1 to "Again it ends here.")
        val printed = "First it ends here. Then more is said. Again it ends here."
        // Ten letters to a line, each 10 wide and 20 apart.
        val chars = printed.mapIndexed { i, c -> PdfPageChar(c.toString(), i % 10 * 10f, i / 10 * 20f, i % 10 * 10f + 10, i / 10 * 20f + 12) }
        fun at(index: Int) = PdfSelectionLocator.findExactRange("it ends here", model, 1) {
            PdfSelectionLocator.contextOf(chars, "it ends here", chars[index].left, chars[index].top)
        }
        assertEquals(0, at(printed.indexOf("it ends"))?.start?.chunkIndex)
        assertEquals(2, at(printed.lastIndexOf("it ends"))?.start?.chunkIndex)
        assertNull(PdfSelectionLocator.findExactRange("it ends here", model, 1))
    }

    @Test
    fun readingStartsBesideWordsTheReadingTextLeftOut() {
        val model = model(1 to "Opening words of the page.", 1 to "The second sentence follows the note.")
        val beside = PdfSelectionContext("openingwordsofthepage", "seenote7thesecondsentencefollowsthenote")
        assertEquals(1, PdfSelectionLocator.findNearest("See note 7", model, 1) { beside }?.chunkIndex)
        assertEquals(PdfSelectionMatch(0, 0), PdfSelectionLocator.findNearest("zz9", model, 1) { null })
    }

    private fun model(vararg pages: Pair<Int, String>) = ReaderTextModel(
        sentences = pages.mapIndexed { index, (page, text) -> ReaderSentence(index, text, page) },
        parts = emptyList(),
        pageCount = pages.maxOf { it.first },
        cleanText = pages.joinToString(" ") { it.second }
    )
}
