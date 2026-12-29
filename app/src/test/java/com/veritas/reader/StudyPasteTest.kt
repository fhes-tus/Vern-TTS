package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StudyPasteTest {
    @Test fun readsTablesFromAnkiQuizletAndSpreadsheets() {
        val anki = StudyPaste.read("#separator:tab\n#html:true\nmitosis\tone cell<br>becomes two\nmeiosis\t\"four cells\nwith half\"")
        assertEquals(listOf(Flashcard("mitosis", "one cell\nbecomes two"), Flashcard("meiosis", "four cells\nwith half")), anki.cards)
        val csv = StudyPaste.read("Term,Definition,Page\n\"cue, the\",what starts a habit,12\ncraving,the wish")
        assertEquals(listOf(Flashcard("cue, the", "what starts a habit", 12), Flashcard("craving", "the wish")), csv.cards)
        assertTrue(StudyPaste.read("Hello, world\nBye, moon").cards.isEmpty())
        assertEquals(2, StudyPaste.read("one,1\ntwo,2", table = true).cards.size)
    }

    @Test fun answersKeepTheirLinesAndPage() {
        val cards = StudyPaste.read("Here you go!\n\nQ: Four laws?\nA: Make it obvious.\n- Make it easy.\nPage: 41\n\nQ: Next?\nA: Yes\n\nHope this helps!").cards
        assertEquals(listOf(Flashcard("Four laws?", "Make it obvious.\n- Make it easy.", 41), Flashcard("Next?", "Yes")), cards)
    }

    @Test fun readsMoreChoicesTrueOrFalseAndAnAnswerListAtTheEnd() {
        val five = StudyPaste.read("1. Pick one\nA) a1\nB) b1\nC) c1\nD) d1\nE) e1\nAnswer: E").questions.single()
        assertEquals("e1", five.answer); assertEquals(5, five.options.size)
        val list = StudyPaste.read("1. First thing\nA) x\nB) y\n\n2. Second thing\nA) p\nB) q\n\nAnswers:\n1. B\n2. A").questions
        assertEquals(listOf("y", "p"), list.map { it.answer })
        val facts = StudyPaste.read("Q: The sky is blue\nAnswer: True\n\nQ: Fish fly\nAnswer: False.").questions
        assertEquals(listOf("True", "False"), facts.map { it.answer })
        val deck = StudyPaste.read("Q: The sky is blue\nAnswer: True\n\nQ: Who wrote it?\nAnswer: Clear")
        assertFalse(deck.isQuiz); assertEquals(2, deck.cards.size)
    }

    @Test fun saysWhatItCouldNotReadAndLeavesRepeatsOut() {
        val read = StudyPaste.read("Sure, here are your cards:\n\nQ: One?\nA: 1\n\nQ: Two?\n\nQ: One?\nA: 1")
        assertEquals(listOf(Flashcard("One?", "1")), read.cards)
        assertEquals(1, read.repeated)
        assertEquals(listOf(UnreadLine(6, "Q: Two?")), read.unread)
        assertTrue(StudyPaste.read(StudyPaste.request(quiz = true)).ownRequest)
    }
}
