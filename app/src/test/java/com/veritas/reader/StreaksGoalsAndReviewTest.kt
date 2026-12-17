package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/** The owner's rules of 15 December 2026: a free rest day a week, two restores a month, chosen goals, a monthly review. */
class StreaksGoalsAndReviewTest {
    private val utc: ZoneId = ZoneOffset.UTC
    private fun millis(date: String, hour: Int = 12) = LocalDate.parse(date).atTime(hour, 0).atZone(utc).toInstant().toEpochMilli()

    @Test fun oneMissedDayAWeekIsARestDay() {
        // Mon 14 Dec to Wed 16 Dec read, Thu 17 missed, Fri 18 read: one run of 4 reading days.
        val days = setOf("2026-12-14", "2026-12-15", "2026-12-16", "2026-12-18")
        assertEquals(4, ReaderTrackerMath.currentStreak(days, "2026-12-18"))
        // A second missed day in the same week ends it: only the 16th and 18th count.
        assertEquals(2, ReaderTrackerMath.currentStreak(setOf("2026-12-14", "2026-12-16", "2026-12-18"), "2026-12-18"))
        // Each week has its own rest day.
        assertEquals(4, ReaderTrackerMath.currentStreak(setOf("2026-12-11", "2026-12-13", "2026-12-15", "2026-12-16"), "2026-12-16"))
    }

    @Test fun aBrokenStreakCanBeRestoredWithinThreeDays() {
        val run = setOf("2026-12-07", "2026-12-08", "2026-12-09", "2026-12-10")
        // 11th and 12th missed (two in one week): broken today, the 13th.
        assertEquals(0, ReaderTrackerMath.currentStreak(run, "2026-12-13"))
        val gap = ReaderTrackerMath.restorableGap(run, "2026-12-13")
        assertEquals(listOf("2026-12-11", "2026-12-12"), gap)
        // Restored days count toward the run, like the days read.
        assertEquals(6, ReaderTrackerMath.currentStreak(run + gap, "2026-12-13"))
        // Nothing to restore while the rest day still holds the run, after reading today, or after a long gap.
        assertTrue(ReaderTrackerMath.restorableGap(run, "2026-12-12").isEmpty())
        assertTrue(ReaderTrackerMath.restorableGap(run + "2026-12-13", "2026-12-13").isEmpty())
        assertTrue(ReaderTrackerMath.restorableGap(run, "2026-12-20").isEmpty())
        // A single day is not a streak worth restoring.
        assertTrue(ReaderTrackerMath.restorableGap(setOf("2026-12-10"), "2026-12-13").isEmpty())
    }

    @Test fun readingSpeedComesFromForwardReading() {
        // 1,000 sentences of 50 characters: 10 words each.
        val book = SavedDocument("b", "Book", "b.txt", "TXT", 1, 1, 0, 1_000, 50_000, "")
        fun session(id: String, from: Int, to: Int, minutes: Long, mode: ReadingSessionMode = ReadingSessionMode.READING) =
            ReadingSession(id, "b", "Book", "r", mode, 0, 0, from, to, listOf(ReadingSessionSpan(0, minutes * 60_000, "UTC", to)), "changed")
        // 10 minutes is not enough to judge.
        assertNull(ReadingPace.measure(listOf(session("a", 0, 250, 10)), mapOf("b" to book)))
        // 250 words a minute over 20 minutes; a jump of 900 sentences in a minute and listening are left out.
        val pace = ReadingPace.measure(listOf(session("a", 0, 250, 10), session("c", 250, 500, 10),
            session("jump", 500, 999, 1), session("heard", 0, 900, 30, ReadingSessionMode.LISTENING)), mapOf("b" to book))
        assertEquals(250, pace)
    }

    @Test fun goalsShowPace() {
        val today = LocalDate.parse("2026-07-02") // day 183 of 365
        val done = (1..9).map { ReaderTrackerCompletion("b$it", "B$it", millis("2026-0${(it % 6) + 1}-10")) }
        val year = ReadingGoals.progress(ReadingGoal(ReadingGoalKind.BOOKS_PER_YEAR, 20), done, emptyMap(), today, utc)
        assertEquals(9, year.done)
        assertFalse(year.onTrack) // about 10 expected by now
        val month = ReadingGoals.progress(ReadingGoal(ReadingGoalKind.BOOKS_PER_MONTH, 2), done, emptyMap(), today, utc)
        assertEquals(0, month.done)
        assertTrue(month.onTrack) // 2 days into July nothing is due yet
        val week = ReadingGoals.progress(ReadingGoal(ReadingGoalKind.MINUTES_PER_WEEK, 140), emptyList(),
            mapOf("2026-06-29" to 30 * 60_000L, "2026-07-01" to 15 * 60_000L, "2026-06-28" to 999 * 60_000L), today, utc)
        assertEquals(45, week.done) // Monday 29 June onwards only
        assertFalse(week.onTrack) // 4 of 7 days in: 80 minutes expected
    }

    @Test fun reviewCoversOnlyItsMonth() {
        fun session(id: String, doc: String, date: String, minutes: Long, mode: ReadingSessionMode = ReadingSessionMode.READING) =
            ReadingSession(id, doc, "Title $doc", "r", mode, millis(date, 21), millis(date, 21), 0, 1,
                listOf(ReadingSessionSpan(millis(date, 21), minutes * 60_000, "UTC", 1)), "changed")
        val sessions = listOf(session("1", "a", "2026-12-01", 40), session("2", "b", "2026-12-02", 70, ReadingSessionMode.LISTENING),
            session("3", "a", "2026-11-30", 60)) // ends before midnight
        val review = ReadingReviews.build("2026-12", sessions, setOf("2026-11-30", "2026-12-01", "2026-12-02"),
            listOf(ReaderTrackerCompletion("a", "Title a", millis("2026-12-02")), ReaderTrackerCompletion("c", "Old", millis("2026-11-02"))), utc)
        assertEquals(40 * 60_000L, review.readingMillis)
        assertEquals(70 * 60_000L, review.listeningMillis)
        assertEquals(2, review.daysRead)
        assertEquals(listOf("Title a"), review.finishedTitles)
        assertEquals("Title b", review.topTitle)
        assertEquals(2, review.longestStreak)
        assertEquals(21, review.peakHour)
        assertEquals(1, ReadingReviews.build("2026", sessions, setOf("2026-11-30"), emptyList(), utc).daysRead)
    }

    @Test fun reviewCountsDaysKeptFromBeforeSessions() {
        val review = ReadingReviews.build("2026-12", emptyList(), setOf("2026-12-03"), emptyList(), utc,
            legacyMillisByDate = mapOf("2026-12-03" to 25 * 60_000L, "2026-11-29" to 60_000L))
        assertEquals(25 * 60_000L, review.readingMillis)
        assertEquals(25 * 60_000L, review.totalMillis)
    }
}
