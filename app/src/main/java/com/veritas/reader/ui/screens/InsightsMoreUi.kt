package com.veritas.reader.ui.screens

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.veritas.reader.DocumentRepository
import com.veritas.reader.R
import com.veritas.reader.ReaderTrackerSnapshot
import com.veritas.reader.ReadingGoal
import com.veritas.reader.ReadingGoalKind
import com.veritas.reader.ReadingReview
import com.veritas.reader.readingReview
import com.veritas.reader.ui.LocalVeritasMotion
import com.veritas.reader.ui.kit.Button
import com.veritas.reader.ui.kit.FilterChip
import com.veritas.reader.ui.kit.LinearProgressIndicator
import com.veritas.reader.ui.kit.TextButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale

/** "9 pm" or "21:00", as the phone writes times. */
internal fun hourLabel(hour: Int): String = LocalTime.of(hour, 0).format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))

/**
 * Reading and listening for each day of a week, one week a page, the newest last. Each day is a soft column with the
 * time rising in it; today is drawn solid and named, the busiest day carries its minutes.
 */
@Composable
internal fun InsightsWeekBarsCard(snapshot: ReaderTrackerSnapshot) {
    val weeks = snapshot.readingWeeks
    if (weeks.isEmpty()) return
    // The bars as they were first drawn (owner, 15 December 2026), now counting reading and listening.
    var shown by remember(weeks) { mutableStateOf(weeks.last()) }
    InsightsDetailCard(menuString(R.string.iv_reading_bars), cardKey = "reading-bars") {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Text(formatTrackerDuration(shown.totalMillis), Modifier.weight(1f), style = MaterialTheme.typography.displaySmall)
            weeks.indexOf(shown).takeIf { it > 0 }?.let { WeekChange(shown.totalMillis - weeks[it - 1].totalMillis) }
        }
        WeeklyReadingBarsPager(weeks, Modifier.testTag("insights-reading-bars"), barHeight = 82.dp,
            chartLabel = menuString(R.string.iv_reading_bars), showValues = true, onWeekChanged = { shown = it })
    }
}

@Composable
private fun WeekChange(delta: Long) {
    if (delta == 0L) return
    val up = delta > 0
    Text(menuString(if (up) R.string.iv_up_on_last_week else R.string.iv_down_on_last_week, formatTrackerDuration(kotlin.math.abs(delta))),
        style = MaterialTheme.typography.labelLarge,
        color = if (up) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
}

/** When the streak broke, a way to mend it while this month's restores last. */
@Composable
internal fun InsightsStreakRestore(snapshot: ReaderTrackerSnapshot, onRestore: () -> Unit) {
    if (!snapshot.canRestoreStreak) return
    InsightsDetailCard(menuString(R.string.iv_restore_streak), cardKey = "restore") {
        Text(menuString(R.string.iv_streak_broke), style = MaterialTheme.typography.bodyMedium)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(menuString(R.string.iv_restores_left, localizedUiValue(snapshot.restoresLeftThisMonth)), Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick = onRestore, modifier = Modifier.testTag("insights-restore-streak")) { Text(menuString(R.string.iv_restore_streak)) }
        }
    }
}

@Composable
internal fun goalKindLabel(kind: ReadingGoalKind) = menuString(when (kind) {
    ReadingGoalKind.BOOKS_PER_YEAR -> R.string.iv_goal_books_year
    ReadingGoalKind.BOOKS_PER_MONTH -> R.string.iv_goal_books_month
    ReadingGoalKind.MINUTES_PER_WEEK -> R.string.iv_goal_minutes_week
})

/** The reader's chosen goal, how far along it is, and whether that is on pace. Tapping changes it. */
@Composable
internal fun InsightsGoalCard(snapshot: ReaderTrackerSnapshot, onEdit: () -> Unit) {
    val progress = snapshot.goal
    if (progress == null) {
        SheetGroup { SheetItem(menuString(R.string.iv_set_goal), modifier = Modifier.testTag("insights-set-goal"), onClick = onEdit) }
        return
    }
    val scheme = MaterialTheme.colorScheme
    Box(Modifier.clickable(onClick = onEdit).testTag("insights-goal")) {
        InsightsDetailCard(goalKindLabel(progress.goal.kind), cardKey = "goal") {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(menuString(R.string.iv_goal_progress, localizedUiValue(progress.done), localizedUiValue(progress.goal.target)),
                    Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium.asBookTitle())
                Text(menuString(when { progress.reached -> R.string.iv_reached; progress.onTrack -> R.string.iv_on_track; else -> R.string.iv_behind }),
                    style = MaterialTheme.typography.labelLarge, color = if (progress.onTrack) scheme.primary else scheme.error)
            }
            LinearProgressIndicator({ (progress.done.toFloat() / progress.goal.target).coerceIn(0f, 1f) }, Modifier.fillMaxWidth().height(6.dp))
        }
    }
}

/** Pick what to aim for and how much. */
@Composable
internal fun ReadingGoalSheet(current: ReadingGoal?, onSave: (ReadingGoal?) -> Unit, onDismiss: () -> Unit) {
    var kind by remember { mutableStateOf(current?.kind ?: ReadingGoalKind.BOOKS_PER_YEAR) }
    var target by remember { mutableIntStateOf(current?.target ?: 12) }
    fun defaultFor(k: ReadingGoalKind) = when (k) { ReadingGoalKind.BOOKS_PER_YEAR -> 12; ReadingGoalKind.BOOKS_PER_MONTH -> 2; ReadingGoalKind.MINUTES_PER_WEEK -> 150 }
    val step = if (kind == ReadingGoalKind.MINUTES_PER_WEEK) 15 else 1
    PagedSheet("reading-goal-sheet", Unit, onBack = null, onDismiss = onDismiss, footer = {
        Button({ onSave(ReadingGoal(kind, target)) }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(menuString(R.string.ui_save)) }
        if (current != null) TextButton({ onSave(null) }, Modifier.fillMaxWidth()) { Text(menuString(R.string.iv_remove_goal)) }
    }) {
        SheetHeader(menuString(R.string.iv_goal))
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ReadingGoalKind.entries.forEach { k ->
                FilterChip(kind == k, { if (kind != k) { kind = k; target = defaultFor(k) } }, { Text(goalKindLabel(k)) })
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            IconButton({ target = (target - step).coerceAtLeast(step) }) { Icon(Icons.Filled.Remove, null) }
            Text(localizedUiValue(target), Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.displaySmall.asBookTitle())
            IconButton({ target = (target + step).coerceAtMost(if (step == 1) 365 else 3000) }) { Icon(Icons.Filled.Add, null) }
        }
    }
}

/** This month's reading, or the year's, ready to share as a picture. */
@Composable
internal fun InsightsReviewCard(year: Boolean = false) {
    val context = LocalContext.current
    val today = LocalDate.now()
    val period = if (year) today.year.toString() else today.toString().take(7)
    var review by remember { mutableStateOf<ReadingReview?>(null) }
    LaunchedEffect(period) {
        review = withContext(Dispatchers.IO) { runCatching { DocumentRepository(context).readingReview(period) }.getOrNull() }
    }
    val title = menuString(if (year) R.string.iv_review_year else R.string.iv_review_month)
    val labels = ReviewLabels(menuString(R.string.iv_review_read), menuString(R.string.iv_review_heard), menuString(R.string.iv_review_days),
        menuString(R.string.iv_review_finished), menuString(R.string.iv_review_streak), menuString(R.string.iv_review_hour), menuString(R.string.iv_review_most))
    val periodName = if (year) period else today.month.getDisplayName(TextStyle.FULL_STANDALONE, androidx.compose.ui.platform.LocalConfiguration.current.locales[0]) + " " + today.year
    val scheme = MaterialTheme.colorScheme
    InsightsDetailCard(title, cardKey = "review") {
        val r = review
        if (r == null || r.totalMillis == 0L) {
            Text(menuString(R.string.iv_review_nothing), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            return@InsightsDetailCard
        }
        Text(periodName, style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant)
        Text(formatTrackerDuration(r.totalMillis), style = MaterialTheme.typography.displaySmall.asBookTitle())
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CompactStat(formatTrackerDuration(r.readingMillis), labels.read, Modifier.weight(1f))
            CompactStat(formatTrackerDuration(r.listeningMillis), labels.heard, Modifier.weight(1f))
            CompactStat(localizedUiValue(r.daysRead), labels.days, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CompactStat(localizedUiValue(r.finishedTitles.size), labels.finished, Modifier.weight(1f))
            CompactStat(localizedUiValue(r.longestStreak), labels.streak, Modifier.weight(1f))
            CompactStat(r.peakHour?.let(::hourLabel) ?: "—", labels.hour, Modifier.weight(1f))
        }
        r.topTitle?.let { Text("${labels.most}: $it", style = MaterialTheme.typography.bodyMedium.asBookTitle(), maxLines = 2) }
        val colors = intArrayOf(scheme.primary.toArgb(), scheme.onPrimary.toArgb())
        Button({ shareReadingReview(context, r, title, periodName, labels, colors) }, Modifier.testTag("insights-share-review")) {
            Text(menuString(R.string.ui_share))
        }
    }
}

internal class ReviewLabels(val read: String, val heard: String, val days: String, val finished: String, val streak: String, val hour: String, val most: String)

/** Draws the review as a 1080 × 1350 card in the theme's accent and shares it. */
internal fun shareReadingReview(context: Context, review: ReadingReview, title: String, periodName: String, labels: ReviewLabels, colors: IntArray) {
    val w = 1080; val h = 1350
    val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawColor(colors[0])
    val serif = Typeface.create(Typeface.SERIF, Typeface.NORMAL)
    fun paint(size: Float, alpha: Int = 255, face: Typeface = Typeface.DEFAULT) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = colors[1]; this.alpha = alpha; textSize = size; typeface = face
    }
    canvas.drawText(title, 90f, 190f, paint(54f, 220, serif))
    canvas.drawText(periodName, 90f, 260f, paint(38f, 170))
    canvas.drawText(formatTrackerDuration(review.totalMillis), 90f, 470f, paint(170f, 255, serif))
    val stats = listOf(formatTrackerDuration(review.readingMillis) to labels.read, formatTrackerDuration(review.listeningMillis) to labels.heard,
        review.daysRead.toString() to labels.days, review.finishedTitles.size.toString() to labels.finished,
        review.longestStreak.toString() to labels.streak, (review.peakHour?.let(::hourLabel) ?: "—") to labels.hour)
    stats.forEachIndexed { i, (value, label) ->
        val x = 90f + (i % 3) * 310f
        val y = 640f + (i / 3) * 190f
        canvas.drawText(value, x, y, paint(70f, 255, serif))
        canvas.drawText(label, x, y + 52f, paint(34f, 170))
    }
    review.topTitle?.let { canvas.drawText("${labels.most}: ${it.take(38)}", 90f, 1090f, paint(38f, 220, serif)) }
    canvas.drawText("Vern", 90f, 1250f, paint(44f, 200, serif))
    val dir = File(context.cacheDir, "shares").apply { mkdirs() }
    val file = File(dir, "Vern_Review_${review.period}.png")
    runCatching {
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val uri = com.veritas.reader.SafeFileSharing.uri(context, "${context.packageName}.fileprovider", file)
        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
            type = "image/png"; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
