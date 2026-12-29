package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PagePictureSelectionTest {
    private fun word(text: String, x: Float, y: Float) = PdfPageChar(text, x, y, x + text.length * 10, y + 20)
    private val words = listOf(word("Heat", 0f, 0f), word("moves", 50f, 0f), word("up", 0f, 30f), word("Cold", 300f, 0f), word("sinks", 300f, 30f))

    @Test
    fun aPointTakesTheNearestWord() {
        assertEquals(0, PagePictureSelection.wordAt(words, 20f, 10f))
        assertEquals(0, PagePictureSelection.wordAt(words, 43f, 10f))
        assertEquals(1, PagePictureSelection.wordAt(words, 47f, 10f))
        assertNull(PagePictureSelection.wordAt(words, 900f, 500f))
    }

    @Test
    fun theHandlesMayPassEachOther() {
        assertEquals(WordSpan(1, 4), PagePictureSelection.move(WordSpan(1, 2), startHandle = false, to = 4))
        assertEquals(WordSpan(0, 1), PagePictureSelection.move(WordSpan(1, 2), startHandle = false, to = 0))
        assertEquals(WordSpan(2, 4), PagePictureSelection.move(WordSpan(1, 2), startHandle = true, to = 4))
    }

    @Test
    fun theTextKeepsLinesAndColumns() {
        assertEquals("Heat moves\nup", PagePictureSelection.text(words, WordSpan(0, 2)))
        assertEquals("Cold\nsinks", PagePictureSelection.text(words, WordSpan(3, 4)))
        assertEquals("one word in two styles", "Heating", PagePictureSelection.text(listOf(word("Heat", 0f, 0f), word("ing", 40f, 0f)), WordSpan(0, 1)))
    }
}

class SeenWordsTest {
    @Test
    fun wordsShareTheLineByTheirLetters() {
        val found = seenWords(listOf(SeenLine("Heat moves up", SlideBox(.1f, .5f, .4f, .6f), 1f)), 1000f, 500f)
        assertEquals(listOf("Heat", "moves", "up"), found.map { it.text })
        assertEquals(100f, found[0].left, .1f)
        assertEquals(100f + 300f * 4 / 13, found[0].right, .1f)
        assertEquals(400f, found[2].right, .1f)
        assertEquals(250f, found[1].top, .1f); assertEquals(300f, found[1].bottom, .1f)
    }
}
