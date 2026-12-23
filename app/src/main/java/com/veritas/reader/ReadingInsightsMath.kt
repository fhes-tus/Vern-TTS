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

/**
 * Adds [session]'s time to the 24 hours of the day, for the spans [counts] accepts. Sessions added by hand have no known
 * hour (they are stored at noon), and a corrected session counts for its corrected time.
 */
private fun LongArray.addHours(session: ReadingSession, counts: (java.time.ZonedDateTime) -> Boolean) {
    val measured = session.measuredMillis
    if (session.manual || measured <= 0) return
    session.spans.forEach { span ->
        val zone = runCatching { ZoneId.of(span.zone) }.getOrDefault(ZoneId.systemDefault())
        val at = Instant.ofEpochMilli(span.startedAt).atZone(zone)
        if (counts(at)) this[at.hour] += (span.durationMillis.toDouble() * session.activeMillis / measured).toLong()
    }
}

/** The hour of the day (0–23) with the most reading and listening since [sinceMillis], or null with under an hour in all. */
fun peakReadingHour(sessions: List<ReadingSession>, sinceMillis: Long): Int? {
    val byHour = LongArray(24)
    sessions.forEach { session -> byHour.addHours(session) { it.toInstant().toEpochMilli() >= sinceMillis } }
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

    /** The day [steps] weeks, months or years before [today]; its period is the one to show. */
    fun back(range: InsightsRange, today: LocalDate, steps: Int): LocalDate = when (range) {
        InsightsRange.WEEK -> today.minusWeeks(steps.toLong())
        InsightsRange.MONTH -> today.minusMonths(steps.toLong())
        InsightsRange.YEAR -> today.minusYears(steps.toLong())
    }

    /**
     * What the period of [day] is compared with: the one before it. While that period still runs it is only the days
     * before it reached at the same point, so a Tuesday is not measured against a whole week.
     */
    fun previousDays(range: InsightsRange, day: LocalDate, today: LocalDate = day): List<String> {
        val before = days(range, back(range, day, 1))
        val passed = days(range, day).count { it <= today.toString() }
        return if (passed == days(range, day).size) before else before.take(passed)
    }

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
        sessions.forEach { session -> byHour.addHours(session) { it.toLocalDate().toString() in days } }
        return byHour
    }

    /** Time with each book over the period, most first: (document id, title, millis). */
    fun books(sessions: List<ReadingSession>, days: Set<String>): List<Triple<String, String, Long>> =
        sessions.groupBy { it.documentId }.mapNotNull { (id, items) ->
            val millis = items.sumOf { s -> s.millisByDate().filterKeys { it in days }.values.sum() }
            if (millis > 0) Triple(id, items.first().title, millis) else null
        }.sortedByDescending { it.third }
}

/** Sessions of one book read or heard together: stops shorter than ten minutes do not split a sitting. */
internal data class ReadingSitting(val sessions: List<ReadingSession>) {
    /** The latest, whose book, kind and day stand for the sitting. */
    val last get() = sessions.first()
    val startedAt get() = sessions.last().startedAt
    val endedAt get() = sessions.first().let { s -> s.spans.maxOfOrNull { it.startedAt + it.durationMillis } ?: s.checkpointAt }
    val millis get() = sessions.sumOf { it.activeMillis }
    /** Time the reader left out of the totals, so the sitting can still be opened and put back. */
    val left get() = sessions.all { it.excluded }
    val shownMillis get() = if (left) sessions.sumOf { it.measuredMillis } else millis
}

internal object ReadingSittings {
    private const val GAP = 10 * 60_000L

    /** Splits a corrected time over the sitting's sessions in proportion to what each measured. */
    fun share(millis: Long, sessions: List<ReadingSession>): List<Long> {
        val measured = sessions.sumOf { it.measuredMillis }.coerceAtLeast(1)
        val parts = sessions.map { millis * it.measuredMillis / measured }
        return parts.mapIndexed { i, part -> if (i == 0) part + millis - parts.sum() else part }
    }

    fun dayOf(session: ReadingSession): LocalDate = session.manualDate
        ?: Instant.ofEpochMilli(session.startedAt).atZone(session.spans.firstOrNull()?.zone?.let(ZoneId::of) ?: ZoneId.systemDefault()).toLocalDate()

    /** Newest day first, and the newest sitting first in each. Sittings under a minute are only counted in totals. */
    fun byDay(sessions: List<ReadingSession>): Map<LocalDate, List<ReadingSitting>> =
        sessions.sortedByDescending { it.startedAt }.groupBy(::dayOf).toSortedMap(reverseOrder()).mapValues { (_, day) ->
            val open = mutableListOf<MutableList<ReadingSession>>()
            day.forEach { session ->
                val sitting = open.lastOrNull { it.last().documentId == session.documentId && it.last().mode == session.mode }
                val joins = sitting != null && !session.manual && !sitting.last().manual && session.excluded == sitting.last().excluded &&
                    sitting.last().startedAt - ReadingSitting(listOf(session)).endedAt < GAP
                if (joins) sitting.add(session) else open += mutableListOf(session)
            }
            open.map(::ReadingSitting).filter { it.shownMillis >= 60_000L }
        }.filterValues { it.isNotEmpty() }
}

/** Everything Overview adds up for one week, month or year, worked out away from the main thread. */
internal data class OverviewFigures(
    val range: InsightsRange, val back: Int, val day: LocalDate, val total: Long, val before: Long, val samePoint: Boolean,
    val bars: List<Pair<Int, Long>>, val hours: LongArray, val books: List<Triple<String, String, Long>>,
    val bestDay: Pair<String, Long>?, val bestWeek: Pair<String, Long>?
) {
    companion object {
        fun of(snapshot: ReaderTrackerSnapshot, range: InsightsRange, back: Int, today: LocalDate = LocalDate.now()): OverviewFigures {
            val day = InsightsPeriods.back(range, today, back)
            val days = InsightsPeriods.days(range, day)
            val previous = InsightsPeriods.previousDays(range, day, today)
            fun sum(keys: List<String>) = keys.sumOf { snapshot.readingMillisByDate[it] ?: 0L }
            return OverviewFigures(range, back, day, sum(days), sum(previous), days.last() > today.toString(),
                InsightsPeriods.bars(range, day, snapshot.readingMillisByDate), InsightsPeriods.hours(snapshot.sessions, days.toSet()),
                InsightsPeriods.books(snapshot.sessions, days.toSet()),
                InsightsPeriods.bestDay(snapshot.readingMillisByDate), InsightsPeriods.bestWeek(snapshot.readingMillisByDate))
        }
    }
}
