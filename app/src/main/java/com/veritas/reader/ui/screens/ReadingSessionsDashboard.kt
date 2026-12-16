package com.veritas.reader.ui.screens

import com.veritas.reader.VernAlertDialog as AlertDialog


import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import com.veritas.reader.ui.kit.DropdownMenuItem
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.veritas.reader.VernDialog as Dialog
import androidx.compose.ui.window.DialogProperties
import com.veritas.reader.*
import com.veritas.reader.AppText
import com.veritas.reader.R
import com.veritas.reader.restoreStreak
import com.veritas.reader.saveReadingGoal
import com.veritas.reader.ui.VeritasSleekSlider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID
import com.veritas.reader.ui.kit.DropdownMenu
import com.veritas.reader.ui.kit.FilterChip
import com.veritas.reader.ui.kit.OutlinedTextField
import com.veritas.reader.ui.kit.Surface
import com.veritas.reader.ui.kit.Switch
import com.veritas.reader.ui.kit.TextButton

@Composable
internal fun ReadingSessionsDashboardDialog(snapshot: ReaderTrackerSnapshot, documents: List<SavedDocument>,
    readerSettings: ReaderSettings, onGoalMinutesChange: (Int) -> Unit, onDismiss: () -> Unit,
    onOpenDocument: (SavedDocument) -> Unit) {
    val context = LocalContext.current
    val repository = remember { DocumentRepository(context) }
    val tracker = remember { ReadingSessionTracker.get(context) }
    val scope = rememberCoroutineScope()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var edit by remember { mutableStateOf<ReadingSession?>(null) }
    var manual by remember { mutableStateOf(false) }
    var savingSession by remember { mutableStateOf(false) }
    var sessionSaveFailed by remember { mutableStateOf(false) }
    var timerSettings by remember { mutableStateOf<ReadingTimerSettings?>(null) }
    var idleDraft by remember { mutableIntStateOf(120) }
    var savingTimer by remember { mutableStateOf(false) }
    var timerSaveFailed by remember { mutableStateOf(false) }
    var retryTimerLoad by remember { mutableIntStateOf(0) }
    LaunchedEffect(repository, retryTimerLoad) {
        timerSaveFailed = false
        try {
            val settings = withContext(Dispatchers.IO) { repository.loadReadingTimerSettings() }
            timerSettings = settings
            idleDraft = settings.idleSeconds
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            timerSaveFailed = true
        }
    }
    fun saveTimerSettings(idleSeconds: Int? = null, explicitOnly: Boolean? = null) {
        val current = timerSettings ?: return
        val changed = (idleSeconds ?: current.idleSeconds) != current.idleSeconds ||
            (explicitOnly ?: current.explicitOnly) != current.explicitOnly
        if (savingTimer || !changed) return
        savingTimer = true
        timerSaveFailed = false
        scope.launch {
            try {
                timerSettings = withContext(Dispatchers.IO) {
                    repository.saveReadingTimerSettings(idleSeconds, explicitOnly)
                }
                tracker.flush()
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                timerSaveFailed = true
            } finally {
                idleDraft = timerSettings?.idleSeconds ?: current.idleSeconds
                savingTimer = false
            }
        }
    }
    fun dismissEditor() {
        manual = false
        edit = null
        sessionSaveFailed = false
    }
    fun saveSession(save: () -> Unit) {
        if (savingSession) return
        savingSession = true
        sessionSaveFailed = false
        scope.launch {
            try {
                withContext(Dispatchers.IO) { save() }
                tracker.flush()
                dismissEditor()
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                sessionSaveFailed = true
            } finally {
                savingSession = false
            }
        }
    }
    fun dismissDashboard() {
        if (!savingSession && !savingTimer) onDismiss()
    }
    val today = LocalDate.now()
    val todayKey = today.toString()
    val weekStart = today.minusDays(today.dayOfWeek.value.toLong() - 1)
    val weekKeys = List(7) { weekStart.plusDays(it.toLong()).toString() }
    val sessions = snapshot.sessions.filterNot { it.excluded }.filter { it.activeMillis > 0 }
    val locationSummaries = remember(snapshot.sessions) { readingLocationSummaries(snapshot.sessions) }
    val locationsByBook = remember(sessions, locationSummaries) {
        sessions.groupBy { it.documentId }.mapValues { (_, items) ->
            ReadingLocationSummary(items.sumOf { locationSummaries[it.id]?.firstVisitMillis ?: 0 },
                items.sumOf { locationSummaries[it.id]?.revisitMillis ?: 0 }, items.sumOf { locationSummaries[it.id]?.unknownMillis ?: 0 })
        }
    }
    var csvError by remember { mutableStateOf<String?>(null) }
    val sessionsByBook = remember(sessions) { sessions.groupBy { it.documentId } }
    val documentsById = remember(documents) { documents.associateBy { it.id } }
    val historyByDay = remember(snapshot.sessions) {
        snapshot.sessions.filter { it.measuredMillis > 0 }.sortedByDescending { it.startedAt }
            .groupBy { it.manualDate ?: java.time.Instant.ofEpochMilli(it.startedAt).atZone(ZoneId.systemDefault()).toLocalDate() }
            .toSortedMap(reverseOrder())
    }
    var editingGoal by remember { mutableStateOf(false) }
    var range by rememberSaveable { mutableStateOf(com.veritas.reader.InsightsRange.WEEK) }
    var calendarOpen by rememberSaveable { mutableStateOf(false) }
    fun refreshAfter(write: () -> Unit) {
        scope.launch {
            com.veritas.reader.runCatchingCancellable { withContext(Dispatchers.IO + kotlinx.coroutines.NonCancellable) { write() } }
            tracker.flush() // reloads the snapshot
        }
    }
    if (editingGoal) ReadingGoalSheet(snapshot.goal?.goal, onSave = { goal ->
        editingGoal = false
        refreshAfter { repository.saveReadingGoal(goal) }
    }, onDismiss = { editingGoal = false })
    val overviewScroll = rememberLazyListState()
    val booksScroll = rememberLazyListState()
    val historyScroll = rememberLazyListState()

    Dialog(
        onDismissRequest = ::dismissDashboard,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                Column(
                    Modifier
                        .widthIn(max = 760.dp)
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                PageHeader(menuString(R.string.ui_reading_insights)) {
                    IconButton(onClick = ::dismissDashboard, enabled = !savingSession && !savingTimer) { Icon(Icons.Default.Close, menuString(R.string.ui_close_insights)) }
                }
                // Small links: the Overview carries its own Week/Month/Year chips (owner approved, 15 December 2026).
                Row(Modifier.fillMaxWidth().padding(horizontal = PageMargin - 12.dp)) {
                    listOf(R.string.filter_overview, R.string.l10n_books, R.string.filter_history).forEachIndexed { index, label ->
                        com.veritas.reader.ui.kit.TextButton(onClick = { tab = index }, modifier = Modifier.testTag("insights-tab-$index")) {
                            Text(menuString(label), fontWeight = if (tab == index) androidx.compose.ui.text.font.FontWeight.Bold else androidx.compose.ui.text.font.FontWeight.Normal,
                                color = if (tab == index) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                LazyColumn(Modifier.weight(1f).testTag("insights-content"), state = when (tab) { 0 -> overviewScroll; 1 -> booksScroll; else -> historyScroll }, contentPadding = PaddingValues(horizontal = PageMargin, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    if (tab == 0) {
                        insightsOverview(
                            snapshot = snapshot, documents = documentsById, range = range, onRangeChange = { range = it },
                            calendarOpen = calendarOpen, onToggleCalendar = { calendarOpen = !calendarOpen },
                            onRestore = { refreshAfter { repository.restoreStreak() } }, onEditGoal = { editingGoal = true },
                            onOpenBook = { doc -> onDismiss(); onOpenDocument(doc) },
                            calendar = { CalendarHeatMap(snapshot.activeDateKeys, readingMillisByDate = snapshot.readingMillisByDate) }
                        )
                    } else if (tab == 1) {
                        item(key = "books-summary") {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                SectionHeader(menuString(R.string.l10n_your_reading_shelf))
                                Row(Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    CompactStat(localizedUiValue(documents.size), menuString(R.string.l10n_books), Modifier.weight(1f))
                                    CompactStat(localizedUiValue(documents.count { it.id in snapshot.completionDates }), menuString(R.string.ui_finished), Modifier.weight(1f))
                                    CompactStat(localizedUiValue(sessionsByBook.keys.count { it in documentsById }), menuString(R.string.l10n_with_activity), Modifier.weight(1f))
                                }
                                if (documents.isEmpty()) Text(menuString(R.string.ui_add_a_book_to_start_reading))
                            }
                        }
                        items(documents, key = { "book-${it.id}" }) { doc ->
                            InsightsBookCard(doc, sessionsByBook[doc.id].orEmpty(), snapshot.completionDates[doc.id],
                                onContinue = { onDismiss(); onOpenDocument(doc) },
                                onTimer = { tracker.explicitTimer(doc.id); onDismiss(); onOpenDocument(doc) },
                                onFinish = { scope.launch(Dispatchers.IO) {
                                    repository.recordDocumentCompletion(doc.id, doc.title, System.currentTimeMillis()); tracker.flush()
                                } }, locationSummary = locationsByBook[doc.id])
                        }
                    } else {
                        item {
                            InsightsDetailCard(menuString(R.string.ui_today)) {
                                InsightsModeBars(snapshot.measuredReadingMillisByDate[todayKey] ?: 0,
                                    snapshot.listeningMillisByDate[todayKey] ?: 0, "today")
                                if ((snapshot.legacyReadingMillisByDate[todayKey] ?: 0) > 0) Text(menuString(R.string.l10n_dynamic_173, localizedUiValue(formatTrackerDuration(snapshot.legacyReadingMillisByDate.getValue(todayKey)))))
                                if (sessions.isEmpty()) Text(menuString(R.string.ui_your_first_measured_session_will_appear_here_reading_stops_after))
                            }
                        }
                        item {
                            InsightsDetailCard(menuString(R.string.ui_daily_goal)) {
                                val todayMillis = snapshot.readingMillisByDate[todayKey] ?: 0
                                val goal = readerSettings.dailyGoalMinutes
                                InsightsGoalRing(todayMillis, goal)
                                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    (listOf(0, 15, 30, 45, 60) + listOf(goal).filter { it > 0 }).distinct().sorted().forEach { minutes ->
                                        FilterChip(selected = goal == minutes, onClick = { onGoalMinutesChange(minutes) },
                                            label = { Text(if (minutes == 0) menuString(R.string.ui_off) else formatTrackerDuration(minutes * 60_000L)) })
                                    }
                                }
                            }
                        }
                        item {
                            InsightsDetailCard(menuString(R.string.l10n_reading_timer)) {
                                Text(menuString(R.string.ui_automatic_reading_measures_visible_reader_time_after_interaction), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                val explicitOnly = timerSettings?.explicitOnly == true
                                val timerEnabled = timerSettings != null && !savingTimer
                                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(
                                    value = explicitOnly, enabled = timerEnabled, role = Role.Switch,
                                    onValueChange = { saveTimerSettings(explicitOnly = it) }
                                ), verticalAlignment = Alignment.CenterVertically) {
                                    Text(menuString(R.string.ui_use_an_explicit_timer_only), modifier = Modifier.weight(1f))
                                    Switch(checked = explicitOnly, onCheckedChange = null, enabled = timerEnabled)
                                }
                                Text(menuString(R.string.l10n_dynamic_174, localizedUiValue(idleDraft / 60), localizedUiValue(idleDraft % 60)))
                                VeritasSleekSlider(value = idleDraft.toFloat(),
                                    onValueChange = { idleDraft = it.toInt() }, valueRange = 30f..900f,
                                    enabled = timerSettings != null && !savingTimer,
                                    onValueChangeFinished = { saveTimerSettings(idleSeconds = idleDraft) })
                                if (timerSaveFailed) {
                                    InsightsSaveError(menuString(R.string.insights_timer_save_failed))
                                    if (timerSettings == null) {
                                        TextButton(onClick = { retryTimerLoad++ }) {
                                            Text(menuString(R.string.ui_try_again))
                                        }
                                    }
                                }
                                Text(menuString(R.string.ui_start_a_timer_from_books_it_runs_while_that_book_s_reader_is_visi), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                TextButton(onClick = { tracker.explicitTimer(null) }) { Text(menuString(R.string.ui_stop_reading_timer)) }
                            }
                        }

                        item {
                            val exportSessions: () -> Unit = { scope.launch {
                                try {
                                    val file = kotlinx.coroutines.withContext(Dispatchers.IO) {
                                        val folder = java.io.File(context.cacheDir, "VernExports").apply { mkdirs() }
                                        val output = java.io.File(folder, "reading_sessions_${java.util.UUID.randomUUID()}.csv")
                                        output.bufferedWriter(Charsets.UTF_8).use { writeReadingSessionsCsv(snapshot.sessions, it) }
                                        output
                                    }
                                    val uri = com.veritas.reader.SafeFileSharing.uri(context, "${context.packageName}.fileprovider", file)
                                    val intent = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/csv")
                                        .putExtra(android.content.Intent.EXTRA_STREAM, uri)
                                        .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    intent.clipData = android.content.ClipData.newRawUri("Reading sessions", uri)
                                    context.startActivity(android.content.Intent.createChooser(intent, AppText.get(context, R.string.insights_export_history)))
                                } catch (error: Exception) { if (error is kotlinx.coroutines.CancellationException) throw error; android.util.Log.w("Vern", "Reading history export failed", error); csvError = AppText.get(context, R.string.insights_export_failed) }
                            } }
                            SheetGroup {
                                SheetItem(menuString(R.string.ui_add_manual_session), enabled = documents.isNotEmpty(), onClick = { manual = true })
                                SheetItem(menuString(R.string.ui_export_sessions_csv), enabled = snapshot.sessions.isNotEmpty(), onClick = exportSessions)
                            }
                            csvError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                        }
                        if (sessions.isEmpty()) item { Text(menuString(R.string.ui_no_measured_sessions_yet_earlier_aggregate_totals_remain_preserve), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        historyByDay.forEach { (date, entries) ->
                            item(key = "history-date-$date") {
                                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(if (date == today) menuString(R.string.ui_today_s_sessions) else date.format(DateTimeFormatter.ofPattern("EEE, d MMM yyyy", androidx.compose.ui.platform.LocalConfiguration.current.locales[0])),
                                        style = MaterialTheme.typography.titleMedium.asBookTitle(), modifier = Modifier.weight(1f))
                                    Text(localizedUiValue(entries.size), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            items(entries, key = { "session-${it.id}" }) { session ->
                                InsightsSessionCard(session, documentsById[session.documentId], onEdit = { edit = session })
                            }
                        }
                    }
                }
                if (com.veritas.reader.ui.OnboardingController.activeStep == com.veritas.reader.ui.OnboardingStep.INSIGHTS_PAGE_SPOTLIGHT) {
                    InsightsDetailCard(menuString(R.string.ui_reading_insights)) {
                        Text(menuString(com.veritas.reader.ui.OnboardingStep.INSIGHTS_PAGE_SPOTLIGHT.bodyRes))
                        Row {
                            TextButton(onClick = { onDismiss(); com.veritas.reader.ui.OnboardingController.activeStep = com.veritas.reader.ui.OnboardingStep.INSIGHTS_SPOTLIGHT }) { Text(menuString(R.string.ui_back)) }
                            TextButton(onClick = { onDismiss(); com.veritas.reader.ui.OnboardingController.activeStep = com.veritas.reader.ui.OnboardingStep.NOTES_TAB_SPOTLIGHT }) { Text(menuString(R.string.ui_next)) }
                        }
                    }
                }
            }
        }
    }
    }
    val editedSession = edit
    if (manual || editedSession != null) {
        val manualSessionId = remember { UUID.randomUUID().toString() }
        SessionEditor(documents, editedSession, savingSession, sessionSaveFailed, onDismiss = ::dismissEditor,
            onAdd = { documentId, mode, date, duration ->
                saveSession { repository.addManualReadingSession(manualSessionId, documentId, mode, date, duration) }
            },
            onCorrect = { duration, excluded ->
                if (editedSession != null) saveSession {
                    repository.correctReadingSession(editedSession.id, duration, excluded)
                }
            })
    }
}

@Composable
private fun InsightsSaveError(message: String) {
    Text(message, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error)
}

@Composable
private fun SessionEditor(
    documents: List<SavedDocument>,
    session: ReadingSession?,
    saving: Boolean,
    saveFailed: Boolean,
    onDismiss: () -> Unit,
    onAdd: (String, ReadingSessionMode, LocalDate, Long) -> Unit,
    onCorrect: (Long?, Boolean) -> Unit
) {
    var bookId by remember { mutableStateOf(documents.firstOrNull()?.id) }
    val book = documents.firstOrNull { it.id == bookId }
    var menu by remember { mutableStateOf(false) }
    var mode by remember { mutableStateOf(session?.mode ?: ReadingSessionMode.READING) }
    var minutes by remember {
        mutableStateOf(if (session == null) "20" else ((session.correctedMillis ?: session.measuredMillis) / 60_000.0).toString())
    }
    val today = LocalDate.now()
    var date by remember { mutableStateOf(today.toString()) }
    val duration = minutes.toDoubleOrNull()?.takeIf { it.isFinite() && it in 0.0..1440.0 }
        ?.let { (it * 60_000).toLong() }?.takeIf { it > 0L }
    val selectedDate = remember(date) {
        date.trim().takeIf { it.length == 10 }?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    }
    val dateError = when {
        selectedDate == null -> R.string.insights_invalid_session_date
        selectedDate.isAfter(today) -> R.string.insights_future_session_date
        else -> null
    }
    AlertDialog(onDismissRequest = { if (!saving) onDismiss() }, title = {
        Text(menuString(if (session == null) R.string.ui_manual_session else R.string.ui_correct_duration))
    }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (session == null) {
                Box {
                    TextButton(enabled = !saving, onClick = { menu = true }) {
                        Text(book?.title ?: menuString(R.string.ui_choose_book))
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        documents.forEach { doc ->
                            DropdownMenuItem(text = { Text(doc.title) }, onClick = { bookId = doc.id; menu = false })
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ReadingSessionMode.entries.forEach { value ->
                        FilterChip(mode == value, enabled = !saving, onClick = { mode = value }, label = {
                            Text(menuString(if (value == ReadingSessionMode.READING) R.string.ui_reading
                                else R.string.ui_listening))
                        })
                    }
                }
                OutlinedTextField(date, onValueChange = { date = it }, enabled = !saving,
                    label = { Text(menuString(R.string.ui_date_yyyy_mm_dd)) }, singleLine = true,
                    isError = dateError != null, supportingText = dateError?.let { id -> { Text(menuString(id)) } })
            } else Text(menuString(R.string.ui_the_measured_duration_remains_in_the_record_this_correction_chang))
            OutlinedTextField(minutes, onValueChange = { minutes = it }, enabled = !saving,
                label = { Text(menuString(R.string.ui_active_minutes)) }, singleLine = true)
            if (session != null) {
                TextButton(enabled = !saving, onClick = { onCorrect(null, true) }) {
                    Text(menuString(R.string.ui_exclude_this_session_from_totals))
                }
                if (session.correctedMillis != null || session.excluded) {
                    TextButton(enabled = !saving, onClick = { onCorrect(null, false) }) {
                        Text(menuString(R.string.ui_restore_original_measurement))
                    }
                }
            }
            if (saveFailed) InsightsSaveError(menuString(R.string.insights_session_save_failed))
        }
    }, confirmButton = {
        TextButton(enabled = !saving && duration != null && (session != null || book != null && dateError == null), onClick = {
            if (duration != null) {
                if (session != null) onCorrect(duration, false)
                else if (book != null && selectedDate != null && dateError == null) onAdd(book.id, mode, selectedDate, duration)
            }
        }) { Text(menuString(if (saving) R.string.insights_saving else R.string.ui_save)) }
    }, dismissButton = {
        TextButton(enabled = !saving, onClick = onDismiss) { Text(menuString(R.string.ui_cancel)) }
    })
}
