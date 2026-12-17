package com.veritas.reader.ui.screens

import com.veritas.reader.ui.expandTurn
import com.veritas.reader.ui.coverClick
import com.veritas.reader.ui.animateVeritasItem
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.veritas.reader.InsightsPeriods
import com.veritas.reader.InsightsRange
import com.veritas.reader.R
import com.veritas.reader.ReaderTrackerSnapshot
import com.veritas.reader.SavedDocument
import com.veritas.reader.ui.kit.FilterChip
import com.veritas.reader.ui.kit.LinearProgressIndicator
import com.veritas.reader.ui.kit.TextButton
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale

/*
 * Reading insights, Overview (owner approved, 15 December 2026). One range for the whole page, few boxes:
 *
 *   [Week][Month][Year]
 *   total read and heard, change on the period before, bars
 *   streak line with Restore · goal · records · when you read · books in the period · review · calendar (folded)
 */
internal fun LazyListScope.insightsOverview(
    snapshot: ReaderTrackerSnapshot,
    documents: Map<String, SavedDocument>,
    range: InsightsRange,
    onRangeChange: (InsightsRange) -> Unit,
    calendarOpen: Boolean,
    onToggleCalendar: () -> Unit,
    onRestore: () -> Unit,
    onEditGoal: () -> Unit,
    onOpenBook: (SavedDocument) -> Unit,
    calendar: @Composable () -> Unit
) {
    val today = LocalDate.now()
    val days = InsightsPeriods.days(range, today)
    val daySet = days.toSet()
    val total = days.sumOf { snapshot.readingMillisByDate[it] ?: 0L }
    val before = InsightsPeriods.previousDays(range, today).sumOf { snapshot.readingMillisByDate[it] ?: 0L }

    item(key = "range") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(InsightsRange.WEEK to R.string.ui_this_week, InsightsRange.MONTH to R.string.ui_month, InsightsRange.YEAR to R.string.ui_year)
                .forEach { (value, label) -> FilterChip(range == value, { onRangeChange(value) }, { Text(menuString(label)) },
                    Modifier.testTag("insights-range-${value.name.lowercase()}")) }
        }
    }
    item(key = "total") {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(formatTrackerDuration(total), style = MaterialTheme.typography.displayMedium.asBookTitle(), modifier = Modifier.testTag("insights-total"))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(menuString(R.string.iv_read_and_heard), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val change = total - before
                if (change != 0L && before > 0L) Text(formatChange(range, change), style = MaterialTheme.typography.bodyMedium,
                    color = if (change > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
            }
        }
    }
    item(key = "bars") {
        val bars = InsightsPeriods.bars(range, today, snapshot.readingMillisByDate)
        val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
        val now = when (range) {
            InsightsRange.WEEK -> today.dayOfWeek.value - 1
            InsightsRange.MONTH -> (today.dayOfMonth - 1) / 7
            InsightsRange.YEAR -> today.monthValue - 1
        }
        if (range == InsightsRange.WEEK) MiniWeekBars(bars.map { it.second }, height = 96.dp, todayIndex = now, showValues = true)
        else PeriodBars(bars.map { it.second }, bars.map { (start, _) ->
            if (range == InsightsRange.YEAR) java.time.Month.of(start).getDisplayName(TextStyle.NARROW_STANDALONE, locale) else localizedUiValue(start)
        }, now)
    }
    item(key = "streak") {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (snapshot.currentStreak >= 2) StreakFlame(size = 22.dp)
            Text(listOfNotNull(
                menuString(R.string.iv_streak_days, localizedUiValue(snapshot.currentStreak)),
                menuString(R.string.iv_best_streak, localizedUiValue(snapshot.longestStreak)).takeIf { snapshot.longestStreak > snapshot.currentStreak }
            ).joinToString(" · "), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            if (snapshot.canRestoreStreak) TextButton(onRestore, Modifier.testTag("insights-restore-streak")) { Text(menuString(R.string.iv_restore_streak)) }
        }
        if (snapshot.canRestoreStreak) Text(menuString(R.string.iv_restores_left, localizedUiValue(snapshot.restoresLeftThisMonth)),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    item(key = "goal") { GoalLine(snapshot, onEditGoal) }
    item(key = "records") { Records(snapshot) }
    item(key = "hours") {
        val hours = InsightsPeriods.hours(snapshot.sessions, daySet)
        if (hours.sum() > 0) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionHeader(menuString(R.string.iv_when_you_read))
            val peak = hours.indices.maxBy { hours[it] }
            Text(menuString(R.string.iv_peak_hour, hourLabel(peak)), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            HourStrip(hours, peak)
        }
    }
    val books = InsightsPeriods.books(snapshot.sessions, daySet).filter { it.first in documents }
    if (books.isNotEmpty()) item(key = "books") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionHeader(menuString(R.string.iv_books_in_period))
            LazyRow(Modifier.pageBleed(), contentPadding = PaddingValues(horizontal = PageMargin), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                items(books, key = { it.first }) { (id, _, millis) ->
                    val doc = documents.getValue(id)
                    Column(animateVeritasItem().width(84.dp).coverClick { onOpenBook(doc) }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        BookCover(doc, Modifier.fillMaxWidth(), elevation = 3.dp)
                        Text(formatTrackerDuration(millis), style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
    item(key = "review") { InsightsReviewCard(year = range == InsightsRange.YEAR) }
    item(key = "app-time") {
        Text(menuString(R.string.iv_app_time, formatTrackerDuration(snapshot.weeklyUsageMillis)), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        snapshot.readingWordsPerMinute?.let { wpm ->
            Text(menuString(R.string.iv_speed, localizedUiValue(wpm)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    item(key = "calendar-toggle") {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onToggleCalendar).testTag("insights-calendar-toggle"),
            verticalAlignment = Alignment.CenterVertically) {
            Text(menuString(R.string.iv_calendar), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            Icon(Icons.Filled.KeyboardArrowDown, menuString(if (calendarOpen) R.string.ui_collapse else R.string.ui_expand),
                Modifier.expandTurn(calendarOpen), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (calendarOpen) item(key = "calendar") { calendar() }
}

@Composable
private fun formatChange(range: InsightsRange, change: Long): String {
    val amount = formatTrackerDuration(kotlin.math.abs(change))
    return menuString(when (range) {
        InsightsRange.WEEK -> if (change > 0) R.string.iv_up_on_last_week else R.string.iv_down_on_last_week
        InsightsRange.MONTH -> if (change > 0) R.string.iv_up_on_last_month else R.string.iv_down_on_last_month
        InsightsRange.YEAR -> if (change > 0) R.string.iv_up_on_last_year else R.string.iv_down_on_last_year
    }, amount)
}

/** Bars in the style of [MiniWeekBars], for the weeks of a month or the months of a year. */
@Composable
private fun PeriodBars(values: List<Long>, labels: List<String>, current: Int, height: Dp = 96.dp) {
    val scheme = MaterialTheme.colorScheme
    val max = values.maxOrNull()?.coerceAtLeast(1L) ?: 1L
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        values.forEachIndexed { i, value ->
            val fraction by animateFloatAsState(value.toFloat() / max, com.veritas.reader.ui.VeritasMotion.spatialSlow(), label = "periodBar$i")
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) { contentDescription = "${labels[i]}, ${formatTrackerDuration(value)}" },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.Bottom)) {
                if (values.size <= 6) Text(if (value > 0L) formatTrackerDuration(value) else "", Modifier.clearAndSetSemantics {},
                    style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, maxLines = 1, softWrap = false)
                Box(Modifier.height(height), contentAlignment = Alignment.BottomCenter) {
                    Box(Modifier.width(18.dp).height((height * fraction.coerceIn(0f, 1f)).coerceAtLeast(3.dp))
                        .clip(RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp))
                        .background(when {
                            value <= 0L -> scheme.outlineVariant
                            i == current -> scheme.primary
                            else -> scheme.primary.copy(alpha = .45f)
                        }))
                }
                Text(labels[i], Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.bodySmall,
                    fontWeight = if (i == current) FontWeight.Bold else FontWeight.Normal,
                    color = if (i == current) scheme.onSurface else scheme.onSurfaceVariant)
            }
        }
    }
}

/** The goal as one line and a bar; tapping sets or changes it. */
@Composable
private fun GoalLine(snapshot: ReaderTrackerSnapshot, onEdit: () -> Unit) {
    val progress = snapshot.goal
    Column(Modifier.fillMaxWidth().clickable(onClick = onEdit).padding(vertical = 4.dp).testTag("insights-goal"),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (progress == null) {
            Text(menuString(R.string.iv_set_goal), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            return@Column
        }
        Row(verticalAlignment = Alignment.Bottom) {
            Text(menuString(R.string.iv_goal_line, localizedUiValue(progress.done), localizedUiValue(progress.goal.target), goalKindLabel(progress.goal.kind)),
                Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Text(menuString(when { progress.reached -> R.string.iv_reached; progress.onTrack -> R.string.iv_on_track; else -> R.string.iv_behind }),
                style = MaterialTheme.typography.labelLarge,
                color = if (progress.onTrack) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
        }
        LinearProgressIndicator({ (progress.done.toFloat() / progress.goal.target).coerceIn(0f, 1f) }, Modifier.fillMaxWidth().height(6.dp))
    }
}

/** Personal records over everything recorded. */
@Composable
private fun Records(snapshot: ReaderTrackerSnapshot) {
    val day = InsightsPeriods.bestDay(snapshot.readingMillisByDate)
    val week = InsightsPeriods.bestWeek(snapshot.readingMillisByDate)
    if (day == null && snapshot.longestStreak == 0) return
    val dateFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeader(menuString(R.string.iv_records))
        day?.let { (date, millis) -> RecordRow(menuString(R.string.iv_best_day), formatTrackerDuration(millis), LocalDate.parse(date).format(dateFormat)) }
        week?.let { (monday, millis) -> RecordRow(menuString(R.string.iv_best_week), formatTrackerDuration(millis), LocalDate.parse(monday).format(dateFormat)) }
        if (snapshot.longestStreak > 0) RecordRow(menuString(R.string.iv_longest_run), menuString(R.string.iv_streak_days, localizedUiValue(snapshot.longestStreak)), null)
    }
}

@Composable
private fun RecordRow(label: String, value: String, detail: String?) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(horizontalAlignment = Alignment.End) {
            Text(value, style = MaterialTheme.typography.titleMedium.asBookTitle())
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Twenty-four thin bars, midnight to midnight, the busiest hour in full colour. */
@Composable
private fun HourStrip(hours: LongArray, peak: Int) {
    val scheme = MaterialTheme.colorScheme
    val max = hours.max().coerceAtLeast(1L)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Canvas(Modifier.fillMaxWidth().height(48.dp).clearAndSetSemantics {}) {
            val slot = size.width / 24f
            val bar = slot * .62f
            hours.forEachIndexed { h, millis ->
                val height = (size.height * millis / max).coerceAtLeast(2.dp.toPx())
                drawRoundRect(if (h == peak) scheme.primary else if (millis > 0) scheme.primary.copy(alpha = .4f) else scheme.outlineVariant,
                    Offset(h * slot + (slot - bar) / 2f, size.height - height), Size(bar, height), CornerRadius(bar / 2f))
            }
        }
        Row(Modifier.fillMaxWidth()) {
            listOf(0, 6, 12, 18).forEach { h ->
                Text(hourLabel(h), Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
            }
        }
    }
}
