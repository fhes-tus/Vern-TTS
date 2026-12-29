package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtractedTextEditingTest {
    private fun page(number: Int, text: String) = ReaderTextIndex.pageMarker(number) + "\n" + text
    private val book = listOf(
        page(1, "Chapter One\nThe morning was cold. He waited: \nNobody came.\n\nA second paragraph. It ends here."),
        page(2, "Some list follows\n- first thing\n- second thing\nThen prose again.\n\n“Hello,” she said.\n“Goodbye.”"),
        page(3, "Christian: “I am afraid.”\nEvangelist: “Follow that light.”\nPart Two\nThe road went on. It was long.")
    ).joinToString("\n\n")
    private fun sentences(text: String) = ReaderTextIndex.build(text, 3).sentences

    @Test fun openingAndSavingAPageChangesNothing() {
        val before = sentences(book)
        for (number in 1..3) {
            val shown = ReaderTextIndex.editorText(before.filter { it.pageNumber == number })
            val after = sentences(ReaderTextIndex.replacePages(book, 3, mapOf(number to shown)))
            assertEquals(before.map { it.text to it.pageNumber }, after.map { it.text to it.pageNumber })
        }
    }

    /** Saving used to flatten line breaks across the whole book, joining headings to the text below them. */
    @Test fun anEditLeavesEveryOtherSentenceAlone() {
        val before = sentences(book)
        val shown = ReaderTextIndex.editorText(before.filter { it.pageNumber == 2 })
        val after = sentences(ReaderTextIndex.replacePages(book, 3, mapOf(2 to shown.replace("prose again", "plain prose"))))
        assertEquals(before.map { it.text.replace("prose again", "plain prose") }, after.map { it.text })
        assertEquals(before.map { it.pageNumber }, after.map { it.pageNumber })
    }

    @Test fun editingTwoSentencesKeepsThemInOneParagraph() {
        val text = "First here. Second here. Third here.\n\nNext paragraph."
        val model = ReaderTextIndex.build(text, 1)
        val shown = ReaderTextIndex.editorText(model.sentences.subList(0, 2))
        assertEquals("First here. Second here.", shown)
        val saved = ReaderTextIndex.replaceSentenceRange(text, 1, 0, 2, "First here. Second one here.")
        assertTrue(saved.contains("First here. Second one here. Third here.\n\nNext paragraph."))
    }

    @Test fun severalPagesSaveTogetherAndABlankPageGoes() {
        val after = sentences(ReaderTextIndex.replacePages(book, 3, mapOf(1 to "One new line. And another.", 2 to "", 3 to "The end.")))
        assertEquals(listOf("One new line." to 1, "And another." to 1, "The end." to 3), after.map { it.text to it.pageNumber })
    }

    @Test fun aNewParagraphBreakIsKept() {
        val text = page(1, "One sentence. Two sentence. Three sentence.")
        val saved = ReaderTextIndex.replacePages(text, 1, mapOf(1 to "One sentence.\n\nTwo sentence. Three sentence."))
        assertTrue(saved.contains("One sentence.\n\nTwo sentence. Three sentence."))
    }

    private fun note(sentence: Int, text: String, time: Long, group: String? = null, voice: String? = null, seconds: Int = 0) =
        ReaderAnnotation("book", sentence, AnnotationType.NOTE, text, time, time, selectionGroupId = group,
            audioPath = voice, audioDurationSeconds = seconds)

    @Test fun joiningTwoSentencesKeepsBothNotesAndRecordings() {
        val old = listOf("One.", "Two", "goes on.", "Four.")
        val joined = listOf("One.", "Two goes on.", "Four.")
        val other = note(1, "other book", 1).copy(documentId = "other")
        val kept = remapEditedAnnotations(listOf(note(1, "first", 1, voice = "a.m4a", seconds = 3),
            note(2, "second", 2, voice = "b.m4a", seconds = 4), note(3, "last", 3), other), "book", old, joined)
        assertEquals(listOf(1 to "first\n\nsecond", 2 to "last", 1 to "other book"), kept.map { it.chunkIndex to it.note })
        assertEquals("a.m4a||b.m4a", kept[0].audioPath)
        assertEquals(7, kept[0].audioDurationSeconds)
    }

    @Test fun oneNoteOverBothSentencesIsNotRepeated() {
        val kept = remapEditedAnnotations(listOf(note(0, "same", 1, "g"), note(1, "same", 1, "g")), "book",
            listOf("One", "two."), listOf("One two."))
        assertEquals("same", kept.single().note)
        assertEquals("g", kept.single().selectionGroupId)
    }

    /** The notes list shows a group's first sentence, so joined text must not stay inside a longer group. */
    @Test fun aNoteJoinedToALongerGroupStandsOnItsOwn() {
        val kept = remapEditedAnnotations(listOf(note(0, "group", 2, "g"), note(1, "group", 2, "g"), note(2, "mine", 1)), "book",
            listOf("One.", "Two", "goes on."), listOf("One.", "Two goes on."))
        assertEquals(listOf("group" to "g", "group\n\nmine" to null), kept.map { it.note to it.selectionGroupId })
    }

    @Test fun yourPlaceFollowsTheWords() {
        val old = listOf("a", "b", "c", "d", "e", "f")
        EditedSentences(old, listOf("a", "x", "y", "b", "c", "d", "e", "f")).let { assertEquals(listOf(0, 3, 7), listOf(0, 1, 5).map(it::position)) }
        EditedSentences(old, listOf("a", "e", "f")).let { assertEquals(listOf(0, 1, 2), listOf(0, 4, 5).map(it::position)) }
        // Moved inside the edited part.
        EditedSentences(old, listOf("a", "c", "b", "D", "e", "f")).let { assertEquals(2, it.position(1)) }
        EditedSentences(old, listOf("z")).let { moved -> assertTrue(old.indices.all { moved.position(it) == 0 }) }
        assertEquals(0, EditedSentences(old, emptyList()).position(3))
    }

    @Test fun brokenLinesAreJoinedAndRealOnesKept() {
        assertEquals("The quick brown fox jumped over the lazy dog and then it ran away from the yard. It did not come back for a long time after that.",
            ExtractedTextCleanup.clean("The quick brown fox jumped over the lazy dog and\nthen it ran away  from the yard. It did not come\nback for a long time after that ."))
        assertEquals("He gave an example of what he meant.", ExtractedTextCleanup.clean("He gave an exam-\nple of what he meant."))
        val verse = "Two roads diverged\nAnd sorry I could\nTo where it bent"
        assertEquals(verse, ExtractedTextCleanup.clean(verse))
        val list = "Things to bring for the long journey tomorrow\n- a coat\n- a lamp\n1. First"
        assertEquals(list, ExtractedTextCleanup.clean(list))
        assertEquals("One.\n\nTwo.", ExtractedTextCleanup.clean("One.\r\n\r\n\r\n\r\nTwo.  "))
        val table = "| a  | b |\n|----|---|\n| 1  | 2 |"
        assertEquals(table, ExtractedTextCleanup.clean(table))
        assertFalse(ExtractedTextCleanup.clean("soft­hyphen").contains('­'))
    }
}
