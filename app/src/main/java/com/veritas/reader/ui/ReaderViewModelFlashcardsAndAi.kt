package com.veritas.reader.ui

import android.app.Application
import androidx.lifecycle.viewModelScope
import com.veritas.reader.AiPromptType
import com.veritas.reader.Flashcard
import com.veritas.reader.FlashcardProgress
import com.veritas.reader.GeminiStudyService
import com.veritas.reader.AiException
import com.veritas.reader.AiProblem
import com.veritas.reader.AiStudyProfile
import com.veritas.reader.R
import com.veritas.reader.aiProblemMessage
import com.veritas.reader.GeneralNote
import com.veritas.reader.mutateGeneralNotes
import com.veritas.reader.QuizSet
import com.veritas.reader.QuizTry
import com.veritas.reader.ReaderDocument
import com.veritas.reader.ReaderTextIndex
import com.veritas.reader.SavedDocument
import com.veritas.reader.SpacedRepetitionScheduler
import com.veritas.reader.TextChunker
import com.veritas.reader.deleteFlashcardSet
import com.veritas.reader.deleteQuiz
import com.veritas.reader.loadAllFlashcards
import com.veritas.reader.loadAllQuizzes
import com.veritas.reader.renameFlashcardSet
import com.veritas.reader.saveQuiz
import com.veritas.reader.mutateStudyFlashcards
import com.veritas.reader.mutateStudyQuizzes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.withLock
import java.util.UUID

fun ReaderViewModel.importFlashcards(documentId: String, setName: String, cards: List<Flashcard>, setId: String? = null) {
    if (cards.isEmpty()) return
    launchStudyMutation { persistFlashcards(documentId, setName, cards, setId) }
}

private suspend fun ReaderViewModel.persistFlashcards(documentId: String, setName: String, cards: List<Flashcard>, intoSet: String?) {
    val cleanCards = cards.map { Flashcard(it.front.trim(), it.back.trim(), it.page) }
        .filter { it.front.isNotBlank() && it.back.isNotBlank() }
    if (cleanCards.isEmpty()) return
    val setId = intoSet ?: UUID.randomUUID().toString()
    val cleanName = setName.trim().ifBlank { "Untitled set" }
    val allCards = repository.mutateStudyFlashcards { current ->
        val existing = current.toMutableList()
        val known = current.filter { it.setId == setId }.map { it.front.lowercase() to it.back.lowercase() }.toSet()
        cleanCards.filter { (it.front.lowercase() to it.back.lowercase()) !in known }.forEach { card ->
            existing.add(
                FlashcardProgress(
                    id = UUID.randomUUID().toString(),
                    documentId = documentId,
                    front = card.front,
                    back = card.back,
                    setId = setId,
                    setName = cleanName,
                    page = card.page ?: 0
                )
            )
        }
        existing
    }
    withContext(Dispatchers.Main) {
        _uiState.update { it.copy(flashcards = allCards) }
    }
}


/** Records the recall rating for a card using SM-2 Lite spaced repetition scheduling. */
fun ReaderViewModel.rateFlashcardRecall(cardId: String, recall: String, onComplete: (Boolean) -> Unit = {}) {
    viewModelScope.launch {
        try {
            var found = false
            runStudyMutation {
                val updated = repository.mutateStudyFlashcards { cards -> cards.map {
                    if (it.id != cardId) it else {
                        found = true
                        SpacedRepetitionScheduler.rateCard(it, recall)
                    }
                } }
                withContext(Dispatchers.Main) { _uiState.update { it.copy(flashcards = updated) } }
            }
            onComplete(found)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            android.util.Log.e("Study", "Could not record flashcard recall", failure)
            onComplete(false)
        }
    }
}

/** Takes a rating back: the card gets the dates it had before. */
fun ReaderViewModel.restoreFlashcard(card: FlashcardProgress) {
    launchStudyMutation {
        val updated = repository.mutateStudyFlashcards { cards -> cards.map { if (it.id == card.id) card else it } }
        withContext(Dispatchers.Main) { _uiState.update { it.copy(flashcards = updated) } }
    }
}

/** Opens a book at a page a card or a question was taken from. */
internal fun ReaderViewModel.openBookPage(documentId: String, page: Int) {
    val book = _uiState.value.documents.firstOrNull { it.id == documentId } ?: return
    viewModelScope.launch {
        val sentence = withContext(Dispatchers.IO) {
            runCatching { ReaderTextIndex.build(repository.readText(book), book.pageCount).sentences.firstOrNull { it.pageNumber >= page }?.index }.getOrNull()
        }
        openSavedDocument(book, sentence)
    }
}

fun ReaderViewModel.saveQuiz(quiz: QuizSet) {
    launchStudyMutation { persistQuiz(quiz) }
}

private suspend fun ReaderViewModel.persistQuiz(quiz: QuizSet) {
    val updated = repository.saveQuiz(quiz)
    withContext(Dispatchers.Main) {
        _uiState.update { it.copy(quizzes = updated) }
    }
}


fun ReaderViewModel.deleteQuiz(quizId: String) {
    launchStudyMutation {
        val remaining = repository.deleteQuiz(quizId)
        withContext(Dispatchers.Main) {
            _uiState.update { it.copy(quizzes = remaining) }
        }
    }
}

fun ReaderViewModel.recordQuizScore(quizId: String, score: Int) {
    launchStudyMutation {
        val all = repository.mutateStudyQuizzes { quizzes -> quizzes.map {
            if (it.id == quizId) score.coerceIn(0, it.questions.size).let { right -> it.copy(
                bestScore = maxOf(it.calibratedBestScore, right),
                tries = (it.tries + QuizTry(right, it.questions.size, System.currentTimeMillis())).takeLast(50)
            ) } else it
        } }
        withContext(Dispatchers.Main) {
            _uiState.update { it.copy(quizzes = all) }
        }
    }
}

internal fun ReaderViewModel.generateInAppFlashcards(
    document: ReaderDocument,
    count: Int,
    source: String,
    onFailure: (String) -> Unit,
    onCards: (List<Flashcard>) -> Unit
) = launchAiStudy(R.string.ui_flashcards, onFailure) { profile ->
    val cards = GeminiStudyService.generateFlashcards(profile, document.title, source, count)
    withContext(Dispatchers.Main) { onCards(cards) }
}

internal fun ReaderViewModel.generateInAppQuiz(
    document: ReaderDocument,
    count: Int,
    source: String,
    title: String,
    onFailure: (String) -> Unit,
    onQuiz: (QuizSet) -> Unit
) = launchAiStudy(R.string.study_with_quiz, onFailure) { profile ->
    val questions = GeminiStudyService.generateQuiz(profile, document.title, source, count)
    withContext(Dispatchers.Main) { onQuiz(QuizSet(title = title, documentId = document.id.orEmpty(), questions = questions)) }
}

internal fun ReaderViewModel.loadStudyDocument(document: SavedDocument): ReaderDocument {
    val text = repository.readText(document)
    check(text.isNotBlank()) { "This book has no readable text for study tools." }
    return ReaderDocument(document.id, document.title, document.sourceLabel, text, TextChunker.chunk(text, document.pageCount), document.pageCount)
}

internal fun ReaderViewModel.saveAiStudyNote(documentTitle: String, content: String, onComplete: (Boolean) -> Unit) {
    if (content.isBlank()) {
        onComplete(false)
        return
    }
    viewModelScope.launch {
        try {
            val note = GeneralNote(java.util.UUID.randomUUID().toString(), documentTitle, content.trim(), System.currentTimeMillis())
            val notes = withContext(Dispatchers.IO) { repository.mutateGeneralNotes { listOf(note) + it } }
            _uiState.update { it.copy(generalNotes = notes) }
            onComplete(true)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            android.util.Log.e("Study", "Could not save an AI study note", failure)
            onComplete(false)
        }
    }
}

/** How a text answer ended. A cut-short answer keeps everything that arrived. */
internal sealed interface StudyAnswerEnd {
    data class Done(val text: String) : StudyAnswerEnd
    data class CutShort(val text: String, val reason: String) : StudyAnswerEnd
    data class Failed(val reason: String) : StudyAnswerEnd
}

internal fun ReaderViewModel.generateInAppStudyAnswer(
    document: ReaderDocument,
    type: AiPromptType,
    source: String,
    questionOrFocus: String,
    writtenSoFar: String,
    onPartial: (String) -> Unit,
    onEnd: (StudyAnswerEnd) -> Unit
) = launchAiStudy(R.string.study_ai_answer_title, { onEnd(
    if (writtenSoFar.isBlank()) StudyAnswerEnd.Failed(it) else StudyAnswerEnd.CutShort(writtenSoFar, it)
) }) { profile ->
    val answer = StringBuilder(writtenSoFar)
    var nextUpdate = 0L
    val end = try {
        GeminiStudyService.studyAnswer(profile, type, document.title, source, questionOrFocus, writtenSoFar) { piece ->
            answer.append(piece)
            val now = android.os.SystemClock.elapsedRealtime()
            if (now >= nextUpdate) {
                val preview = answer.toString()
                withContext(Dispatchers.Main) { onPartial(preview) }
                nextUpdate = now + 80
            }
        }
        StudyAnswerEnd.Done(answer.toString().trim())
    } catch (failure: AiException) {
        val reason = aiProblemMessage(getApplication(), failure)
        if (answer.isBlank()) StudyAnswerEnd.Failed(reason) else StudyAnswerEnd.CutShort(answer.toString().trim(), reason)
    }
    withContext(Dispatchers.Main) { onEnd(end) }
}

fun ReaderViewModel.deleteFlashcard(cardId: String) {
    launchStudyMutation {
        val remaining = repository.mutateStudyFlashcards { cards -> cards.filterNot { it.id == cardId } }
        withContext(Dispatchers.Main) {
            _uiState.update { it.copy(flashcards = remaining) }
        }
    }
}

fun ReaderViewModel.renameFlashcardSet(setId: String, newName: String) {
    val cleanName = newName.trim().ifBlank { "Untitled set" }
    launchStudyMutation {
        val updated = repository.renameFlashcardSet(setId, cleanName)
        withContext(Dispatchers.Main) {
            _uiState.update { it.copy(flashcards = updated) }
        }
    }
}

fun ReaderViewModel.deleteFlashcardSet(setId: String) {
    launchStudyMutation {
        val remaining = repository.deleteFlashcardSet(setId)
        withContext(Dispatchers.Main) {
            _uiState.update { it.copy(flashcards = remaining) }
        }
    }
}

/** Keep each database change and its UI publication together, in tap order. */
private suspend fun ReaderViewModel.runStudyMutation(action: suspend () -> Unit) {
    studyMutationMutex.withLock { withContext(Dispatchers.IO) { action() } }
}

internal suspend fun ReaderViewModel.refreshStudyState() = runStudyMutation {
    val flashcards = repository.loadAllFlashcards()
    val quizzes = repository.loadAllQuizzes()
    withContext(Dispatchers.Main) { _uiState.update { it.copy(flashcards = flashcards, quizzes = quizzes) } }
}

private fun ReaderViewModel.launchStudyMutation(action: suspend () -> Unit) {
    viewModelScope.launch {
        try { runStudyMutation(action) }
        catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
        catch (failure: Exception) {
            android.util.Log.e("Study", "Could not save study changes", failure)
            _uiState.update { it.copy(importMessage = "Could not save study changes. Please try again.") }
        }
    }
}

private fun ReaderViewModel.launchAiStudy(
    statusLabel: Int,
    onFailure: (String) -> Unit,
    action: suspend (AiStudyProfile) -> Unit
) {
    viewModelScope.launch(Dispatchers.Main.immediate) {
        if (aiStudyJob?.isActive == true) {
            onFailure(aiProblemMessage(getApplication(), AiException(AiProblem.BUSY)))
            return@launch
        }
        val revision = ++aiStudyRevision
        _uiState.update {
            it.copy(isGeneratingAiStudy = true, aiStudyStatusMessage = getApplication<Application>().getString(statusLabel))
        }
        aiStudyJob = viewModelScope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
            try { action(GeminiStudyService.requestProfile(getApplication())) }
            catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (failure: Exception) {
                android.util.Log.w("Study", "AI request failed", failure)
                withContext(Dispatchers.Main) {
                    if (revision == aiStudyRevision) onFailure(aiProblemMessage(getApplication(), failure))
                }
            } finally {
                withContext(kotlinx.coroutines.NonCancellable + Dispatchers.Main) {
                    if (revision == aiStudyRevision) _uiState.update { it.copy(isGeneratingAiStudy = false, aiStudyStatusMessage = null) }
                }
            }
        }.also { it.start() }
    }
}

fun ReaderViewModel.cancelAiStudyGeneration() {
    viewModelScope.launch(Dispatchers.Main.immediate) {
        aiStudyRevision++
        aiStudyJob?.cancel()
        aiStudyJob = null
        _uiState.update { it.copy(isGeneratingAiStudy = false, aiStudyStatusMessage = null) }
    }
}
