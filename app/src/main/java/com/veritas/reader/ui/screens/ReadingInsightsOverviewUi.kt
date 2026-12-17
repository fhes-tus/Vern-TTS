package com.veritas.reader.ui.screens

import androidx.compose.animation.core.*
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.veritas.reader.ReaderTrackerSnapshot
import com.veritas.reader.WeekBars
import com.veritas.reader.ui.VeritasMotion
import com.veritas.reader.ui.LocalVeritasMotion
import com.veritas.reader.ui.rememberLoopPhase
import java.time.LocalDate
import kotlin.math.sin
import kotlin.math.PI
import com.veritas.reader.R
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.clearAndSetSemantics

@Composable
internal fun InsightsStreaksCard(snapshot: ReaderTrackerSnapshot, weekKeys: List<String>) {
    val scheme = MaterialTheme.colorScheme
    val current by animateIntAsState(snapshot.currentStreak, VeritasMotion.effectsSlow(), label = "insightsStreak")
    val best by animateIntAsState(snapshot.longestStreak, VeritasMotion.effectsSlow(), label = "insightsBest")
    InsightsDetailCard(menuString(R.string.ui_streaks), cardKey = "streaks") {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StreakStat({ StreakFlame(size = 30.dp) }, "insights-fire", localizedUiValue(current), menuString(R.string.ui_current_streak), Modifier.weight(1f))
            StreakStat({ AwardMark(size = 30.dp) }, "insights-trophy", menuString(R.string.l10n_dynamic_170, localizedUiValue(best)), menuString(R.string.ui_best), Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            weekKeys.forEach { key ->
                val active = key in snapshot.activeDateKeys
                val date = LocalDate.parse(key)
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.semantics { contentDescription = "$key: " + if (active) "reading day" else "no reading recorded" }) {
                    Box(Modifier.size(30.dp).background(if (active) scheme.tertiary else Color.Transparent, CircleShape), contentAlignment = Alignment.Center) {
                        if (active) Icon(Icons.Default.Check, null, Modifier.size(18.dp), tint = scheme.onTertiary)
                        else Text(localizedUiValue(date.dayOfMonth), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                    }
                    Text(date.dayOfWeek.getDisplayName(java.time.format.TextStyle.NARROW, LocalConfiguration.current.locales[0]),
                        style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun StreakStat(mark: @Composable () -> Unit, tag: String, value: String, label: String, modifier: Modifier) {
    val phase = rememberInsightsPhase(tag)
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.testTag(tag)) {
            Box(Modifier.clearAndSetSemantics {}.graphicsLayer {
                rotationZ = sin(phase.value * 2f * PI.toFloat()) * 4f
            }) { mark() }
        }
        CompactStat(value, label, Modifier.weight(1f))
    }
}

// Animate ink within fixed bounds so the labels and cards never move.
@Composable
internal fun rememberInsightsPhase(label: String): State<Float> {
    if (LocalVeritasMotion.current.reduceMotion) return remember { mutableFloatStateOf(0f) }
    return key(label) { rememberLoopPhase(4200, running = LocalLibraryPageVisible.current) }
}

@Composable
internal fun InsightsWeeklyAppCard(snapshot: ReaderTrackerSnapshot, weekStart: LocalDate) {
    val days = snapshot.weeklyUsageByDay.take(7).let { it + List((7 - it.size).coerceAtLeast(0)) { 0L } }
    val history = snapshot.weeklyHistory.ifEmpty { listOf(WeekBars("This week", days, days.sum(), true)) }
    var shown by remember { mutableStateOf(history.last()) }
    InsightsDetailCard(menuString(R.string.ui_weekly_app_activity), cardKey = "weekly") {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
            Text(formatTrackerDuration(shown.totalMillis), style = MaterialTheme.typography.displaySmall)
            Text(menuString(R.string.l10n_dynamic_171, localizedUiValue(formatTrackerDuration(shown.totalMillis / 7))), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        WeeklyReadingBarsPager(history, barHeight = 82.dp, chartLabel = menuString(R.string.ui_weekly_app_activity), showValues = true, onWeekChanged = { shown = it })
    }
}

/** Reading and listening are the same accent at two strengths; time recorded before Vern told them apart is grey. */
internal fun listeningColor(scheme: ColorScheme): Color = scheme.primary.copy(alpha = .4f)

@Composable
internal fun InsightsReadingRing(snapshot: ReaderTrackerSnapshot, weekKeys: List<String>, periodLabel: String = menuString(R.string.ui_this_week), compact: Boolean = false) {
    val scheme = MaterialTheme.colorScheme
    val reading = weekKeys.sumOf { snapshot.measuredReadingMillisByDate[it] ?: 0 }
    val listening = weekKeys.sumOf { snapshot.listeningMillisByDate[it] ?: 0 }
    val legacy = weekKeys.sumOf { snapshot.legacyReadingMillisByDate[it] ?: 0 }
    val amounts = listOf(reading, listening, legacy)
    val colors = listOf(scheme.primary, listeningColor(scheme), scheme.outline)
    val total = amounts.sum()
    val reduceMotion = LocalVeritasMotion.current.reduceMotion
    val reveal = remember { Animatable(if (reduceMotion) 1f else 0f) }
    LaunchedEffect(reading, listening, legacy, reduceMotion) {
        if (reduceMotion) reveal.snapTo(1f)
        else { reveal.snapTo(0f); reveal.animateTo(1f, tween(500, easing = com.veritas.reader.ui.VernEaseOut)) }
    }
    val phase = rememberInsightsPhase("insightsReadingRing")
    val ring: @Composable () -> Unit = {
        Box(Modifier.size(120.dp).testTag("insights-reading-ring").semantics { contentDescription = "$periodLabel: reading ${formatTrackerDuration(reading)}, listening ${formatTrackerDuration(listening)}" },
            contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize().padding(6.dp)) {
                val stroke = 10.dp.toPx()
                val diameter = size.minDimension - stroke
                val origin = Offset((size.width - diameter) / 2, (size.height - diameter) / 2)
                drawArc(scheme.outlineVariant.copy(alpha = .5f), -90f, 360f, false, origin, Size(diameter, diameter), style = Stroke(stroke))
                var angle = -90f + if (reduceMotion) 0f else sin(phase.value * 2f * PI.toFloat()) * 3.5f
                amounts.forEachIndexed { index, value ->
                    if (value > 0 && total > 0) {
                        val sweep = value.toFloat() / total * 360f
                        val shownSweep = (sweep * reveal.value - 3f).coerceAtLeast(0f)
                        drawArc(colors[index], angle, shownSweep, false, origin, Size(diameter, diameter), style = Stroke(stroke))
                        angle += sweep
                    }
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(formatTrackerDuration(total), style = MaterialTheme.typography.titleLarge)
                if (!compact) Text(periodLabel, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
    }
    val legend: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 8.dp)) {
            listOf(R.string.ui_reading, R.string.ui_listening, R.string.insights_earlier).forEachIndexed { index, label ->
                if (index < 2 || legacy > 0) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(7.dp).background(colors[index], CircleShape))
                    Column {
                        Text(formatTrackerDuration(amounts[index]), style = if (compact) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleMedium)
                        Text(menuString(label), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
    if (compact) Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(periodLabel, style = MaterialTheme.typography.bodyLarge, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        ring()
        legend()
    } else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        ring()
        Box(Modifier.weight(1f)) { legend() }
    }

}

@Composable
internal fun InsightsReadingRings(snapshot: ReaderTrackerSnapshot, weekKeys: List<String>, periodKeys: List<String>, periodLabel: String) {
    val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth >= 280.dp && fontScale < 1.3f) Row(Modifier.fillMaxWidth().testTag("insights-rings-side-by-side"), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
            Box(Modifier.weight(1f)) { InsightsReadingRing(snapshot, weekKeys, compact = true) }
            Box(Modifier.weight(1f)) { InsightsReadingRing(snapshot, periodKeys, periodLabel, compact = true) }
        } else Column(Modifier.fillMaxWidth().testTag("insights-rings-stacked"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            InsightsReadingRing(snapshot, weekKeys)
            InsightsReadingRing(snapshot, periodKeys, periodLabel)
        }
    }
}
