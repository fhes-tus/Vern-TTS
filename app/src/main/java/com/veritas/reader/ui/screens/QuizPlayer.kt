package com.veritas.reader.ui.screens

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.veritas.reader.AppText
import com.veritas.reader.Flashcard
import com.veritas.reader.QuizQuestion
import com.veritas.reader.QuizQuestionMedia
import com.veritas.reader.QuizRun
import com.veritas.reader.QuizTry
import com.veritas.reader.R
import com.veritas.reader.SavedDocument
import com.veritas.reader.StudySessions
import com.veritas.reader.VernAlertDialog as AlertDialog
import com.veritas.reader.ui.kit.Button
import com.veritas.reader.ui.kit.FilledTonalButton
import com.veritas.reader.ui.kit.TextButton
import com.veritas.reader.ui.kit.VernMaterial

/**
 * A quiz, one question at a time: choose an answer, check it, read why. It ends on what was missed,
 * which can be tried again or turned into flash cards. A quiz that is left goes on where it stopped.
 */
@Composable
internal fun QuizPlayerDialog(
    questions: List<QuizQuestion>,
    quizTitle: String,
    onSaveScore: ((Int) -> Unit)? = null,
    quizId: String? = null,
    book: SavedDocument? = null,
    lastTry: QuizTry? = null,
    onQuestionsChange: ((List<QuizQuestion>) -> Unit)? = null,
    onOpenPage: ((String, Int) -> Unit)? = null,
    onMakeCards: ((List<Flashcard>) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    if (questions.isEmpty() || questions.any { !it.isPlayable }) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(menuString(R.string.ui_quiz_needs_repair)) },
            text = { Text(menuString(R.string.ui_this_quiz_has_missing_questions_or_answers_that_do_not_match_its)) },
            confirmButton = { TextButton(onClick = onDismiss) { Text(menuString(R.string.ui_close)) } }
        )
        return
    }
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val sessions = remember { StudySessions(context) }
    // Pictures and recordings can be added while answering; the questions themselves stay.
    var asked by remember { mutableStateOf(questions) }
    // An unsaved quiz has no id: turning the phone still finds it by its title.
    val sessionKey = "quiz:${quizId ?: quizTitle}"
    var run by remember { mutableStateOf(QuizRun.open(questions.size, sessions.load(sessionKey))) }
    LaunchedEffect(run) { sessions.save(sessionKey, run.takeIf { !it.finished && (it.answers.isNotEmpty() || it.at > 0) }?.toJson()) }
    val before = remember { lastTry }
    var made by remember { mutableStateOf(emptySet<Int>()) }
    var listOpen by remember { mutableStateOf(false) }
    var attaching by remember { mutableStateOf<Int?>(null) }
    val at = run.order.getOrNull(run.at)
    var picked by rememberSaveable(run.at, run.order.size) { mutableStateOf<String?>(null) }
    val whole = run.order.size == asked.size

    fun step() {
        val next = run.copy(at = run.at + 1)
        // Only a whole quiz counts as a try; going over the missed ones is practice.
        if (next.finished && whole) onSaveScore?.invoke(next.right(asked))
        run = next
    }
    fun makeCards(which: List<Int>) {
        val fresh = which - made
        if (fresh.isNotEmpty()) onMakeCards?.invoke(fresh.map { asked[it] }.map { q ->
            Flashcard(q.question, listOf(q.answer, q.explanation).filter { it.isNotBlank() }.joinToString("\n\n"), q.page) })
        made = made + which
    }

    if (listOpen) QuestionList(asked, run, { listOpen = false }) { listOpen = false; run = run.copy(at = it) }

    PracticePage(
        title = if (at == null) quizTitle else menuString(R.string.quiz_question_of, localizedUiValue(run.at + 1), localizedUiValue(run.order.size)),
        closeLabel = menuString(R.string.ui_close_quiz), onClose = onDismiss, onTitle = if (at == null) null else ({ listOpen = true }),
        position = menuString(R.string.l10n_dynamic_092, localizedUiValue((run.at + 1).coerceAtMost(run.order.size)), localizedUiValue(run.order.size)),
        marks = run.order.mapIndexed { i, q ->
            when {
                i == run.at -> PracticeMark.CURRENT
                run.answers[q] == null -> PracticeMark.TO_COME
                run.answers[q] == asked[q].answer -> PracticeMark.RIGHT
                else -> PracticeMark.WRONG
            }
        },
        actions = {
            if (at != null) {
                val flagged = at in run.flagged
                if (onQuestionsChange != null) IconButton(onClick = { attaching = if (attaching == at) null else at }) {
                    Icon(Icons.Outlined.AttachFile, menuString(R.string.quiz_attach), tint = if (attaching == at) VernMaterial.ink() else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = {
                    run = run.copy(flagged = if (flagged) run.flagged - at else run.flagged + at)
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                }) {
                    Icon(if (flagged) Icons.Filled.Flag else Icons.Outlined.Flag,
                        menuString(if (flagged) R.string.ui_unflag_question else R.string.ui_flag_question_for_review),
                        tint = if (flagged) VernMaterial.ink() else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else IconButton(onClick = {
                val words = AppText.get(context, R.string.quiz_share, run.right(asked).toString(), run.order.size.toString(), quizTitle)
                context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, words), null))
            }) { Icon(Icons.Filled.Share, menuString(R.string.ui_share)) }
        }
    ) {
        if (at == null) {
            QuizEnd(asked, run, book, before.takeIf { whole }, canMakeCards = onMakeCards != null, made = made.containsAll(run.missed(asked)),
                onRetry = { run = QuizRun(run.missed(asked)) }, onMakeCards = { makeCards(run.missed(asked)) }, onDismiss)
            return@PracticePage
        }
        val question = asked[at]
        val answer = run.answers[at]
        key(at) {
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = PageMargin), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(question.question, style = MaterialTheme.typography.headlineSmall.asBookTitle(FontWeight.Normal), color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(top = 12.dp))
                QuizQuestionMedia(question, "quiz:${quizId.orEmpty()}:$at", adding = attaching == at, onChange = if (onQuestionsChange != null) { records ->
                    asked = asked.mapIndexed { i, item -> if (i == at) item.copy(attachments = records) else item }
                    onQuestionsChange(asked)
                } else null)
                SheetGroup {
                    question.options.forEachIndexed { index, option ->
                        AnswerRow('A' + index, option, chosen = option == (answer ?: picked), checked = answer != null, right = option == question.answer) { picked = option }
                    }
                }
                if (answer != null) WhyPart(question, answer, book, onOpenPage, onMakeCards != null, at in made) { makeCards(listOf(at)) }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = PageMargin), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (answer == null) {
                    TextButton(onClick = { run = run.copy(skipped = run.skipped + at); step() }, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) { Text(menuString(R.string.ui_skip)) }
                    Button(onClick = {
                        val pick = picked ?: return@Button
                        run = run.copy(answers = run.answers + (at to pick), skipped = run.skipped - at)
                        haptic.performHapticFeedback(if (pick == question.answer) HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove)
                    }, enabled = picked != null, modifier = Modifier.weight(2f).heightIn(min = 52.dp)) { Text(menuString(R.string.quiz_check)) }
                } else Button(onClick = ::step, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) {
                    Text(menuString(if (run.at == run.order.lastIndex) R.string.quiz_see_result else R.string.quiz_next))
                }
            }
        }
    }
}

/** Checked answers are told apart by a tick or a cross as well as by colour. */
@Composable
private fun AnswerRow(letter: Char, text: String, chosen: Boolean, checked: Boolean, right: Boolean, onPick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val good = checked && right
    val bad = checked && chosen && !right
    val fill = when {
        good -> scheme.primaryContainer
        bad -> scheme.errorContainer
        chosen -> scheme.primaryContainer
        else -> null
    }
    val ink = when {
        bad -> scheme.onErrorContainer
        fill != null -> scheme.onPrimaryContainer
        checked -> scheme.onSurfaceVariant
        else -> scheme.onSurface
    }
    Row(
        Modifier.fillMaxWidth().sheetRow().then(if (fill != null) Modifier.background(fill) else Modifier)
            .selectable(chosen, enabled = !checked, role = Role.RadioButton, onClick = onPick)
            .heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
            when {
                good -> Icon(Icons.Filled.Check, menuString(R.string.ui_correct), tint = ink)
                bad -> Icon(Icons.Filled.Close, menuString(R.string.ui_missed), tint = ink)
                else -> Text("$letter", style = MaterialTheme.typography.labelLarge, color = if (chosen) ink else scheme.onSurfaceVariant)
            }
        }
        Text(text, style = MaterialTheme.typography.bodyLarge, color = ink, modifier = Modifier.weight(1f),
            fontWeight = if (good || bad || chosen) FontWeight.SemiBold else FontWeight.Normal)
    }
}

/** What the answer was and why, with the page it comes from. */
@Composable
private fun WhyPart(question: QuizQuestion, answer: String, book: SavedDocument?, onOpenPage: ((String, Int) -> Unit)?, canMakeCard: Boolean, made: Boolean, onMakeCard: () -> Unit) {
    val right = answer == question.answer
    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp).semantics { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(if (right) menuString(R.string.quiz_right) else menuString(R.string.quiz_not_quite, question.answer),
            style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
        if (question.explanation.isNotBlank()) Text(question.explanation, style = MaterialTheme.typography.bodyLarge.asBookTitle(FontWeight.Normal),
            color = MaterialTheme.colorScheme.onBackground)
        PracticeSource(book, question.page ?: 0, onOpenPage)
        if (canMakeCard && !right) FilledTonalButton(onClick = onMakeCard, enabled = !made) {
            Text(menuString(if (made) R.string.quiz_card_made else R.string.quiz_make_card))
        }
    }
}

@Composable
private fun ColumnScope.QuizEnd(
    questions: List<QuizQuestion>, run: QuizRun, book: SavedDocument?, before: QuizTry?, canMakeCards: Boolean, made: Boolean,
    onRetry: () -> Unit, onMakeCards: () -> Unit, onDone: () -> Unit
) {
    val missed = run.missed(questions)
    val right = run.right(questions)
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = PageMargin), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PracticeResult(menuString(R.string.quiz_result, localizedUiValue(right), localizedUiValue(run.order.size)),
            before?.let { menuString(R.string.quiz_last_time, localizedUiValue(it.score), localizedUiValue(it.total)) }, book, award = right * 5 >= run.order.size * 4 && run.order.size > 4)
        if (missed.isNotEmpty()) {
            SheetHeading(menuString(R.string.ui_missed))
            missed.forEachIndexed { i, q ->
                if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(questions[q].question, style = MaterialTheme.typography.bodyLarge.asBookTitle(), color = MaterialTheme.colorScheme.onBackground)
                    Text(questions[q].answer, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = PageMargin), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (missed.isNotEmpty()) Button(onRetry, Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Text(menuPlural(R.plurals.quiz_try_missed, missed.size, localizedUiValue(missed.size)))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (missed.isNotEmpty() && canMakeCards) FilledTonalButton(onMakeCards, Modifier.weight(1f).heightIn(min = 52.dp), enabled = !made) {
                Text(if (made) menuString(R.string.quiz_card_made) else menuString(R.string.quiz_make_cards))
            }
            if (missed.isEmpty()) Button(onDone, Modifier.weight(1f).heightIn(min = 52.dp)) { Text(menuString(R.string.ui_done)) }
            else TextButton(onDone, Modifier.weight(1f).heightIn(min = 52.dp)) { Text(menuString(R.string.ui_done)) }
        }
    }
}

/** Every question of this go, to jump to one that was skipped or flagged. */
@Composable
private fun QuestionList(questions: List<QuizQuestion>, run: QuizRun, onDismiss: () -> Unit, onOpen: (Int) -> Unit) =
    PagedSheet("quiz-questions-sheet", Unit, onBack = null, onDismiss = onDismiss) {
        SheetHeader(menuString(R.string.quiz_all_questions))
        SheetGroup {
            run.order.forEachIndexed { i, q ->
                val answer = run.answers[q]
                SheetItem(questions[q].question, when {
                    answer == questions[q].answer -> menuString(R.string.ui_correct)
                    answer != null -> menuString(R.string.ui_missed)
                    q in run.skipped -> menuString(R.string.quiz_skipped)
                    else -> null
                }, leading = { Text(localizedUiValue(i + 1), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) },
                    trailing = if (q in run.flagged) ({ Icon(Icons.Filled.Flag, menuString(R.string.ui_flagged), Modifier.size(20.dp), tint = VernMaterial.ink()) }) else null,
                    onClick = { onOpen(i) })
            }
        }
    }
