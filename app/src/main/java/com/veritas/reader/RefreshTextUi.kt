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
import androidx.compose.runtime.key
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
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.withResumed
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.veritas.reader.ui.ReaderViewModel
import com.veritas.reader.ui.isBeingRead
import com.veritas.reader.ui.keepOldText
import com.veritas.reader.ui.kit.Button
import com.veritas.reader.ui.kit.LinearProgressIndicator
import com.veritas.reader.ui.kit.TextButton
import com.veritas.reader.ui.readOldBookAgain
import com.veritas.reader.ui.refreshText
import com.veritas.reader.ui.screens.menuString
import com.veritas.reader.ui.useRefreshedText
import com.veritas.reader.ui.useRefreshedTextHere
import com.veritas.reader.ui.waitingRefresh
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * "Refresh text" in a book's details: reads the book again and asks before the new text replaces the old one. Only shown where it
 * is of use (owner, 29 December 2026), as Vern reads older books again by itself, see [OldBookRefresh].
 */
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
    LaunchedEffect(document.id, document.fileName, latest?.id, latest?.state) { preview = if (running) null else viewModel.waitingRefresh(document.id) }
    val same = latest?.outputData?.getBoolean(TextRefreshWorker.SAME, false) == true
    LaunchedEffect(asked, same) { if (asked && same) viewModel.repository.bookWasReadAgain(document.id, offer = false) }
    val offered = remember(document.id, document.fileName, latest?.state, preview) { viewModel.repository.offersRefresh(document) }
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
        asked && same -> menuString(R.string.refresh_text_same)
        else -> menuString(R.string.refresh_text_about)
    }
    if (offered || missing || running || asked) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Text(about, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(enabled = !running, onClick = { if (missing) findFile.launch(arrayOf("*/*")) else { asked = true; viewModel.refreshText(document) } },
            modifier = Modifier.testTag("book-detail-refresh-text")) {
            Text(menuString(if (missing) R.string.original_find_file else R.string.refresh_text))
        }
    }

    preview?.let { waiting ->
        // A tap beside the window is no answer: the new text goes on waiting for the next visit.
        RefreshQuestion(waiting, onLater = { preview = null },
            onUse = { preview = null; asked = false; viewModel.useRefreshedText(waiting) },
            onKeep = { preview = null; asked = false; viewModel.keepOldText(document.id) })
    }
}

@Composable
private fun RefreshQuestion(waiting: TextRefreshPreview, about: String = menuString(R.string.refresh_text_about), onLater: () -> Unit, onUse: () -> Unit, onKeep: () -> Unit) = VernAlertDialog(
    onDismissRequest = onLater,
    title = { Text(menuString(R.string.refresh_text_ask)) },
    text = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(about)
            if (waiting.muchShorter) Text(menuString(R.string.refresh_text_shorter))
            if (waiting.matched + waiting.unmatched > 0) Text(menuString(R.string.refresh_text_matched, waiting.matched, waiting.matched + waiting.unmatched))
            if (waiting.unmatched > 0) Text(menuString(R.string.refresh_text_unmatched, waiting.unmatched))
            if (waiting.mayHoldEdits) Text(menuString(R.string.refresh_text_edited))
        }
    },
    confirmButton = { Button(onClick = onUse, modifier = Modifier.testTag("refresh-text-use")) { Text(menuString(R.string.refresh_text_use)) } },
    dismissButton = { TextButton(onClick = onKeep, modifier = Modifier.testTag("refresh-text-keep")) { Text(menuString(R.string.refresh_text_keep)) } }
)

/**
 * A book from before the last improvement of imports is read again by itself when it is opened (owner, 29 December 2026). A window
 * says why and holds the page, so that nothing is marked or edited in the old text meanwhile. Whoever starts reading first gets
 * the new text at the next opening.
 */
@Composable
internal fun OldBookRefresh(viewModel: ReaderViewModel, documentId: String?) {
    if (documentId != null) key(documentId) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        var later by rememberSaveable { mutableStateOf(false) }
        var working by remember { mutableStateOf(false) }
        var question by remember { mutableStateOf<TextRefreshPreview?>(null) }
        val use = { waiting: TextRefreshPreview -> scope.launch {
            working = true
            viewModel.useRefreshedTextHere(waiting)
            working = false
        } }
        LaunchedEffect(Unit) {
            if (later) return@LaunchedEffect
            // A short book is ready before anybody could read the window.
            val window = launch { delay(500); working = documentId in withContext(Dispatchers.IO) { viewModel.repository.booksToReadAgain() } && !isBeingRead(documentId) }
            val done = viewModel.readOldBookAgain(documentId)
            window.cancel()
            val waiting = if (done) viewModel.waitingRefresh(documentId) else null
            // The PDF viewer may lie over the reader with the old text in it.
            lifecycle.withResumed { }
            when {
                !done -> working = false
                waiting == null -> { working = false; withContext(Dispatchers.IO) { viewModel.repository.bookWasReadAgain(documentId, offer = true) } }
                later || isBeingRead(documentId) -> working = false
                needsAnswer(waiting) -> { working = false; question = waiting }
                else -> use(waiting)
            }
        }
        if (working && !later) {
            val progress = remember { WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(TextRefreshWorker.uniqueName(documentId)) }
                .collectAsState(emptyList()).value.firstOrNull()?.progress
            val total = progress?.getInt(TextRefreshWorker.TOTAL, 0) ?: 0
            val page = progress?.getInt(TextRefreshWorker.DONE, 0) ?: 0
            VernAlertDialog(
                onDismissRequest = { later = true },
                modifier = Modifier.testTag("old-book-refresh"),
                title = { Text(menuString(R.string.old_book_title)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(menuString(R.string.old_book_about))
                        Text(menuString(R.string.refresh_text_working) + if (total > 0) " " + menuString(R.string.settings_page_position, page, total) else "",
                            style = MaterialTheme.typography.bodySmall)
                        if (total > 0) LinearProgressIndicator({ page / total.toFloat() }, Modifier.fillMaxWidth())
                    }
                },
                confirmButton = { TextButton(onClick = { later = true }, modifier = Modifier.testTag("old-book-later")) { Text(menuString(R.string.old_book_read_now)) } }
            )
        }
        question?.let { waiting ->
            RefreshQuestion(waiting, menuString(R.string.old_book_ask), onLater = { question = null }, onUse = { question = null; use(waiting) }, onKeep = {
                question = null
                viewModel.keepOldText(documentId)
            })
        }
    }
}
