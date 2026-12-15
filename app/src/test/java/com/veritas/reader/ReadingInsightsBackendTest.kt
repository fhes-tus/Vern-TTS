package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Faults found in Reading insights on 15 December 2026, from the owner's own data. */
class ReadingInsightsBackendTest {
    private fun book(id: String, index: Int, count: Int, updatedAt: Long = 1_000L) =
        SavedDocument(id, "Book $id", "$id.txt", "TXT", 1, updatedAt, index, count, 100, "")

    @Test fun booksReadToTheEndAreFinishedEvenWithoutListeningToTheEnd() {
        // On the phone 12 books were read to the end but only 2 were counted as finished:
        // only Listen reaching the end, or marking a book by hand, recorded it.
        val finished = book("read", index = 9, count = 10, updatedAt = 5_000L)
        val listened = book("listened", index = 9, count = 10)
        val halfway = book("halfway", index = 4, count = 10)
        val known = listOf(ReaderTrackerCompletion("listened", "Book listened", 2_000L))

        val missing = ReaderTrackerMath.missingCompletions(listOf(finished, listened, halfway), known)

        // When it was finished is unknown, so it counts as finished but in no month or goal.
        assertEquals(listOf(ReaderTrackerCompletion("read", "Book read", ReaderTrackerMath.UNKNOWN_FINISH)), missing)
        // Finishes guessed from the last change this morning are made undated; real ones keep their date.
        val guessed = listOf(ReaderTrackerCompletion("read", "Book read", 5_000L), ReaderTrackerCompletion("listened", "Book listened", 2_000L))
        assertEquals(listOf(ReaderTrackerMath.UNKNOWN_FINISH, 2_000L),
            ReaderTrackerMath.undateGuessedFinishes(guessed, listOf(finished, listened)).map { it.completedAt })
    }

    @Test fun anEmptyBookIsNeverFinished() {
        assertTrue(ReaderTrackerMath.missingCompletions(listOf(book("empty", 0, 0)), emptyList()).isEmpty())
    }

    @Test fun reachingTheLastSentenceFinishesABook() {
        assertTrue(ReaderTrackerMath.reachesEnd(9, 10))
        assertTrue(!ReaderTrackerMath.reachesEnd(8, 10))
        assertTrue(!ReaderTrackerMath.reachesEnd(0, 0))
    }

    @Test fun longestStreakIsQuickForYearsOfDays() {
        // It walked back from every day, so years of reading days took seconds on each Insights load.
        val start = LocalDate.of(2020, 1, 1)
        val days = (0 until 2_000).map { start.plusDays(it.toLong()).toString() }.toSet()
        val began = System.nanoTime()
        assertEquals(2_000, ReaderTrackerMath.longestStreak(days))
        assertTrue("took ${(System.nanoTime() - began) / 1_000_000} ms", System.nanoTime() - began < 500_000_000L)
        assertEquals(3, ReaderTrackerMath.longestStreak(setOf("2026-05-14", "2026-05-15", "2026-05-18", "2026-05-19", "2026-05-20")))
        assertEquals(1, ReaderTrackerMath.longestStreak(setOf("not a date", "2026-05-16")))
    }

    @Test fun theWeeklyReadingChartCountsReadingAndListeningNotTimeInTheApp() {
        // The side menu called the app-open time "Reading rhythm": 102 minutes in the app with half a minute of reading.
        val week = listOf("2026-12-01", "2026-12-02", "2026-12-03", "2026-12-04", "2026-12-05", "2026-12-06", "2026-12-07")
        val reading = mapOf("2026-12-04" to 30_000L, "2026-12-06" to 540_000L)
        val listening = mapOf("2026-12-06" to 3_792_000L)
        assertEquals(listOf(0L, 0L, 0L, 30_000L, 0L, 4_332_000L, 0L), ReaderTrackerMath.dayTotals(week, reading, listening))
    }

    @Test fun closedSessionsWithNoTimeAreDropped() {
        // 24 of the phone's 1,870 stored sessions held no time at all.
        fun session(id: String, millis: Long, closed: String? = "changed", manual: Boolean = false, corrected: Long? = null) =
            ReadingSession(id, "doc", "Book", "r", ReadingSessionMode.READING, 0, 0, 0, 0,
                if (millis > 0) listOf(ReadingSessionSpan(0, millis, "UTC", 0)) else emptyList(), closed, manual, corrected)
        val kept = pruneEmptyReadingSessions(listOf(
            session("timed", 5_000), session("empty", 0), session("open", 0, closed = null),
            session("manual", 0, manual = true), session("corrected", 0, corrected = 60_000)
        )).map { it.id }
        assertEquals(listOf("timed", "open", "manual", "corrected"), kept)
    }
}
