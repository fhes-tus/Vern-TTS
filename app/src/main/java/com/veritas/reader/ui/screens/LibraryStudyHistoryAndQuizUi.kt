package com.veritas.reader.ui.screens

import com.veritas.reader.ui.animateVeritasItem
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import com.veritas.reader.VernAlertDialog as AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import com.veritas.reader.QuizSet
import com.veritas.reader.R
import com.veritas.reader.ReadingHistoryEntry
import com.veritas.reader.SavedDocument
import com.veritas.reader.VeritasPackStyle
import com.veritas.reader.ui.rememberVeritasHaptics
import java.text.SimpleDateFormat
import java.util.Date
import com.veritas.reader.ui.kit.Button
import com.veritas.reader.ui.kit.TextButton
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material.icons.filled.MoreVert
import com.veritas.reader.ui.kit.DropdownMenuItem
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import com.veritas.reader.ui.kit.DropdownMenu
import com.veritas.reader.ui.kit.dangerTextColors

internal fun LazyListScope.studyQuizSection(
    quizzes: List<QuizSet>,
    documents: List<SavedDocument>,
    onOpenAiStudyTools: () -> Unit,
    onShowPasteQuiz: () -> Unit,
    onShowQuizLabMetrics: () -> Unit,
    onPlayQuiz: (QuizSet) -> Unit,
    onDeleteQuiz: (QuizSet) -> Unit
) {
    if (quizzes.isEmpty()) {
        item {
            StudyEmptyState(
                title = menuString(R.string.study_ui_no_quizzes),
                description = menuString(R.string.study_ui_no_quizzes_detail),
                action = menuString(R.string.study_ai_choose_book), onAction = onOpenAiStudyTools,
                otherAction = menuString(R.string.ui_paste_quiz), onOtherAction = onShowPasteQuiz
            )
        }
        return
    }
    item { SectionHeader(menuString(R.string.ui_quizzes), action = menuString(R.string.ui_new_quiz), onAction = onShowPasteQuiz) }
    items(quizzes, key = { it.id }) { quiz ->
        var menuOpen by remember { mutableStateOf(false) }
        QuizRow(quiz, documents.firstOrNull { it.id == quiz.documentId }, onPlay = { onPlayQuiz(quiz) }) {
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Filled.MoreVert, menuString(R.string.ui_more_options_86c0a35), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                DropdownMenu(menuOpen, { menuOpen = false }) {
                    DropdownMenuItem(text = { Text(menuString(R.string.ui_play)) }, onClick = { menuOpen = false; onPlayQuiz(quiz) })
                    DropdownMenuItem(text = { Text(menuString(R.string.ui_delete), color = MaterialTheme.colorScheme.error) }, onClick = { menuOpen = false; onDeleteQuiz(quiz) })
                }
            }
        }
    }
    item {
        Box(Modifier.padding(top = 16.dp)) {
            SheetGroup { SheetItem(menuString(R.string.ui_quiz_lab_performance), onClick = onShowQuizLabMetrics) }
        }
    }
}

/** A quiz under its book's cover. The whole row starts it. */
@Composable
internal fun QuizRow(quiz: QuizSet, document: SavedDocument?, onPlay: () -> Unit, trailing: @Composable RowScope.() -> Unit) {
    val best = quiz.calibratedBestScore
    val result = when {
        !quiz.isPlayable -> menuString(R.string.ui_quiz_needs_repair)
        best < 0 -> null
        best == quiz.totalQuestions -> menuString(R.string.ui_mastered)
        else -> menuString(R.string.l10n_dynamic_117, localizedUiValue(best), localizedUiValue(quiz.totalQuestions), localizedUiValue(best * 100 / quiz.totalQuestions))
    }
    StudyRow(document, quiz.title, listOfNotNull(menuString(R.string.l10n_dynamic_116, localizedUiValue(quiz.totalQuestions)), result).joinToString(" · "),
        Modifier.clickable(role = Role.Button, onClickLabel = menuString(R.string.ui_play), onClick = onPlay), trailing = trailing)
}

internal fun LazyListScope.studyHistorySection(
    readingHistory: List<ReadingHistoryEntry>,
    documents: List<SavedDocument>,
    onClearReadingHistory: () -> Unit,
    onRemoveReadingHistoryEntry: (String) -> Unit,
    onOpenDocumentAt: (SavedDocument, Int) -> Unit,
    onGoToLibrary: () -> Unit,
    onImportFile: () -> Unit
) {
    if (readingHistory.isEmpty()) {
        item {
            StudyBookEmptyState(menuString(R.string.study_ui_no_history), menuString(R.string.study_ui_no_history_detail), documents.isNotEmpty(),
                onGoToLibrary, onImportFile)
        }
        return
    }
    item {
        var confirmClearHistory by remember { mutableStateOf(false) }
        if (confirmClearHistory) {
            ClearHistoryDialog({ confirmClearHistory = false; onClearReadingHistory() }) { confirmClearHistory = false }
        }
        TeachButton(VernTip.SWIPE_HISTORY, menu = true) {
            SectionHeader(menuString(R.string.recently_opened), action = menuString(R.string.ui_clear_all)) { confirmClearHistory = true }
        }
    }
    items(readingHistory, key = { "history-entry-${it.documentId}-${it.openedAt}" }) { entry ->
        val doc = documents.firstOrNull { it.id == entry.documentId }
        val dismissState = rememberSwipeToDismissBoxState()
        val tipContext = androidx.compose.ui.platform.LocalContext.current
        LaunchedEffect(dismissState.currentValue) {
            if (dismissState.currentValue == SwipeToDismissBoxValue.EndToStart) {
                VernTips.markSeen(tipContext, VernTip.SWIPE_HISTORY)
                onRemoveReadingHistoryEntry(entry.documentId)
            }
        }

        // Buzz the moment the swipe passes the point of no return, so the
        // commit is felt before the finger lifts — this delete has no undo.
        val swipeHaptics = rememberVeritasHaptics()
        LaunchedEffect(dismissState.targetValue) {
            if (dismissState.targetValue != SwipeToDismissBoxValue.Settled) swipeHaptics.threshold()
        }

        SwipeToDismissBox(
            state = dismissState,
            enableDismissFromStartToEnd = false,
            backgroundContent = {
                // Drawn only while swiping: it would show through behind the row's own shadow.
                if (dismissState.dismissDirection == SwipeToDismissBoxValue.EndToStart) Box(
                    Modifier.fillMaxSize().clip(VeritasPackStyle.compactShape()).background(MaterialTheme.colorScheme.errorContainer),
                    contentAlignment = Alignment.CenterEnd
                ) {
                    Icon(Icons.Filled.Delete, menuString(R.string.study_ui_remove_from_history), Modifier.padding(end = 20.dp),
                        tint = MaterialTheme.colorScheme.onErrorContainer)
                }
            },
            modifier = animateVeritasItem()
        ) {
            val count = entry.chunkCount.coerceAtLeast(doc?.chunkCount ?: 1).coerceAtLeast(1)
            val place = entry.currentIndex.coerceIn(0, count - 1) + 1
            val locale = LocalConfiguration.current.locales[0]
            val openedTime = remember(entry.openedAt, locale) { SimpleDateFormat("dd MMM, HH:mm", locale).format(Date(entry.openedAt)) }
            StudyRow(
                document = doc ?: missingBook(entry.documentId, entry.title, entry.sourceLabel),
                title = entry.title,
                detail = if (doc == null) menuString(R.string.study_ui_removed_book)
                    else menuString(R.string.l10n_dynamic_214, menuString(R.string.l10n_dynamic_080, localizedUiValue(place * 100 / count)), localizedUiValue(place), localizedUiValue(count)),
                note = menuString(R.string.l10n_dynamic_047, openedTime),
                // Covers the delete colour while swiping; at rest it would be a box on the Liquid Glass page.
                modifier = (if (dismissState.dismissDirection == SwipeToDismissBoxValue.EndToStart) Modifier.background(MaterialTheme.colorScheme.background) else Modifier).then(
                    if (doc == null) Modifier.graphicsLayer { alpha = .6f }
                    else Modifier.clickable(role = Role.Button, onClickLabel = menuString(R.string.ui_resume)) { onOpenDocumentAt(doc, entry.currentIndex) })
            )
        }
    }
}

@Composable
internal fun ClearHistoryDialog(onClear: () -> Unit, onDismiss: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(menuString(R.string.clear_history_title)) },
    text = { Text(menuString(R.string.clear_history_message)) },
    confirmButton = { TextButton(onClick = onClear, colors = dangerTextColors()) { Text(menuString(R.string.action_clear)) } },
    dismissButton = { TextButton(onClick = onDismiss) { Text(menuString(R.string.action_cancel)) } }
)
