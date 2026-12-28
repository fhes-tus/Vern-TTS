package com.veritas.reader

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test

class StudyLiveReviewTest {
    @Test
    fun aSittingKeepsItsPlaceAndGoesOverOnlyWhatWasNotRemembered() {
        val left = CardSession(listOf("a", "b", "c")).rate("a", "good").rate("b", "again")
        assertEquals(left, CardSession.open(listOf("b", "c"), left.toJson()))
        assertEquals(0, CardSession.open(listOf("b", "new"), left.toJson()).index)
        val done = left.rate("c", "easy")
        assertTrue(done.finished)
        assertEquals(listOf("b"), done.toGoOver)
        val second = done.again()
        assertEquals("b", second.current)
        assertTrue("b" in second.scheduled)
        assertTrue(second.rate("b", "good").toGoOver.isEmpty())
        assertEquals(0, CardSession.open(listOf("a", "b", "c"), done.toJson()).index)
        assertEquals("c", left.without("b").copy(index = 1).current)
    }

    @Test
    fun aQuizGoesOnWhereItStoppedAndCountsMissedQuestions() {
        val questions = List(3) { QuizQuestion("Q$it", "a", listOf("a", "b")) }
        val left = QuizRun(listOf(0, 1, 2), 2, mapOf(0 to "a", 1 to "b"), setOf(1), emptySet())
        assertEquals(left, QuizRun.open(3, left.toJson()))
        assertEquals(QuizRun(listOf(0, 1)), QuizRun.open(2, left.toJson()))
        assertEquals(1, left.right(questions))
        assertEquals(listOf(1, 2), left.missed(questions))
    }

    @Test
    fun openAiStyleReadsMultilineDataAndIgnoresRoleAndUsage() {
        val body = """
            : status
            data: {"choices":[{"delta":{"role":"assistant"},"finish_reason":null}]}

            data: {"choices":[{"delta":
            data: {"content":"Hello"}}]}

            data: {"choices":[{"delta":{"content":" world"},"finish_reason":"stop"}]}

            data: {"choices":[],"usage":{"total_tokens":5}}
        """.trimIndent()
        for (provider in listOf(AiProvider.OPENAI, AiProvider.GROQ, AiProvider.OPENROUTER)) {
            assertEquals(listOf("Hello", " world"), text(provider, body))
        }
    }

    @Test
    fun geminiReadsVisiblePartsAndAnthropicReadsTextDeltas() {
        val gemini = """
            data: {"candidates":[{"content":{"parts":[{"thought":true,"text":"reasoning"},{"text":"First "},{"text":"second"}]}}]}

            data: {"candidates":[{"finishReason":"STOP"}]}
        """.trimIndent()
        val anthropic = """
            event: content_block_delta
            data: {"type":"content_block_delta","delta":{"type":"text_delta","text":"Claude"}}

            event: message_stop
            data: {"type":"message_stop"}
        """.trimIndent()
        assertEquals(listOf("First ", "second"), text(AiProvider.GEMINI, gemini))
        assertEquals(listOf("Claude"), text(AiProvider.ANTHROPIC, anthropic))
    }

    @Test
    fun answerWithoutTerminalEventFailsEvenAfterText() {
        val body = """data: {"choices":[{"delta":{"content":"unfinished"}}]}"""
        assertEquals(AiProblem.DROPPED, assertThrows(AiException::class.java) { text(AiProvider.OPENAI, body) }.problem)
    }

    @Test
    fun providerErrorsAndLengthStopsCannotBecomeSuccessfulAnswers() {
        val error = """data: {"error":{"message":"private configuration detail"}}"""
        val cutoff = """data: {"choices":[{"delta":{"content":"part"},"finish_reason":"length"}]}"""
        val thrown = assertThrows(IllegalStateException::class.java) { text(AiProvider.OPENROUTER, error) }
        assertFalse(thrown.message.orEmpty().contains("private configuration detail"))
        assertEquals(AiProblem.CUT_SHORT, assertThrows(AiException::class.java) { text(AiProvider.OPENAI, cutoff) }.problem)
        val claude = """data: {"type":"message_delta","delta":{"stop_reason":"max_tokens"}}"""
        assertEquals(AiProblem.CUT_SHORT, assertThrows(AiException::class.java) { text(AiProvider.ANTHROPIC, claude) }.problem)
        val gemini = """data: {"candidates":[{"finishReason":"SAFETY"}]}"""
        assertEquals(AiProblem.REFUSED, assertThrows(AiException::class.java) { text(AiProvider.GEMINI, gemini) }.problem)
    }

    private fun text(provider: AiProvider, body: String) = runBlocking {
        buildList { readStudyStream(body.reader().buffered(), provider) { add(it) } }
    }
}
