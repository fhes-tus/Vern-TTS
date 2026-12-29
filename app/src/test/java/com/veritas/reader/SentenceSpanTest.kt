package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Test

class SentenceSpanTest {
    private val model = ReaderTextIndex.build("[[VERITAS_PAGE:1]]\nOne. Two.\n\n[[VERITAS_IMAGE:0]]\n\n[[VERITAS_PAGE:2]]\n| A | B |\n| --- | --- |\n| 1 | 2 |\n\nThree.")

    @Test fun crossesPicturesTablesAndPages() {
        val all = SentenceSpan.select(model, 0, model.sentences.lastIndex)
        assertEquals("One. Two.\n\nA\tB\n1\t2\n\nThree.", all.text)
        assertEquals(model.sentences.indices.toList(), all.sentenceIndexes)
        assertEquals("One, Two, two rows and Three; not the picture or the divider", 5, SentenceSpan.readable(model, all))
    }

    @Test fun aTapAboveTheStartWorksToo() = assertEquals(SentenceSpan.select(model, 0, 1), SentenceSpan.select(model, 1, 0))

    @Test fun aRowOfTwoSentencesStaysOneRow() {
        val table = ReaderTextIndex.build("| Who | Times |\n| --- | --- |\n| He came. She left. | 2 |")
        assertEquals("Who\tTimes\nHe came. She left.\t2", SentenceSpan.select(table, 0, table.sentences.lastIndex).text)
    }

    @Test fun copiedTextHasNoMarks() {
        val marked = ReaderTextIndex.build("# Results\n\nThe **yield** rose. It <u>stayed</u> up.")
        assertEquals("Results\n\nThe yield rose. It stayed up.", SentenceSpan.select(marked, 0, marked.sentences.lastIndex).text)
    }
}
