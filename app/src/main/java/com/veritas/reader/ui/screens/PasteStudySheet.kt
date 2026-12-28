package com.veritas.reader.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.veritas.reader.CardImport
import com.veritas.reader.Flashcard
import com.veritas.reader.FlashcardSet
import com.veritas.reader.QuizSet
import com.veritas.reader.R
import com.veritas.reader.ResourceLimits
import com.veritas.reader.SavedDocument
import com.veritas.reader.StudyPaste
import com.veritas.reader.ui.kit.Button
import com.veritas.reader.ui.kit.FilledTonalButton
import com.veritas.reader.ui.kit.OutlinedTextField
import com.veritas.reader.ui.kit.TextButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class PastePage { INPUT, CHECK, CARD, DECK, BOOK }

/**
 * One way in for flash cards and quizzes: paste them, open a file, or write a card by hand. Vern says
 * what it found and which lines it could not read before anything is saved.
 */
@Composable
internal fun PasteStudySheet(
    quizFirst: Boolean,
    decks: List<FlashcardSet>,
    documents: List<SavedDocument>,
    onImportCards: (CardImport) -> Unit,
    onStartQuiz: (QuizSet) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var page by rememberSaveable { mutableStateOf(PastePage.INPUT) }
    var draft by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue("")) }
    var table by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var deckId by rememberSaveable { mutableStateOf<String?>(null) }
    var bookId by rememberSaveable { mutableStateOf<String?>(null) }
    var asQuiz by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var problem by remember { mutableStateOf<Int?>(null) }
    val found = remember(draft.text, asQuiz, table) { StudyPaste.read(draft.text, asQuiz, table) }
    // Cards as they will be saved: what was read, less those left out, with any corrections.
    var cards by remember(found) { mutableStateOf(found.cards) }
    var left by remember(found) { mutableStateOf(emptySet<Int>()) }
    var editing by remember { mutableStateOf(-1) }

    fun read(text: String, isTable: Boolean = false) {
        problem = null
        if (text.length > StudyPaste.LIMIT) { problem = R.string.paste_too_long; return }
        draft = TextFieldValue(text); table = isTable; asQuiz = null
        val result = StudyPaste.read(text, null, isTable)
        when {
            result.ownRequest -> problem = R.string.study_with_copy_reply_first
            result.cards.isEmpty() && result.questions.isEmpty() -> problem = R.string.paste_nothing_found
            else -> page = PastePage.CHECK
        }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val fileName = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { if (it.moveToFirst()) it.getString(0) else null }.orEmpty()
                    val text = context.contentResolver.openInputStream(uri)!!.use { ResourceLimits.read(it, 4L * StudyPaste.LIMIT) }.toString(Charsets.UTF_8)
                    fileName to text.removePrefix("\uFEFF")
                }
            }.onSuccess { (fileName, text) ->
                if (name.isBlank()) name = fileName.substringBeforeLast('.')
                read(text, isTable = fileName.endsWith(".csv", ignoreCase = true))
            }.onFailure { problem = R.string.paste_file_failed }
        }
    }
    val kept = cards.filterIndexed { i, _ -> i !in left }
    val book = documents.firstOrNull { it.id == bookId }
    val deck = decks.firstOrNull { it.setId == deckId }

    PagedSheet("paste-study-sheet", page, onBack = when (page) {
        PastePage.INPUT -> null
        PastePage.CHECK -> ({ page = PastePage.INPUT })
        else -> ({ page = PastePage.CHECK })
    }, onDismiss = onDismiss, scrolls = page != PastePage.CHECK && page != PastePage.BOOK, footer = when (page) {
        PastePage.INPUT -> if (draft.text.isBlank()) null else ({
            Button({ read(draft.text, table) }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(menuString(R.string.paste_check)) }
        })
        PastePage.CHECK -> ({
            if (found.isQuiz) Button({
                onStartQuiz(QuizSet(title = name.trim().ifBlank { book?.title ?: context.getString(R.string.study_with_quiz) }, documentId = book?.id.orEmpty(), questions = found.questions))
            }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(menuString(R.string.paste_save_quiz)) }
            else Button({
                onImportCards(CardImport(deck?.name ?: name.trim().ifBlank { book?.title ?: context.getString(R.string.ui_untitled_set) }, kept,
                    book?.id ?: deck?.cards?.firstOrNull()?.documentId ?: "pasted", deck?.setId))
                onDismiss()
            }, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = kept.isNotEmpty()) {
                Text(menuPlural(R.plurals.paste_add_cards, kept.size, localizedUiValue(kept.size)))
            }
        })
        else -> null
    }) {
        when (page) {
            PastePage.INPUT -> {
                SheetHeader(menuString(R.string.paste_title), menuString(R.string.paste_about), trailing = {
                    IconButton(onDismiss) { Icon(Icons.Filled.Close, menuString(R.string.ui_cancel)) }
                })
                FilledTonalButton({
                    val clip = (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                        .primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                    if (clip.isBlank()) problem = R.string.paste_clipboard_empty else read(clip)
                }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(menuString(R.string.paste_paste)) }
                OutlinedTextField(draft, { draft = it; problem = null }, Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 260.dp),
                    label = { Text(menuString(R.string.paste_field)) })
                problem?.let { SheetNote(menuString(it), error = true) }
                SheetGroup {
                    SheetItem(menuString(R.string.paste_open_file), menuString(R.string.paste_open_file_detail), leading = { Icon(Icons.Outlined.Folder, null, Modifier.size(22.dp)) },
                        onClick = { open.launch(arrayOf("text/*", "application/csv", "application/json", "application/octet-stream")) })
                    SheetItem(menuString(R.string.paste_write), leading = { Icon(Icons.Outlined.EditNote, null, Modifier.size(22.dp)) },
                        onClick = { editing = -1; page = PastePage.CARD })
                }
                SheetHeading(menuString(R.string.paste_ask_ai))
                SheetGroup {
                    listOf(false to R.string.ui_flashcards, true to R.string.study_with_quiz).let { if (quizFirst) it.reversed() else it }.forEach { (quiz, label) ->
                        var copied by remember { mutableStateOf(false) }
                        SheetItem(menuString(R.string.paste_copy_request, menuString(label)), if (copied) menuString(R.string.paste_request_copied) else null,
                            leading = { Icon(if (copied) Icons.Filled.Check else Icons.Outlined.ContentCopy, null, Modifier.size(22.dp)) }, trailing = null, onClick = {
                                (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Vern", StudyPaste.request(quiz)))
                                copied = true
                            })
                    }
                }
            }
            PastePage.CHECK -> {
                SheetHeader(if (found.isQuiz) menuPlural(R.plurals.paste_found_questions, found.questions.size, localizedUiValue(found.questions.size))
                    else menuPlural(R.plurals.paste_found_cards, cards.size, localizedUiValue(cards.size)), onBack = { page = PastePage.INPUT })
                LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (found.unread.isNotEmpty()) item {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            SheetNote(menuPlural(R.plurals.paste_unread, found.unread.size, localizedUiValue(found.unread.size)), error = true)
                            found.unread.take(3).forEach { line -> SheetNote(menuString(R.string.paste_unread_line, localizedUiValue(line.number), line.text.take(120))) }
                            TextButton({
                                // Back to the text, at the first line in question.
                                val at = draft.text.trimStart().lines().take(found.unread.first().number - 1).sumOf { it.length + 1 } + draft.text.length - draft.text.trimStart().length
                                draft = draft.copy(selection = TextRange(at.coerceIn(0, draft.text.length)))
                                page = PastePage.INPUT
                            }) { Text(menuString(R.string.paste_fix)) }
                        }
                    }
                    if (found.repeated > 0) item { SheetNote(menuPlural(R.plurals.paste_repeated, found.repeated, localizedUiValue(found.repeated))) }
                    item {
                        SheetGroup {
                            if (found.isQuiz || asQuiz == false) SheetSwitchItem(menuString(R.string.paste_is_quiz), null, found.isQuiz) { asQuiz = if (it) null else false }
                            if (!found.isQuiz && decks.isNotEmpty()) SheetItem(menuString(R.string.paste_add_to), deck?.name ?: menuString(R.string.paste_new_deck), onClick = { page = PastePage.DECK })
                            if (documents.isNotEmpty() && deck == null) SheetItem(menuString(R.string.paste_book), book?.title ?: menuString(R.string.paste_no_book), onClick = { page = PastePage.BOOK })
                        }
                    }
                    if (deck == null) item {
                        OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true,
                            label = { Text(menuString(if (found.isQuiz) R.string.paste_quiz_name else R.string.ui_set_name)) }, placeholder = { Text(book?.title.orEmpty()) })
                    }
                    if (found.isQuiz) itemsIndexed(found.questions) { _, q -> FoundItem(q.question, q.answer) }
                    else itemsIndexed(cards) { i, card ->
                        FoundItem(card.front, card.back, out = i in left, onEdit = { editing = i; page = PastePage.CARD }) { left = if (i in left) left - i else left + i }
                    }
                }
            }
            PastePage.CARD -> CardEditor(cards.getOrNull(editing), onBack = { page = if (cards.isEmpty()) PastePage.INPUT else PastePage.CHECK }) { card ->
                if (editing in cards.indices) cards = cards.mapIndexed { i, old -> if (i == editing) card else old } else cards = cards + card
                page = PastePage.CHECK
            }
            PastePage.DECK -> {
                SheetHeader(menuString(R.string.paste_add_to), onBack = { page = PastePage.CHECK })
                SheetGroup {
                    Choice(menuString(R.string.paste_new_deck), deckId == null) { deckId = null; page = PastePage.CHECK }
                    decks.forEach { Choice(it.name, deckId == it.setId) { deckId = it.setId; page = PastePage.CHECK } }
                }
            }
            PastePage.BOOK -> {
                SheetHeader(menuString(R.string.paste_book), onBack = { page = PastePage.CHECK })
                LazyColumn(Modifier.weight(1f, fill = false)) {
                    item { Choice(menuString(R.string.paste_no_book), bookId == null) { bookId = null; page = PastePage.CHECK } }
                    itemsIndexed(documents) { _, doc -> Choice(doc.title, bookId == doc.id) { bookId = doc.id; page = PastePage.CHECK } }
                }
            }
        }
    }
}

@Composable
private fun Choice(text: String, chosen: Boolean, onClick: () -> Unit) =
    SheetItem(text, trailing = if (chosen) ({ Icon(Icons.Filled.Check, null, tint = MaterialTheme.colorScheme.primary) }) else null, onClick = onClick)

/** A card or question that was read. A card left out stays in the list, so it can be put back. */
@Composable
private fun FoundItem(front: String, back: String, out: Boolean = false, onEdit: () -> Unit = {}, onLeave: (() -> Unit)? = null) =
    SheetItem(front, if (out) menuString(R.string.paste_left_out) else back, enabled = !out, onClick = onEdit, trailing = if (onLeave == null) null else ({
        IconButton(onLeave) {
            if (out) Icon(Icons.Filled.Add, menuString(R.string.paste_put_back)) else Icon(Icons.Filled.Close, menuString(R.string.paste_leave_out))
        }
    }))

@Composable
private fun CardEditor(card: Flashcard?, onBack: () -> Unit, onSave: (Flashcard) -> Unit) {
    var front by rememberSaveable { mutableStateOf(card?.front.orEmpty()) }
    var back by rememberSaveable { mutableStateOf(card?.back.orEmpty()) }
    SheetHeader(menuString(if (card == null) R.string.paste_write else R.string.paste_edit_card), onBack = onBack)
    OutlinedTextField(front, { front = it }, Modifier.fillMaxWidth(), label = { Text(menuString(R.string.ui_question)) }, minLines = 2)
    OutlinedTextField(back, { back = it }, Modifier.fillMaxWidth(), label = { Text(menuString(R.string.ui_answer)) }, minLines = 3)
    Button({ onSave(Flashcard(front.trim(), back.trim(), card?.page)) }, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = front.isNotBlank() && back.isNotBlank()) {
        Text(menuString(R.string.ui_save))
    }
}
