package com.veritas.reader

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

/**
 * The reader's own reading speed, measured from reading sessions that moved forward through a book. Time-left
 * estimates use it once there are 15 minutes of such reading; until then they assume 200 words a minute.
 */
object ReadingPace {
    const val DEFAULT_WORDS_PER_MINUTE = 200
    private const val ENOUGH_MILLIS = 15 * 60_000L

    /** Set from the latest insights snapshot; read by [estimatedReadMinutes]. */
    @Volatile var wordsPerMinute: Int? = null

    fun measure(sessions: List<ReadingSession>, documents: Map<String, SavedDocument>): Int? {
        var words = 0.0
        var millis = 0L
        sessions.forEach { session ->
            if (session.mode != ReadingSessionMode.READING || session.excluded || session.manual) return@forEach
            val book = documents[session.documentId] ?: return@forEach
            if (book.chunkCount <= 0 || book.charCount <= 0) return@forEach
            val advanced = session.endLocation - session.startLocation
            val time = session.activeMillis
            if (advanced <= 0 || time < 30_000L) return@forEach
            val sessionWords = advanced * book.charCount.toDouble() / book.chunkCount / 5.0
            // Jumps through a book, skimming and a page left open are not reading speed.
            if (sessionWords / (time / 60_000.0) !in 40.0..900.0) return@forEach
            words += sessionWords
            millis += time
        }
        if (millis < ENOUGH_MILLIS) return null
        return (words / (millis / 60_000.0)).roundToInt().coerceIn(60, 700)
    }
}

/** The hour of the day (0–23) with the most reading and listening since [sinceMillis], or null with under an hour in all. */
fun peakReadingHour(sessions: List<ReadingSession>, sinceMillis: Long): Int? {
    val byHour = LongArray(24)
    sessions.forEach { session ->
        if (session.excluded) return@forEach
        session.spans.forEach { span ->
            if (span.startedAt < sinceMillis) return@forEach
            val zone = runCatching { ZoneId.of(span.zone) }.getOrDefault(ZoneId.systemDefault())
            byHour[Instant.ofEpochMilli(span.startedAt).atZone(zone).hour] += span.durationMillis
        }
    }
    if (byHour.sum() < 60 * 60_000L) return null
    return byHour.indices.maxBy { byHour[it] }
}

enum class ReadingGoalKind { BOOKS_PER_YEAR, BOOKS_PER_MONTH, MINUTES_PER_WEEK }

data class ReadingGoal(val kind: ReadingGoalKind, val target: Int)

/** How far a goal is: [done] of [target], and how much should be done by today to finish on time. */
data class ReadingGoalProgress(val goal: ReadingGoal, val done: Int, val expectedByNow: Double) {
    val onTrack: Boolean get() = done >= expectedByNow.toInt() || done >= goal.target
    val reached: Boolean get() = done >= goal.target
}

object ReadingGoals {
    fun progress(goal: ReadingGoal, completions: List<ReaderTrackerCompletion>, millisByDate: Map<String, Long>,
        today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): ReadingGoalProgress {
        fun finishedSince(start: LocalDate) = completions.count {
            !Instant.ofEpochMilli(it.completedAt).atZone(zone).toLocalDate().isBefore(start)
        }
        return when (goal.kind) {
            ReadingGoalKind.BOOKS_PER_YEAR -> {
                val start = today.withDayOfYear(1)
                ReadingGoalProgress(goal, finishedSince(start), goal.target * today.dayOfYear.toDouble() / today.lengthOfYear())
            }
            ReadingGoalKind.BOOKS_PER_MONTH -> {
                val start = today.withDayOfMonth(1)
                ReadingGoalProgress(goal, finishedSince(start), goal.target * today.dayOfMonth.toDouble() / today.lengthOfMonth())
            }
            ReadingGoalKind.MINUTES_PER_WEEK -> {
                val monday = today.minusDays((today.dayOfWeek.value - 1).toLong())
                val minutes = (0..6).sumOf { millisByDate[monday.plusDays(it.toLong()).toString()] ?: 0L } / 60_000L
                ReadingGoalProgress(goal, minutes.toInt(), goal.target * today.dayOfWeek.value / 7.0)
            }
        }
    }
}

/** A month ("2026-12") or a year ("2026") of reading, for the review card. */
data class ReadingReview(
    val period: String,
    val readingMillis: Long,
    val listeningMillis: Long,
    val daysRead: Int,
    val finishedTitles: List<String>,
    val topTitle: String?,
    val longestStreak: Int,
    val peakHour: Int?
) {
    val totalMillis: Long get() = readingMillis + listeningMillis
}

object ReadingReviews {
    fun build(period: String, sessions: List<ReadingSession>, readingDays: Set<String>, completions: List<ReaderTrackerCompletion>,
        zone: ZoneId = ZoneId.systemDefault(), legacyMillisByDate: Map<String, Long> = emptyMap()): ReadingReview {
        // Days kept from before sessions were recorded count as reading, as the Insights totals count them (16 December 2026;
        // the review left them out, so a month read on an older Vern showed "nothing read").
        var reading = legacyMillisByDate.filterKeys { it.startsWith(period) }.values.sum()
        var listening = 0L
        val byBook = mutableMapOf<String, Pair<String, Long>>()
        val inPeriod = sessions.filter { session -> session.millisByDate().keys.any { it.startsWith(period) } }
        inPeriod.forEach { session ->
            val millis = session.millisByDate().filterKeys { it.startsWith(period) }.values.sum()
            if (session.mode == ReadingSessionMode.READING) reading += millis else listening += millis
            val (title, total) = byBook[session.documentId] ?: (session.title to 0L)
            byBook[session.documentId] = title to total + millis
        }
        val days = readingDays.filter { it.startsWith(period) }.toSet()
        val finished = completions.filter { trackerKey(it.completedAt, zone).startsWith(period) }
            .sortedBy { it.completedAt }.map { it.title }
        val first = inPeriod.minOfOrNull { it.startedAt } ?: 0L
        return ReadingReview(period, reading, listening, days.size, finished,
            byBook.values.filter { it.second > 0 }.maxByOrNull { it.second }?.first,
            ReaderTrackerMath.longestStreak(days), peakReadingHour(inPeriod, first))
    }

    private fun trackerKey(millis: Long, zone: ZoneId) = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate().toString()
}

enum class InsightsRange { WEEK, MONTH, YEAR }

/** The days, bars, records and books the Insights page shows for a week, a month or a year. */
object InsightsPeriods {
    /** Every day of the period that contains [today], as "yyyy-MM-dd". */
    fun days(range: InsightsRange, today: LocalDate): List<String> = when (range) {
        InsightsRange.WEEK -> today.minusDays((today.dayOfWeek.value - 1).toLong()).let { monday -> (0..6L).map { monday.plusDays(it).toString() } }
        InsightsRange.MONTH -> (1..today.lengthOfMonth()).map { today.withDayOfMonth(it).toString() }
        InsightsRange.YEAR -> (1..today.lengthOfYear()).map { today.withDayOfYear(it).toString() }
    }

    /** The same period one step back: last week, last month or last year. */
    fun previousDays(range: InsightsRange, today: LocalDate): List<String> = days(range, when (range) {
        InsightsRange.WEEK -> today.minusWeeks(1)
        InsightsRange.MONTH -> today.minusMonths(1)
        InsightsRange.YEAR -> today.minusYears(1)
    })

    /** Bars for the period: days of the week, weeks of the month (by their first day), months of the year. */
    fun bars(range: InsightsRange, today: LocalDate, millisByDate: Map<String, Long>): List<Pair<Int, Long>> {
        fun total(keys: List<String>) = keys.sumOf { millisByDate[it] ?: 0L }
        return when (range) {
            InsightsRange.WEEK -> days(range, today).mapIndexed { i, key -> (i + 1) to (millisByDate[key] ?: 0L) }
            InsightsRange.MONTH -> days(range, today).chunked(7).map { week -> LocalDate.parse(week.first()).dayOfMonth to total(week) }
            InsightsRange.YEAR -> (1..12).map { month ->
                month to total(days(InsightsRange.MONTH, today.withDayOfMonth(1).withMonth(month)))
            }
        }
    }

    /** The day with the most reading and listening, and its time. */
    fun bestDay(millisByDate: Map<String, Long>): Pair<String, Long>? = millisByDate.filterValues { it > 0 }.maxByOrNull { it.value }?.toPair()

    /** The Monday-to-Sunday week with the most reading and listening: its Monday and its time. */
    fun bestWeek(millisByDate: Map<String, Long>): Pair<String, Long>? = millisByDate.entries
        .mapNotNull { (key, millis) -> runCatching { LocalDate.parse(key) }.getOrNull()?.let { it.minusDays((it.dayOfWeek.value - 1).toLong()) to millis } }
        .groupBy({ it.first }, { it.second }).mapValues { it.value.sum() }.filterValues { it > 0 }
        .maxByOrNull { it.value }?.let { it.key.toString() to it.value }

    /** Reading and listening by hour of the day (24 values) over the period's days. */
    fun hours(sessions: List<ReadingSession>, days: Set<String>): LongArray {
        val byHour = LongArray(24)
        sessions.forEach { session ->
            if (session.excluded) return@forEach
            session.spans.forEach { span ->
                val zone = runCatching { ZoneId.of(span.zone) }.getOrDefault(ZoneId.systemDefault())
                val at = Instant.ofEpochMilli(span.startedAt).atZone(zone)
                if (at.toLocalDate().toString() in days) byHour[at.hour] += span.durationMillis
            }
        }
        return byHour
    }

    /** Time with each book over the period, most first: (document id, title, millis). */
    fun books(sessions: List<ReadingSession>, days: Set<String>): List<Triple<String, String, Long>> =
        sessions.groupBy { it.documentId }.mapNotNull { (id, items) ->
            val millis = items.sumOf { s -> s.millisByDate().filterKeys { it in days }.values.sum() }
            if (millis > 0) Triple(id, items.first().title, millis) else null
        }.sortedByDescending { it.third }
}
