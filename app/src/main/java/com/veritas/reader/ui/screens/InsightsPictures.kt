package com.veritas.reader.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.veritas.reader.GeneratedBookCover
import com.veritas.reader.R
import com.veritas.reader.ReadingSession
import com.veritas.reader.ReadingSessionMode
import com.veritas.reader.ReadingSitting
import com.veritas.reader.SavedDocument
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle

/*
 * The pictures of the Books and History pages of Reading insights (owner, 23 December 2026: the pages needed one each).
 *
 *   Books      the books you gave time to, standing on a shelf; the taller, the longer
 *   History    the last seven days side by side, midnight to midnight, a block for each sitting
 */

private val SpineWidth = 36.dp
private val SpineGap = 3.dp

/** The books of [books] with time in them, in the page's order, as many as the width holds. */
@Composable
internal fun ReadingShelf(books: List<SavedDocument>, sessions: Map<String, List<ReadingSession>>, finished: Set<String>, onOpen: (SavedDocument) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.testTag("insights-shelf")) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val fits = ((maxWidth + SpineGap) / (SpineWidth + SpineGap)).toInt()
            val shown = books.take(fits).map { it to sessions[it.id].orEmpty().sumOf(ReadingSession::activeMillis) }
            val longest = shown.maxOf { it.second }.coerceAtLeast(1L)
            Row(Modifier.height(168.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(SpineGap)) {
                shown.forEach { (doc, millis) -> Spine(doc, millis, 68.dp + 100.dp * (millis.toFloat() / longest), doc.id in finished) { onOpen(doc) } }
            }
        }
        Box(Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(2.dp)).background(scheme.surfaceContainerHighest)
            .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .22f), Color.Transparent))))
        Text(menuString(R.string.ins_shelf_note), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
    }
}

@Composable
private fun Spine(doc: SavedDocument, millis: Long, height: Dp, finished: Boolean, onOpen: () -> Unit) {
    val cover = rememberDocumentCover(doc.id, doc.title, doc.originalFileName, doc.catalogId)
    // The cover's own colour; a book without one has the colours of its drawn cover.
    val (paper, ink) = remember(doc.id, cover) {
        val drawn = GeneratedBookCover.palette(doc.id.ifBlank { doc.title })
        cover?.averageColour()?.let { it to if (it.luminance() > .4f) Color(0xFF1B1B1F) else Color.White } ?: (Color(drawn.paper) to Color(drawn.ink))
    }
    val label = listOfNotNull(doc.title, formatTrackerDuration(millis), menuString(R.string.ui_finished).takeIf { finished }).joinToString(", ")
    Column(
        Modifier.width(SpineWidth).height(height).clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)).background(paper)
            // Light on the left, shade on the right: a rounded back.
            .background(Brush.horizontalGradient(0f to Color.White.copy(alpha = .18f), .3f to Color.Transparent, .75f to Color.Transparent, 1f to Color.Black.copy(alpha = .22f)))
            .clickable(role = Role.Button, onClick = onOpen)
            .clearAndSetSemantics { contentDescription = label; role = Role.Button; onClick { onOpen(); true } }
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Text(doc.title, Modifier.lengthwise(), style = MaterialTheme.typography.labelMedium.asBookTitle(), color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (finished) Icon(Icons.Filled.Check, null, Modifier.size(14.dp), tint = ink)
    }
}

/** Turned to read down the spine, and measured that way round. */
private fun Modifier.lengthwise(): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(Constraints(maxWidth = constraints.maxHeight))
    layout(placeable.height, placeable.width) { placeable.place((placeable.height - placeable.width) / 2, (placeable.width - placeable.height) / 2) }
}.rotate(90f)

/** Null for a picture whose pixels cannot be read. */
private fun Bitmap.averageColour(): Color? = runCatching { Color(Bitmap.createScaledBitmap(this, 1, 1, true).getPixel(0, 0)).copy(alpha = 1f) }.getOrNull()

/** A sitting's part of one day, as fractions of it. */
internal data class DayBlock(val from: Float, val to: Float, val mode: ReadingSessionMode)

/** What was read on [date] by the clock; a sitting over midnight has a part in both days, one added by hand has no hour. */
internal fun dayBlocks(sittings: List<ReadingSitting>, date: LocalDate, zone: ZoneId): List<DayBlock> {
    val start = date.atStartOfDay(zone).toInstant().toEpochMilli()
    val length = (date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - start).toFloat()
    return sittings.filter { !it.left && !it.last.manual }.mapNotNull {
        val from = ((it.startedAt - start) / length).coerceIn(0f, 1f)
        val to = ((it.endedAt - start) / length).coerceIn(0f, 1f)
        if (to > from) DayBlock(from, to, it.last.mode) else null
    }
}

/** [days] holds the last seven days' sittings, as filtered on the page. */
@Composable
internal fun WeekDiary(days: Map<LocalDate, List<ReadingSitting>>, today: LocalDate) {
    val scheme = MaterialTheme.colorScheme
    val locale = LocalConfiguration.current.locales[0]
    val zone = remember { ZoneId.systemDefault() }
    val sittings = remember(days) { days.values.flatten() }
    val listening = listeningColor(scheme)
    val high = 144.dp
    Column(Modifier.testTag("insights-week"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionHeader(menuString(R.string.ins_last_days))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.width(44.dp).height(high).clearAndSetSemantics {}) {
                listOf(6, 12, 18).forEach { hour ->
                    Text(hourLabel(LocalContext.current, hour), Modifier.offset(y = high * (hour / 24f) - 8.dp), style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant, maxLines = 1, softWrap = false)
                }
            }
            (6L downTo 0L).map(today::minusDays).forEach { date ->
                val blocks = remember(sittings, date) { dayBlocks(sittings, date, zone) }
                val total = formatTrackerDuration(days[date].orEmpty().sumOf { it.millis })
                val name = date.dayOfWeek.getDisplayName(TextStyle.FULL_STANDALONE, locale)
                Column(Modifier.weight(1f).clearAndSetSemantics { contentDescription = "$name, $total" }, horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Canvas(Modifier.fillMaxWidth().height(high).clip(RoundedCornerShape(6.dp)).background(scheme.onSurface.copy(alpha = .06f))) {
                        for (quarter in 1..3) drawLine(scheme.onSurface.copy(alpha = .10f), Offset(0f, size.height * quarter / 4), Offset(size.width, size.height * quarter / 4), 1.dp.toPx())
                        blocks.forEach { block ->
                            val top = size.height * block.from
                            // A few minutes still show.
                            val tall = (size.height * (block.to - block.from)).coerceAtLeast(3.dp.toPx())
                            drawRoundRect(if (block.mode == ReadingSessionMode.READING) scheme.primary else listening,
                                Offset(3.dp.toPx(), top.coerceAtMost(size.height - tall)), Size(size.width - 6.dp.toPx(), tall), CornerRadius(3.dp.toPx()))
                        }
                    }
                    Text(date.dayOfWeek.getDisplayName(TextStyle.NARROW_STANDALONE, locale), style = MaterialTheme.typography.labelMedium,
                        color = if (date == today) scheme.primary else scheme.onSurfaceVariant)
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(Triple(ReadingSessionMode.READING, R.string.ui_reading, scheme.primary), Triple(ReadingSessionMode.LISTENING, R.string.ui_listening, listening))
                .forEach { (mode, label, colour) ->
                    val millis = sittings.filter { it.last.mode == mode }.sumOf { it.millis }
                    if (millis > 0) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(colour))
                        Text(menuString(label) + " " + formatTrackerDuration(millis), style = MaterialTheme.typography.bodyMedium)
                    }
                }
        }
    }
}
