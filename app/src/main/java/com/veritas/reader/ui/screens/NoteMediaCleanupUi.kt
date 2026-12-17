package com.veritas.reader.ui.screens
import com.veritas.reader.VernAlertDialog as AlertDialog

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.veritas.reader.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.veritas.reader.ui.kit.OutlinedButton
import com.veritas.reader.ui.kit.TextButton
import com.veritas.reader.ui.kit.dangerTextColors

@Composable internal fun NoteMediaCleanupControl(onCleaned: () -> Unit = {}) {
    val context = LocalContext.current
    val repository = remember { DocumentRepository(context) }
    val scope = rememberCoroutineScope()
    var candidates by remember { mutableStateOf<List<UnusedNoteMedia>>(emptyList()) }
    var confirmation by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Checking unused attachments…") }
    LaunchedEffect(Unit) {
        com.veritas.reader.runCatchingCancellable { withContext(Dispatchers.IO) { repository.findUnusedNoteMedia() } }
            .onSuccess { candidates = it; status = if (it.isEmpty()) "No old unused note attachments" else "${it.size} unused attachments · ${formatVeritasBytes(it.sumOf { it.size })}" }
            .onFailure { status = "Could not safely check attachment references" }
    }
    Text(status, style = MaterialTheme.typography.bodySmall)
    OutlinedButton(enabled = candidates.isNotEmpty(), onClick = { confirmation = true }) { Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_review_attachment_cleanup)) }
    if (confirmation) AlertDialog(onDismissRequest = { confirmation = false }, title = { Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_remove_unused_attachments)) },
        text = { Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.l10n_dynamic_123, com.veritas.reader.ui.screens.localizedUiValue(candidates.size), com.veritas.reader.ui.screens.localizedUiValue(formatVeritasBytes(candidates.sumOf { it.size })))) },
        confirmButton = { TextButton(onClick = {
            confirmation = false
            scope.launch {
                com.veritas.reader.runCatchingCancellable { withContext(Dispatchers.IO) { repository.removeUnusedNoteMedia(candidates) } }
                    .onSuccess { freed -> candidates = emptyList(); status = "Freed ${formatVeritasBytes(freed)} from unused attachments"; onCleaned() }
                    .onFailure { status = "Cleanup stopped; attachment references could not be verified" }
            }
        }, colors = dangerTextColors()) { Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_remove_unused_files)) } }, dismissButton = { TextButton(onClick = { confirmation = false }) { Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_cancel)) } })
}
