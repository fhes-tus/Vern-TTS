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

/** Reading/listening lengths share a scale. Empty activity draws no coloured segment. */
@Composable
internal fun InsightsModeBars(reading: Long, listening: Long, key: String) {
    val scheme = MaterialTheme.colorScheme
    val reveal = rememberInsightsReveal(key)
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
                    if (width > 0f) drawLine(tint, Offset(0f, y), Offset(width, y), size.height, StrokeCap.Round)
                }
            }
        }
    }
}

@Composable
internal fun insightsDate(time: Long): String = Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM).withLocale(androidx.compose.ui.platform.LocalConfiguration.current.locales[0]))
@Composable
internal fun InsightsLocationBars(summary: com.veritas.reader.ReadingLocationSummary) {
    val scheme = MaterialTheme.colorScheme
    val total = summary.firstVisitMillis + summary.revisitMillis + summary.unknownMillis
    if (total <= 0) return
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(menuString(R.string.ui_time_at_reading_locations), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
        Canvas(Modifier.fillMaxWidth().height(6.dp).clearAndSetSemantics {}) { // The lines under it say the same.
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

internal fun listeningColor(scheme: ColorScheme): Color = scheme.primary.copy(alpha = .4f)
