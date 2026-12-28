package com.veritas.reader.ui.screens

import com.veritas.reader.ui.kit.centredContent
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Pending
import androidx.compose.material.icons.outlined.Quiz
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Style
import androidx.compose.material.icons.outlined.Summarize
import androidx.compose.material3.CircularProgressIndicator
import com.veritas.reader.ui.kit.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.veritas.reader.AI_STUDY_EXCERPT_LIMIT
import com.veritas.reader.AiPromptLauncher
import com.veritas.reader.AiPromptScope
import com.veritas.reader.AiPromptType
import com.veritas.reader.AskAiSettings
import com.veritas.reader.DocumentRepository
import com.veritas.reader.Flashcard
import com.veritas.reader.FlashcardProgress
import com.veritas.reader.GeminiStudyService
import com.veritas.reader.QuizQuestion
import com.veritas.reader.QuizSet
import com.veritas.reader.R
import com.veritas.reader.ReaderDocument
import com.veritas.reader.ReaderTextModelCache
import com.veritas.reader.StudyReply
import com.veritas.reader.VernDialog
import com.veritas.reader.aiAssistantIcon
import com.veritas.reader.aiAssistantOptions
import com.veritas.reader.explicitStudyPageRange
import com.veritas.reader.isPackageInstalled
import com.veritas.reader.loadAllQuizzes
import com.veritas.reader.readStudyReply
import com.veritas.reader.studySource
import com.veritas.reader.ui.StudyAnswerEnd
import com.veritas.reader.bookAttachment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.veritas.reader.ui.kit.Button
import com.veritas.reader.ui.kit.DropdownMenu
import com.veritas.reader.ui.kit.FilledTonalButton
import com.veritas.reader.ui.kit.ModalBottomSheet
import com.veritas.reader.ui.kit.OutlinedTextField
import com.veritas.reader.ui.kit.RadioButton
import com.veritas.reader.ui.kit.Surface
import com.veritas.reader.ui.kit.TextButton
import com.veritas.reader.ui.kit.vernTextFieldColors
import com.veritas.reader.ui.kit.LocalVernCardBase

private const val ANSWER_IN_VERN = "vern"
private const val CHOOSE_EACH_TIME = "chooser"
private const val CARD_COUNT = 8
private const val QUESTION_COUNT = 5

private enum class StudyTask(val type: AiPromptType, val icon: ImageVector, val title: Int, val hint: Int) {
    FLASHCARDS(AiPromptType.FLASHCARDS, Icons.Outlined.Style, R.string.ui_flashcards, R.string.study_with_cards_hint),
    QUIZ(AiPromptType.QUIZ, Icons.Outlined.Quiz, R.string.study_with_quiz, R.string.study_with_quiz_hint),
    SUMMARY(AiPromptType.SUMMARY, Icons.Outlined.Summarize, R.string.study_with_summary, R.string.study_with_summary_hint),
    EXPLAIN(AiPromptType.EXPLAIN_SECTION, Icons.Outlined.School, R.string.study_with_explain, R.string.study_with_explain_hint),
    GUIDE(AiPromptType.STUDY_NOTES, Icons.Outlined.Description, R.string.study_ai_guide_title, R.string.study_with_guide_hint)
}

/** [source] is what the AI inside Vern reads: page numbers marked, long selections sampled. */
private class ScopeContent(val text: String, val source: String, val words: Int)

/** The one request or result the page is showing. */
private sealed interface StudyOutcome {
    val title: String

    data class Working(override val title: String, val partial: String = "") : StudyOutcome
    data class Failed(override val title: String, val message: String, val retry: () -> Unit) : StudyOutcome
    /** [cutShort] says why the answer stops early; [carryOn] asks for the rest. */
    data class Note(
        override val title: String,
        val text: String,
        val cutShort: String? = null,
        val carryOn: (() -> Unit)? = null
    ) : StudyOutcome
    data class Cards(override val title: String, val setName: String, val cards: List<Flashcard>) : StudyOutcome
    data class Quiz(override val title: String, val quiz: QuizSet) : StudyOutcome
}

/*
 * Study with AI. Three choices, top to bottom: which text, which AI, what to make.
 *   [ Page 42 | Section | Book | More v ]
 *   [ Answer with          Gemini in Vern > ]
 *   [ Flashcards > / Quiz > / Summary > / Explain > / Study guide > ]
 *   [ Ask a question about this text      ➤ ]
 *           Paste a reply from an AI
 * Every task and the question box use the same AI. Answers made in Vern open in a sheet;
 * answers from another app come back through one paste button.
 */
@Composable
internal fun StudyWithAiScreen(
    document: ReaderDocument,
    currentIndex: Int,
    askAiSettings: AskAiSettings,
    onDismiss: () -> Unit,
    onSendToAiApp: (AiPromptType, String, AiPromptScope, IntRange?, AskAiSettings) -> Boolean,
    onCopyText: (String, String) -> Unit,
    onSaveAiResultAsNote: (String, (Boolean) -> Unit) -> Unit,
    onImportFlashcards: (String, List<Flashcard>) -> Unit,
    onGenerateInAppFlashcards: (String, Int, (String) -> Unit, (List<Flashcard>) -> Unit) -> Unit,
    onGenerateInAppQuiz: (String, Int, String, (String) -> Unit, (QuizSet) -> Unit) -> Unit,
    onGenerateInAppText: (AiPromptType, String, String, String, (String) -> Unit, (StudyAnswerEnd) -> Unit) -> Unit,
    onSaveQuiz: (QuizSet) -> Unit,
    onRecordQuizScore: (String, Int) -> Unit,
    onOpenStudyHub: () -> Unit,
    onCancelGeneration: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    DisposableEffect(Unit) { onDispose { onCancelGeneration() } }

    // ---- Which text ----
    val pageCount = document.pageCount.coerceAtLeast(1)
    val safeIndex = if (document.chunks.isEmpty()) 0 else currentIndex.coerceIn(0, document.chunks.lastIndex)
    val currentPage by produceState<Int?>(null, document, currentIndex) {
        value = withContext(Dispatchers.Default) {
            ReaderTextModelCache.get(document.id, document.rawText, document.pageCount)
                .sentences.getOrNull(currentIndex)?.pageNumber?.coerceAtLeast(1) ?: 1
        }
    }
    var selectedScope by rememberSaveable { mutableStateOf(AiPromptScope.CURRENT_PAGE) }
    var firstPage by rememberSaveable { mutableStateOf("") }
    var lastPage by rememberSaveable { mutableStateOf("") }
    val pageRange = if (selectedScope == AiPromptScope.CUSTOM_PAGE_RANGE) {
        explicitStudyPageRange(firstPage, lastPage, pageCount)
    } else null
    val content by produceState<ScopeContent?>(null, document, currentIndex, selectedScope, pageRange) {
        value = null
        value = withContext(Dispatchers.Default) {
            val sentences = AiPromptLauncher.getSelectedSentences(document, currentIndex, selectedScope, pageRange)
            ScopeContent(
                AiPromptLauncher.buildMarkdownForSentences(sentences),
                studySource(sentences),
                sentences.sumOf { sentence -> sentence.text.split(' ', '\n', '\t').count { it.isNotBlank() } }
            )
        }
    }
    val scopeText = content?.text.orEmpty()
    val hasBookFile by produceState(false, document.id) {
        value = withContext(Dispatchers.IO) { bookAttachment(context, document.id) != null }
    }
    val pageLabel = menuString(R.string.study_with_page, currentPage?.let { localizedUiValue(it) } ?: "…")
    val scopeLabel = when (selectedScope) {
        AiPromptScope.CURRENT_PAGE -> pageLabel
        AiPromptScope.CURRENT_SENTENCE -> menuString(R.string.study_with_sentence)
        AiPromptScope.CURRENT_SECTION -> menuString(R.string.study_with_section)
        AiPromptScope.WHOLE_DOCUMENT -> menuString(R.string.study_with_book)
        AiPromptScope.CUSTOM_PAGE_RANGE -> pageRange?.let {
            menuString(R.string.study_with_pages, localizedUiValue(it.first), localizedUiValue(it.last))
        } ?: menuString(R.string.study_with_choose_pages)
    }
    val resultName = "${document.title} - $scopeLabel"

    // ---- Which AI ----
    val prefs = remember(context) { context.getSharedPreferences("study_with_ai", Context.MODE_PRIVATE) }
    var showKeySetup by remember { mutableStateOf(false) }
    var showPicker by remember { mutableStateOf(false) }
    val hasKey = remember(showKeySetup) { GeminiStudyService.hasApiKey(context) }
    val providerLabel = remember(showKeySetup) { GeminiStudyService.getProvider(context).label }
    val defaultAssistant = askAiSettings.assistantId.takeIf { id -> aiAssistantOptions.any { it.id == id } } ?: CHOOSE_EACH_TIME
    var savedChoice by remember { mutableStateOf(prefs.getString("answer_with", null)) }
    val answerWith = when (val choice = savedChoice) {
        null -> if (hasKey) ANSWER_IN_VERN else defaultAssistant
        ANSWER_IN_VERN -> if (hasKey) choice else defaultAssistant
        else -> choice.takeIf { id -> aiAssistantOptions.any { it.id == id } } ?: defaultAssistant
    }
    val inVern = answerWith == ANSWER_IN_VERN
    val assistant = aiAssistantOptions.firstOrNull { it.id == answerWith } ?: aiAssistantOptions.first()
    val answerWithLabel = if (inVern) menuString(R.string.study_with_in_vern, providerLabel)
        else localizedCatalogLabel(assistant.label)
    fun chooseAnswerWith(id: String) {
        savedChoice = id
        prefs.edit().putString("answer_with", id).apply()
    }

    // ---- What comes back ----
    var outcome by remember { mutableStateOf<StudyOutcome?>(null) }
    var showOutcome by remember { mutableStateOf(false) }
    // Bumped for every request and when one is stopped, so a late callback is ignored.
    var requestId by remember { mutableIntStateOf(0) }
    var question by rememberSaveable { mutableStateOf("") }
    var waitingForReply by rememberSaveable { mutableStateOf(false) }
    var requestedType by rememberSaveable { mutableStateOf<AiPromptType?>(null) }
    var pasteMessage by remember { mutableStateOf<Int?>(null) }
    var showPasteSheet by remember { mutableStateOf(false) }
    var lastPasted by remember { mutableStateOf<Pair<String, StudyOutcome>?>(null) }
    var practiceDeck by remember { mutableStateOf<Pair<String, List<Flashcard>>?>(null) }
    var practiceQuiz by remember { mutableStateOf<QuizSet?>(null) }
    var practiceQuestions by remember { mutableStateOf<List<QuizQuestion>>(emptyList()) }
    val working = outcome is StudyOutcome.Working
    val ready = scopeText.isNotBlank() && !working

    fun askInVern(type: AiPromptType, title: String, focus: String, source: String, name: String, writtenSoFar: String = "") {
        val id = ++requestId
        outcome = StudyOutcome.Working(title, writtenSoFar)
        showOutcome = true
        fun finish(result: StudyOutcome) {
            if (id == requestId) outcome = result
        }
        val fail = { message: String ->
            finish(StudyOutcome.Failed(title, message) { askInVern(type, title, focus, source, name) })
        }
        when (type) {
            AiPromptType.FLASHCARDS -> onGenerateInAppFlashcards(source, CARD_COUNT, fail) { cards ->
                if (id == requestId) {
                    onImportFlashcards(name, cards)
                    finish(StudyOutcome.Cards(title, name, cards))
                }
            }
            AiPromptType.QUIZ -> onGenerateInAppQuiz(source, QUESTION_COUNT, name, fail) { quiz ->
                if (id == requestId) {
                    onSaveQuiz(quiz)
                    finish(StudyOutcome.Quiz(title, quiz))
                }
            }
            else -> onGenerateInAppText(
                type, source, focus, writtenSoFar,
                { partial -> if (id == requestId) outcome = StudyOutcome.Working(title, partial) },
                { end ->
                    when (end) {
                        is StudyAnswerEnd.Done -> {
                            if (id == requestId && type == AiPromptType.CUSTOM) question = ""
                            finish(StudyOutcome.Note(title, end.text))
                        }
                        is StudyAnswerEnd.CutShort -> finish(StudyOutcome.Note(title, end.text, end.reason) {
                            askInVern(type, title, focus, source, name, end.text)
                        })
                        is StudyAnswerEnd.Failed -> fail(end.reason)
                    }
                }
            )
        }
    }

    fun askAnotherApp(type: AiPromptType, customQuestion: String) {
        val packageName = assistant.packageNames.firstOrNull { it.isNotBlank() && isPackageInstalled(context, it) }
        // A browser cannot be handed a file, so a long book goes through the share menu instead.
        val sendsBookFile = selectedScope == AiPromptScope.WHOLE_DOCUMENT && hasBookFile
        val sent = if (assistant.id == CHOOSE_EACH_TIME || packageName != null ||
            (sendsBookFile && scopeText.length > AiPromptLauncher.PROMPT_TEXT_LIMIT)) {
            onSendToAiApp(
                type, customQuestion, selectedScope, pageRange,
                askAiSettings.copy(
                    assistantId = if (packageName != null) assistant.id else CHOOSE_EACH_TIME,
                    assistantLabel = assistant.label,
                    packageName = packageName.orEmpty()
                )
            )
        } else {
            val prompt = AiPromptLauncher.buildPrompt(document.title, document.chunks, safeIndex, type, customQuestion, selectedScope)
            AiPromptLauncher.openOnWeb(context, assistant, "$prompt\n\n$scopeText")
        }
        if (sent) {
            waitingForReply = true
            requestedType = type
            pasteMessage = null
        }
    }

    fun start(type: AiPromptType, title: String, focus: String = "") {
        if (!ready) return
        if (!inVern) {
            askAnotherApp(type, focus)
            return
        }
        val about = focus.ifBlank {
            if (type == AiPromptType.EXPLAIN_SECTION) document.chunks.getOrNull(safeIndex).orEmpty() else ""
        }
        askInVern(type, title, about, content?.source.orEmpty(), resultName)
    }

    fun copyPrompt(type: AiPromptType) {
        val prompt = AiPromptLauncher.buildPrompt(document.title, document.chunks, safeIndex, type, scope = selectedScope)
        val full = "$prompt\n\n$scopeText"
        onCopyText("Vern AI prompt", if (full.length <= AiPromptLauncher.PROMPT_TEXT_LIMIT) full else prompt)
        waitingForReply = true
        requestedType = type
    }

    val answerTitle = menuString(R.string.study_ai_answer_title)
    val cardsTitle = menuString(R.string.ui_flashcards)
    val quizTitle = menuString(R.string.study_with_quiz)

    /** Returns false when the text was not a usable reply. */
    suspend fun useReply(text: String?): Boolean {
        val reply = withContext(Dispatchers.Default) { readStudyReply(text, requestedType) }
        pasteMessage = null
        val name = resultName
        // Pasting the same reply twice shows it again without saving a second copy.
        val pasted = lastPasted?.takeIf { it.first == text }?.second ?: when (reply) {
            StudyReply.Unusable -> return false
            StudyReply.OwnPrompt -> {
                pasteMessage = R.string.study_with_copy_reply_first
                return true
            }
            is StudyReply.Cards -> {
                onImportFlashcards(name, reply.cards)
                StudyOutcome.Cards(cardsTitle, name, reply.cards)
            }
            is StudyReply.Quiz -> {
                val quiz = QuizSet(title = name, documentId = document.id.orEmpty(), questions = reply.questions)
                onSaveQuiz(quiz)
                StudyOutcome.Quiz(quizTitle, quiz)
            }
            is StudyReply.Note -> StudyOutcome.Note(answerTitle, reply.text)
        }
        // The pasted reply replaces whatever Vern was still writing.
        if (outcome is StudyOutcome.Working) onCancelGeneration()
        requestId++
        outcome = pasted
        lastPasted = text.orEmpty() to pasted
        requestedType = null
        waitingForReply = false
        showOutcome = true
        return true
    }

    fun pasteReply() {
        scope.launch {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val text = runCatching {
                clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
            }.getOrNull()
            if (!useReply(text)) showPasteSheet = true
        }
    }

    VernDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        val scheme = MaterialTheme.colorScheme
        VernDialogBars(scheme.background)
        Surface(Modifier.fillMaxSize().testTag("study-with-ai"), color = scheme.background) {
            CompositionLocalProvider(LocalVernCardBase provides scheme.background) {
                Column(Modifier.fillMaxSize().safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.centredContent()) {
                    StudyTopBar(
                        bookTitle = document.title,
                        canCopyPrompt = scopeText.isNotBlank(),
                        onBack = onDismiss,
                        onOpenStudyHub = { onDismiss(); onOpenStudyHub() },
                        onOpenKeySetup = { showKeySetup = true },
                        onCopyPrompt = ::copyPrompt
                    )
                    }
                    Column(
                        modifier = Modifier
                            .widthIn(max = com.veritas.reader.ui.kit.ContentWidth)
                            .fillMaxWidth()
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp)
                            .padding(top = 8.dp, bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SheetLabel(menuString(R.string.study_with_use_text))
                        ScopePicker(
                            main = listOf(
                                AiPromptScope.CURRENT_PAGE to pageLabel,
                                AiPromptScope.CURRENT_SECTION to menuString(R.string.study_with_section),
                                AiPromptScope.WHOLE_DOCUMENT to menuString(R.string.study_with_book)
                            ),
                            more = listOf(
                                AiPromptScope.CURRENT_SENTENCE to menuString(R.string.study_with_sentence),
                                AiPromptScope.CUSTOM_PAGE_RANGE to menuString(R.string.study_with_choose_pages)
                            ),
                            selected = selectedScope,
                            selectedLabel = scopeLabel,
                            onSelect = { choice ->
                                if (choice == AiPromptScope.CUSTOM_PAGE_RANGE && firstPage.isBlank() && lastPage.isBlank()) {
                                    val page = (currentPage ?: 1).coerceIn(1, pageCount)
                                    firstPage = page.toString()
                                    lastPage = (page + 2).coerceAtMost(pageCount).toString()
                                }
                                selectedScope = choice
                            }
                        )
                        if (selectedScope == AiPromptScope.CUSTOM_PAGE_RANGE) {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                PageField(firstPage, menuString(R.string.ui_from_page), pageRange == null, ImeAction.Next,
                                    Modifier.weight(1f)) { firstPage = it }
                                PageField(lastPage, menuString(R.string.ui_to_page), pageRange == null, ImeAction.Done,
                                    Modifier.weight(1f)) { lastPage = it }
                            }
                        }
                        ScopeStatus(
                            content = content,
                            badRange = selectedScope == AiPromptScope.CUSTOM_PAGE_RANGE && pageRange == null,
                            pageCount = pageCount,
                            note = when {
                                inVern -> R.string.study_with_long_text.takeIf { scopeText.length > AI_STUDY_EXCERPT_LIMIT }
                                selectedScope == AiPromptScope.WHOLE_DOCUMENT && hasBookFile -> R.string.study_with_book_file
                                else -> null
                            }
                        )

                        SheetGroup {
                            SheetOption(
                                title = menuString(R.string.study_with_answer_with),
                                subtitle = answerWithLabel,
                                icon = if (inVern) Icons.Outlined.AutoAwesome else aiAssistantIcon(assistant.id),
                                modifier = Modifier.testTag("study-answer-with"),
                                onClick = { showPicker = true }
                            ) { SheetChevron() }
                        }

                        outcome?.takeIf { !showOutcome }?.let { current ->
                            SheetGroup {
                                SheetOption(
                                    title = current.title,
                                    subtitle = menuString(when (current) {
                                        is StudyOutcome.Working -> R.string.study_with_working
                                        is StudyOutcome.Failed -> R.string.study_with_failed
                                        else -> R.string.study_with_ready
                                    }),
                                    modifier = Modifier.testTag("study-open-result"),
                                    onClick = { showOutcome = true }
                                ) {
                                    if (current is StudyOutcome.Working) {
                                        CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                                    } else SheetChevron()
                                }
                            }
                        }

                        if (waitingForReply) {
                            val label = menuString(R.string.study_with_paste_ready)
                            SheetTile(
                                modifier = Modifier.fillMaxWidth().testTag("study-paste-ready"),
                                label = label,
                                onClick = ::pasteReply,
                                selected = true
                            ) {
                                Text(label, style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
                            }
                        }
                        pasteMessage?.let { message ->
                            Text(
                                menuString(message),
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.onSurfaceVariant,
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                            )
                        }

                        Spacer(Modifier.height(4.dp))
                        SheetLabel(menuString(R.string.study_with_make))
                        SheetGroup {
                            StudyTask.entries.forEach { task ->
                                val title = menuString(task.title)
                                SheetOption(
                                    title = title,
                                    subtitle = when {
                                        inVern && task == StudyTask.FLASHCARDS ->
                                            menuString(R.string.study_with_cards_count, localizedUiValue(CARD_COUNT))
                                        inVern && task == StudyTask.QUIZ ->
                                            menuString(R.string.study_with_quiz_count, localizedUiValue(QUESTION_COUNT))
                                        else -> menuString(task.hint)
                                    },
                                    icon = task.icon,
                                    enabled = ready,
                                    modifier = Modifier.testTag("study-task-${task.name}"),
                                    onClick = { start(task.type, title) }
                                ) {
                                    if (inVern) SheetChevron() else LeavesVernIcon()
                                }
                            }
                        }

                        QuestionField(
                            value = question,
                            enabled = ready,
                            onValueChange = { question = it.take(5_000) },
                            onSend = { start(AiPromptType.CUSTOM, answerTitle, question.trim()) }
                        )

                        if (!waitingForReply) {
                            TextButton(
                                onClick = ::pasteReply,
                                modifier = Modifier.align(Alignment.CenterHorizontally).testTag("study-paste")
                            ) { Text(menuString(R.string.study_with_paste)) }
                        }
                    }
                }
            }
        }

        if (showPicker) {
            AnswerWithSheet(
                selected = answerWith,
                hasKey = hasKey,
                providerLabel = providerLabel,
                onSelect = ::chooseAnswerWith,
                onOpenKeySetup = { showKeySetup = true },
                onDismiss = { showPicker = false }
            )
        }
        val current = outcome
        if (showOutcome && current != null) {
            OutcomeSheet(
                outcome = current,
                onHide = { showOutcome = false },
                onStop = {
                    requestId++
                    onCancelGeneration()
                    outcome = null
                    showOutcome = false
                },
                onSaveNote = onSaveAiResultAsNote,
                onCopy = onCopyText,
                onPractiseCards = { practiceDeck = current.title to it },
                onPractiseQuiz = { practiceQuestions = it.questions; practiceQuiz = it }
            )
        }
        if (showPasteSheet) {
            PasteReplySheet(
                onUse = { text -> scope.launch { useReply(text) } },
                onDismiss = { showPasteSheet = false }
            )
        }
        if (showKeySetup) {
            GeminiApiKeyDialog(onDismiss = {
                val hadKey = hasKey
                showKeySetup = false
                // Adding a first key is a clear sign they want answers inside Vern.
                if (!hadKey && GeminiStudyService.hasApiKey(context)) chooseAnswerWith(ANSWER_IN_VERN)
            })
        }
        practiceDeck?.let { (title, cards) ->
            FlashcardViewerDialog(
                setName = title,
                cards = remember(cards) {
                    cards.mapIndexed { index, card ->
                        FlashcardProgress(
                            id = "${document.id.orEmpty()}_card_$index",
                            documentId = document.id.orEmpty(),
                            front = card.front,
                            back = card.back,
                            setName = title,
                            page = card.page ?: 0
                        )
                    }
                },
                onRate = { _, _, finish -> finish(true) },
                onDeleteCard = {},
                practiceOnly = true,
                onDismiss = { practiceDeck = null }
            )
        }
        practiceQuiz?.let { quiz ->
            QuizPlayerDialog(
                questions = practiceQuestions,
                quizTitle = quiz.title,
                quizId = quiz.id,
                onQuestionsChange = { updated ->
                    practiceQuestions = updated
                    DocumentRepository(context).loadAllQuizzes().firstOrNull { it.id == quiz.id }
                        ?.let { onSaveQuiz(it.copy(questions = updated)) }
                },
                onSaveScore = { score -> onRecordQuizScore(quiz.id, score) },
                onMakeCards = { cards -> onImportFlashcards(quiz.title, cards) },
                onDismiss = { practiceQuiz = null }
            )
        }
    }
}

@Composable
private fun StudyTopBar(
    bookTitle: String,
    canCopyPrompt: Boolean,
    onBack: () -> Unit,
    onOpenStudyHub: () -> Unit,
    onOpenKeySetup: () -> Unit,
    onCopyPrompt: (AiPromptType) -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    var choosingPrompt by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, menuString(R.string.ui_back))
        }
        Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
            Text(menuString(R.string.study_ai_workspace), style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() })
            Text(bookTitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box {
            IconButton(onClick = { choosingPrompt = false; menuOpen = true }, modifier = Modifier.testTag("study-more")) {
                Icon(Icons.Outlined.Pending, menuString(R.string.ui_more_options_86c0a35))
            }
            DropdownMenu(menuOpen, { menuOpen = false }) {
                if (choosingPrompt) {
                    StudyTask.entries.forEach { task ->
                        DropdownMenuItem(
                            text = { Text(menuString(task.title)) },
                            onClick = { menuOpen = false; onCopyPrompt(task.type) }
                        )
                    }
                } else {
                    DropdownMenuItem(
                        text = { Text(menuString(R.string.ui_study_hub)) },
                        onClick = { menuOpen = false; onOpenStudyHub() }
                    )
                    DropdownMenuItem(
                        text = { Text(menuString(R.string.study_with_change_key)) },
                        onClick = { menuOpen = false; onOpenKeySetup() }
                    )
                    DropdownMenuItem(
                        text = { Text(menuString(R.string.study_with_copy_prompt)) },
                        enabled = canCopyPrompt,
                        trailingIcon = { SheetChevron() },
                        onClick = { choosingPrompt = true }
                    )
                }
            }
        }
    }
}

@Composable
internal fun SheetLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.semantics { heading() }
    )
}

/** A joined row of choices, with the less common ones behind More. */
@Composable
internal fun <T> ScopePicker(
    main: List<Pair<T, String>>,
    more: List<Pair<T, String>>,
    selected: T,
    /** Shown on the More tile while one of its choices is selected. */
    selectedLabel: String,
    onSelect: (T) -> Unit
) {
    var moreOpen by remember { mutableStateOf(false) }
    SheetTiles {
        Row(horizontalArrangement = Arrangement.spacedBy(SheetSeam)) {
            main.forEach { (choice, label) ->
                ScopeTile(label, selected == choice, Modifier.weight(1f).testTag("scope-$choice")) { onSelect(choice) }
            }
            Box(Modifier.weight(1.15f)) {
                val inMore = more.any { it.first == selected }
                ScopeTile(
                    if (inMore) selectedLabel else menuString(R.string.study_with_more),
                    inMore, Modifier.fillMaxWidth().testTag("scope-more"), opensMenu = true
                ) { moreOpen = true }
                DropdownMenu(moreOpen, { moreOpen = false }) {
                    more.forEach { (choice, label) ->
                        DropdownMenuItem(text = { Text(label) }, onClick = { moreOpen = false; onSelect(choice) })
                    }
                }
            }
        }
    }
}

@Composable
private fun ScopeTile(label: String, isSelected: Boolean, modifier: Modifier, opensMenu: Boolean = false, onClick: () -> Unit) {
    SheetTile(
        modifier = modifier.semantics { selected = isSelected },
        label = label,
        onClick = onClick,
        shape = RoundedCornerShape(SheetTileInnerCorner),
        selected = isSelected
    ) {
        Row(Modifier.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false))
            if (opensMenu) Icon(Icons.Filled.ArrowDropDown, null, Modifier.size(20.dp))
        }
    }
}

@Composable
internal fun PageField(
    value: String,
    label: String,
    isError: Boolean,
    imeAction: ImeAction,
    modifier: Modifier,
    onValueChange: (String) -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = { onValueChange(it.filter(Char::isDigit).take(6)) },
        label = { Text(label) },
        singleLine = true,
        isError = isError,
        colors = vernTextFieldColors(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = imeAction),
        modifier = modifier
    )
}

@Composable
private fun ScopeStatus(content: ScopeContent?, badRange: Boolean, pageCount: Int, note: Int?) {
    val scheme = MaterialTheme.colorScheme
    val problem = when {
        badRange -> menuString(R.string.study_with_pages_error, localizedUiValue(pageCount))
        content != null && content.text.isBlank() -> menuString(R.string.study_ai_empty_scope)
        else -> null
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            problem ?: content?.let { menuString(R.string.study_with_words, localizedUiValue(it.words)) } ?: "…",
            style = MaterialTheme.typography.bodyMedium,
            color = if (problem != null) scheme.error else scheme.onSurfaceVariant
        )
        if (problem == null && note != null) {
            Text(menuString(note), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
        }
    }
}

/** One row of a joined card: icon, title, plain-language line, and whatever sits at the end. */
@Composable
internal fun SheetOption(
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    trailing: @Composable () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .sheetRow()
            .clickable(enabled = enabled, onClick = onClick)
            .heightIn(min = 64.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .graphicsLayer { alpha = if (enabled) 1f else .45f },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(24.dp), tint = scheme.primary)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = scheme.onSurface)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
        }
        trailing()
    }
}

@Composable
private fun LeavesVernIcon() {
    Icon(Icons.AutoMirrored.Filled.OpenInNew, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun QuestionField(value: String, enabled: Boolean, onValueChange: (String) -> Unit, onSend: () -> Unit) {
    val focus = LocalFocusManager.current
    val canSend = enabled && value.isNotBlank()
    fun send() {
        if (canSend) {
            focus.clearFocus()
            onSend()
        }
    }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = { Text(menuString(R.string.study_with_ask)) },
        maxLines = 5,
        colors = vernTextFieldColors(),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send),
        keyboardActions = KeyboardActions(onSend = { send() }),
        trailingIcon = {
            IconButton(onClick = ::send, enabled = canSend, modifier = Modifier.testTag("study-send-question")) {
                Icon(Icons.AutoMirrored.Filled.Send, menuString(R.string.study_with_send),
                    tint = MaterialTheme.colorScheme.primary.copy(alpha = if (canSend) 1f else .38f))
            }
        },
        modifier = Modifier.fillMaxWidth().testTag("study-question")
    )
}

/** Every AI in one list: the one inside Vern first, then the other apps. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AnswerWithSheet(
    selected: String,
    hasKey: Boolean,
    providerLabel: String,
    onSelect: (String) -> Unit,
    onOpenKeySetup: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    fun closeThen(action: () -> Unit) {
        scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss(); action() }
    }
    val installed = remember {
        aiAssistantOptions.filter { option ->
            option.packageNames.any { it.isNotBlank() && isPackageInstalled(context, it) }
        }.map { it.id }.toSet()
    }
    val others = remember(installed) {
        aiAssistantOptions.filter { it.id != CHOOSE_EACH_TIME }.sortedByDescending { it.id in installed } +
            aiAssistantOptions.filter { it.id == CHOOSE_EACH_TIME }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = MaterialTheme.colorScheme.surface) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 20.dp)
                .testTag("study-answer-with-sheet"),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(menuString(R.string.study_with_answer_with), style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() })
            SheetGroup {
                if (hasKey) {
                    SheetOption(
                        title = menuString(R.string.study_with_in_vern, providerLabel),
                        subtitle = menuString(R.string.study_with_in_vern_hint),
                        icon = Icons.Outlined.AutoAwesome,
                        modifier = Modifier.semantics { this.selected = selected == ANSWER_IN_VERN },
                        onClick = { closeThen { onSelect(ANSWER_IN_VERN) } }
                    ) { RadioButton(selected = selected == ANSWER_IN_VERN, onClick = null) }
                    SheetRow(menuString(R.string.study_with_change_key), onClick = { closeThen(onOpenKeySetup) }) { SheetChevron() }
                } else {
                    SheetOption(
                        title = menuString(R.string.study_with_setup),
                        subtitle = menuString(R.string.study_with_setup_hint),
                        icon = Icons.Outlined.AutoAwesome,
                        onClick = { closeThen(onOpenKeySetup) }
                    ) { SheetChevron() }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SheetLabel(menuString(R.string.study_with_other_apps))
                SheetGroup {
                    others.forEach { option ->
                        val isSelected = selected == option.id
                        SheetOption(
                            title = localizedCatalogLabel(option.label),
                            subtitle = if (option.id == CHOOSE_EACH_TIME || option.id in installed) null
                                else menuString(R.string.study_with_opens_browser),
                            icon = aiAssistantIcon(option.id),
                            modifier = Modifier.semantics { this.selected = isSelected },
                            onClick = { closeThen { onSelect(option.id) } }
                        ) { RadioButton(selected = isSelected, onClick = null) }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OutcomeSheet(
    outcome: StudyOutcome,
    onHide: () -> Unit,
    onStop: () -> Unit,
    onSaveNote: (String, (Boolean) -> Unit) -> Unit,
    onCopy: (String, String) -> Unit,
    onPractiseCards: (List<Flashcard>) -> Unit,
    onPractiseQuiz: (QuizSet) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme
    fun closeThen(action: () -> Unit) {
        scope.launch { sheetState.hide() }.invokeOnCompletion { onHide(); action() }
    }
    // Swiping the sheet away only hides it: the page keeps a row that opens it again.
    ModalBottomSheet(onDismissRequest = onHide, sheetState = sheetState, containerColor = scheme.surface) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 20.dp).testTag("study-result-sheet"),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column {
                Text(outcome.title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                val status = when (outcome) {
                    is StudyOutcome.Working -> menuString(R.string.study_with_working)
                    is StudyOutcome.Failed -> menuString(R.string.study_with_failed)
                    is StudyOutcome.Note -> null
                    is StudyOutcome.Cards, is StudyOutcome.Quiz -> menuString(R.string.study_with_saved_hub)
                }
                if (status != null) {
                    Text(status, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                }
            }
            Column(
                Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                when (outcome) {
                    is StudyOutcome.Working ->
                        if (outcome.partial.isBlank()) {
                            Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator()
                            }
                        } else AnswerText(outcome.partial)
                    is StudyOutcome.Failed -> Text(outcome.message, style = MaterialTheme.typography.bodyLarge)
                    is StudyOutcome.Note -> AnswerText(outcome.text)
                    is StudyOutcome.Cards -> SheetGroup {
                        outcome.cards.forEach { card -> ResultItem(card.front, card.back) }
                    }
                    // Questions only: showing the answers here would spoil the quiz.
                    is StudyOutcome.Quiz -> SheetGroup {
                        outcome.quiz.questions.forEach { ResultItem(it.question, null) }
                    }
                }
                if (outcome !is StudyOutcome.Working && outcome !is StudyOutcome.Failed) {
                    Text(menuString(R.string.study_with_check), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                }
            }
            when (outcome) {
                is StudyOutcome.Working -> FilledTonalButton(
                    onClick = onStop,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("study-stop")
                ) { Text(menuString(R.string.ui_stop)) }
                is StudyOutcome.Failed -> Button(
                    onClick = outcome.retry,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)
                ) { Text(menuString(R.string.ui_retry)) }
                is StudyOutcome.Note -> {
                    var saving by remember(outcome) { mutableStateOf(false) }
                    var saved by remember(outcome) { mutableStateOf<Boolean?>(null) }
                    if (saved == false) {
                        Text(menuString(R.string.study_ai_note_save_failed), color = scheme.error, style = MaterialTheme.typography.bodyMedium)
                    }
                    outcome.cutShort?.let { reason ->
                        Text(reason, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                        outcome.carryOn?.let { carryOn ->
                            FilledTonalButton(
                                onClick = carryOn,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("study-continue")
                            ) { Text(menuString(R.string.study_with_continue)) }
                        }
                    }
                    ResultActions(
                        primary = menuString(if (saved == true) R.string.study_with_saved_notes else R.string.study_with_save_notes),
                        primaryEnabled = !saving && saved != true,
                        onPrimary = {
                            saving = true
                            onSaveNote(outcome.text) { success -> saving = false; saved = success }
                        },
                        onCopy = { onCopy(outcome.title, outcome.text) }
                    )
                }
                is StudyOutcome.Cards -> ResultActions(
                    primary = menuString(R.string.study_with_practise),
                    onPrimary = { closeThen { onPractiseCards(outcome.cards) } },
                    onCopy = { onCopy(outcome.title, outcome.cards.joinToString("\n\n") { "Q: ${it.front}\nA: ${it.back}" }) }
                )
                is StudyOutcome.Quiz -> ResultActions(
                    primary = menuString(R.string.study_with_practise),
                    onPrimary = { closeThen { onPractiseQuiz(outcome.quiz) } },
                    onCopy = {
                        onCopy(outcome.title, outcome.quiz.questions.joinToString("\n\n") { item ->
                            "Q: ${item.question}\n" +
                                item.options.mapIndexed { index, option -> "${'A' + index}) $option" }.joinToString("\n") +
                                "\nAnswer: ${item.answer}\nExplanation: ${item.explanation}"
                        })
                    }
                )
            }
        }
    }
}

@Composable
private fun AnswerText(text: String) {
    Text(remember(text) { renderMarkdown(text) }, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
}

@Composable
private fun ResultItem(title: String, detail: String?) {
    Column(
        Modifier.fillMaxWidth().sheetRow().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
        if (!detail.isNullOrBlank()) {
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ResultActions(primary: String, onPrimary: () -> Unit, onCopy: () -> Unit, primaryEnabled: Boolean = true) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Button(
            onClick = onPrimary,
            enabled = primaryEnabled,
            modifier = Modifier.weight(1f).heightIn(min = 50.dp).testTag("study-result-primary")
        ) { Text(primary) }
        FilledTonalButton(
            onClick = onCopy,
            modifier = Modifier.heightIn(min = 50.dp)
        ) { Text(menuString(R.string.ui_copy)) }
    }
}

/** Fallback when the clipboard is empty or unreadable: paste by hand. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PasteReplySheet(onUse: (String) -> Unit, onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var draft by rememberSaveable { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = MaterialTheme.colorScheme.surface) {
        Column(
            Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 20.dp)
                .testTag("study-paste-sheet"),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(menuString(R.string.study_with_paste), style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() })
            val tooLong = draft.trim().length > com.veritas.reader.STUDY_REPLY_LIMIT
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                label = { Text(menuString(R.string.study_with_paste_field)) },
                supportingText = { Text(menuString(R.string.study_with_paste_hint)) },
                isError = tooLong,
                minLines = 5,
                maxLines = 10,
                colors = vernTextFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = {
                    val text = draft
                    scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss(); onUse(text) }
                },
                enabled = draft.isNotBlank() && !tooLong,
                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)
            ) { Text(menuString(R.string.study_with_paste_use)) }
        }
    }
}
