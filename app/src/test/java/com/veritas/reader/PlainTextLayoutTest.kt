package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlainTextLayoutTest {
    private fun lines(count: Int, length: (Int) -> Int) = (0 until count).map { "word ".repeat(30).take(length(it) - 1) + "x" }

    @Test fun linesOfOneWidthAreWrapped() {
        val book = lines(10) { 68 + it % 5 }.joinToString("\n")
        assertTrue(PlainTextLayout.isWrapped(book))
        assertEquals("one paragraph", 1, DocumentExtractor.normalizePlainTextParagraphs(book).lines().size)
    }

    @Test fun poemsListsAndCodeKeepTheirLines() {
        val poem = lines(16) { 24 + it * 7 % 20 }.joinToString("\n")
        val shopping = "bread\nmilk\ntwo tins of tomatoes\nrice\noil\nsalt\nsoap\nmatches\nonions"
        val code = "fun main() {\n    val total = 1\n    if (total > 0) {\n        println(total)\n    }\n}\n// the end of it all\nmain()\nmain()"
        for (text in listOf(poem, shopping, code)) {
            assertFalse(text, PlainTextLayout.isWrapped(text))
            assertEquals(text, DocumentExtractor.normalizePlainTextParagraphs(text))
        }
    }

    @Test fun aLineForEachParagraphStaysAParagraph() {
        val text = listOf(300, 40, 260).joinToString("\n") { lines(1) { _ -> it }.single() }
        assertEquals(text.replace("\n", "\n\n"), DocumentExtractor.normalizePlainTextParagraphs(text))
    }

    @Test fun aVerseInsideAWrappedBookKeepsItsLines() {
        val body = lines(10) { 70 }.joinToString("\n"); val verse = "Rings shall vanish\nfrom our noses\nand the harness\nfrom our back"
        assertTrue(DocumentExtractor.normalizePlainTextParagraphs("$body\n\n$verse").endsWith("\n\n$verse"))
    }

    @Test fun cellsMayHoldCommasQuotesAndLines() = assertEquals(
        listOf(listOf("name", "note"), listOf("Kofi", "Accra, Ghana"), listOf("Ama", "said \"hi\"\nand left")),
        PlainTextLayout.table("name,note\nKofi,\"Accra, Ghana\"\nAma,\"said \"\"hi\"\"\nand left\"")?.rows)

    @Test fun theSeparatorIsTheOneThatGivesEvenRows() {
        assertEquals(listOf(listOf("a", "b"), listOf("1,5", "2")), PlainTextLayout.table("a;b\n1,5;2")?.rows)
        assertEquals(listOf(listOf("a", "b, c"), listOf("1", "2")), PlainTextLayout.table("a\tb, c\r\n1\t2\r\n")?.rows)
        assertNull("one column", PlainTextLayout.table("bread\nmilk\nrice"))
    }

    @Test fun aLongTableStartsEveryPageWithItsHeading() {
        val pages = PlainTextLayout.pages(DocBlock.Table(List(91) { listOf("row $it", "x") }))
        assertEquals(listOf(41, 41, 11), pages.map { (it.blocks.single() as DocBlock.Table).rows.size })
        assertEquals(listOf(1, 2, 3), pages.map { it.number })
        assertTrue(pages.all { (it.blocks.single() as DocBlock.Table).rows.first().first() == "row 0" })
    }

    @Test fun codeKeepsItsSpaces() = assertEquals("`        println(1)`", "`        println(1)`".normalizeExtractedText())
}
