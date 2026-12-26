package com.veritas.reader

import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import com.veritas.reader.ui.screens.BookLine
import com.veritas.reader.ui.screens.Quotation
import com.veritas.reader.ui.screens.VoiceMemoRows
import com.veritas.reader.ui.screens.localizedUiValue
import com.veritas.reader.ui.screens.menuString
import com.veritas.reader.ui.screens.rememberSavedBook
import com.veritas.reader.ui.screens.shelfStatus
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.veritas.reader.VernAlertDialog as AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.testTag
import com.veritas.reader.ui.screens.FullScreenSettingsScaffold
import com.veritas.reader.ui.kit.Button
import com.veritas.reader.ui.kit.OutlinedTextField
import com.veritas.reader.ui.kit.TextButton
import com.veritas.reader.ui.kit.dangerTextColors


@Composable
internal fun SentenceNoteDialog(
    document: ReaderDocument,
    sentenceIndexes: List<Int>,
    noteDraft: String,
    audioPath: String? = null,
    audioDuration: Int = 0,
    onNoteChange: (String) -> Unit,
    onAudioChange: (String?, Int) -> Unit = { _, _ -> },
    onSave: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val indexes = sentenceIndexes
        .filter { it in document.chunks.indices }
        .distinct()
        .sorted()
    val wordCount = noteDraft.trim().split(Regex("\\s+")).count { it.isNotBlank() }
    var audioMemos by remember(document.id, indexes) {
        val paths = audioPath.orEmpty().split("||").map { it.trim() }.filter { it.isNotEmpty() }
        mutableStateOf(paths.map { it to (if (paths.size == 1) audioDuration else 0) })
    }
    val durationReader = remember { NoteAudioDurationReader() }
    LaunchedEffect(audioMemos.map { it.first }) {
        audioMemos = audioMemos.map { (path, previous) -> path to
            (durationReader.read(path)?.div(1000)?.toInt() ?: previous) }
    }
    val original = rememberSaveable(document.id, indexes) { arrayListOf(noteDraft, audioPath.orEmpty()) }
    val isExistingNote = remember(document.id, indexes) { noteDraft.isNotBlank() || !audioPath.isNullOrBlank() }
    var confirmDelete by remember { mutableStateOf(false) }
    val recordingState by VoiceNoteRecorder.recordingState.collectAsState()

    fun startRecording() = VoiceNoteRecorder.startRecording(context, document.id ?: "doc", indexes.firstOrNull() ?: 0)

    fun updateMemos(memos: List<Pair<String, Int>>) {
        audioMemos = memos
        onAudioChange(memos.joinToString("||") { it.first }.ifEmpty { null }, memos.sumOf { it.second })
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted -> if (granted) startRecording() }

    /** Leaving keeps the text and a running recording. A note emptied by hand stays as it was: Delete removes it. */
    fun keepAndClose() {
        VoiceNoteRecorder.stopRecording()?.let { updateMemos(audioMemos + it) }
        VoiceNoteRecorder.stopAll()
        val changed = noteDraft != original[0] || audioMemos.joinToString("||") { it.first } != original[1]
        if (changed && (noteDraft.isNotBlank() || audioMemos.isNotEmpty())) onSave() else onDismiss()
    }

    FullScreenSettingsScaffold(
        title = menuString(R.string.ui_sentence_note),
        onBack = ::keepAndClose,
        scrollable = false,
        modifier = Modifier.testTag("sentence-note-screen")
    ) {
        val book = rememberSavedBook(document, indexes.firstOrNull() ?: 0)
        BookLine(book, shelfStatus(book))
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            indexes.take(5).forEach { index ->
                val excerpt = ReadingTextCleanup.forDisplay(document.chunks[index]).replace(Regex("\\s+"), " ")
                // Seen as a quotation; read aloud with its place in the book.
                val spoken = menuString(R.string.l10n_dynamic_052, localizedUiValue(index + 1), localizedUiValue(excerpt))
                Quotation(excerpt, Modifier.clearAndSetSemantics { text = AnnotatedString(spoken) }, maxLines = 4)
            }
            if (indexes.size > 5) Text(menuString(R.string.l10n_dynamic_053, localizedUiValue(indexes.size - 5)),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(
                value = noteDraft,
                onValueChange = onNoteChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .testTag("sentence-note-input")
                    .heightIn(min = 200.dp),
                placeholder = { Text(menuString(R.string.ui_write_the_note_to_attach_to_this_sentence)) },
                minLines = 4,
                maxLines = 8)
            Text(
                menuString(R.string.l10n_dynamic_048, localizedUiValue(wordCount)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            VoiceMemoRows(
                memos = audioMemos,
                recording = recordingState == VoiceRecordingState.RECORDING,
                onRecord = {
                    if (androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                        permissionLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
                    } else startRecording()
                },
                onStop = { VoiceNoteRecorder.stopRecording()?.let { updateMemos(audioMemos + (it.first to it.second)) } },
                onDelete = { index -> updateMemos(audioMemos.filterIndexed { i, _ -> i != index }) }
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (isExistingNote) TextButton(onClick = { confirmDelete = true }, enabled = recordingState != VoiceRecordingState.RECORDING, colors = dangerTextColors()) {
                Text(menuString(R.string.ui_delete_note))
            }
            Button(
                onClick = {
                    VoiceNoteRecorder.stopAll()
                    updateMemos(audioMemos)
                    onSave()
                },
                enabled = recordingState != VoiceRecordingState.RECORDING && (noteDraft.isNotBlank() || audioMemos.isNotEmpty()),
                modifier = Modifier.weight(1f)
            ) {
                Text(menuString(R.string.ui_save))
            }
        }
    }
    if (confirmDelete) AlertDialog(onDismissRequest = { confirmDelete = false },
        title = { Text(menuString(R.string.ui_delete_note)) },
        confirmButton = {
            TextButton(onClick = {
                confirmDelete = false
                VoiceNoteRecorder.stopAll()
                onDelete()
            }, colors = dangerTextColors()) { Text(menuString(R.string.ui_delete)) }
        }, dismissButton = {
            TextButton(onClick = { confirmDelete = false }) {
                Text(menuString(R.string.ui_cancel))
            }
        })
}

@Preview(showBackground = true)
@Composable
internal fun SentenceNoteDialogPreview() {
    val sampleDoc = remember {
        ReaderDocument(
            id = "doc_1",
            title = "Meditations",
            sourceLabel = "EPUB",
            rawText = "Waste no more time arguing what a good man should be. Be one.",
            sentences = listOf("Waste no more time arguing what a good man should be.", "Be one.")
        )
    }
    MaterialTheme {
        SentenceNoteDialog(
            document = sampleDoc,
            sentenceIndexes = listOf(0),
            noteDraft = "Reflect on this daily.",
            audioPath = null,
            audioDuration = 0,
            onNoteChange = {},
            onAudioChange = { _, _ -> },
            onSave = {},
            onDelete = {},
            onDismiss = {}
        )
    }
}
