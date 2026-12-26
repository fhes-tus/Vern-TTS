package com.veritas.reader

import com.veritas.reader.ui.kit.centredContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Title
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import com.veritas.reader.ui.kit.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.autofill.ContentDataType
import androidx.compose.ui.autofill.FillableData
import androidx.compose.ui.autofill.createFromText
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDataType
import androidx.compose.ui.semantics.fillableData
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.veritas.reader.VernDialog as Dialog
import com.veritas.reader.ui.VeritasMotion
import com.veritas.reader.ui.kit.Button
import com.veritas.reader.ui.kit.DropdownMenu
import com.veritas.reader.ui.kit.FilledTonalButton
import com.veritas.reader.ui.kit.OutlinedTextField
import com.veritas.reader.ui.kit.Surface
import com.veritas.reader.ui.kit.TextButton
import com.veritas.reader.ui.kit.VernMaterial
import com.veritas.reader.ui.kit.dangerTextColors
import com.veritas.reader.ui.screens.RichTextVisualTransformation
import com.veritas.reader.ui.screens.VeritasNoteEditing
import com.veritas.reader.ui.screens.localizedUiValue
import com.veritas.reader.ui.screens.menuString

internal fun textEditorDownloadName(
    document: ReaderDocument,
    target: VeritasTextEditTarget
): String {
    val scope = when (target) {
        is VeritasTextEditTarget.Page -> target.label
        is VeritasTextEditTarget.SentenceRange -> target.label
    }
    val safeTitle = document.title
        .replace(Regex("[^A-Za-z0-9._ -]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
        .take(48)
        .ifBlank { "vern_text" }
    val safeScope = scope
        .replace(Regex("[^A-Za-z0-9._ -]"), " ")
        .replace(Regex("\\s+"), "_")
        .trim('_')
        .ifBlank { "edited" }
    return "${safeTitle}_$safeScope.txt"
}

private fun findSearchMatches(source: String, needle: String): List<Int> = buildList {
    if (needle.isEmpty()) return@buildList
    var cursor = 0
    while (cursor <= source.length - needle.length) {
        val found = source.indexOf(needle, startIndex = cursor, ignoreCase = true)
        if (found < 0) break
        add(found)
        cursor = found + needle.length
    }
}

private val editorPagesSaver = InMemorySaver<SnapshotStateMap<Int, String>>()

/** Android's autofill gets a copy of a field at every change and closes the app when it is above about 1 MB. A book has nothing to fill in. */
private fun Modifier.hiddenFromAutofill(): Modifier = semantics {
    contentDataType = ContentDataType.None
    NothingToFill?.let { fillableData = it }
}
private val NothingToFill = FillableData.createFromText("")

/**
 * Edits the text Vern took out of the file, one page at a time. Pages you change are kept while you
 * move about and are saved together. [target] is a page when opened from the tools, or a few
 * sentences when opened from a selection.
 */
@Composable
internal fun TextEditorDialog(
    document: ReaderDocument,
    text: String,
    target: VeritasTextEditTarget,
    isSaving: Boolean,
    saveError: String?,
    onTextChange: (String) -> Unit,
    onSave: (pages: Map<Int, String>, text: String) -> Unit,
    onDownloadToPhone: () -> Unit,
    onDismiss: () -> Unit
) {
    val model = remember(document.id, document.rawText) {
        ReaderTextModelCache.get(document.id, document.rawText, document.pageCount)
    }
    val wholePages = target is VeritasTextEditTarget.Page
    val sentencesByPage = remember(model) { model.sentences.groupBy { it.pageNumber } }
    val pages = remember(sentencesByPage, target) { if (wholePages) sentencesByPage.keys.sorted() else listOf(0) }
    fun original(page: Int): String = when (target) {
        is VeritasTextEditTarget.Page -> ReaderTextIndex.editorText(sentencesByPage[page].orEmpty())
        is VeritasTextEditTarget.SentenceRange -> ReaderTextIndex.editorText(
            model.sentences.subList(target.startSentenceIndex, target.endSentenceIndexExclusive))
    }

    var page by rememberSaveable { mutableIntStateOf((target as? VeritasTextEditTarget.Page)?.pageNumber ?: 0) }
    val edits = rememberSaveable(saver = editorPagesSaver) { mutableStateMapOf() }
    val originalText = remember(page, model, target) { original(page) }
    var value by remember(page) { mutableStateOf(TextFieldValue(edits[page] ?: originalText)) }
    var undo by remember(page) { mutableStateOf<List<TextFieldValue>>(emptyList()) }
    var redo by remember(page) { mutableStateOf<List<TextFieldValue>>(emptyList()) }
    var typing by remember(page) { mutableStateOf(false) }
    var note by remember(page) { mutableStateOf<Int?>(null) }
    var confirmClose by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }

    LaunchedEffect(page) { if (text != value.text) onTextChange(value.text) }
    fun show(next: TextFieldValue) {
        value = next
        if (next.text == originalText) edits.remove(page) else edits[page] = next.text
        onTextChange(next.text)
    }
    /** A run of typed letters is undone a word at a time; anything else is its own step. */
    fun commit(next: TextFieldValue) {
        if (isSaving) return
        if (next.text == value.text) { if (next.selection != value.selection) typing = false; value = next; return }
        val typed = next.text.length - value.text.length == 1 && next.selection.collapsed &&
            next.text.getOrNull(next.selection.start - 1)?.isLetterOrDigit() == true
        if (!(typed && typing)) undo = (undo + value).takeLast(100)
        typing = typed
        redo = emptyList()
        note = null
        show(next)
    }
    fun step(back: Boolean) {
        val next = (if (back) undo else redo).lastOrNull() ?: return
        if (back) { undo = undo.dropLast(1); redo = (redo + value).takeLast(100) }
        else { redo = redo.dropLast(1); undo = (undo + value).takeLast(100) }
        typing = false
        show(next)
    }
    fun format(action: (TextFieldValue) -> TextFieldValue) { commit(action(value)); focus.requestFocus() }
    fun recase(transform: (String) -> String) {
        val start = value.selection.min; val end = value.selection.max
        if (start == end) { note = R.string.editor_select_first; return }
        val changed = transform(value.text.substring(start, end))
        commit(TextFieldValue(value.text.replaceRange(start, end, changed), TextRange(start, start + changed.length)))
    }
    fun fixLines() {
        val clean = ExtractedTextCleanup.clean(value.text)
        if (clean == value.text) note = R.string.editor_nothing_to_fix
        else commit(TextFieldValue(clean, TextRange(value.selection.start.coerceAtMost(clean.length))))
    }
    fun close() { if (!isSaving) { if (edits.isNotEmpty()) confirmClose = true else onDismiss() } }
    if (confirmClose) VernAlertDialog(
        onDismissRequest = { confirmClose = false },
        title = { Text(menuString(R.string.editor_discard_changes)) },
        confirmButton = { TextButton(onClick = onDismiss, colors = dangerTextColors()) { Text(menuString(R.string.ui_discard)) } },
        dismissButton = { TextButton(onClick = { confirmClose = false }) { Text(menuString(R.string.ui_keep_editing)) } }
    )

    // ---- Find and replace ----
    var finding by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var replacement by rememberSaveable { mutableStateOf("") }
    val matches = remember(value.text, query) { findSearchMatches(value.text, query) }
    var match by remember(page, query) { mutableIntStateOf(-1) }
    var reveal by remember(page) { mutableStateOf<TextFieldValue?>(null) }
    fun goTo(index: Int) {
        if (matches.isEmpty()) return
        match = (index + matches.size) % matches.size
        value = value.copy(selection = TextRange(matches[match], matches[match] + query.length), composition = null)
        reveal = value
    }
    fun replaceOne() {
        if (matches.isEmpty()) return
        val at = matches.getOrNull(match)?.takeIf { value.selection.min == it } ?: matches.firstOrNull { it >= value.selection.min } ?: matches.first()
        commit(TextFieldValue(value.text.replaceRange(at, at + query.length, replacement), TextRange(at + replacement.length)))
        match = -1
        val next = findSearchMatches(value.text, query).firstOrNull { it >= at + replacement.length }
        if (next != null) value = value.copy(selection = TextRange(next, next + query.length))
        reveal = value
    }

    val canSave = edits.isNotEmpty() && when (target) {
        is VeritasTextEditTarget.Page -> edits.values.any { it.isNotBlank() } || edits.size < pages.size
        is VeritasTextEditTarget.SentenceRange -> value.text.isNotBlank() || target.startSentenceIndex > 0 || target.endSentenceIndexExclusive < model.sentences.size
    }

    Dialog(onDismissRequest = ::close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding().centredContent()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = ::close) { Icon(Icons.Filled.Close, menuString(R.string.ui_close)) }
                    Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                        Text(menuString(R.string.editor_title), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(document.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { finding = !finding }) {
                        Icon(Icons.Outlined.Search, menuString(R.string.ui_find_replace),
                            tint = if (finding) VernMaterial.ink() else MaterialTheme.colorScheme.onSurface)
                    }
                    IconButton(onClick = onDownloadToPhone, enabled = !isSaving && value.text.isNotBlank()) {
                        Icon(Icons.Outlined.FileDownload, menuString(R.string.ui_export_text))
                    }
                    Button(onClick = { onSave(edits.toMap(), value.text) }, enabled = !isSaving && canSave,
                        contentPadding = PaddingValues(horizontal = 18.dp), modifier = Modifier.padding(start = 4.dp).testTag("editor-save")) {
                        if (isSaving) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        else Text(menuString(R.string.ui_save))
                    }
                }

                AnimatedVisibility(finding,
                    enter = fadeIn(VeritasMotion.effectsFast()) + expandVertically(VeritasMotion.spatialFast(), expandFrom = Alignment.Top),
                    exit = fadeOut(VeritasMotion.effectsFast()) + shrinkVertically(VeritasMotion.spatialFast(), shrinkTowards = Alignment.Top)) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(query, { query = it.take(120) }, Modifier.weight(1f).testTag("editor-find"), singleLine = true,
                                placeholder = { Text(menuString(R.string.ui_find)) },
                                suffix = if (query.isEmpty()) null else ({
                                    Text(localizedUiValue(if (matches.isEmpty()) 0 else (match + 1).coerceAtLeast(1)) + "/" + localizedUiValue(matches.size),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }))
                            IconButton(onClick = { goTo(if (match < 0) matches.lastIndex else match - 1) }, enabled = matches.isNotEmpty()) {
                                Icon(Icons.Filled.KeyboardArrowUp, menuString(R.string.ui_previous_match))
                            }
                            IconButton(onClick = { goTo(match + 1) }, enabled = matches.isNotEmpty()) {
                                Icon(Icons.Filled.KeyboardArrowDown, menuString(R.string.ui_next_match))
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(replacement, { replacement = it.take(120) }, Modifier.weight(1f), singleLine = true,
                                placeholder = { Text(menuString(R.string.ui_replace_with)) })
                            TextButton(onClick = ::replaceOne, enabled = !isSaving && matches.isNotEmpty()) { Text(menuString(R.string.editor_replace)) }
                            TextButton(onClick = {
                                val all = value.text.replace(query, replacement, ignoreCase = true)
                                commit(TextFieldValue(all, TextRange(value.selection.start.coerceAtMost(all.length))))
                            }, enabled = !isSaving && matches.isNotEmpty()) { Text(menuString(R.string.editor_replace_all)) }
                        }
                    }
                }

                if (wholePages && pages.size > 1) {
                    val at = pages.indexOf(page)
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { page = pages[at - 1] }, enabled = !isSaving && at > 0) {
                            Icon(Icons.AutoMirrored.Filled.NavigateBefore, menuString(R.string.ui_previous_page))
                        }
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(menuString(R.string.l10n_dynamic_057, localizedUiValue(page), localizedUiValue(pages.last())), style = MaterialTheme.typography.titleSmall)
                            if (edits.isNotEmpty()) Text(menuString(R.string.editor_pages_changed, localizedUiValue(edits.size)),
                                style = MaterialTheme.typography.labelMedium, color = VernMaterial.ink())
                        }
                        IconButton(onClick = { page = pages[at + 1] }, enabled = !isSaving && at < pages.lastIndex) {
                            Icon(Icons.AutoMirrored.Filled.NavigateNext, menuString(R.string.ui_next_page))
                        }
                    }
                }
                (saveError ?: note?.let { menuString(it) })?.let { message ->
                    Text(message, color = if (saveError != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp).semantics { liveRegion = LiveRegionMode.Polite })
                }

                val scroll = remember(page) { ScrollState(0) }
                val ink = MaterialTheme.colorScheme.onBackground
                val transformation = remember(ink) { RichTextVisualTransformation(ink) }
                var layout by remember(page) { mutableStateOf<TextLayoutResult?>(null) }
                val inset = with(LocalDensity.current) { 8.dp.roundToPx() }
                LaunchedEffect(reveal, layout, scroll.viewportSize) {
                    val wanted = reveal ?: return@LaunchedEffect
                    val shown = layout ?: return@LaunchedEffect
                    if (wanted.text != value.text || scroll.viewportSize <= 0) return@LaunchedEffect
                    val display = transformation.filter(androidx.compose.ui.text.AnnotatedString(wanted.text))
                    if (shown.layoutInput.text.length != display.text.length) return@LaunchedEffect
                    val offset = display.offsetMapping.originalToTransformed(wanted.selection.min).coerceIn(0, shown.layoutInput.text.length)
                    val line = shown.getLineForOffset(offset)
                    // Keep the match away from the edges, so a line of context shows on each side.
                    val top = shown.getLineTop(line).toInt() - inset * 6
                    val bottom = shown.getLineBottom(line).toInt() + inset * 6
                    if (top < scroll.value) scroll.animateScrollTo(top.coerceAtLeast(0))
                    else if (bottom > scroll.value + scroll.viewportSize) scroll.animateScrollTo(bottom - scroll.viewportSize)
                    reveal = null
                }
                key(page) {
                    BasicTextField(
                        value = value, onValueChange = ::commit, readOnly = isSaving, visualTransformation = transformation,
                        onTextLayout = { layout = it },
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = ink, lineHeight = (MaterialTheme.typography.bodyLarge.fontSize.value + 10).sp),
                        cursorBrush = SolidColor(VernMaterial.ink()),
                        modifier = Modifier.fillMaxWidth().weight(1f).focusRequester(focus).verticalScroll(scroll)
                            .padding(horizontal = 20.dp, vertical = 8.dp).testTag("editor-text").hiddenFromAutofill()
                    )
                }
                EditorToolbar(isSaving, undo.isNotEmpty(), redo.isNotEmpty(), ::step, ::fixLines, ::format, ::recase)
            }
        }
    }
}

/** The repairs people open this screen for come first; everything rarer is under More. */
@Composable
private fun EditorToolbar(
    saving: Boolean, canUndo: Boolean, canRedo: Boolean, onStep: (back: Boolean) -> Unit, onFixLines: () -> Unit,
    format: ((TextFieldValue) -> TextFieldValue) -> Unit, recase: ((String) -> String) -> Unit
) {
    var more by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = { onStep(true) }, enabled = !saving && canUndo) { Icon(Icons.AutoMirrored.Filled.Undo, menuString(R.string.ui_undo)) }
        IconButton(onClick = { onStep(false) }, enabled = !saving && canRedo) { Icon(Icons.AutoMirrored.Filled.Redo, menuString(R.string.ui_redo)) }
        FilledTonalButton(onClick = onFixLines, enabled = !saving, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
            modifier = Modifier.weight(1f).padding(horizontal = 4.dp).testTag("editor-fix-lines")) {
            // Six icons share this line, so the words need two lines on a narrow phone.
            Text(menuString(R.string.editor_fix_lines), maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
        IconButton(onClick = { format { VeritasNoteEditing.toggleInlineMarker(it, "**") } }, enabled = !saving) { Icon(Icons.Filled.FormatBold, menuString(R.string.l10n_bold)) }
        IconButton(onClick = { format { VeritasNoteEditing.toggleInlineMarker(it, "*") } }, enabled = !saving) { Icon(Icons.Filled.FormatItalic, menuString(R.string.l10n_italic)) }
        IconButton(onClick = { format { VeritasNoteEditing.toggleLinePrefix(it, "## ") } }, enabled = !saving) { Icon(Icons.Filled.Title, menuString(R.string.editor_heading)) }
        Box {
            IconButton(onClick = { more = true }, enabled = !saving) { Icon(Icons.Filled.MoreVert, menuString(R.string.ui_more)) }
            DropdownMenu(more, { more = false }) {
                @Composable
                fun choice(label: Int, action: () -> Unit) = DropdownMenuItem(text = { Text(menuString(label)) }, onClick = { more = false; action() })
                choice(R.string.l10n_underline) { format { VeritasNoteEditing.toggleInlineMarker(it, "__") } }
                choice(R.string.editor_strike) { format { VeritasNoteEditing.toggleInlineMarker(it, "~~") } }
                choice(R.string.editor_quote) { format { VeritasNoteEditing.toggleLinePrefix(it, "> ") } }
                choice(R.string.ui_bulleted_list) { format { VeritasNoteEditing.toggleLinePrefix(it, "- ") } }
                choice(R.string.ui_numbered_list) { format { VeritasNoteEditing.toggleLinePrefix(it, "1. ") } }
                choice(R.string.editor_capitals) { recase { it.uppercase() } }
                choice(R.string.editor_title_case) {
                    recase { text -> Regex("\\p{L}[\\p{L}\\p{M}’']*").replace(text.lowercase()) { word -> word.value.replaceFirstChar(Char::titlecase) } }
                }
            }
        }
    }
}
