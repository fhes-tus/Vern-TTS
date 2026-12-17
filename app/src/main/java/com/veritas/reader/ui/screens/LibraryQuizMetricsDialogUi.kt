package com.veritas.reader.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.veritas.reader.QuizSet
import com.veritas.reader.SavedDocument
import kotlin.math.roundToInt
import com.veritas.reader.ui.kit.OutlinedTextField
import com.veritas.reader.R
import com.veritas.reader.ui.kit.TextButton
import com.veritas.reader.ui.kit.LinearProgressIndicator


@Composable
internal fun QuizLabMetricsDialog(
    quizzes: List<QuizSet>,
    documents: List<SavedDocument> = emptyList(),
    onPlayQuiz: (QuizSet) -> Unit,
    onNewQuiz: () -> Unit,
    onDismiss: () -> Unit
) {
    fun getBookTitle(q: QuizSet): String {
        val doc = documents.firstOrNull { it.id == q.documentId }
        if (doc != null && doc.title.isNotBlank()) return doc.title
        return "General Quiz Set"
    }

    val playedQuizzes = quizzes.filter { it.bestScore >= 0 && it.totalQuestions > 0 }
    val playedCount = playedQuizzes.size
    val totalQuestionsAnswered = playedQuizzes.sumOf { it.totalQuestions }
    val totalCorrectAnswered = playedQuizzes.sumOf { it.calibratedBestScore }
    val overallAccuracy = if (totalQuestionsAnswered > 0) {
        ((totalCorrectAnswered.toFloat() / totalQuestionsAnswered.toFloat()) * 100).roundToInt()
    } else 0

    val masteredCount = playedQuizzes.count { it.calibratedBestScore == it.totalQuestions && it.totalQuestions > 0 }
    val proficientCount = playedQuizzes.count {
        val score = it.calibratedBestScore
        val pct = if (it.totalQuestions > 0) (score * 100 / it.totalQuestions) else 0
        score < it.totalQuestions && pct >= 70
    }
    val reviewCount = playedQuizzes.count {
        val score = it.calibratedBestScore
        val pct = if (it.totalQuestions > 0) (score * 100 / it.totalQuestions) else 0
        pct < 70
    }
    val unplayedCount = quizzes.size - playedCount

    var searchQuery by remember { mutableStateOf("") }
    val filteredQuizzes = remember(quizzes, searchQuery, documents) {
        if (searchQuery.isBlank()) quizzes
        else quizzes.filter {
            it.title.contains(searchQuery, ignoreCase = true) ||
            getBookTitle(it).contains(searchQuery, ignoreCase = true)
        }
    }

    val quizzesByBook = remember(quizzes, documents) {
        quizzes.groupBy { getBookTitle(it) }
    }

    val scheme = MaterialTheme.colorScheme
    FullScreenSettingsScaffold(menuString(R.string.ui_quiz_lab_performance), onDismiss) {
        Column(Modifier.padding(horizontal = 2.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CompactStat(menuString(R.string.l10n_dynamic_092, localizedUiValue(playedCount), localizedUiValue(quizzes.size)), menuString(R.string.ui_completed), Modifier.weight(1f))
                    CompactStat(localizedUiValue(masteredCount), menuString(R.string.ui_mastered), Modifier.weight(1f))
                    CompactStat(menuString(R.string.l10n_dynamic_092, localizedUiValue(totalCorrectAnswered), localizedUiValue(totalQuestionsAnswered)), menuString(R.string.ui_questions_right), Modifier.weight(1f))
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (playedCount > 0) menuString(R.string.l10n_dynamic_113, localizedUiValue(overallAccuracy)) else menuString(R.string.ui_no_data_yet),
                        style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                    LinearProgressIndicator({ overallAccuracy / 100f }, Modifier.fillMaxWidth().height(6.dp))
                }
            }

            DashboardDonutChart(
                title = menuString(R.string.l10n_mastery_breakdown),
                // One colour, weaker as the score drops; the labels carry the meaning.
                slices = listOf(
                    DonutSlice(menuString(R.string.ui_100_perfect), masteredCount.toFloat(), scheme.primary, menuString(R.string.study_ui_level_perfect)),
                    DonutSlice(menuString(R.string.ui_70_99_passing), proficientCount.toFloat(), scheme.primary.copy(alpha = .6f), menuString(R.string.study_ui_level_passing)),
                    DonutSlice(menuString(R.string.ui_70_review), reviewCount.toFloat(), scheme.primary.copy(alpha = .3f), menuString(R.string.study_ui_level_review)),
                    DonutSlice(menuString(R.string.ui_unplayed), unplayedCount.toFloat(), scheme.outlineVariant, menuString(R.string.study_ui_level_unplayed))
                ),
                totalLabel = menuString(R.string.ui_quizzes)
            )

            if (quizzesByBook.isNotEmpty()) Column {
                SectionHeader(menuString(R.string.ui_performance_per_book_document))
                quizzesByBook.forEach { (bookTitle, bookQuizzes) ->
                    val played = bookQuizzes.filter { it.bestScore >= 0 }
                    val questions = played.sumOf { it.totalQuestions }
                    val average = if (questions > 0) (played.sumOf { it.calibratedBestScore } * 100f / questions).roundToInt() else 0
                    StudyRow(documents.firstOrNull { it.id == bookQuizzes.first().documentId }, bookTitle,
                        menuString(R.string.l10n_dynamic_212, localizedUiValue(bookQuizzes.size), localizedUiValue(played.size))) {
                        Text(if (played.isNotEmpty()) menuString(R.string.l10n_dynamic_114, localizedUiValue(average)) else menuString(R.string.ui_unplayed),
                            style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                    }
                }
            }

            Column {
                SectionHeader(menuString(R.string.l10n_dynamic_115, localizedUiValue(filteredQuizzes.size)), action = menuString(R.string.ui_new_quiz)) {
                    onDismiss()
                    onNewQuiz()
                }
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text(menuString(R.string.ui_search_quizzes_by_title_or_book)) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
                if (filteredQuizzes.isEmpty()) {
                    Text(menuString(R.string.ui_no_quizzes_found), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 16.dp))
                    Text(menuString(R.string.study_with_quiz_empty), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                } else filteredQuizzes.forEach { quiz ->
                    val play = { onDismiss(); onPlayQuiz(quiz) }
                    QuizRow(quiz, documents.firstOrNull { it.id == quiz.documentId }, play) {
                        TextButton(onClick = play) { Text(menuString(if (quiz.bestScore >= 0) R.string.ui_retake else R.string.ui_play)) }
                    }
                }
            }
        }
    }
}
