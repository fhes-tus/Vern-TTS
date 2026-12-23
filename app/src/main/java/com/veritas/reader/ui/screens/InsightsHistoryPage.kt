package com.veritas.reader.ui.screens

import android.app.DatePickerDialog
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.veritas.reader.R
import com.veritas.reader.ReadingSessionMode
import com.veritas.reader.ReadingSitting
import com.veritas.reader.ReadingTimerSettings
import com.veritas.reader.SavedDocument
import com.veritas.reader.ui.kit.Button
import com.veritas.reader.ui.kit.DropdownMenu
import com.veritas.reader.ui.kit.DropdownMenuItem
import com.veritas.reader.ui.kit.FilterChip
import com.veritas.reader.ui.kit.OutlinedTextField
import com.veritas.reader.ui.kit.Surface
import com.veritas.reader.ui.kit.TextButton
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/*
 * Reading insights, History (owner approved, 23 December 2026): one row for each sitting, under its day.
 *
 *   [All][Reading][Listening][Book ▾]                ⋯ timer settings, add a session, export
 *   Today                                          45m
 *   cover · name · Listening · 8:10–8:45 pm        30m
 */
internal fun LazyListScope.insightsHistory(
    days: Map<LocalDate, List<ReadingSitting>>,
    documents: Map<String, SavedDocument>,
    mode: ReadingSessionMode?, onMode: (ReadingSessionMode?) -> Unit,
    bookId: String?, onBook: () -> Unit, onAnyBook: () -> Unit,
    onTimerSettings: () -> Unit, onAdd: (() -> Unit)?, onExport: (() -> Unit)?,
    onEdit: (ReadingSitting) -> Unit
) {
    item(key = "history-filters") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(null to R.string.ui_all, ReadingSessionMode.READING to R.string.ui_reading, ReadingSessionMode.LISTENING to R.string.ui_listening)
                    .forEach { (value, label) -> FilterChip(mode == value, { onMode(value) }, { Text(menuString(label)) }) }
                FilterChip(bookId != null, { if (bookId == null) onBook() else onAnyBook() }, {
                    Text(bookId?.let { documents[it]?.title } ?: menuString(R.string.ui_choose_book), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }, Modifier.testTag("insights-history-book"), trailingIcon = { Icon(Icons.Filled.ArrowDropDown, null) })
            }
            HistoryMenu(onTimerSettings, onAdd, onExport)
        }
    }
    val shown = days.mapValues { (_, items) -> items.filter { (mode == null || it.last.mode == mode) && (bookId == null || it.last.documentId == bookId) } }
        .filterValues { it.isNotEmpty() }
    if (shown.isEmpty()) item(key = "history-empty") {
        Text(menuString(R.string.ins_history_empty), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    val today = LocalDate.now()
    val week = shown.filterKeys { it > today.minusDays(7) }
    if (week.values.any { day -> day.any { !it.left && !it.last.manual } }) item(key = "history-week") { WeekDiary(week, today) }
    shown.forEach { (date, sittings) ->
        item(key = "history-date-$date") {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(dayTitle(date), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium.asBookTitle())
                Text(formatTrackerDuration(sittings.sumOf { it.millis }), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        items(sittings, key = { "sitting-${it.last.id}" }) { sitting ->
            val row = @Composable { SittingRow(sitting, documents[sitting.last.documentId]) { onEdit(sitting) } }
            if (sitting === shown.values.first().first()) TeachButton(VernTip.FIX_SESSION, content = row) else row()
        }
    }
}

@Composable
private fun HistoryMenu(onTimerSettings: () -> Unit, onAdd: (() -> Unit)?, onExport: (() -> Unit)?) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton({ open = true }, Modifier.testTag("insights-history-menu")) { Icon(Icons.Filled.MoreVert, menuString(R.string.ui_more_options)) }
        DropdownMenu(open, { open = false }) {
            DropdownMenuItem({ Text(menuString(R.string.ins_timer_settings)) }, { open = false; onTimerSettings() })
            DropdownMenuItem({ Text(menuString(R.string.ins_add_session)) }, { open = false; onAdd?.invoke() }, enabled = onAdd != null)
            DropdownMenuItem({ Text(menuString(R.string.insights_export_history)) }, { open = false; onExport?.invoke() }, enabled = onExport != null)
        }
    }
}

@Composable
internal fun dayTitle(date: LocalDate): String = when (date) {
    LocalDate.now() -> menuString(R.string.ui_today)
    LocalDate.now().minusDays(1) -> menuString(R.string.ins_yesterday)
    else -> date.format(DateTimeFormatter.ofPattern(android.text.format.DateFormat.getBestDateTimePattern(
        LocalConfiguration.current.locales[0], "EEEdMMMyyyy"), LocalConfiguration.current.locales[0]))
}

/** The hour and minute as the phone writes them, 12- or 24-hour. */
@Composable
internal fun insightsTime(millis: Long): String = android.text.format.DateFormat.getTimeFormat(LocalContext.current).format(java.util.Date(millis))

/** "Listening · 8:10 pm – 8:45 pm", and anything unusual about it. */
@Composable
internal fun sittingDetail(sitting: ReadingSitting): String {
    val session = sitting.last
    return listOfNotNull(
        menuString(if (session.mode == ReadingSessionMode.READING) R.string.ui_reading else R.string.ui_listening),
        if (session.manual) menuString(R.string.ins_by_hand) else "${insightsTime(sitting.startedAt)} – ${insightsTime(sitting.endedAt)}",
        menuString(R.string.l10n_in_progress).takeIf { session.closedReason == null },
        menuString(R.string.ins_edited).takeIf { !sitting.left && sitting.sessions.any { it.correctedMillis != null } },
        menuString(R.string.ins_not_counted).takeIf { sitting.left }
    ).joinToString(" · ")
}

@Composable
internal fun SittingTime(sitting: ReadingSitting) = Text(formatTrackerDuration(sitting.shownMillis), style = MaterialTheme.typography.titleSmall,
    color = if (sitting.left) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)

@Composable
internal fun SittingRow(sitting: ReadingSitting, document: SavedDocument?, onEdit: () -> Unit) {
    val session = sitting.last
    StudyRow(document ?: missingBook(session.documentId, session.title), session.title, sittingDetail(sitting),
        Modifier.clickable(role = Role.Button, onClickLabel = menuString(R.string.ui_edit), onClick = onEdit)) { SittingTime(sitting) }
}

/** The running timer, above every tab until it is stopped. */
@Composable
internal fun TimerBar(title: String, onStop: () -> Unit) {
    Surface(Modifier.fillMaxWidth().padding(horizontal = PageMargin, vertical = 4.dp).testTag("insights-timer"),
        shape = com.veritas.reader.VeritasPackStyle.compactShape(), color = MaterialTheme.colorScheme.secondaryContainer) {
        Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Outlined.Timer, null)
            Text(menuString(R.string.ins_timer_on, title), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            TextButton(onStop) { Text(menuString(R.string.ui_stop)) }
        }
    }
}

@Composable
private fun SaveError(id: Int) = Text(menuString(id), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error)

/** Changes the time of a sitting, or adds one by hand when [sitting] is null. */
@Composable
internal fun SittingSheet(
    sitting: ReadingSitting?, book: SavedDocument?, saving: Boolean, failed: Boolean,
    onPickBook: () -> Unit, onDismiss: () -> Unit,
    onAdd: (ReadingSessionMode, LocalDate, Long) -> Unit,
    onCorrect: (millis: Long?, leftOut: Boolean) -> Unit, onDelete: () -> Unit,
    draft: SittingDraft
) {
    val context = LocalContext.current
    val manual = sitting?.last?.manual == true
    val minutes = draft.minutes.toLongOrNull()?.takeIf { it in 1..1440 }
    PagedSheet("insights-session-sheet", Unit, onBack = null, onDismiss = { if (!saving) onDismiss() }, footer = {
        Button({
            val millis = (minutes ?: return@Button) * 60_000L
            if (sitting != null) onCorrect(millis, false) else onAdd(draft.mode, draft.date, millis)
        }, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = !saving && minutes != null && (sitting != null || book != null)) {
            Text(menuString(if (saving) R.string.insights_saving else R.string.ui_save))
        }
    }) {
        SheetHeader(menuString(if (sitting == null) R.string.ins_add_session else R.string.ins_change_time), sitting?.last?.title)
        if (sitting == null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ReadingSessionMode.entries.forEach { value ->
                    FilterChip(draft.mode == value, { draft.mode = value }, { Text(menuString(if (value == ReadingSessionMode.READING) R.string.ui_reading else R.string.ui_listening)) })
                }
            }
            SheetGroup {
                SheetItem(book?.title ?: menuString(R.string.ui_choose_book), onClick = onPickBook)
                SheetItem(menuString(R.string.ins_day), dayTitle(draft.date), onClick = { pickDay(context, draft.date) { draft.date = it } })
            }
        }
        OutlinedTextField(draft.minutes, { draft.minutes = it.filter(Char::isDigit).take(4) }, Modifier.fillMaxWidth().testTag("insights-session-minutes"),
            enabled = !saving, label = { Text(menuString(R.string.ins_minutes)) }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        if (sitting != null) SheetGroup {
            if (manual) SheetItem(menuString(R.string.ins_delete_session), enabled = !saving, onClick = onDelete, trailing = null)
            else {
                if (!sitting.left) SheetItem(menuString(R.string.ins_leave_out), enabled = !saving, onClick = { onCorrect(null, true) }, trailing = null)
                if (sitting.sessions.any { it.excluded || it.correctedMillis != null })
                    SheetItem(menuString(R.string.ins_use_measured, formatTrackerDuration(sitting.sessions.sumOf { it.measuredMillis })),
                        enabled = !saving, onClick = { onCorrect(null, false) }, trailing = null)
            }
        }
        if (failed) SaveError(R.string.insights_session_save_failed)
    }
}

/** What is typed in [SittingSheet]; kept outside it, because picking a book closes the sheet for a moment. */
internal class SittingDraft(sitting: ReadingSitting?) {
    var minutes by mutableStateOf(sitting?.let { (it.shownMillis / 60_000L).coerceAtLeast(1) }?.toString() ?: "20")
    var mode by mutableStateOf(ReadingSessionMode.READING)
    var date: LocalDate by mutableStateOf(LocalDate.now())
}

/** The phone's own calendar, today at the latest. */
internal fun pickDay(context: android.content.Context, from: LocalDate, onPick: (LocalDate) -> Unit) =
    DatePickerDialog(context, { _, year, month, day -> onPick(LocalDate.of(year, month + 1, day)) }, from.year, from.monthValue - 1, from.dayOfMonth)
        .apply { datePicker.maxDate = System.currentTimeMillis() }.show()

@Composable
internal fun TimerSettingsSheet(settings: ReadingTimerSettings?, saving: Boolean, failed: Boolean, onSave: (idleSeconds: Int?, explicitOnly: Boolean?) -> Unit, onDismiss: () -> Unit) {
    var idle by remember(settings) { mutableFloatStateOf((settings?.idleSeconds ?: com.veritas.reader.DEFAULT_IDLE_SECONDS) / 60f) }
    val minutes = kotlin.math.round(idle).toInt().coerceIn(1, 15)
    PagedSheet("insights-timer-sheet", Unit, onBack = null, onDismiss = onDismiss, footer = {
        Button({ onSave(minutes * 60, null) }, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = settings != null && !saving) { Text(menuString(R.string.ui_save)) }
    }) {
        SheetHeader(menuString(R.string.l10n_reading_timer))
        SheetGroup {
            SheetSwitchItem(menuString(R.string.ins_timer_only), menuString(R.string.ins_timer_only_detail), settings?.explicitOnly == true,
                enabled = settings != null && !saving) { onSave(null, it) }
            if (settings?.explicitOnly != true) SliderItem(menuString(R.string.ins_idle), formatTrackerDuration(minutes * 60_000L), idle, 1f..15f) { idle = it }
        }
        SheetNote(menuString(R.string.ins_idle_detail))
        if (failed) SaveError(R.string.insights_timer_save_failed)
    }
}

/** A day picked from the calendar as a finish date: noon, so a time zone change keeps the day. */
internal fun LocalDate.finishMillis(): Long = if (this == LocalDate.now()) System.currentTimeMillis()
    else atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
