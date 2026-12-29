package com.veritas.reader

import com.veritas.reader.ui.noteFor
import com.veritas.reader.ui.wholeGroups
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmallFixesLogicTest {
    private fun note(index: Int, group: String?, text: String) =
        ReaderAnnotation("book", index, AnnotationType.NOTE, text, createdAt = 1, updatedAt = 1, selectionGroupId = group)

    @Test fun aNoteOverSeveralSentencesOpensWholeFromAnyOfThem() {
        val notes = listOf(note(3, "a", "Think"), note(4, "a", "Think"), note(5, "a", "Think"), note(9, null, "Other"))
        assertEquals(listOf(3, 4, 5), notes.wholeGroups(listOf(4), AnnotationType.NOTE))
        assertEquals(listOf(4), notes.wholeGroups(listOf(4), AnnotationType.BOOKMARK))
        assertEquals(listOf(3, 4, 5) to "Think", notes.noteFor(listOf(5)).let { it.indexes to it.text })
        assertEquals(listOf(9) to "Other", notes.noteFor(listOf(9)).let { it.indexes to it.text })
    }

    @Test fun onlyAChangeOrTheWaitLetsTheSameStateThrough() {
        val turn = ShowOnChange(everyMs = 1000)
        assertTrue(turn.due("playing", 0))
        assertFalse(turn.due("playing", 900))
        assertTrue(turn.due("paused", 901))
        assertFalse(turn.due("paused", 1900))
        assertTrue(turn.due("paused", 1901))
    }
}
