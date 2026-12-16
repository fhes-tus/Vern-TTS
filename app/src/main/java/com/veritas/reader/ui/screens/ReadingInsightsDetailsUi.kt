package com.veritas.reader.ui.screens

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.veritas.reader.*
import com.veritas.reader.ui.LocalVeritasMotion
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import com.veritas.reader.ui.kit.Card
import com.veritas.reader.ui.kit.FilledTonalButton
import com.veritas.reader.ui.kit.TextButton
import com.veritas.reader.ui.kit.VernMaterial
import com.veritas.reader.R
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import com.veritas.reader.ui.kit.LinearProgressIndicator

/** One card of Reading insights: a plain title and what it holds. */
@Composable
internal fun InsightsDetailCard(title: String? = null, icon: ImageVector? = null,
    cardKey: String = title ?: "detail",
    content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth().vernScatteredCard("insights-$cardKey", amount = .4f)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (title != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (icon != null) Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(title, style = MaterialTheme.typography.titleMedium.asBookTitle(), modifier = Modifier.weight(1f).semantics { heading() })
            }
            content()
        }
    }
}

@Composable
private fun rememberInsightsReveal(key: Any): State<Float> {
    val reduce = LocalVeritasMotion.current.reduceMotion
    val reveal = remember(key) { Animatable(if (reduce) 1f else 0f) }
    LaunchedEffect(key, reduce) {
        if (reduce) reveal.snapTo(1f)
        else reveal.animateTo(1f, tween(500, easing = com.veritas.reader.ui.VernEaseOut)) // figures to read: brief
    }
    return reveal.asState()
}

@Composable
internal fun InsightsBookCard(document: SavedDocument, sessions: List<ReadingSession>, finishedAt: Long?,
    onContinue: () -> Unit, onTimer: () -> Unit, onFinish: () -> Unit,
    locationSummary: com.veritas.reader.ReadingLocationSummary? = null) {
    val scheme = MaterialTheme.colorScheme
    val reveal = rememberInsightsReveal(document.id)
    val percent = if (document.chunkCount > 0) ((document.currentIndex + 1) * 100L / document.chunkCount).coerceIn(0, 100).toInt() else 0
    val read = sessions.filter { it.mode == ReadingSessionMode.READING }.sumOf { it.activeMillis }
    val listen = sessions.filter { it.mode == ReadingSessionMode.LISTENING }.sumOf { it.activeMillis }
    Column(Modifier.fillMaxWidth().padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            BookCover(document, Modifier.width(72.dp).testTag("insights-book-cover-${document.id}").bookCoverMotion("insights-${document.id}"))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(document.title, style = MaterialTheme.typography.titleMedium.asBookTitle(), color = scheme.onBackground,
                    maxLines = 3, overflow = TextOverflow.Ellipsis)
                if (finishedAt != null) Text(if (finishedAt == com.veritas.reader.ReaderTrackerMath.UNKNOWN_FINISH) menuString(R.string.ui_finished)
                    else menuString(R.string.l10n_dynamic_159, localizedUiValue(insightsDate(finishedAt))), style = MaterialTheme.typography.bodySmall, color = VernMaterial.ink())
                Text(menuString(R.string.l10n_dynamic_160, localizedUiValue(percent), localizedUiValue(document.currentIndex + 1), localizedUiValue(document.chunkCount)),
                    style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                LinearProgressIndicator({ percent / 100f * reveal.value }, Modifier.fillMaxWidth().height(4.dp).clearAndSetSemantics {
                    progressBarRangeInfo = ProgressBarRangeInfo(percent / 100f, 0f..1f)
                    contentDescription = "Book position $percent percent"
                })
            }
        }
        InsightsModeBars(read, listen, "book-${document.id}")
        locationSummary?.let { InsightsLocationBars(it) }
        Text("${sessions.size} " + (if (sessions.size == 1) menuString(R.string.ui_session) else menuString(R.string.ui_sessions)) + (sessions.maxByOrNull { it.startedAt }?.let { menuString(R.string.l10n_dynamic_161, localizedUiValue(insightsDate(it.startedAt))) } ?: ""),
            style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        sessions.maxByOrNull { it.startedAt }?.endPage?.let {
            Text(menuString(R.string.l10n_dynamic_162, localizedUiValue(it)), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = onContinue) { Text(menuString(R.string.ui_continue)) }
            TextButton(onClick = onTimer) { Text(menuString(R.string.ui_start_timer)) }
            TextButton(onClick = onFinish) { Text(menuString(R.string.ui_mark_finished)) }
        }
    }
}

/** Reading/listening lengths share a scale. Empty activity draws no coloured segment. */
@Composable
internal fun InsightsModeBars(reading: Long, listening: Long, key: String) {
    val scheme = MaterialTheme.colorScheme
    val reveal = rememberInsightsReveal(key)
    val phase = rememberInsightsPhase("mode-$key")
    val highlight = scheme.onPrimary.copy(alpha = .3f)
    val maximum = maxOf(reading, listening, 1L).toFloat()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf(Triple("Reading", reading, scheme.primary), Triple("Listening", listening, listeningColor(scheme))).forEach { (mode, duration, tint) ->
            val label = menuString(if (mode == "Reading") R.string.ui_reading else R.string.ui_listening)
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(label, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                    Text(formatTrackerDuration(duration), style = MaterialTheme.typography.bodyMedium)
                }
                Canvas(Modifier.fillMaxWidth().height(6.dp).testTag("insights-mode-$key-$mode").semantics {
                    contentDescription = "$label: ${formatTrackerDuration(duration)}"
                }) {
                    val y = size.height / 2f
                    drawLine(scheme.outlineVariant.copy(alpha = .5f), Offset(0f, y), Offset(size.width, y), size.height, StrokeCap.Round)
                    val width = size.width * (duration / maximum) * reveal.value
                    if (width > 0f) {
                        drawLine(tint, Offset(0f, y), Offset(width, y), size.height, StrokeCap.Round)
                        val x = width * (.10f + phase.value * .8f)
                        drawLine(highlight, Offset(x, y), Offset((x + 12.dp.toPx()).coerceAtMost(width), y),
                            size.height * .3f, StrokeCap.Round)
                    }
                }
            }
        }
    }
}

@Composable
internal fun InsightsGoalRing(totalMillis: Long, goalMinutes: Int) {
    val scheme = MaterialTheme.colorScheme
    val reveal = rememberInsightsReveal("daily-goal")
    val phase = rememberInsightsPhase("daily-goal")
    val progress = if (goalMinutes > 0) (totalMillis / (goalMinutes * 60_000f)).coerceIn(0f, 1f) else 0f
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(Modifier.size(88.dp).testTag("insights-goal-ring").semantics {
            progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f)
            contentDescription = if (goalMinutes > 0) "Daily goal ${(progress * 100).toInt()} percent" else "Daily goal off"
        }, contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize().padding(6.dp)) {
                val stroke = Stroke(7.dp.toPx(), cap = StrokeCap.Round)
                drawArc(scheme.outlineVariant.copy(alpha = .5f), -90f, 360f, false, style = stroke)
                if (progress > 0) {
                    drawArc(scheme.primary, -90f,
                        360f * progress * reveal.value, false, style = stroke)
                    // A small glint travels inside the earned arc; its length always reflects the recorded total.
                    val arc = 360f * progress * reveal.value
                    drawArc(scheme.onPrimary.copy(alpha = .3f), -90f + phase.value * (arc - 8f).coerceAtLeast(0f),
                        minOf(8f, arc), false, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
                }
            }
            Icon(if (progress >= 1f) Icons.Default.Check else Icons.Default.Flag, null, Modifier.size(26.dp), tint = scheme.primary)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(menuString(R.string.l10n_dynamic_163, localizedUiValue(formatTrackerDuration(totalMillis))), style = MaterialTheme.typography.titleMedium)
            Text(if (goalMinutes > 0) menuString(R.string.l10n_dynamic_164, localizedUiValue(formatTrackerDuration(totalMillis)), localizedUiValue(goalMinutes)) else menuString(R.string.ui_choose_your_daily_target),
                style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            if (progress >= 1f && goalMinutes > 0) Text(menuString(R.string.ui_goal_reached), style = MaterialTheme.typography.bodyMedium, color = VernMaterial.ink())
        }
    }
}

@Composable
internal fun InsightsSessionCard(session: ReadingSession, document: SavedDocument?, onEdit: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val reading = session.mode == ReadingSessionMode.READING
    val mode = menuString(if (reading) R.string.ui_reading else R.string.ui_listening)
    val place = if (session.startPage != null && session.endPage != null) menuString(R.string.l10n_dynamic_165, localizedUiValue(session.startPage), localizedUiValue(session.endPage))
        else menuString(R.string.l10n_dynamic_166, localizedUiValue(session.startLocation + 1), localizedUiValue(session.endLocation + 1))
    Column(Modifier.fillMaxWidth()) {
        StudyRow(
            document ?: missingBook(session.documentId, session.title), session.title,
            listOfNotNull(mode, formatTrackerDuration(session.activeMillis), if (session.manualDate == null) insightsTime(session.startedAt) else null).joinToString(" · "),
            note = place
        ) {
            TextButton(onClick = onEdit) { Text(menuString(R.string.ui_correct_session)) }
        }
        if (session.closedReason == null || session.manual || session.excluded || session.correctedMillis != null) {
            FlowRow(Modifier.padding(start = 62.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (session.closedReason == null) SessionStatus(menuString(R.string.l10n_in_progress), VernMaterial.ink())
                if (session.manual) SessionStatus(menuString(R.string.l10n_manual_entry))
                if (session.excluded) SessionStatus(menuString(R.string.l10n_excluded_from_totals), scheme.error)
                if (session.correctedMillis != null) SessionStatus(menuString(R.string.insights_corrected_original, formatTrackerDuration(session.measuredMillis)))
            }
        }
    }
}

@Composable
private fun SessionStatus(text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) = Text(text, style = MaterialTheme.typography.bodySmall, color = color)

@Composable
internal fun insightsDate(time: Long): String = Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM).withLocale(androidx.compose.ui.platform.LocalConfiguration.current.locales[0]))
@Composable
private fun insightsTime(time: Long): String = Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofLocalizedTime(java.time.format.FormatStyle.SHORT).withLocale(androidx.compose.ui.platform.LocalConfiguration.current.locales[0]))

@Composable
internal fun InsightsLocationBars(summary: com.veritas.reader.ReadingLocationSummary) {
    val scheme = MaterialTheme.colorScheme
    val total = summary.firstVisitMillis + summary.revisitMillis + summary.unknownMillis
    if (total <= 0) return
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(menuString(R.string.ui_time_at_reading_locations), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
        Canvas(Modifier.fillMaxWidth().height(6.dp).semantics {
            contentDescription = "First visits ${formatTrackerDuration(summary.firstVisitMillis)}, revisits ${formatTrackerDuration(summary.revisitMillis)}, unknown ${formatTrackerDuration(summary.unknownMillis)}"
        }) {
            val values = listOf(summary.firstVisitMillis, summary.revisitMillis, summary.unknownMillis)
            val colors = listOf(scheme.primary, listeningColor(scheme), scheme.outlineVariant)
            var x = 0f
            values.forEachIndexed { i, value ->
                val width = size.width * value.toFloat() / total
                if (width > 0) drawRoundRect(colors[i], Offset(x, 0f), Size(width, size.height), androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()))
                x += width
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(menuString(R.string.l10n_dynamic_167, localizedUiValue(formatTrackerDuration(summary.firstVisitMillis))), style = MaterialTheme.typography.bodySmall)
            Text(menuString(R.string.l10n_dynamic_168, localizedUiValue(formatTrackerDuration(summary.revisitMillis))), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            if (summary.unknownMillis > 0) Text(menuString(R.string.l10n_dynamic_169, localizedUiValue(formatTrackerDuration(summary.unknownMillis))), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        }
    }
}
