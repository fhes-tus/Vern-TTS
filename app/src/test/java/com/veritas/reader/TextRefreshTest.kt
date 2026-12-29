package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Test

class TextRefreshTest {
    private fun note(at: Int, text: String, type: AnnotationType = AnnotationType.NOTE) = ReaderAnnotation("book", at, type, text, createdAt = at.toLong(), updatedAt = at.toLong())

    @Test fun nothingIsLostWhenTwoNotesMeet() {
        val places = listOf(0, 1, 2, 3, 3, 4).map { PlacedSentence(it, true) }
        assertEquals("first\n\nsecond", moveAnnotations(listOf(note(3, "first"), note(4, "second")), places, newSize = 5).single().note)
    }

    @Test fun everyMarkKeepsAPlaceInsideTheNewText() {
        val places = listOf(PlacedSentence(0, true), PlacedSentence(9, false))
        assertEquals(listOf(0, 4, 4), moveAnnotations(listOf(note(0, "a"), note(1, "b"), note(7, "c", AnnotationType.BOOKMARK)), places, newSize = 5).map { it.chunkIndex })
    }

    @Test fun thePagesOfAPartlyImportedBookAreKnown() {
        assertEquals(50..80, importedPages((50..80).joinToString("\n\n") { "[[VERITAS_PAGE:$it]]\nWords." }))
        assertEquals(null, importedPages("Words without pages."))
    }

    @Test fun aRefreshThatChangesNothingOrFindsNothingIsRefused() {
        assertEquals(RefreshOutcome.SAME, refreshOutcome("Words here.\n", "Words here."))
        assertEquals(RefreshOutcome.EMPTY, refreshOutcome("Words here.", "[[VERITAS_PAGE:1]]\n "))
        assertEquals(RefreshOutcome.NEW, refreshOutcome("Words here.", "Words there."))
    }

    @Test fun theReaderIsAskedOnlyWhenSomethingCouldBeLost() {
        val safe = TextRefreshPreview("book", "x".repeat(100), "y".repeat(90), 1, matched = 3, unmatched = 0, mayHoldEdits = false)
        assertEquals(listOf(false, true, true, true), listOf(safe, safe.copy(unmatched = 1), safe.copy(mayHoldEdits = true), safe.copy(newText = "y".repeat(50))).map(::needsAnswer))
    }

    @Test fun onlyABodyUnderItsOwnNameIsSureToHoldNoEdits() {
        assertEquals(listOf(false, false, true), listOf("id.txt", "fresh-1.txt", "a1b2.txt").map { mayHoldEdits("id", it) })
    }
}
