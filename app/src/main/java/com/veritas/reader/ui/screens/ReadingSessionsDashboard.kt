package com.veritas.reader.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.veritas.reader.AppText
import com.veritas.reader.DocumentRepository
import com.veritas.reader.InsightsRange
import com.veritas.reader.OverviewFigures
import com.veritas.reader.R
import com.veritas.reader.ReaderSettings
import com.veritas.reader.ReaderTrackerMath
import com.veritas.reader.ReaderTrackerSnapshot
import com.veritas.reader.ReadingSessionMode
import com.veritas.reader.ReadingSessionTracker
import com.veritas.reader.ReadingSitting
import com.veritas.reader.ReadingSittings
import com.veritas.reader.ReadingTimerSettings
import com.veritas.reader.SavedDocument
import com.veritas.reader.addManualReadingSession
import com.veritas.reader.correctSitting
import com.veritas.reader.deleteManualReadingSession
import com.veritas.reader.loadReadingTimerSettings
import com.veritas.reader.restoreStreak
import com.veritas.reader.runCatchingCancellable
import com.veritas.reader.saveReadingGoal
import com.veritas.reader.saveReadingTimerSettings
import com.veritas.reader.setFinished
import com.veritas.reader.ui.kit.Surface
import com.veritas.reader.ui.kit.TextButton
import com.veritas.reader.writeReadingSessionsCsv
import com.veritas.reader.VernDialog as Dialog
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Reading insights: Overview, Books and History ([insightsOverview], [insightsBooks], [insightsHistory]) and their sheets. */
@Composable
internal fun ReadingSessionsDashboardDialog(snapshot: ReaderTrackerSnapshot, documents: List<SavedDocument>,
    readerSettings: ReaderSettings, onGoalMinutesChange: (Int) -> Unit, onDismiss: () -> Unit,
    onOpenDocument: (SavedDocument) -> Unit) {
    val context = LocalContext.current
    val repository = remember { DocumentRepository(context) }
    val tracker = remember { ReadingSessionTracker.get(context) }
    val scope = rememberCoroutineScope()
    val documentsById = remember(documents) { documents.associateBy { it.id } }
    val timedBook = tracker.timedDocument.collectAsState().value?.let(documentsById::get)

    var tab by rememberSaveable { mutableIntStateOf(0) }
    var range by rememberSaveable { mutableStateOf(InsightsRange.WEEK) }
    var back by rememberSaveable { mutableIntStateOf(0) }
    var sort by rememberSaveable { mutableStateOf(InsightsBookSort.RECENT) }
    var query by rememberSaveable { mutableStateOf<String?>(null) }
    var historyMode by rememberSaveable { mutableStateOf<ReadingSessionMode?>(null) }
    var historyBook by rememberSaveable { mutableStateOf<String?>(null) }

    // One sheet at a time.
    var openBook by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<ReadingSitting?>(null) }
    var adding by remember { mutableStateOf<SittingDraft?>(null) }
    var addingBook by remember { mutableStateOf<String?>(null) }
    var picking by remember { mutableStateOf(false) }
    var editingGoals by remember { mutableStateOf(false) }
    var timerSheet by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }

    // Years of sessions are too much to add up while the page is drawn.
    val figures by produceState<OverviewFigures?>(null, snapshot, range, back) {
        value = withContext(Dispatchers.Default) { OverviewFigures.of(snapshot, range, back) }
    }
    val days by produceState<Map<LocalDate, List<ReadingSitting>>?>(null, snapshot.sessions) {
        value = withContext(Dispatchers.Default) { ReadingSittings.byDay(snapshot.sessions) }
    }
    val restDays by produceState(emptySet<String>(), snapshot.activeDateKeys, snapshot.restoredDateKeys) {
        value = withContext(Dispatchers.Default) { ReaderTrackerMath.restDays(snapshot.activeDateKeys + snapshot.restoredDateKeys) }
    }
    val sessionsByBook = remember(snapshot.sessions) { snapshot.sessions.filter { it.activeMillis > 0 }.groupBy { it.documentId } }
    val books = remember(documents, sort, query, sessionsByBook, snapshot.completionDates) {
        sortInsightsBooks(documents, sort, query.orEmpty(), sessionsByBook, snapshot.completionDates)
    }

    /** Runs [write] off the main thread and reloads the page; the sheet closes only when it worked. */
    fun save(done: () -> Unit = {}, write: () -> Unit) {
        if (saving) return
        saving = true
        failed = false
        scope.launch {
            val worked = runCatchingCancellable { withContext(Dispatchers.IO + NonCancellable) { write() } }.isSuccess
            saving = false
            failed = !worked
            if (worked) { tracker.flush(); done() }
        }
    }
    fun export() {
        scope.launch {
            runCatchingCancellable {
                val file = withContext(Dispatchers.IO) {
                    val folder = java.io.File(context.cacheDir, "VernExports").apply { mkdirs() }
                    java.io.File(folder, "reading_sessions_${UUID.randomUUID()}.csv").apply {
                        bufferedWriter(Charsets.UTF_8).use { writeReadingSessionsCsv(snapshot.sessions, it) }
                    }
                }
                val uri = com.veritas.reader.SafeFileSharing.uri(context, "${context.packageName}.fileprovider", file)
                val intent = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/csv")
                    .putExtra(android.content.Intent.EXTRA_STREAM, uri).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                intent.clipData = android.content.ClipData.newRawUri("Reading sessions", uri)
                context.startActivity(android.content.Intent.createChooser(intent, AppText.get(context, R.string.insights_export_history)))
            }.onFailure {
                android.util.Log.w("Vern", "Reading history export failed", it)
                android.widget.Toast.makeText(context, AppText.get(context, R.string.insights_export_failed), android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }
    fun open(doc: SavedDocument) { onDismiss(); onOpenDocument(doc) }
    fun edit(sitting: ReadingSitting) { openBook = null; failed = false; editing = sitting }

    val scrolls = List(3) { rememberLazyListState() }
    // Back closes the book search first, then the page.
    Dialog(onDismissRequest = { if (tab == 1 && query != null) query = null else onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = com.veritas.reader.ui.kit.ContentWidth).fillMaxSize().statusBarsPadding().navigationBarsPadding(),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    PageHeader(menuString(R.string.ui_reading_insights)) {
                        IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, menuString(R.string.ui_close_insights)) }
                    }
                    // Small links: the Overview carries its own Week/Month/Year chips (owner approved, 15 December 2026).
                    Row(Modifier.fillMaxWidth().padding(horizontal = PageMargin - 12.dp)) {
                        listOf(R.string.filter_overview, R.string.l10n_books, R.string.filter_history).forEachIndexed { index, label ->
                            TextButton(onClick = { tab = index }, modifier = Modifier.testTag("insights-tab-$index")) {
                                Text(menuString(label), fontWeight = if (tab == index) FontWeight.Bold else FontWeight.Normal,
                                    color = if (tab == index) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    timedBook?.let { TimerBar(it.title) { tracker.explicitTimer(null) } }
                    Box(Modifier.weight(1f)) {
                        LazyColumn(Modifier.fillMaxSize().testTag("insights-content"), state = scrolls[tab],
                            contentPadding = PaddingValues(horizontal = PageMargin, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            when (tab) {
                                0 -> figures?.let { shown ->
                                    insightsOverview(snapshot, documentsById, shown, readerSettings.dailyGoalMinutes,
                                        onRangeChange = { range = it; back = 0 }, onBack = { back = it.coerceAtLeast(0) },
                                        onRestore = { save { repository.restoreStreak() } }, onEditGoal = { editingGoals = true }, onOpenBook = ::open,
                                        calendar = {
                                            CalendarHeatMap(snapshot.activeDateKeys, readingMillisByDate = snapshot.readingMillisByDate,
                                                restDateKeys = restDays, restoredDateKeys = snapshot.restoredDateKeys, day = { key ->
                                                    days?.get(LocalDate.parse(key)).orEmpty().forEach { sitting ->
                                                        SittingRow(sitting, documentsById[sitting.last.documentId]) { edit(sitting) }
                                                    }
                                                })
                                        })
                                }
                                1 -> insightsBooks(documents, books, sessionsByBook, snapshot.completionDates, sort, { sort = it }, query, { query = it }) { openBook = it.id }
                                else -> days?.let { known ->
                                    insightsHistory(known, documentsById, historyMode, { historyMode = it },
                                        historyBook?.takeIf { it in documentsById }, onBook = { picking = true }, onAnyBook = { historyBook = null },
                                        onTimerSettings = { failed = false; timerSheet = true },
                                        onAdd = { failed = false; addingBook = historyBook; adding = SittingDraft(null) }.takeIf { documents.isNotEmpty() },
                                        onExport = ::export.takeIf { snapshot.sessions.isNotEmpty() }, onEdit = ::edit)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    openBook?.let(documentsById::get)?.let { doc ->
        InsightsBookSheet(doc, sessionsByBook[doc.id].orEmpty(), snapshot.completionDates[doc.id], timerOn = timedBook?.id == doc.id,
            onContinue = { open(doc) },
            onTimer = { on -> tracker.explicitTimer(doc.id.takeIf { on }); if (on) open(doc) },
            onFinished = { at -> save { repository.setFinished(doc.id, doc.title, at) } },
            onAllSessions = { openBook = null; historyMode = null; historyBook = doc.id; tab = 2 },
            onEdit = ::edit, onDismiss = { openBook = null })
    }
    val draft = adding
    when {
        // Picking a book for the filter, or for a session being added; the draft waits underneath.
        picking -> StudyBookPickerDialog(documents, onSelect = { doc -> picking = false; if (draft != null) addingBook = doc.id else historyBook = doc.id },
            onGoToLibrary = onDismiss, onDismiss = { picking = false }, title = menuString(R.string.ui_choose_book))
        draft != null -> {
            val id = remember(draft) { UUID.randomUUID().toString() } // The same row if saving is tried again.
            SittingSheet(null, addingBook?.let(documentsById::get), saving, failed, onPickBook = { picking = true }, onDismiss = { adding = null },
                onAdd = { mode, date, millis -> addingBook?.let { book -> save({ adding = null }) { repository.addManualReadingSession(id, book, mode, date, millis) } } },
                onCorrect = { _, _ -> }, onDelete = {}, draft = draft)
        }
        else -> editing?.let { sitting ->
            SittingSheet(sitting, null, saving, failed, onPickBook = {}, onDismiss = { editing = null }, onAdd = { _, _, _ -> },
                onCorrect = { millis, leftOut -> save({ editing = null }) { repository.correctSitting(sitting.sessions, millis, leftOut) } },
                onDelete = { save({ editing = null }) { repository.deleteManualReadingSession(sitting.last.id) } },
                draft = remember(sitting) { SittingDraft(sitting) })
        }
    }
    if (editingGoals) ReadingGoalSheet(snapshot.goal?.goal, readerSettings.dailyGoalMinutes, onGoalMinutesChange, onSave = { goal ->
        editingGoals = false
        save { repository.saveReadingGoal(goal) }
    }, onDismiss = { editingGoals = false })
    if (timerSheet) {
        var settings by remember { mutableStateOf<ReadingTimerSettings?>(null) }
        LaunchedEffect(Unit) { settings = withContext(Dispatchers.IO) { runCatching { repository.loadReadingTimerSettings() }.getOrNull() } }
        TimerSettingsSheet(settings, saving, failed, onSave = { idle, only ->
            save({ if (only == null) timerSheet = false }) { settings = repository.saveReadingTimerSettings(idle, only) }
        }, onDismiss = { timerSheet = false })
    }
}
