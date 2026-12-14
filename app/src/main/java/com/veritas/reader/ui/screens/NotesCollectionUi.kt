package com.veritas.reader.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.veritas.reader.NoteNotebook
import com.veritas.reader.NoteRevision
import com.veritas.reader.R
import com.veritas.reader.VernAlertDialog as AlertDialog
import com.veritas.reader.ui.kit.OutlinedTextField
import com.veritas.reader.ui.kit.TextButton
import com.veritas.reader.ui.kit.VernMaterial
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun NotebookPickerDialog(
    notebooks: List<NoteNotebook>, selected: String?, onSelect: (String?) -> Unit, onDismiss: () -> Unit,
    onCreate: (() -> Unit)? = null, onManage: (() -> Unit)? = null
) {
    AlertDialog(onDismissRequest = onDismiss, title = { Text(menuString(R.string.ui_notebooks)) },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                SheetGroup {
                    (listOf(null to menuString(R.string.filter_all_notes)) + notebooks.map { it.id to it.name }).forEach { (id, name) ->
                        SheetItem(name, onClick = { onSelect(id) },
                            trailing = { if (selected == id) Icon(Icons.Default.Check, menuString(R.string.ui_selected), tint = VernMaterial.ink()) })
                    }
                }
                if (onCreate != null || onManage != null) SheetGroup {
                    onCreate?.let { SheetItem(menuString(R.string.ui_new_notebook), leading = { Icon(Icons.Default.Add, null) }, onClick = it, trailing = null) }
                    onManage?.let { SheetItem(menuString(R.string.ui_manage_notebooks), leading = { Icon(Icons.Outlined.Edit, null) }, onClick = it, trailing = null) }
                }
            }
        }, confirmButton = { TextButton(onDismiss) { Text(menuString(R.string.ui_close)) } })
}

@Composable
internal fun NotebookNameDialog(
    title: String, value: String, onValue: (String) -> Unit, notebooks: List<NoteNotebook>,
    editingId: String? = null, onDismiss: () -> Unit, onSave: () -> Unit
) {
    val duplicate = notebooks.any { it.id != editingId && it.name.equals(value.trim(), ignoreCase = true) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) },
        text = { OutlinedTextField(value, { onValue(it.take(60)) }, singleLine = true,
            label = { Text(menuString(R.string.ui_notebook_name)) }, isError = duplicate,
            supportingText = { if (duplicate) Text(menuString(R.string.ui_a_notebook_with_this_name_already_exists)) }, modifier = Modifier.fillMaxWidth()) },
        confirmButton = { TextButton(onSave, enabled = value.isNotBlank() && !duplicate) { Text(menuString(if (editingId == null) R.string.ui_create else R.string.ui_save)) } },
        dismissButton = { TextButton(onDismiss) { Text(menuString(R.string.ui_cancel)) } })
}

@Composable
internal fun NoteRevisionHistoryDialog(noteId: String, actions: NoteCollectionActions, onDismiss: () -> Unit) {
    var revisions by remember(noteId) { mutableStateOf<List<NoteRevision>?>(null) }
    var failed by remember(noteId) { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    var restore by remember { mutableStateOf<NoteRevision?>(null) }
    LaunchedEffect(noteId, attempt) {
        failed = false
        try {
            revisions = withContext(Dispatchers.IO) { actions.revisionsFor(noteId) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failed = true
        }
    }
    val selected = restore
    if (selected != null) {
        AlertDialog(onDismissRequest = { restore = null }, title = { Text(menuString(R.string.ui_restore_this_version)) },
            text = { Text(menuString(R.string.ui_your_current_version_will_be_kept_in_history_the_note_keeps_its_c)) },
            confirmButton = { TextButton({ actions.restoreRevision(selected); onDismiss() }) { Text(menuString(R.string.ui_restore)) } },
            dismissButton = { TextButton({ restore = null }) { Text(menuString(R.string.ui_cancel)) } })
        return
    }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(menuString(R.string.ui_revision_history)) },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val saved = revisions
                when {
                    failed -> { Text(menuString(R.string.ui_could_not_load_history)); TextButton({ attempt++ }) { Text(menuString(R.string.ui_retry)) } }
                    saved == null -> CircularProgressIndicator()
                    saved.isEmpty() -> Text(menuString(R.string.ui_no_earlier_versions_yet_history_is_kept_when_you_edit_this_note))
                    else -> SheetGroup {
                        saved.forEach { revision ->
                            val preview = remember(revision) {
                                RichTextFormatter.transform(VeritasNoteEditing.parseNoteBlocks(NoteLinks.strip(revision.snapshot.content))
                                    .filterIsInstance<NoteBlock.Text>().joinToString("\n") { it.value.text }).text.text
                            }
                            SheetItem(
                                DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(revision.savedAt)),
                                listOf(revision.snapshot.title.ifBlank { menuString(R.string.ui_untitled_note) }, preview).filter { it.isNotBlank() }.joinToString("\n"),
                                onClick = { restore = revision },
                                trailing = { Icon(Icons.Outlined.Restore, menuString(R.string.ui_restore_this_version_86a8990), tint = VernMaterial.ink()) }
                            )
                        }
                    }
                }
            }
        }, confirmButton = { TextButton(onDismiss) { Text(menuString(R.string.ui_done)) } })
}
