package com.veritas.reader.ui.screens

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.veritas.reader.GeneralNote
import com.veritas.reader.ReaderSettings
import com.veritas.reader.ReaderTrackerSnapshot
import com.veritas.reader.SavedDocument
import androidx.compose.foundation.layout.Arrangement

@Composable
internal fun ReadingStatsDashboardDialog(
    snapshot: ReaderTrackerSnapshot,
    documents: List<SavedDocument>,
    documentReadingTimes: Map<String, Long>,
    onDismiss: () -> Unit,
    readerSettings: ReaderSettings = ReaderSettings(),
    onGoalMinutesChange: (Int) -> Unit = {},
    onOpenDocument: (SavedDocument) -> Unit = {}
) {
    ReadingSessionsDashboardDialog(snapshot, documents, readerSettings, onGoalMinutesChange, onDismiss, onOpenDocument)
}

/** One number and what it counts, straight on the page or card it belongs to. */
@Composable
internal fun CompactStat(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(value, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

internal fun shareGeneralNote(context: Context, note: GeneralNote) {
    NoteSharing.share(context, note)
}

/** "1h 15m" in the reader's language and digits ("١ س ١٥ د" in Arabic; 16 December 2026, was English letters everywhere). */
internal fun formatTrackerDuration(millis: Long, locale: java.util.Locale = java.util.Locale.getDefault()): String {
    val minutes = (millis / 60_000L).coerceAtLeast(0L)
    val hours = minutes / 60L
    val remaining = minutes % 60L
    runCatching {
        val format = android.icu.text.MeasureFormat.getInstance(locale, android.icu.text.MeasureFormat.FormatWidth.NARROW)
        val parts = buildList {
            if (hours > 0L) add(android.icu.util.Measure(hours, android.icu.util.MeasureUnit.HOUR))
            if (remaining > 0L || hours == 0L) add(android.icu.util.Measure(remaining, android.icu.util.MeasureUnit.MINUTE))
        }
        return format.formatMeasures(*parts.toTypedArray())
    }
    // Plain JVM tests have no ICU.
    return when {
        hours > 0L && remaining > 0L -> "${hours}h ${remaining}m"
        hours > 0L -> "${hours}h"
        else -> "${remaining}m"
    }
}
