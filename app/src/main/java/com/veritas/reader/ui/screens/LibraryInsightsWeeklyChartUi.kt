package com.veritas.reader.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.veritas.reader.WeekBars
import com.veritas.reader.ui.pressScale
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import com.veritas.reader.R
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity

// Monday-based index (Mon=0 … Sun=6) for today, used to emphasise today's capsule.
internal fun mondayBasedTodayIndex(): Int {
    val cal = Calendar.getInstance()
    return (cal.get(Calendar.DAY_OF_WEEK) + 5) % 7
}

/**
 * Resolves a Long milliseconds value into a day-of-week label (Mon–Sun).
 * `weekStartMonday` is the epoch-ms of Monday 00:00 for the displayed week.
 */
internal fun dayLabel(dayIndex: Int, weekStartMonday: Long, locale: Locale): String {
    val cal = Calendar.getInstance()
    cal.timeInMillis = weekStartMonday
    cal.add(Calendar.DAY_OF_YEAR, dayIndex)
    return SimpleDateFormat("EEE, d MMM", locale)
        .format(Date(cal.timeInMillis))
}

/**
 * Seven plain bars. Today, or the day that was tapped, carries the full accent. With [showValues] each
 * bar has its time written on top; large text drops them, and the tapped day still names its own.
 */
@Composable
internal fun MiniWeekBars(
    values: List<Long>,
    height: androidx.compose.ui.unit.Dp = 64.dp,
    todayIndex: Int = -1,
    selectedIndex: Int = -1,
    onSelectDay: (Int) -> Unit = {},
    weekStartMonday: Long = 0L,
    showValues: Boolean = false
) {
    val scheme = MaterialTheme.colorScheme
    val locale = LocalConfiguration.current.locales[0]
    val labels = remember(locale) {
        java.time.DayOfWeek.values().map { it.getDisplayName(java.time.format.TextStyle.NARROW, locale) }
    }
    val max = values.maxOrNull()?.coerceAtLeast(1L) ?: 1L
    val labelled = showValues && LocalDensity.current.fontScale < 1.3f
    val strongest = if (selectedIndex >= 0) selectedIndex else todayIndex
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        values.forEachIndexed { i, value ->
            val isSelected = i == selectedIndex
            val fraction by animateFloatAsState(value.toFloat() / max, com.veritas.reader.ui.VeritasMotion.spatialSlow(), label = "weekBar$i")
            val dateLabel = if (weekStartMonday > 0L) dayLabel(i, weekStartMonday, locale) else labels.getOrElse(i) { "" }
            val dayDesc = "$dateLabel, ${formatTrackerDuration(value)}"
            val barInteraction = remember { MutableInteractionSource() }
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(8.dp))
                    .semantics { contentDescription = dayDesc }
                    .selectable(
                        selected = isSelected, enabled = todayIndex == -1 || i <= todayIndex, role = Role.Button,
                        indication = LocalIndication.current, interactionSource = barInteraction
                    ) { onSelectDay(if (isSelected) -1 else i) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.Bottom)
            ) {
                if (labelled) Text(if (value > 0L) formatTrackerDuration(value) else "", modifier = Modifier.clearAndSetSemantics {},
                    style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, maxLines = 1, softWrap = false)
                Box(Modifier.height(height).pressScale(barInteraction), contentAlignment = Alignment.BottomCenter) {
                    Box(Modifier.width(18.dp).height((height * fraction.coerceIn(0f, 1f)).coerceAtLeast(3.dp))
                        .clip(RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp))
                        .background(when {
                            value <= 0L -> scheme.outlineVariant
                            strongest == -1 || i == strongest -> scheme.primary
                            else -> scheme.primary.copy(alpha = .45f)
                        }))
                }
                Text(
                    labels.getOrElse(i) { "" }, modifier = Modifier.clearAndSetSemantics {},
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = if (i == strongest) FontWeight.Bold else FontWeight.Normal,
                    color = if (i == strongest) scheme.onSurface else scheme.onSurfaceVariant
                )
            }
        }
    }
}

/**
 * Swipeable weekly chart: pages through `history` (oldest→newest), defaulting to the current
 * (last) week, with a small caption naming the week and its total. Falls back to a single
 * static week when no history is available. Tapping a bar names that day under the chart.
 * [showValues] writes the times on the bars and leaves the week's total to the caller.
 */
@Composable
internal fun WeeklyReadingBarsPager(
    history: List<WeekBars>,
    modifier: Modifier = Modifier,
    barHeight: androidx.compose.ui.unit.Dp = 64.dp,
    chartLabel: String = menuString(R.string.ui_weekly_app_activity),
    showValues: Boolean = false,
    onWeekChanged: (WeekBars) -> Unit = {}
) {
    if (history.isEmpty()) {
        MiniWeekBars(List(7) { 0L }, height = barHeight)
        return
    }
    val pagerState = rememberPagerState(initialPage = history.lastIndex) { history.size }
    val todayIndex = remember { mondayBasedTodayIndex() }
    var selectedBarIndex by remember { mutableIntStateOf(-1) }
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(pagerState.currentPage) { selectedBarIndex = -1 }

    val visibleWeek = history[pagerState.currentPage]
    LaunchedEffect(visibleWeek) { onWeekChanged(visibleWeek) }
    val locale = LocalConfiguration.current.locales[0]
    val weeksBack = history.lastIndex - pagerState.currentPage
    val weekStart = remember(weeksBack) {
        val today = java.time.LocalDate.now()
        today.minusDays((today.dayOfWeek.value - 1).toLong()).minusWeeks(weeksBack.toLong())
    }
    val weekStartMonday = weekStart.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
    val weekLabel = when {
        visibleWeek.isCurrentWeek -> menuString(R.string.ui_this_week)
        visibleWeek.label == "Last week" -> menuString(R.string.insights_last_week)
        else -> {
            val format = java.time.format.DateTimeFormatter.ofPattern("d MMM", locale)
            "${weekStart.format(format)} – ${weekStart.plusDays(6).format(format)}"
        }
    }
    val chartDescription = menuString(R.string.insights_week_chart_description, chartLabel, weekLabel, formatTrackerDuration(visibleWeek.totalMillis))

    Box(
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = chartDescription }
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val tooltipVisible = selectedBarIndex >= 0 && selectedBarIndex < visibleWeek.values.size
            val tooltipLabel = if (tooltipVisible && weekStartMonday > 0L)
                dayLabel(selectedBarIndex, weekStartMonday, locale) else ""
            val tooltipDuration = if (tooltipVisible)
                formatTrackerDuration(visibleWeek.values.getOrElse(selectedBarIndex) { 0L }) else ""

            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { coroutineScope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) } },
                    enabled = pagerState.currentPage > 0
                ) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, menuString(R.string.ui_previous_week)) }
                Text(weekLabel, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                IconButton(
                    onClick = { coroutineScope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) } },
                    enabled = pagerState.currentPage < history.lastIndex
                ) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, menuString(R.string.ui_next_week)) }
                Spacer(Modifier.weight(1f))
                if (!showValues) Text(menuString(R.string.l10n_dynamic_108, localizedUiValue(formatTrackerDuration(visibleWeek.totalMillis))),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.TopStart
            ) {
                HorizontalPager(state = pagerState) { page ->
                    val week = history[page]
                    MiniWeekBars(
                        values = week.values,
                        height = barHeight,
                        todayIndex = if (week.isCurrentWeek) todayIndex else -1,
                        selectedIndex = if (page == pagerState.currentPage) selectedBarIndex else -1,
                        onSelectDay = { idx -> selectedBarIndex = idx },
                        weekStartMonday = weekStartMonday,
                        showValues = showValues
                    )
                }
            }

            if (tooltipVisible) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("$tooltipLabel: $tooltipDuration", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    IconButton(onClick = { selectedBarIndex = -1 }) {
                        Icon(Icons.Filled.Close, menuString(R.string.ui_dismiss), Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
