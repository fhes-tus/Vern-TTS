package com.veritas.reader

import com.veritas.reader.ui.screens.*
import org.junit.Assert.*
import org.junit.Test

class OutlineRegressionTest {
    @Test fun ordinaryListsAreExcludedButNumberedSectionsWithBodySurvive() {
        listOf("• First Item", "- First Item", "* First Item", "+ First Item", "[x] First Item").forEach { assertFalse(it, looksLikeOutlineHeading(it)) }
        assertTrue(buildSmartOutline(listOf("1. First Item", "2. Second Item", "3. Third Item")).none { it.isHeading })
        assertTrue(buildSmartOutline(listOf("1. First Item\n2. Second Item\n3. Third Item")).none { it.isHeading })
        val sections = buildSmartOutline(listOf("1. Introduction", "Here is the discussion.", "2. Methods", "We explain the methods."))
        assertEquals(listOf(0, 2), sections.filter { it.isHeading }.map { it.index })
        assertTrue(looksLikeOutlineHeading("## First Item"))
        assertTrue(looksLikeOutlineHeading("1.2 Experimental Methods"))
    }
    @Test fun ordinarySentencesAreNotHeadingsOrTruncatedIntoHeadings() {
        listOf("Notes were left on the table.", "Summary of what he told me.", "1. We walked down the street.", "The Wind Was Strong.", "I could see the house.").forEach { assertFalse(it, looksLikeOutlineHeading(it)) }
        val outline = buildSmartOutline(listOf("Notes were left on the table. " + "He then said more. ".repeat(30)))
        assertTrue(outline.all { !it.isHeading && it.title.startsWith("Notes were left on the table.") })
        assertTrue(looksLikeOutlineHeading("CHAPTER I."))
        assertTrue(looksLikeOutlineHeading("## A Short Heading"))
    }
    @Test fun aTitleWordAloneDoesNotMakeAnOrdinaryLineAHeading() {
        listOf("Part of me wanted to stay", "Book now to save 20%", "Chapter by chapter we moved on", "Introduction was given by the dean")
            .forEach { assertFalse(it, looksLikeOutlineHeading(it)) }
        listOf("Part Two: The River", "Book 3", "Introduction", "Chapter 4 The Long Road", "Section 2").forEach { assertTrue(it, looksLikeOutlineHeading(it)) }
    }
    @Test fun repeatedChaptersInCollectionsAreRetained() {
        val outline = buildSmartOutline(listOf("CHAPTER I", "Ordinary prose.", "CHAPTER II", "More prose.", "CHAPTER I", "A different story.", "CHAPTER II"))
        assertEquals(listOf(0, 2, 4, 6), outline.map { it.index })
    }
    @Test fun headingTargetsBeatEarlierMentionsAndSupportUnicode() {
        val chunks = listOf("We discuss Étude α in the next chapter.", "Étude α", "The discussion begins.")
        assertEquals(1, locateOutlineTarget(chunks, "Étude α"))
        assertEquals("étude α", normalizeOutlineNeedle("Étude α"))
    }
    @Test fun chaptersStandUnderTheirPartsWithTheirNames() {
        val outline = buildSmartOutline(listOf("# Preface", "Some words.", "# Part One", "# Chapter I.", "# The House", "All children grow up.", "# Chapter II.", "# The Shadow",
            "She started up.", "# Part Two", "# Chapter III. Come Away", "They flew.", "# Epilogue", "The end came.", "Capital Words Here", "Then they slept."))
        assertEquals(listOf("Preface" to 0, "Part One" to 0, "Chapter I: The House" to 1, "Chapter II: The Shadow" to 1, "Part Two" to 0, "Chapter III. Come Away" to 1, "Epilogue" to 0),
            outline.map { it.title to it.level })
    }
    @Test fun namesInAListAndNumbersInAMarkedBookAreNoHeadings() {
        val names = buildSmartOutline(listOf("CHAPTER I", "The story begins here.", "John Smith", "Mary Jones", "Peter Brown", "They all came.", "CHAPTER II", "It ends."))
        assertEquals(listOf("CHAPTER I", "CHAPTER II"), names.map { it.title })
    }
    @Test fun bookmarksThatOnlyNumberThePagesAreLeftOut() {
        fun useful(vararg titles: String) = OutlineTitles.usefulBookmarks(titles.toList(), 100, { it }, { titles.indexOf(it) })
        assertEquals(listOf("Introduction", "Methods"), useful("Introduction", "_Toc12345", "Methods"))
        assertTrue(useful("Page 1", "Page 2", "Page 3", "book.indd").isEmpty())
        assertEquals("Words that go on for quite a long time before they reach a…", OutlineTitles.openingWords("Words that go on for quite a long time before they reach a full stop."))
    }
    @Test fun lateChaptersAreDetectedAcrossALongDocument() {
        val chunks = MutableList(3000) { "The detective asked another question." }
        chunks[2990] = "CHAPTER XL"
        assertEquals(2990, buildSmartOutline(chunks).single { it.isHeading }.index)
    }
}
