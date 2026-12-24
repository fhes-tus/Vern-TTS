package com.veritas.reader

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.veritas.reader.ui.ReaderViewModel
import com.veritas.reader.ui.keepOldText
import com.veritas.reader.ui.kit.Button
import com.veritas.reader.ui.kit.TextButton
import com.veritas.reader.ui.refreshText
import com.veritas.reader.ui.screens.menuString
import com.veritas.reader.ui.useRefreshedText
import com.veritas.reader.ui.waitingRefresh
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** "Refresh text" in a book's details: reads the book again and asks before the new text replaces the old one. */
@Composable
internal fun RefreshTextAction(viewModel: ReaderViewModel, document: SavedDocument) {
    if (document.originalFileName.isBlank() || document.partial) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val missing = remember(document.originalFileName) { viewModel.repository.originalIsMissing(document) }
    val work by remember(document.id) { WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(TextRefreshWorker.uniqueName(document.id)) }
        .collectAsState(emptyList())
    val latest = work.firstOrNull()
    val running = latest != null && !latest.state.isFinished
    // What became of a refresh is told to whoever asked for it, not on every later visit.
    var asked by rememberSaveable(document.id) { mutableStateOf(false) }
    var preview by remember(document.id) { mutableStateOf<TextRefreshPreview?>(null) }
    LaunchedEffect(document.id, document.fileName, latest?.id, latest?.state) { preview = if (running) null else viewModel.waitingRefresh(document) }
    var findFailed by remember(document.id) { mutableStateOf(false) }
    val findFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            val found = withContext(Dispatchers.IO) { viewModel.repository.relinkOriginal(document, uri, getDisplayName(context, uri)) }
            findFailed = found.isFailure
            viewModel.refreshAll()
        }
    }

    val done = latest?.progress?.getInt(TextRefreshWorker.DONE, 0) ?: 0
    val total = latest?.progress?.getInt(TextRefreshWorker.TOTAL, 0) ?: 0
    val about = when {
        missing -> menuString(if (findFailed) R.string.original_missing_failed else R.string.original_missing_message, document.title)
        running && total > 0 -> menuString(R.string.refresh_text_working) + " " + menuString(R.string.settings_page_position, done, total)
        running -> menuString(R.string.refresh_text_working)
        asked && latest?.state == WorkInfo.State.FAILED -> menuString(R.string.refresh_text_failed)
        asked && latest?.outputData?.getBoolean(TextRefreshWorker.SAME, false) == true -> menuString(R.string.refresh_text_same)
        else -> menuString(R.string.refresh_text_about)
    }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Text(about, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(enabled = !running, onClick = { if (missing) findFile.launch(arrayOf("*/*")) else { asked = true; viewModel.refreshText(document) } },
            modifier = Modifier.testTag("book-detail-refresh-text")) {
            Text(menuString(if (missing) R.string.original_find_file else R.string.refresh_text))
        }
    }

    preview?.let { waiting ->
        val keep = { preview = null; asked = false; viewModel.keepOldText(document) }
        VernAlertDialog(
            // A tap beside the window is no answer: the new text goes on waiting for the next visit.
            onDismissRequest = { preview = null },
            title = { Text(menuString(R.string.refresh_text_ask)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (waiting.matched + waiting.unmatched > 0) Text(menuString(R.string.refresh_text_matched, waiting.matched, waiting.matched + waiting.unmatched))
                    if (waiting.unmatched > 0) Text(menuString(R.string.refresh_text_unmatched, waiting.unmatched))
                    if (waiting.mayHoldEdits) Text(menuString(R.string.refresh_text_edited))
                    if (waiting.matched + waiting.unmatched == 0 && !waiting.mayHoldEdits) Text(menuString(R.string.refresh_text_about))
                }
            },
            confirmButton = { Button(onClick = { preview = null; asked = false; viewModel.useRefreshedText(waiting) }, modifier = Modifier.testTag("refresh-text-use")) { Text(menuString(R.string.refresh_text_use)) } },
            dismissButton = { TextButton(onClick = keep, modifier = Modifier.testTag("refresh-text-keep")) { Text(menuString(R.string.refresh_text_keep)) } }
        )
    }
}
