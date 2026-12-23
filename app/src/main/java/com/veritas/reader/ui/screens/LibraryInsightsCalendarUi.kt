package com.veritas.reader.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.veritas.reader.R
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import com.veritas.reader.ui.kit.Card
import com.veritas.reader.ui.kit.VernMaterial
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.ui.text.style.TextOverflow
import com.veritas.reader.ui.kit.VernSegments

internal data class DayData(
    val dayOfMonth: Int,
    val dateKey: String,
    val timeMillis: Long
)

internal data class MonthData(
    val name: String,
    val days: List<DayData?>
)

/** How strongly a reading day is filled: under 10 minutes, under 30, under an hour, more. Unknown time reads as medium. */
private fun dayStrength(millis: Long?): Float = when {
    millis == null || millis <= 0L -> .7f
    millis < 10 * 60_000L -> .25f
    millis < 30 * 60_000L -> .45f
    millis < 60 * 60_000L -> .7f
    else -> 1f
}

@Composable
internal fun CalendarHeatMap(
    activeDateKeys: Set<String>,
    openedDateKeys: Set<String> = emptySet(),
    readingMillisByDate: Map<String, Long> = emptyMap(),
    /** Days without reading that still kept the streak: free rest days, and days the reader restored. */
    restDateKeys: Set<String> = emptySet(),
    restoredDateKeys: Set<String> = emptySet(),
    day: (@Composable (String) -> Unit)? = null,
    summary: (@Composable (List<String>, String) -> Unit)? = null
) {
    val currentCal = remember { Calendar.getInstance() }
    val currentYear = currentCal.get(Calendar.YEAR)
    val currentMonth = currentCal.get(Calendar.MONTH) // 0..11

    var selectedYear by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(currentYear) }
    var selectedMonthIndex by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(currentMonth) }
    var isYearView by remember { mutableStateOf(false) }
    var selectedDayData by remember { mutableStateOf<DayData?>(null) }

    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    val spokenDateFormat = remember(locale) { java.text.DateFormat.getDateInstance(java.text.DateFormat.FULL, locale) }
    val monthNames = remember(locale) {
        java.time.Month.values().map { it.getDisplayName(java.time.format.TextStyle.FULL_STANDALONE, locale) }
    }

    val months = remember(selectedYear, locale) {
        val list = mutableListOf<MonthData>()
        val cal = Calendar.getInstance()
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)

        for (m in 0..11) {
            cal.set(selectedYear, m, 1)
            val firstDayOfWeek = (cal.get(Calendar.DAY_OF_WEEK) + 5) % 7 // Monday first
            val maxDays = cal.getActualMaximum(Calendar.DAY_OF_MONTH)

            val days = mutableListOf<DayData?>()
            repeat(firstDayOfWeek) {
                days.add(null)
            }
            for (d in 1..maxDays) {
                cal.set(selectedYear, m, d)
                val dateStr = sdf.format(cal.time)
                days.add(DayData(dayOfMonth = d, dateKey = dateStr, timeMillis = cal.timeInMillis))
            }
            while (days.size % 7 != 0) {
                days.add(null)
            }
            list.add(MonthData(name = monthNames[m], days = days))
        }
        list
    }

    val scheme = MaterialTheme.colorScheme
    val todayKey = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(menuString(R.string.ui_reading_activity), style = MaterialTheme.typography.titleMedium.asBookTitle(), color = scheme.onSurface)
            VernSegments(listOf(false, true), isYearView, { isYearView = it }) { year -> Text(menuString(if (year) R.string.ui_year else R.string.ui_month)) }

            val periodDays = if (isYearView) months.flatMap { it.days.filterNotNull() }
                else months.getOrNull(selectedMonthIndex)?.days.orEmpty().filterNotNull()
            val periodLabel = if (isYearView) selectedYear.toString() else "${monthNames[selectedMonthIndex]} $selectedYear"
            summary?.invoke(periodDays.map { it.dateKey }.filter { it <= todayKey }, periodLabel)

            if (!isYearView) {
                val currentMonthData = months.getOrNull(selectedMonthIndex) ?: months[0]
                val validDays = currentMonthData.days.filterNotNull()
                val activeDaysInMonth = validDays.count { it.dateKey <= todayKey && activeDateKeys.contains(it.dateKey) }
                val totalDaysInMonth = validDays.count { it.dateKey <= todayKey }
                val percentage = if (totalDaysInMonth > 0) (activeDaysInMonth * 100 / totalDaysInMonth) else 0

                // Month Navigator Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(
                        onClick = {
                            if (selectedMonthIndex == 0) { selectedYear--; selectedMonthIndex = 11 } else selectedMonthIndex--
                            selectedDayData = null
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = menuString(R.string.ui_previous_month))
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "${currentMonthData.name} $selectedYear",
                            style = MaterialTheme.typography.bodyLarge,
                            color = scheme.onSurface
                        )
                        if (selectedMonthIndex != currentMonth || selectedYear != currentYear) {
                            Text(
                                text = menuString(R.string.l10n_dynamic_097, localizedUiValue(monthNames[currentMonth])),
                                style = MaterialTheme.typography.bodySmall,
                                color = VernMaterial.ink(),
                                modifier = Modifier.clickable {
                                    selectedMonthIndex = currentMonth
                                    selectedYear = currentYear
                                    selectedDayData = null
                                }
                            )
                        }
                    }

                    IconButton(
                        enabled = selectedYear < currentYear || (selectedYear == currentYear && selectedMonthIndex < currentMonth),
                        onClick = {
                            if (selectedMonthIndex == 11) { selectedYear++; selectedMonthIndex = 0 } else selectedMonthIndex++
                            selectedDayData = null
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = menuString(R.string.ui_next_month))
                    }
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    // The streak's mark is the app's fire icon, not an emoji in the text (owner, 15 December 2026).
                    if (activeDaysInMonth > 0) StreakFlame(Modifier.padding(top = 1.dp))
                    Text(
                        if (activeDaysInMonth > 0) menuString(R.string.l10n_dynamic_098, localizedUiValue(activeDaysInMonth), localizedUiValue(currentMonthData.name))
                        else menuString(R.string.l10n_dynamic_099, localizedUiValue(currentMonthData.name)),
                        style = MaterialTheme.typography.bodyMedium, color = scheme.onSurface, modifier = Modifier.weight(1f)
                    )
                    Text(menuString(R.string.l10n_dynamic_100, localizedUiValue(percentage)), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                }

                // Weekday Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val weekdays = java.time.DayOfWeek.values().map { it.getDisplayName(java.time.format.TextStyle.SHORT, locale) }
                    weekdays.forEach { day ->
                        Text(
                            text = day,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            modifier = Modifier.weight(1f),
                            textAlign = TextAlign.Center
                        )
                    }
                }

                // Month Calendar Grid (Chunked Weeks)
                val chunkedWeeks = currentMonthData.days.chunked(7)
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    chunkedWeeks.forEach { week ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            week.forEach { day ->
                                if (day == null) {
                                    Spacer(modifier = Modifier.weight(1f))
                                } else {
                                    val isActive = activeDateKeys.contains(day.dateKey)
                                    val isOpened = openedDateKeys.contains(day.dateKey)
                                    val isToday = day.dateKey == todayKey
                                    val isFuture = day.dateKey > todayKey
                                    val isSelected = selectedDayData?.dateKey == day.dateKey

                                    val strength = dayStrength(readingMillisByDate[day.dateKey])
                                    val kept = day.dateKey in restDateKeys || day.dateKey in restoredDateKeys
                                    val cellBg = when {
                                        isActive -> scheme.primary.copy(alpha = strength)
                                        isOpened -> scheme.primary.copy(alpha = 0.28f)
                                        else -> Color.Transparent
                                    }

                                    val textColor = when {
                                        isActive && strength >= .7f -> scheme.onPrimary
                                        isFuture -> scheme.onSurfaceVariant.copy(alpha = 0.4f)
                                        else -> scheme.onSurface
                                    }

                                    val borderStroke = when {
                                        isSelected -> BorderStroke(2.dp, scheme.onSurface)
                                        isToday -> BorderStroke(2.dp, scheme.tertiary) // Shows on a filled day too.
                                        kept -> BorderStroke(1.dp, scheme.primary)
                                        else -> null
                                    }

                                    val activity = when {
                                        isActive -> readingMillisByDate[day.dateKey]?.takeIf { it > 0L }?.let { formatTrackerDuration(it) }
                                            ?: menuString(R.string.ui_reading_recorded_duration_not_available)
                                        day.dateKey in restoredDateKeys -> menuString(R.string.ins_restored_day)
                                        day.dateKey in restDateKeys -> menuString(R.string.ins_rest_day)
                                        isOpened -> menuString(R.string.ui_vern_opened)
                                        else -> menuString(R.string.ui_no_reading_activity_recorded)
                                    }
                                    val dayDescription = "${spokenDateFormat.format(Date(day.timeMillis))}, $activity"
                                    val shape = RoundedCornerShape(8.dp)
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .semantics { contentDescription = dayDescription }
                                            .selectable(selected = isSelected, enabled = !isFuture, role = Role.Button) { selectedDayData = day }
                                            .padding(2.dp)
                                            .clip(shape)
                                            .background(cellBg)
                                            .then(if (borderStroke != null) Modifier.border(borderStroke, shape) else Modifier),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = localizedUiValue(day.dayOfMonth),
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                fontWeight = if (isActive || isToday || isSelected) FontWeight.Bold else FontWeight.Normal
                                            ),
                                            color = textColor,
                                            modifier = Modifier.clearAndSetSemantics {},
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Row(Modifier.fillMaxWidth().clearAndSetSemantics {}, Arrangement.spacedBy(4.dp, Alignment.End), Alignment.CenterVertically) {
                    Text(menuString(R.string.ins_fewer), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                    listOf(0L, 10L, 30L, 60L).forEach { Box(Modifier.size(12.dp).clip(RoundedCornerShape(3.dp)).background(scheme.primary.copy(alpha = dayStrength(it * 60_000L + 1)))) }
                    Text(menuString(R.string.ins_more), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                    if (restDateKeys.isNotEmpty() || restoredDateKeys.isNotEmpty()) {
                        Box(Modifier.padding(start = 12.dp).size(12.dp).border(1.dp, scheme.primary, RoundedCornerShape(3.dp)))
                        Text(menuString(R.string.ins_rest_day), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                    }
                }

                val inspectedDay = selectedDayData ?: validDays.firstOrNull { it.dateKey == todayKey }
                if (inspectedDay != null && inspectedDay.dateKey.isNotBlank()) {
                    val active = inspectedDay.dateKey in activeDateKeys
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (active) StreakFlame(size = 26.dp)
                        Column {
                            Text(spokenDateFormat.format(Date(inspectedDay.timeMillis)), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurface)
                            Text(
                                when {
                                    active -> readingMillisByDate[inspectedDay.dateKey]?.takeIf { it > 0L }?.let { menuString(R.string.l10n_dynamic_101, localizedUiValue(it / 60_000L)) }
                                        ?: menuString(R.string.ui_reading_recorded_duration_not_available)
                                    inspectedDay.dateKey in restoredDateKeys -> menuString(R.string.ins_restored_day)
                                    inspectedDay.dateKey in restDateKeys -> menuString(R.string.ins_rest_day)
                                    inspectedDay.dateKey in openedDateKeys -> menuString(R.string.ui_vern_opened)
                                    else -> menuString(R.string.ui_no_reading_activity_recorded)
                                },
                                style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant
                            )
                        }
                    }
                    day?.invoke(inspectedDay.dateKey)
                }
            } else {
                // Two months to a row, each with its count of reading days. A month opens in the month view.
                months.withIndex().chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        pair.forEach { (monthIndex, month) ->
                            val readingDays = month.days.count { it != null && it.dateKey in activeDateKeys }
                            Column(
                                Modifier.weight(1f).clip(RoundedCornerShape(8.dp))
                                    .clickable(role = Role.Button) { selectedMonthIndex = monthIndex; isYearView = false }.padding(vertical = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Row(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
                                    Text(month.name, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurface, maxLines = 1,
                                        overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                                        fontWeight = if (monthIndex == selectedMonthIndex) FontWeight.Bold else FontWeight.Normal)
                                    if (readingDays > 0) Text(localizedUiValue(readingDays), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                                }
                                month.days.chunked(7).forEach { week ->
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                        week.forEach { day ->
                                            Box(Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(3.dp)).background(when {
                                                day == null || day.dateKey > todayKey -> Color.Transparent
                                                day.dateKey in activeDateKeys -> scheme.primary.copy(alpha = dayStrength(readingMillisByDate[day.dateKey]))
                                                day.dateKey in openedDateKeys -> scheme.primary.copy(alpha = .28f)
                                                else -> scheme.outlineVariant.copy(alpha = .5f)
                                            }))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
