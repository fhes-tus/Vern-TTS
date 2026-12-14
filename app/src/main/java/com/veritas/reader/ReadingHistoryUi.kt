package com.veritas.reader

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.veritas.reader.ui.kit.TextButton
import com.veritas.reader.ui.screens.BookLine
import com.veritas.reader.ui.screens.SettingsPage
import com.veritas.reader.ui.screens.localizedUiValue
import com.veritas.reader.ui.screens.menuString

@Composable
internal fun ReadingHistoryDialog(
    history: List<ReadingHistoryEntry>,
    documents: List<SavedDocument>,
    onDismiss: () -> Unit,
    onOpenDocument: (SavedDocument) -> Unit,
    onClearHistory: () -> Unit
) {
    val docsById = remember(documents) { documents.associateBy { it.id } }
    val visibleHistory = remember(history, documents) {
        history.mapNotNull { entry ->
            docsById[entry.documentId]?.let { document -> entry to document }
        }
    }
    SettingsPage(menuString(R.string.ui_reading_history), onDismiss, scrollable = false, actions = {
        if (visibleHistory.isNotEmpty()) TextButton(onClick = onClearHistory) { Text(menuString(R.string.ui_clear)) }
    }) {
        if (visibleHistory.isEmpty()) {
            Text(menuString(R.string.ui_no_reading_history_yet), style = MaterialTheme.typography.titleLarge)
            Text(menuString(R.string.ui_open_a_reading_from_your_library_and_it_will_appear_here), color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else LazyColumn(Modifier.fillMaxWidth()) {
            items(visibleHistory, key = { (entry, _) -> entry.documentId }) { (entry, document) ->
                BookLine(document, menuString(R.string.l10n_dynamic_047, localizedUiValue(formatUpdated(entry.openedAt))),
                    Modifier.clickable(onClickLabel = menuString(R.string.ui_resume)) { onOpenDocument(document) })
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
internal fun ReadingHistoryPreview() {
    val sampleDoc = remember {
        SavedDocument(
            id = "doc_1",
            title = "Principles of Economics",
            fileName = "principles.txt",
            sourceLabel = "TXT",
            createdAt = 1700000000000L,
            updatedAt = 1700000000000L,
            currentIndex = 42,
            chunkCount = 120,
            charCount = 65000,
            preview = "Economics is the study of scarcity and its implications for the use of resources."
        )
    }
    val sampleHistory = remember {
        listOf(
            ReadingHistoryEntry(
                documentId = "doc_1",
                title = "Principles of Economics",
                sourceLabel = "TXT",
                currentIndex = 42,
                chunkCount = 120,
                openedAt = 1700000000000L
            )
        )
    }
    MaterialTheme {
        ReadingHistoryDialog(
            history = sampleHistory,
            documents = listOf(sampleDoc),
            onDismiss = {},
            onOpenDocument = {},
            onClearHistory = {}
        )
    }
}
