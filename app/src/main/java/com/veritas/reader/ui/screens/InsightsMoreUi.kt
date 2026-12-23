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
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.veritas.reader.AppText
import com.veritas.reader.QuotePalette
import com.veritas.reader.quotePalettes
import androidx.compose.material3.CircularProgressIndicator
import com.veritas.reader.ui.kit.ModalBottomSheet
import kotlinx.coroutines.launch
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
internal fun hourLabel(context: Context, hour: Int): String =
    android.text.format.DateFormat.getTimeFormat(context).format(java.util.GregorianCalendar(2026, 0, 1, hour, 0).time)

@Composable
internal fun goalKindLabel(kind: ReadingGoalKind) = menuString(when (kind) {
    ReadingGoalKind.BOOKS_PER_YEAR -> R.string.iv_goal_books_year
    ReadingGoalKind.BOOKS_PER_MONTH -> R.string.iv_goal_books_month
    ReadingGoalKind.MINUTES_PER_WEEK -> R.string.iv_goal_minutes_week
})

/** Pick what to aim for and how much. */
@Composable
internal fun ReadingGoalSheet(current: ReadingGoal?, dailyMinutes: Int, onDaily: (Int) -> Unit, onSave: (ReadingGoal?) -> Unit, onDismiss: () -> Unit) {
    var daily by remember { mutableIntStateOf(dailyMinutes) }
    var kind by remember { mutableStateOf(current?.kind ?: ReadingGoalKind.BOOKS_PER_YEAR) }
    var target by remember { mutableIntStateOf(current?.target ?: 12) }
    var long by remember { mutableStateOf(current != null) }
    fun defaultFor(k: ReadingGoalKind) = when (k) { ReadingGoalKind.BOOKS_PER_YEAR -> 12; ReadingGoalKind.BOOKS_PER_MONTH -> 2; ReadingGoalKind.MINUTES_PER_WEEK -> 150 }
    val step = if (kind == ReadingGoalKind.MINUTES_PER_WEEK) 15 else 1
    PagedSheet("reading-goal-sheet", Unit, onBack = null, onDismiss = onDismiss, footer = {
        Button({ if (daily != dailyMinutes) onDaily(daily); onSave(if (long) ReadingGoal(kind, target) else null) }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(menuString(R.string.ui_save)) }
    }) {
        SheetHeader(menuString(R.string.ins_goals))
        SheetHeading(menuString(R.string.ui_daily_goal))
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            (listOf(0, 15, 30, 45, 60) + dailyMinutes).distinct().sorted().forEach { minutes ->
                FilterChip(daily == minutes, { daily = minutes }, { Text(if (minutes == 0) menuString(R.string.ui_off) else formatTrackerDuration(minutes * 60_000L)) })
            }
        }
        SheetHeading(menuString(R.string.ins_long_goal))
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(!long, { long = false }, { Text(menuString(R.string.ui_off)) })
            ReadingGoalKind.entries.forEach { k ->
                FilterChip(long && kind == k, { long = true; if (kind != k) { kind = k; target = defaultFor(k) } }, { Text(goalKindLabel(k)) })
            }
        }
        if (long) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            IconButton({ target = (target - step).coerceAtLeast(step) }) { Icon(Icons.Filled.Remove, menuString(R.string.ins_fewer)) }
            Text(localizedUiValue(target), Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.displaySmall.asBookTitle())
            IconButton({ target = (target + step).coerceAtMost(if (step == 1) 365 else 3000) }) { Icon(Icons.Filled.Add, menuString(R.string.ins_more)) }
        }
    }
}

/** This month's reading, or the year's, ready to share as a picture. */
@Composable
internal fun InsightsReviewCard(snapshot: ReaderTrackerSnapshot, today: LocalDate, year: Boolean) {
    val context = LocalContext.current
    val period = if (year) today.year.toString() else today.toString().take(7)
    var review by remember { mutableStateOf<ReadingReview?>(null) }
    LaunchedEffect(period, snapshot) {
        review = withContext(Dispatchers.IO) { runCatching { DocumentRepository(context).readingReview(period, snapshot) }.getOrNull() }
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
            CompactStat(r.peakHour?.let { hourLabel(context, it) } ?: "—", labels.hour, Modifier.weight(1f))
        }
        r.topTitle?.let { Text("${labels.most}: $it", style = MaterialTheme.typography.bodyMedium.asBookTitle(), maxLines = 2) }
        // The picture is drawn in a colour the reader picks, as quote cards are (16 December 2026; was the theme accent only).
        val theme = QuotePalette("theme", "Theme", scheme.primary.toArgb(), scheme.onPrimary.toArgb(), scheme.onPrimary.toArgb())
        var choosing by remember { mutableStateOf(false) }
        Button({ choosing = true }, Modifier.testTag("insights-share-review")) {
            Text(menuString(R.string.ui_share))
        }
        if (choosing) ReviewShareSheet(r, title, periodName, labels, theme) { choosing = false }
    }
}

/** A preview of the review picture with the card colours to choose from, then the share sheet. */
@Composable
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
private fun ReviewShareSheet(review: ReadingReview, title: String, periodName: String, labels: ReviewLabels, theme: QuotePalette, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palettes = remember(theme) { listOf(theme) + quotePalettes }
    var paletteId by rememberSaveable { mutableStateOf(theme.id) }
    var sharing by remember { mutableStateOf(false) }
    val palette = palettes.firstOrNull { it.id == paletteId } ?: theme
    // Drawn away from the main thread: a 1080 × 1350 picture is too slow to draw while the sheet animates.
    val image by produceState<Bitmap?>(null, palette) {
        value = withContext(Dispatchers.Default) { runCatching { renderReadingReview(context, review, title, periodName, labels, palette) }.getOrNull() }
    }
    ModalBottomSheet(onDismissRequest = { if (!sharing) onDismiss() }) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(menuString(R.string.review_share_title), style = MaterialTheme.typography.titleLarge)
            Box(Modifier.fillMaxWidth().height(340.dp), contentAlignment = Alignment.Center) {
                val bitmap = image
                if (bitmap != null) Image(bitmap.asImageBitmap(), contentDescription = "$title, $periodName",
                    modifier = Modifier.fillMaxSize().testTag("insights-review-preview"), contentScale = ContentScale.Fit)
                else CircularProgressIndicator()
            }
            Text(menuString(R.string.review_choose_colour), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                palettes.forEach { option ->
                    FilterChip(selected = palette.id == option.id, enabled = !sharing, onClick = { paletteId = option.id },
                        label = { Text(menuString(option.label)) }, modifier = Modifier.testTag("insights-review-color-${option.id}"),
                        leadingIcon = { PaletteSwatch(option, palette.id == option.id) })
                }
            }
            Button({
                val bitmap = image ?: return@Button
                sharing = true
                scope.launch {
                    val shared = withContext(Dispatchers.IO) { runCatching { shareReadingReview(context, review, title, bitmap) }.isSuccess }
                    sharing = false
                    if (shared) onDismiss() else android.widget.Toast.makeText(context, AppText.get(context, R.string.toast_share_failed), android.widget.Toast.LENGTH_SHORT).show()
                }
            }, Modifier.fillMaxWidth().testTag("insights-review-share"), enabled = image != null && !sharing) {
                Text(menuString(R.string.ui_share))
            }
        }
    }
}

internal class ReviewLabels(val read: String, val heard: String, val days: String, val finished: String, val streak: String, val hour: String, val most: String)

/** Draws the review as a 1080 × 1350 card in the chosen colours, with numbers in the reader's own digits. */
internal fun renderReadingReview(context: Context, review: ReadingReview, title: String, periodName: String, labels: ReviewLabels, palette: QuotePalette): Bitmap {
    val w = 1080; val h = 1350
    val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawColor(palette.background)
    val locale = context.resources.configuration.locales[0]
    val digits = java.text.NumberFormat.getIntegerInstance(locale).apply { isGroupingUsed = false }
    val serif = Typeface.create(Typeface.SERIF, Typeface.NORMAL)
    fun paint(size: Float, alpha: Int = 255, face: Typeface = Typeface.DEFAULT, colour: Int = palette.ink) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = colour; this.alpha = alpha; textSize = size; typeface = face
    }
    canvas.drawText(title, 90f, 190f, paint(54f, 220, serif))
    canvas.drawText(periodName, 90f, 260f, paint(38f, 170))
    canvas.drawText(formatTrackerDuration(review.totalMillis, locale), 90f, 470f, paint(170f, 255, serif, palette.accent))
    val stats = listOf(formatTrackerDuration(review.readingMillis, locale) to labels.read, formatTrackerDuration(review.listeningMillis, locale) to labels.heard,
        digits.format(review.daysRead) to labels.days, digits.format(review.finishedTitles.size) to labels.finished,
        digits.format(review.longestStreak) to labels.streak, (review.peakHour?.let { hourLabel(context, it) } ?: "—") to labels.hour)
    stats.forEachIndexed { i, (value, label) ->
        val x = 90f + (i % 3) * 310f
        val y = 640f + (i / 3) * 190f
        canvas.drawText(value, x, y, paint(70f, 255, serif))
        canvas.drawText(label, x, y + 52f, paint(34f, 170))
    }
    review.topTitle?.let { canvas.drawText("${labels.most}: ${it.take(38)}", 90f, 1090f, paint(38f, 220, serif)) }
    canvas.drawText("Vern", 90f, 1250f, paint(44f, 200, serif, palette.accent))
    return bitmap
}

/** Saves the drawn review and opens the share sheet. Throws when the picture cannot be saved. */
internal fun shareReadingReview(context: Context, review: ReadingReview, title: String, bitmap: Bitmap) {
    val dir = File(context.cacheDir, "shares").apply { mkdirs() }
    val file = File(dir, "Vern_Review_${review.period}.png")
    FileOutputStream(file).use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    val uri = com.veritas.reader.SafeFileSharing.uri(context, "${context.packageName}.fileprovider", file)
    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
        type = "image/png"; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
