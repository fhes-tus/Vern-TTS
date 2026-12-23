package com.veritas.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.outlined.Flag
import com.veritas.reader.VernAlertDialog as AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateSetOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.veritas.reader.VernDialog as Dialog
import androidx.compose.ui.window.DialogProperties
import com.veritas.reader.ui.VeritasMotion
import kotlin.math.roundToInt
import com.veritas.reader.ui.kit.Button
import com.veritas.reader.ui.kit.LinearProgressIndicator
import com.veritas.reader.ui.kit.OutlinedTextField
import com.veritas.reader.ui.kit.Surface
import com.veritas.reader.ui.kit.TextButton
import com.veritas.reader.ui.kit.VernMaterial
import androidx.compose.foundation.layout.offset
import androidx.compose.material.icons.filled.Check
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.veritas.reader.ui.kit.FilledTonalButton
import com.veritas.reader.ui.screens.CompactStat
import com.veritas.reader.ui.screens.PageMargin
import com.veritas.reader.ui.screens.SheetGroup
import com.veritas.reader.ui.screens.SheetHeading
import com.veritas.reader.ui.screens.PagedSheet
import com.veritas.reader.ui.screens.SheetHeader
import com.veritas.reader.ui.screens.asBookTitle
import com.veritas.reader.ui.screens.localizedUiValue
import com.veritas.reader.ui.screens.menuString
import com.veritas.reader.ui.screens.sheetRow

@Composable
internal fun PasteFlashcardsDialog(
    onImport: (String, List<Flashcard>) -> Unit,
    onDismiss: () -> Unit
) {
    var pasted by rememberSaveable { mutableStateOf("") }
    var setName by rememberSaveable { mutableStateOf("") }
    val parsed = remember(pasted) { AiResultParser.parseFlashcards(pasted) }
    PagedSheet("paste-flashcards-sheet", Unit, onBack = null, onDismiss = onDismiss, footer = {
        Button(onClick = { onImport(setName, parsed) }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = parsed.isNotEmpty()) {
            Text(if (parsed.isEmpty()) menuString(R.string.ui_import) else menuString(R.string.l10n_dynamic_200, localizedUiValue(parsed.size)))
        }
    }) {
        SheetHeader(menuString(R.string.ui_add_flashcard_set), trailing = {
            IconButton(onDismiss) { Icon(Icons.Filled.Close, menuString(R.string.ui_cancel)) }
        })
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = setName,
                    onValueChange = { setName = it },
                    singleLine = true,
                    label = { Text(menuString(R.string.ui_set_name_optional)) },
                    placeholder = { Text(menuString(R.string.ui_untitled_set)) },
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    menuString(R.string.ui_paste_the_ai_app_s_reply_below_cards_are_detected_from_q_a_or_fro),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = pasted,
                    onValueChange = { pasted = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp),
                    label = { Text(menuString(R.string.ui_ai_reply)) }
                )
                Text(
                    when {
                        pasted.isBlank() -> menuString(R.string.ui_waiting_for_pasted_text)
                        parsed.isEmpty() -> menuString(R.string.ui_no_cards_recognized_yet_check_the_q_a_format)
                        else -> menuString(R.string.l10n_dynamic_201, localizedUiValue(parsed.size), localizedUiValue(parsed.first().front.take(60)))
                    },
                    color = if (parsed.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else VernMaterial.ink(),
                    style = MaterialTheme.typography.bodySmall
                )
        }
    }
}

@Composable
internal fun PasteQuizDialog(
    onSaveQuiz: ((QuizSet) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    var pasted by rememberSaveable { mutableStateOf("") }
    var quizSet by rememberSaveable(stateSaver = PastedQuizSaver) { mutableStateOf<QuizSet?>(null) }
    val parsed = remember(pasted) { AiResultParser.parseQuiz(pasted) }

    quizSet?.let { qSet ->
        QuizPlayerDialog(
            questions = qSet.questions,
            quizTitle = qSet.title,
            onSaveScore = { score ->
                onSaveQuiz?.invoke(qSet.copy(bestScore = score))
            },
            onDismiss = onDismiss
        )
        return
    }

    PagedSheet("paste-quiz-sheet", Unit, onBack = null, onDismiss = onDismiss, footer = {
        Button(
            onClick = {
                val created = QuizSet(title = "Pasted Quiz", questions = parsed)
                onSaveQuiz?.invoke(created)
                quizSet = created
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            enabled = parsed.isNotEmpty()
        ) {
            Text(if (parsed.isEmpty()) menuString(R.string.ui_start_quiz) else menuString(R.string.l10n_dynamic_054, localizedUiValue(parsed.size)))
        }
    }) {
        SheetHeader(menuString(R.string.ui_take_a_pasted_quiz), trailing = {
            IconButton(onDismiss) { Icon(Icons.Filled.Close, menuString(R.string.ui_cancel)) }
        })
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    menuString(R.string.ui_paste_the_ai_app_s_quiz_reply_below_q_a_b_c_d_answer_format),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = pasted,
                    onValueChange = { pasted = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(200.dp),
                    label = { Text(menuString(R.string.ui_ai_reply)) }
                )
                Text(
                    when {
                        pasted.isBlank() -> menuString(R.string.ui_waiting_for_pasted_text)
                        parsed.isEmpty() -> menuString(R.string.ui_no_questions_recognized_yet_check_the_format)
                        else -> menuString(R.string.l10n_dynamic_202, localizedUiValue(parsed.size))
                    },
                    color = if (parsed.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else VernMaterial.ink(),
                    style = MaterialTheme.typography.bodySmall
                )
        }
    }
}

/** The top of a practice session: leave, what is being practised, and how far along it is. */
@Composable
internal fun PracticeHeader(title: String, position: String, progress: Float, closeLabel: String, onClose: () -> Unit, actions: @Composable () -> Unit = {}) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose, modifier = Modifier.offset(x = (-12).dp)) { Icon(Icons.Filled.Close, closeLabel) }
            Text(title, style = MaterialTheme.typography.titleMedium.asBookTitle(), maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(end = 8.dp).semantics { heading() })
            actions()
            Text(position, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LinearProgressIndicator({ progress }, Modifier.fillMaxWidth().height(4.dp))
    }
}

@Composable
internal fun QuizPlayerDialog(
    questions: List<QuizQuestion>,
    quizTitle: String = "Revision Quiz",
    onSaveScore: ((Int) -> Unit)? = null,
    quizId: String? = null,
    onQuestionsChange: ((List<QuizQuestion>) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    var editableQuestions by rememberSaveable(questions, stateSaver = QuizQuestionsSaver) { mutableStateOf(questions) }
    var index by rememberSaveable { mutableIntStateOf(0) }
    val userAnswers = rememberSaveable(saver = QuizAnswersSaver) { mutableStateMapOf<Int, String>() }
    val flagged = rememberSaveable(saver = QuizIndicesSaver) { mutableStateSetOf<Int>() }
    val skipped = rememberSaveable(saver = QuizIndicesSaver) { mutableStateSetOf<Int>() }
    var finished by rememberSaveable { mutableStateOf(false) }
    var hasSavedScore by rememberSaveable { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    val scheme = MaterialTheme.colorScheme

    if (editableQuestions.isEmpty() || editableQuestions.any { !it.isPlayable }) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(menuString(R.string.ui_quiz_needs_repair)) },
            text = { Text(menuString(R.string.ui_this_quiz_has_missing_questions_or_answers_that_do_not_match_its)) },
            confirmButton = { TextButton(onClick = onDismiss) { Text(menuString(R.string.ui_close)) } }
        )
        return
    }

    val safeIndex = index.coerceIn(0, editableQuestions.lastIndex)
    val question = editableQuestions[safeIndex]
    val selected = userAnswers[safeIndex]
    val isFlagged = flagged.contains(safeIndex)

    val score = remember(userAnswers.toMap(), editableQuestions) {
        editableQuestions.mapIndexed { idx, q ->
            if (userAnswers[idx] == q.answer) 1 else 0
        }.sum()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            val scrollWholeQuiz = maxHeight < 480.dp || LocalDensity.current.fontScale >= 1.3f
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .widthIn(max = com.veritas.reader.ui.kit.ContentWidth)
                    .fillMaxSize()
                    .then(if (scrollWholeQuiz) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                    .padding(horizontal = PageMargin, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                PracticeHeader(
                    title = quizTitle,
                    position = if (finished) menuString(R.string.ui_results)
                        else menuString(R.string.l10n_dynamic_092, localizedUiValue(safeIndex + 1), localizedUiValue(editableQuestions.size)),
                    progress = if (finished) 1f else userAnswers.size.toFloat() / editableQuestions.size,
                    closeLabel = menuString(R.string.ui_close_quiz), onClose = onDismiss
                ) {
                    if (!finished) IconButton(onClick = {
                        if (isFlagged) flagged.remove(safeIndex) else flagged.add(safeIndex)
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    }) {
                        Icon(if (isFlagged) Icons.Filled.Flag else Icons.Outlined.Flag,
                            menuString(if (isFlagged) R.string.ui_unflag_question else R.string.ui_flag_question_for_review),
                            tint = if (isFlagged) VernMaterial.ink(scheme.tertiary) else scheme.onSurfaceVariant)
                    }
                }

                // Jump to any question. Answered ones are filled in, flagged ones carry the flag.
                if (!finished) {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                        editableQuestions.indices.forEach { qIdx ->
                            val isCurrent = qIdx == safeIndex
                            val hasAns = userAnswers.containsKey(qIdx)
                            Box(Modifier.size(48.dp).clip(CircleShape).clickable { index = qIdx }, contentAlignment = Alignment.Center) {
                                Box(Modifier.size(36.dp).background(when {
                                    isCurrent -> scheme.primary
                                    hasAns -> scheme.primaryContainer
                                    qIdx in skipped -> scheme.surfaceVariant
                                    else -> Color.Transparent
                                }, CircleShape), contentAlignment = Alignment.Center) {
                                    Text(localizedUiValue(qIdx + 1), style = MaterialTheme.typography.labelLarge,
                                        fontWeight = if (isCurrent || hasAns) FontWeight.Bold else FontWeight.Normal,
                                        color = when {
                                            isCurrent -> scheme.onPrimary
                                            hasAns -> scheme.onPrimaryContainer
                                            else -> scheme.onSurface
                                        })
                                }
                                if (qIdx in flagged) Icon(Icons.Filled.Flag, menuString(R.string.ui_flagged),
                                    Modifier.align(Alignment.TopEnd).size(16.dp), tint = VernMaterial.ink(scheme.tertiary))
                            }
                        }
                    }
                }

                if (finished) {
                    // Completion Summary
                    val percentage = ((score.toFloat() / editableQuestions.size) * 100).roundToInt()
                    LaunchedEffect(score) {
                        if (!hasSavedScore) {
                            hasSavedScore = true
                            onSaveScore?.invoke(score)
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (scrollWholeQuiz) Modifier else Modifier.weight(1f).verticalScroll(rememberScrollState())),
                        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)
                    ) {
                        if (percentage >= 80) com.veritas.reader.ui.screens.AwardMark(Modifier.align(Alignment.CenterHorizontally), size = 56.dp)
                        Text(
                            text = when {
                                percentage == 100 -> menuString(R.string.ui_flawless_mastery)
                                percentage >= 80 -> menuString(R.string.ui_excellent_understanding)
                                percentage >= 60 -> menuString(R.string.ui_good_effort_keep_reviewing)
                                else -> menuString(R.string.ui_review_needed)
                            },
                            style = MaterialTheme.typography.headlineMedium,
                            color = scheme.onSurface
                        )
                        Text(
                            text = menuString(R.string.l10n_dynamic_055, localizedUiValue(score), localizedUiValue(editableQuestions.size), localizedUiValue(percentage)),
                            style = MaterialTheme.typography.bodyLarge,
                            color = scheme.onSurfaceVariant)
                        Row(Modifier.fillMaxWidth().padding(top = 16.dp)) {
                            CompactStat(localizedUiValue(score), menuString(R.string.ui_correct), Modifier.weight(1f))
                            CompactStat(localizedUiValue(editableQuestions.size - score), menuString(R.string.ui_missed), Modifier.weight(1f))
                            CompactStat(localizedUiValue(flagged.size), menuString(R.string.ui_flagged), Modifier.weight(1f))
                        }
                    }
                    FilledTonalButton(onClick = { finished = false; index = 0 }, modifier = Modifier.fillMaxWidth()) {
                        Text(menuString(R.string.ui_review_exam_questions))
                    }
                    Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text(menuString(R.string.ui_done)) }
                } else {
                    // Active Question Screen
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (scrollWholeQuiz) Modifier else Modifier.weight(1f).verticalScroll(rememberScrollState())),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Text(question.question, style = MaterialTheme.typography.headlineSmall, color = scheme.onSurface,
                            modifier = Modifier.padding(top = 8.dp))

                        androidx.compose.runtime.key(quizId, safeIndex) {
                            QuizQuestionMedia(question, "quiz:${quizId.orEmpty()}:$safeIndex",
                                if (onQuestionsChange != null) { records ->
                                    editableQuestions = editableQuestions.mapIndexed { i, item -> if (i == safeIndex) item.copy(attachments = records) else item }
                                    onQuestionsChange(editableQuestions)
                                } else null)
                        }

                        // Once answered, the right option is ticked and a wrong pick is crossed, in shape as well as colour.
                        SheetGroup {
                            question.options.forEachIndexed { optIndex, optionText ->
                                val isCorrect = optionText == question.answer
                                val showRight = selected != null && isCorrect
                                val showWrong = selected == optionText && !isCorrect
                                val fill by androidx.compose.runtime.key(safeIndex) {
                                    animateColorAsState(when {
                                        showRight -> scheme.primaryContainer
                                        showWrong -> scheme.errorContainer
                                        else -> scheme.primaryContainer.copy(alpha = 0f)
                                    }, VeritasMotion.effectsFast(), label = "quizAnswerFill")
                                }
                                val ink = when {
                                    showRight -> scheme.onPrimaryContainer
                                    showWrong -> scheme.onErrorContainer
                                    else -> scheme.onSurface
                                }
                                Row(
                                    Modifier.fillMaxWidth().sheetRow().background(fill)
                                        .clickable(enabled = selected == null, role = Role.Button) {
                                            userAnswers[safeIndex] = optionText
                                            skipped.remove(safeIndex)
                                            haptic.performHapticFeedback(if (isCorrect) HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove)
                                        }
                                        .heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                                        when {
                                            showRight -> Icon(Icons.Filled.Check, menuString(R.string.ui_correct), tint = ink)
                                            showWrong -> Icon(Icons.Filled.Close, menuString(R.string.ui_missed), tint = ink)
                                            else -> Text("${'A' + optIndex}", style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant)
                                        }
                                    }
                                    Text(optionText, style = MaterialTheme.typography.bodyLarge, color = ink, modifier = Modifier.weight(1f),
                                        fontWeight = if (showRight || showWrong) FontWeight.SemiBold else FontWeight.Normal)
                                }
                            }
                        }

                        androidx.compose.runtime.key(safeIndex) {
                            AnimatedVisibility(
                                visible = selected != null && question.explanation.isNotBlank(),
                                enter = fadeIn(VeritasMotion.effects()),
                                exit = fadeOut(VeritasMotion.effectsFast())
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    SheetHeading(menuString(R.string.ui_explanation))
                                    Text(question.explanation, style = MaterialTheme.typography.bodyLarge, color = scheme.onSurface)
                                }
                            }
                        }
                    }

                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        maxItemsInEachRow = if (scrollWholeQuiz) 1 else 3,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = { if (safeIndex > 0) index = safeIndex - 1 },
                            enabled = safeIndex > 0,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp)
                        ) {
                            Text(menuString(R.string.ui_previous), maxLines = 1)
                        }

                        if (selected == null) {
                            TextButton(
                                onClick = {
                                    skipped.add(safeIndex)
                                    if (safeIndex + 1 < editableQuestions.size) {
                                        index = safeIndex + 1
                                    } else {
                                        finished = true
                                    }
                                },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp)
                            ) {
                                Text(menuString(R.string.ui_skip), maxLines = 1)
                            }
                        }

                        Button(
                            onClick = {
                                if (safeIndex + 1 >= editableQuestions.size) {
                                    finished = true
                                } else {
                                    index = safeIndex + 1
                                }
                            },
                            modifier = Modifier.weight(1.3f).heightIn(min = 48.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp)
                        ) {
                            Text(
                                text = if (safeIndex + 1 >= editableQuestions.size) menuString(R.string.l10n_dynamic_056, localizedUiValue(userAnswers.size), localizedUiValue(editableQuestions.size)) else menuString(R.string.ui_next_2f04eb1),
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
            }
        }
    }
}
