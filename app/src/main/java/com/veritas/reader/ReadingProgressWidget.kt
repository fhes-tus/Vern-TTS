package com.veritas.reader

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import java.util.Calendar

class ReadingProgressWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ReadingProgressWidget()
}

private data class ReadingWeek(val book: WidgetBook, val minutes: List<Int>, val today: Int, val goal: Int, val streak: Int)

private fun readingWeek(context: Context): ReadingWeek {
    val repository = DocumentRepository(context)
    val tracker = repository.loadReaderTrackerSnapshot()
    val now = Calendar.getInstance()
    val today = (now.get(Calendar.DAY_OF_WEEK) + 5) % 7 // Monday first
    val minutes = List(7) { at ->
        val day = (now.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, at - today) }
        ((tracker.readingMillisByDate[trackerDateKey(day.timeInMillis)] ?: 0L) / 60_000L).toInt()
    }
    return ReadingWeek(widgetBook(context), minutes, today, repository.loadReaderSettings().dailyGoalMinutes, tracker.currentStreak)
}

/** Today's reading, the week behind it, and the book to go on with. */
class ReadingProgressWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) = showWidget(context, { readingWeek(context) }) { week, colors ->
        val size = widgetSize()
        val inner = size.width - 28.dp
        val showWeek = size.height >= 104.dp
        val showBook = size.height >= 172.dp
        WidgetPage(colors, actionStartActivity(widgetActivityIntent(context, MainActivity.ACTION_SHOW_READER_TRACKER))) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val minutes = widgetValue(week.minutes[week.today])
                WidgetText(if (week.goal > 0) widgetString(R.string.home_today_minutes_of_goal, minutes, widgetValue(week.goal))
                    else widgetString(R.string.home_today_minutes, minutes), colors.ink, 16.sp, GlanceModifier.defaultWeight(), book = true)
                if (week.streak >= 2 && size.width >= (if (week.goal > 0) 290.dp else 210.dp)) {
                    GapWide(8.dp)
                    Box(GlanceModifier.face(colors.tile, 60.dp).padding(horizontal = 10.dp, vertical = 4.dp)) {
                        WidgetText(widgetString(R.string.home_day_streak, widgetValue(week.streak)), colors.accentInk, 11.sp, strong = true)
                    }
                }
            }
            if (week.goal > 0) {
                GapTall(8.dp)
                WidgetProgress(colors, week.minutes[week.today] / week.goal.toFloat(), inner)
            }
            if (showWeek) {
                GapTall(8.dp)
                val used = 28.dp + 24.dp + (if (week.goal > 0) 13.dp else 0.dp) + 8.dp + (if (showBook) 66.dp else 0.dp)
                WeekBars(week, colors, (size.height - used - 18.dp).coerceAtLeast(18.dp))
            } else if (week.goal <= 0 && size.height >= 76.dp) {
                GapTall(4.dp)
                WidgetText(week.book.title(), colors.quiet, 12.sp)
            }
            if (showBook) {
                GapTall(10.dp)
                val open = openBook(context, week.book.state)
                Row(GlanceModifier.fillMaxWidth().height(56.dp).face(colors.tile, 18.dp).clickable(open).padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    WidgetCover(week.book.cover, week.book.title(), colors, 42.dp, open)
                    GapWide(10.dp)
                    Column(GlanceModifier.defaultWeight()) {
                        WidgetText(week.book.title(), colors.ink, 14.sp, book = true)
                        if (week.book.state.document != null) WidgetText(widgetPercent(week.book.state.progress), colors.quiet, 11.sp)
                    }
                    if ((week.book.state.document?.chunkCount ?: 0) > 0) { GapWide(8.dp); PlayKey(week.book.state, colors) }
                }
            }
        }
    }
}

@Composable
private fun WeekBars(week: ReadingWeek, colors: WidgetColors, height: Dp) {
    val most = week.minutes.max().coerceAtLeast(1)
    val context = androidx.glance.LocalContext.current
    val locale = AppText.context(context).resources.configuration.locales[0]
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
        week.minutes.forEachIndexed { at, minutes ->
            val day = java.time.DayOfWeek.of(at + 1)
            val said = "${day.getDisplayName(java.time.format.TextStyle.FULL, locale)}: ${AppText.plural(context, R.plurals.reading_minutes, minutes, minutes)}"
            Column(GlanceModifier.defaultWeight().semantics { contentDescription = said }, Alignment.Bottom, Alignment.CenterHorizontally) {
                Box(GlanceModifier.width(12.dp).height((height * (minutes / most.toFloat())).coerceAtLeast(5.dp))
                    .face(if (minutes == 0) colors.tile else if (at == week.today) colors.accent else colors.soft, 6.dp)) {}
                GapTall(3.dp)
                WidgetText(day.getDisplayName(java.time.format.TextStyle.NARROW, locale), if (at == week.today) colors.accentInk else colors.quiet, 10.sp, strong = at == week.today)
            }
        }
    }
}
