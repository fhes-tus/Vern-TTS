package com.veritas.reader.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.veritas.reader.R
import com.veritas.reader.ReaderTrackerMath
import com.veritas.reader.ReadingLocationSummary
import com.veritas.reader.ReadingSession
import com.veritas.reader.ReadingSessionMode
import com.veritas.reader.ReadingSitting
import com.veritas.reader.ReadingSittings
import com.veritas.reader.SavedDocument
import com.veritas.reader.readingLocationSummaries
import com.veritas.reader.ui.kit.Button
import com.veritas.reader.ui.kit.DropdownMenu
import com.veritas.reader.ui.kit.DropdownMenuItem
import com.veritas.reader.ui.kit.OutlinedTextField
import com.veritas.reader.ui.kit.TextButton
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal enum class InsightsBookSort(val label: Int) { RECENT(R.string.ins_sort_recent), TIME(R.string.ins_sort_time), FINISHED(R.string.ui_finished) }

/** The books in the order asked for; "Finished" keeps only finished ones, the latest first. */
internal fun sortInsightsBooks(documents: List<SavedDocument>, sort: InsightsBookSort, query: String,
    sessions: Map<String, List<ReadingSession>>, finishes: Map<String, Long>): List<SavedDocument> {
    val found = documents.filter { it.title.contains(query.trim(), ignoreCase = true) }
    fun lastRead(id: String) = sessions[id]?.maxOf { it.startedAt } ?: 0L
    return when (sort) {
        InsightsBookSort.RECENT -> found.sortedByDescending { lastRead(it.id) }
        InsightsBookSort.TIME -> found.sortedByDescending { doc -> sessions[doc.id]?.sumOf { it.activeMillis } ?: 0L }
        InsightsBookSort.FINISHED -> found.filter { it.id in finishes }.sortedByDescending { finishes[it.id] }
    }
}

/*
 * Reading insights, Books (owner approved, 23 December 2026): how many, a sort and a search, then one short row a book.
 * Everything else about a book is in the sheet its row opens.
 */
internal fun LazyListScope.insightsBooks(
    documents: List<SavedDocument>, books: List<SavedDocument>, sessions: Map<String, List<ReadingSession>>, finishes: Map<String, Long>,
    sort: InsightsBookSort, onSort: (InsightsBookSort) -> Unit, query: String?, onQuery: (String?) -> Unit,
    onOpen: (SavedDocument) -> Unit
) {
    item(key = "books-summary") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(menuString(R.string.ins_books_count, localizedUiValue(documents.size), localizedUiValue(documents.count { it.id in finishes })),
                style = MaterialTheme.typography.titleMedium)
            if (documents.isEmpty()) Text(menuString(R.string.ui_add_a_book_to_start_reading))
            else Row(verticalAlignment = Alignment.CenterVertically) {
                var menu by remember { mutableStateOf(false) }
                Box(Modifier.weight(1f)) {
                    TextButton({ menu = true }, Modifier.testTag("insights-books-sort")) { Text(menuString(sort.label)); Icon(Icons.Filled.ArrowDropDown, null) }
                    DropdownMenu(menu, { menu = false }) {
                        InsightsBookSort.entries.forEach { option -> DropdownMenuItem({ Text(menuString(option.label)) }, { menu = false; onSort(option) }) }
                    }
                }
                IconButton({ onQuery(if (query == null) "" else null) }, Modifier.testTag("insights-books-search")) {
                    Icon(if (query == null) Icons.Filled.Search else Icons.Filled.Close, menuString(R.string.ui_search_library))
                }
            }
            if (query != null) OutlinedTextField(query, onQuery, Modifier.fillMaxWidth(), singleLine = true, label = { Text(menuString(R.string.ui_search_library)) })
        }
    }
    val timed = books.filter { sessions[it.id].orEmpty().isNotEmpty() }
    if (timed.isNotEmpty()) item(key = "books-shelf") { ReadingShelf(timed, sessions, finishes.keys, onOpen) }
    if (books.isEmpty() && documents.isNotEmpty()) item(key = "books-none") {
        Text(menuString(R.string.ins_no_books_match), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    items(books, key = { "book-${it.id}" }) { doc ->
        val own = sessions[doc.id].orEmpty()
        StudyRow(doc, doc.title, bookState(doc, finishes[doc.id]),
            Modifier.clickable(role = Role.Button) { onOpen(doc) }.testTag("insights-book-${doc.id}"),
            note = own.maxOfOrNull { it.startedAt }?.let { last ->
                formatTrackerDuration(own.sumOf { it.activeMillis }) + menuString(R.string.l10n_dynamic_161, insightsDate(last))
            }, progress = if (doc.id in finishes) 1f else com.veritas.reader.progressPercent(doc) / 100f)
    }
}

/** "34% read · ~5h left", or when it was finished. */
@Composable
private fun bookState(doc: SavedDocument, finishedAt: Long?): String = when (finishedAt) {
    null -> localizedLibraryReadingSummary(doc)
    ReaderTrackerMath.UNKNOWN_FINISH -> menuString(R.string.ui_finished)
    else -> menuString(R.string.l10n_dynamic_159, insightsDate(finishedAt))
}

@Composable
internal fun InsightsBookSheet(
    doc: SavedDocument, sessions: List<ReadingSession>, finishedAt: Long?, timerOn: Boolean,
    onContinue: () -> Unit, onTimer: (Boolean) -> Unit, onFinished: (Long?) -> Unit,
    onAllSessions: () -> Unit, onEdit: (ReadingSitting) -> Unit, onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val places by produceState<ReadingLocationSummary?>(null, sessions) {
        value = withContext(Dispatchers.Default) {
            val each = readingLocationSummaries(sessions).values
            ReadingLocationSummary(each.sumOf { it.firstVisitMillis }, each.sumOf { it.revisitMillis }, each.sumOf { it.unknownMillis })
        }
    }
    val sittings = remember(sessions) { ReadingSittings.byDay(sessions).values.flatten() }
    PagedSheet("insights-book-sheet", doc.id, onBack = null, onDismiss = onDismiss, footer = {
        Button(onContinue, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(menuString(R.string.ui_continue)) }
    }) {
        StudyRow(doc, doc.title, bookState(doc, finishedAt), progress = if (finishedAt != null) 1f else com.veritas.reader.progressPercent(doc) / 100f)
        InsightsModeBars(sessions.filter { it.mode == ReadingSessionMode.READING }.sumOf { it.activeMillis },
            sessions.filter { it.mode == ReadingSessionMode.LISTENING }.sumOf { it.activeMillis }, "book-${doc.id}")
        places?.let { InsightsLocationBars(it) }
        SheetGroup {
            SheetItem(menuString(if (timerOn) R.string.ui_stop_reading_timer else R.string.ui_start_timer), onClick = { onTimer(!timerOn) }, trailing = null)
            if (finishedAt == null) SheetItem(menuString(R.string.ui_mark_finished), onClick = { onFinished(System.currentTimeMillis()) }, trailing = null)
            else {
                SheetItem(menuString(R.string.ins_finish_date), onClick = {
                    val day = if (finishedAt == ReaderTrackerMath.UNKNOWN_FINISH) LocalDate.now() else Instant.ofEpochMilli(finishedAt).atZone(ZoneId.systemDefault()).toLocalDate()
                    pickDay(context, day) { onFinished(it.finishMillis()) }
                })
                SheetItem(menuString(R.string.ins_not_finished), onClick = { onFinished(null) }, trailing = null)
            }
        }
        if (sittings.isNotEmpty()) {
            SectionHeader(menuString(R.string.filter_history), action = menuString(R.string.ins_all_sessions).takeIf { sittings.size > 3 }, onAction = onAllSessions)
            SheetGroup {
                sittings.take(3).forEach { sitting ->
                    SheetItem(dayTitle(ReadingSittings.dayOf(sitting.last)), sittingDetail(sitting), onClick = { onEdit(sitting) }) { SittingTime(sitting) }
                }
            }
        }
    }
}
