package com.veritas.reader.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Mic
import com.veritas.reader.ui.kit.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.veritas.reader.AnnotationType
import com.veritas.reader.DocumentRepository
import com.veritas.reader.R
import com.veritas.reader.ReaderAnnotation
import com.veritas.reader.ReaderDocument
import com.veritas.reader.ReadingTextCleanup
import com.veritas.reader.SavedDocument
import com.veritas.reader.VernAlertDialog as AlertDialog
import com.veritas.reader.VoiceNoteRecorder
import com.veritas.reader.VoiceRecordingState
import com.veritas.reader.capWords
import com.veritas.reader.loadDocumentNoteAudio
import com.veritas.reader.saveDocumentNoteAudio
import com.veritas.reader.ui.VeritasMotion
import com.veritas.reader.ui.kit.AssistChip
import com.veritas.reader.ui.kit.Button
import com.veritas.reader.ui.kit.DropdownMenu
import com.veritas.reader.ui.kit.FilledTonalButton
import com.veritas.reader.ui.kit.OutlinedTextField
import com.veritas.reader.ui.kit.TextButton
import com.veritas.reader.ui.kit.VernMaterial
import com.veritas.reader.ui.kit.dangerTextColors
import com.veritas.reader.ui.kit.vernTextFieldColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The shelf entry of an open document, for its cover and progress. Starts from what the document itself knows. */
@Composable
internal fun rememberSavedBook(document: ReaderDocument, currentIndex: Int): SavedDocument {
    val context = LocalContext.current.applicationContext
    val known = SavedDocument(id = document.id.orEmpty(), title = document.title, fileName = "", sourceLabel = document.sourceLabel,
        createdAt = 0, updatedAt = 0, currentIndex = currentIndex, chunkCount = document.chunks.size, charCount = 0, preview = "")
    val saved by produceState(known, document.id) {
        withContext(Dispatchers.IO) { DocumentRepository(context).findDocument(document.id.orEmpty()) }?.let { value = it }
    }
    return saved
}

/** The voice memos kept with a note, ending in the row that records another. */
@Composable
internal fun VoiceMemoRows(memos: List<Pair<String, Int>>, recording: Boolean, onRecord: () -> Unit, onStop: () -> Unit, onDelete: (Int) -> Unit) {
    val state by VoiceNoteRecorder.recordingState.collectAsState()
    val activePath by VoiceNoteRecorder.activeAudioPath.collectAsState()
    val seconds by VoiceNoteRecorder.recordingDurationSeconds.collectAsState()
    SheetGroup {
        memos.forEachIndexed { index, (path, duration) ->
            val playing = state == VoiceRecordingState.PLAYING && activePath == path
            SheetItem(menuString(R.string.notes_voice_memo_number, localizedUiValue(index + 1)), formatNoteAudioDuration(duration * 1000L),
                leading = {
                    Icon(if (playing) Icons.Filled.Stop else Icons.Filled.PlayArrow, menuString(if (playing) R.string.ui_stop else R.string.ui_play), tint = VernMaterial.ink())
                },
                onClick = { if (playing) VoiceNoteRecorder.stopPlayback() else VoiceNoteRecorder.playAudio(path) }) {
                IconButton(onClick = { if (playing) VoiceNoteRecorder.stopPlayback(); onDelete(index) }) {
                    Icon(Icons.Outlined.Delete, menuString(R.string.ui_delete_voice_memo), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (recording) SheetItem(menuString(R.string.ui_recording_voice_memo), formatNoteAudioDuration(seconds * 1000L),
            leading = { Icon(Icons.Outlined.Mic, null, tint = MaterialTheme.colorScheme.error) }, onClick = onStop) {
            TextButton(onClick = onStop, colors = dangerTextColors()) { Text(menuString(R.string.ui_stop)) }
        } else SheetItem(menuString(if (memos.isEmpty()) R.string.ui_attach_voice_memo else R.string.ui_add_another_memo),
            leading = { Icon(Icons.Outlined.Mic, null) }, onClick = onRecord, trailing = null)
    }
}

@Composable
fun BooknotesDialog(
    document: ReaderDocument,
    annotations: List<ReaderAnnotation>,
    documentNote: String,
    currentIndex: Int,
    onDocumentNoteChange: (String) -> Unit,
    onSaveDocumentNote: () -> Unit,
    onAddCurrentNote: () -> Unit,
    onJumpToSection: (Int) -> Unit,
    onExportNotes: () -> Unit,
    onExportPdf: () -> Unit = {},
    onDismiss: () -> Unit,
    onEditSentenceNote: (List<Int>) -> Unit = { onJumpToSection(it.first()) }
) {
    val context = LocalContext.current
    val docRepo = remember(context) { DocumentRepository(context.applicationContext) }
    var generalMemos by remember(document.id) { mutableStateOf<List<Pair<String, Int>>>(emptyList()) }
    // Read off the main thread, not while the panel draws.
    LaunchedEffect(document.id) {
        val stored = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            docRepo.loadDocumentNoteAudio(document.id.orEmpty())
        }
        generalMemos = (stored + generalMemos).distinct()
    }
    val recordingState by VoiceNoteRecorder.recordingState.collectAsState()
    val isRecordingGeneral = recordingState == VoiceRecordingState.RECORDING
    val savedNote = rememberSaveable(document.id) { documentNote }

    fun saveMemos(memos: List<Pair<String, Int>>) {
        generalMemos = memos
        docRepo.saveDocumentNoteAudio(document.id.orEmpty(), memos)
    }

    /** Leaving keeps the text and a running recording. */
    fun keep() {
        VoiceNoteRecorder.stopRecording()?.let { saveMemos(generalMemos + it) }
        VoiceNoteRecorder.stopAll()
        if (documentNote != savedNote) onSaveDocumentNote()
    }

    fun startRecording() = VoiceNoteRecorder.startRecording(context, document.id.orEmpty(), -1)

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> if (granted) startRecording() }

    val notes = remember(annotations) {
        annotations.filter { it.type == AnnotationType.NOTE }.sortedBy { it.chunkIndex }
            .groupBy { it.selectionGroupId ?: it.stableKey }.toList()
    }
    var sentenceTab by rememberSaveable(document.id) { mutableStateOf(false) }
    val indicatorPosition = animateFloatAsState(
        targetValue = if (sentenceTab) 1f else 0f,
        animationSpec = if (VeritasMotion.scheme.reduceMotion) snap() else LibraryTabFade,
        label = "Booknotes tab indicator"
    )
    var showExport by remember { mutableStateOf(false) }
    FullScreenSettingsScaffold(title = menuString(R.string.ui_booknotes),
        onBack = { keep(); onDismiss() }, scrollable = false,
        modifier = Modifier.testTag("booknotes-screen")) {
        val book = rememberSavedBook(document, currentIndex)
        BookLine(book, shelfStatus(book)) {
            Box {
                IconButton(onClick = { showExport = true }) {
                    Icon(Icons.Filled.MoreVert, menuString(R.string.ui_export))
                }
                DropdownMenu(expanded = showExport, onDismissRequest = { showExport = false }) {
                    DropdownMenuItem(text = { Text(menuString(R.string.ui_export)) },
                        enabled = documentNote.isNotBlank() || notes.any { (_, group) -> group.first().note.isNotBlank() },
                        onClick = { showExport = false; onExportNotes() })
                    DropdownMenuItem(text = { Text(menuString(R.string.ui_study_guide_pdf)) },
                        enabled = documentNote.isNotBlank() || annotations.isNotEmpty(),
                        onClick = { showExport = false; onExportPdf() })
                }
            }
        }
        SectionTabs(
            labels = listOf(R.string.ui_general_document_note, R.string.ui_sentence_notes),
            selectedIndex = if (sentenceTab) 1 else 0,
            progress = { indicatorPosition.value },
            onSelect = { sentenceTab = it == 1 },
            isTabEnabled = { it == 0 || !isRecordingGeneral }
        )
        androidx.compose.runtime.key(sentenceTab) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!sentenceTab) {
                    OutlinedTextField(
                        value = documentNote,
                        onValueChange = { onDocumentNoteChange(capWords(it, 500)) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 256.dp),
                        placeholder = { Text(menuString(R.string.ui_write_notes_about_this_document)) },
                        minLines = 6,
                        maxLines = 12,
                        colors = vernTextFieldColors(MaterialTheme.colorScheme.background)
                    )
                    Text(
                        menuString(R.string.l10n_dynamic_216, localizedUiValue(documentNote.trim().split(Regex("\\s+")).count { it.isNotBlank() })),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                    VoiceMemoRows(
                        memos = generalMemos,
                        recording = isRecordingGeneral,
                        onRecord = {
                            if (androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                                permissionLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
                            } else startRecording()
                        },
                        onStop = {
                            val memo = VoiceNoteRecorder.stopRecording()
                            if (memo != null) saveMemos(generalMemos + (memo.first to memo.second))
                        },
                        onDelete = { index -> saveMemos(generalMemos.filterIndexed { i, _ -> i != index }) }
                    )
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            menuString(R.string.l10n_dynamic_141, localizedUiValue(currentIndex + 1)),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        FilledTonalButton(onClick = onAddCurrentNote) {
                            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(menuString(R.string.ui_add_current))
                        }
                    }
                    if (notes.isEmpty()) NotesEmptyState(menuString(R.string.ui_no_sentence_notes_yet), menuString(R.string.ui_notes_attached_to_individual_sentences))
                    notes.forEach { (id, group) ->
                        val note = group.first()
                        val edit = { onEditSentenceNote(group.map { it.chunkIndex }) }
                        Passage(
                            id = id, first = note.chunkIndex, last = group.last().chunkIndex,
                            quote = group.joinToString(" ") { ReadingTextCleanup.forDisplay(document.chunks.getOrNull(it.chunkIndex).orEmpty()) }.replace(Regex("\\s+"), " "),
                            highlight = note.highlightColor, onOpen = { keep(); onJumpToSection(note.chunkIndex) },
                            menu = { TextButton(onClick = edit) { Text(menuString(R.string.ui_edit)) } }
                        ) {
                            Text(
                                note.note.ifBlank { menuString(R.string.ui_empty_note) },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.clickable(onClickLabel = menuString(R.string.ui_edit), onClick = edit)
                            )
                            val memos = note.audioPath.orEmpty().split("||").map { it.trim() }.filter { it.isNotEmpty() }
                            if (memos.isNotEmpty()) Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.horizontalScroll(rememberScrollState())
                            ) {
                                memos.forEachIndexed { index, path ->
                                    AssistChip(
                                        onClick = { VoiceNoteRecorder.playAudio(path) },
                                        label = { Text(menuString(R.string.notes_voice_memo_number, localizedUiValue(index + 1))) },
                                        leadingIcon = { Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp)) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        if (!sentenceTab) Button(onClick = {
            VoiceNoteRecorder.stopAll()
            onSaveDocumentNote()
        }, enabled = !isRecordingGeneral, modifier = Modifier.fillMaxWidth()) {
            Text(menuString(R.string.ui_save))
        }
    }
}

@Composable
fun DocumentNotesDialog(
    document: ReaderDocument,
    annotations: List<ReaderAnnotation>,
    documentNote: String,
    currentIndex: Int,
    onDocumentNoteChange: (String) -> Unit,
    onSaveDocumentNote: () -> Unit,
    onAddCurrentNote: () -> Unit,
    onJumpToSection: (Int) -> Unit,
    onExportNotes: () -> Unit,
    onExportPdf: () -> Unit = {},
    onDismiss: () -> Unit,
    onEditSentenceNote: (List<Int>) -> Unit = { onJumpToSection(it.first()) }
) {
    BooknotesDialog(
        document = document,
        annotations = annotations,
        documentNote = documentNote,
        currentIndex = currentIndex,
        onDocumentNoteChange = onDocumentNoteChange,
        onSaveDocumentNote = onSaveDocumentNote,
        onAddCurrentNote = onAddCurrentNote,
        onJumpToSection = onJumpToSection,
        onExportNotes = onExportNotes,
        onExportPdf = onExportPdf,
        onDismiss = onDismiss,
        onEditSentenceNote = onEditSentenceNote
    )
}

@Composable
internal fun BookmarksOverviewDialog(
    document: ReaderDocument,
    annotations: List<ReaderAnnotation>,
    onJumpToSection: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    // Group contiguous bookmarked sentences into a single file-level bookmark entry so a
    // multi-sentence selection shows as ONE bookmark spanning a range, not many rows.
    val bookmarkRanges = remember(annotations) {
        val indexes = annotations
            .filter { it.type == AnnotationType.BOOKMARK }
            .map { it.chunkIndex }
            .distinct()
            .sorted()
        val ranges = mutableListOf<IntRange>()
        var runStart = -1
        var prev = -2
        indexes.forEach { idx ->
            if (idx == prev + 1) {
                prev = idx
            } else {
                if (runStart >= 0) ranges.add(runStart..prev)
                runStart = idx
                prev = idx
            }
        }
        if (runStart >= 0) ranges.add(runStart..prev)
        ranges
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text(menuString(R.string.ui_close)) } },
        title = { Text(menuString(R.string.ui_bookmarks)) },
        text = {
            if (bookmarkRanges.isEmpty()) Text(menuString(R.string.ui_no_bookmarks_yet_in_this_document_select_one_or_more_sentences_an))
            else Column(Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState())) {
                bookmarkRanges.forEach { range ->
                    Column(
                        Modifier.fillMaxWidth().clickable { onJumpToSection(range.first) }.padding(vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val excerpt = range.joinToString(" ") { document.chunks.getOrNull(it).orEmpty() }.replace(Regex("\\s+"), " ").trim()
                        if (excerpt.isNotBlank()) Quotation(excerpt, maxLines = 3)
                        Text(sentenceLabel(range.first, range.last), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = QuotationIndent))
                    }
                }
            }
        }
    )
}
