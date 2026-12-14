package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StudyReplyTest {
    private val quiz = """
        Q: What is the capital of France?
        A) Paris
        B) Rome
        C) Madrid
        D) Berlin
        Answer: A
        Explanation: Paris is the capital.
    """.trimIndent()
    private val cards = "Q: What is stoicism?\nA: A school of philosophy.\n\nQ: Who was Seneca?\nA: A Roman Stoic."

    @Test fun recognisesQuizzesAndCards() {
        assertEquals(1, (readStudyReply(quiz) as StudyReply.Quiz).questions.size)
        assertEquals(2, (readStudyReply(cards) as StudyReply.Cards).cards.size)
        assertEquals(2, (readStudyReply(cards, AiPromptType.FLASHCARDS) as StudyReply.Cards).cards.size)
    }

    @Test fun keepsRequestedTextAnswersAsNotesEvenWithQuestionsInside() {
        assertEquals(StudyReply.Note(cards), readStudyReply(cards, AiPromptType.STUDY_NOTES))
        assertEquals(StudyReply.Note("The main point is calm."), readStudyReply("The main point is calm.\n"))
    }

    @Test fun neverImportsThePromptVernJustCopied() {
        AiPromptType.entries.forEach { type ->
            val prompt = AiPromptLauncher.buildPrompt("A Guide to the Good Life", listOf("Text."), 0, type)
            assertEquals("$type", StudyReply.OwnPrompt, readStudyReply("$prompt\n\nText.", type))
        }
    }

    @Test fun longBooksAreSampledFromStartToEnd() {
        val book = (0 until 4_000).joinToString(" ") { "Sentence number $it ends here." }
        val excerpts = studyExcerpts(book)
        assertTrue("${excerpts.length}", excerpts.length <= AI_STUDY_EXCERPT_LIMIT)
        assertTrue("Sample should use the space it has: ${excerpts.length}", excerpts.length > AI_STUDY_EXCERPT_LIMIT * 9 / 10)
        val used = Regex("number (\\d+) ends").findAll(excerpts).map { it.groupValues[1].toInt() }.toList()
        assertEquals(used.sorted(), used)
        assertEquals(0, used.first())
        assertEquals(3_999, used.last())
        (0 until 4).forEach { quarter -> assertTrue("quarter $quarter", used.any { it / 1_000 == quarter }) }
        assertTrue(excerpts.split("[...]").drop(1).all { it.trim().startsWith("Sentence number") })
        assertEquals("Short text.", studyExcerpts("Short text."))
        assertTrue(studyExcerpts("x".repeat(60_000)).length <= AI_STUDY_EXCERPT_LIMIT)
    }

    @Test fun rejectsEmptyAndOversizedReplies() {
        assertEquals(StudyReply.Unusable, readStudyReply(null))
        assertEquals(StudyReply.Unusable, readStudyReply("   "))
        assertEquals(StudyReply.Unusable, readStudyReply("a".repeat(STUDY_REPLY_LIMIT + 1)))
        assertTrue(readStudyReply("a".repeat(STUDY_REPLY_LIMIT)) is StudyReply.Note)
    }
}
