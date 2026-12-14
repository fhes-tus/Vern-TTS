package com.veritas.reader

/** What a reply pasted back from another AI turned out to be. */
internal sealed interface StudyReply {
    data class Cards(val cards: List<Flashcard>) : StudyReply
    data class Quiz(val questions: List<QuizQuestion>) : StudyReply
    data class Note(val text: String) : StudyReply

    /** The clipboard still holds the prompt Vern sent, not the answer. */
    data object OwnPrompt : StudyReply

    /** Nothing there, or too long to handle. */
    data object Unusable : StudyReply
}

internal const val STUDY_REPLY_LIMIT = 30_000

/**
 * Sorts a pasted reply. [requested] is the task Vern last sent out, if any: a summary or
 * study guide stays a note even when it contains questions and answers of its own.
 */
internal fun readStudyReply(text: String?, requested: AiPromptType? = null): StudyReply {
    val reply = text?.trim().orEmpty()
    if (reply.startsWith(AI_PROMPT_OPENING)) return StudyReply.OwnPrompt
    if (reply.isEmpty() || reply.length > STUDY_REPLY_LIMIT) return StudyReply.Unusable
    val mayHoldCards = requested == null || requested == AiPromptType.FLASHCARDS || requested == AiPromptType.QUIZ
    if (mayHoldCards) {
        AiResultParser.parseQuiz(reply).takeIf { it.isNotEmpty() }?.let { return StudyReply.Quiz(it) }
        AiResultParser.parseFlashcards(reply).takeIf { it.isNotEmpty() }?.let { return StudyReply.Cards(it) }
    }
    return StudyReply.Note(reply)
}
