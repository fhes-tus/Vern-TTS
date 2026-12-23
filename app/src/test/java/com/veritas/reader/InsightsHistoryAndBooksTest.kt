package com.veritas.reader

import com.veritas.reader.ui.screens.InsightsBookSort
import com.veritas.reader.ui.screens.sortInsightsBooks
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The rebuilt Insights pages, 23 December 2026. */
class InsightsHistoryAndBooksTest {
    private val day = LocalDate.of(2026, 12, 22)
    private fun at(hour: Int, minute: Int) = day.atTime(hour, minute).toInstant(ZoneOffset.UTC).toEpochMilli()

    private fun session(id: String, hour: Int, minute: Int, minutes: Int, book: String = "a", manual: Boolean = false, corrected: Int? = null, excluded: Boolean = false) =
        ReadingSession(id, book, book, "r", ReadingSessionMode.READING, at(hour, minute), at(hour, minute), 0, 0,
            listOf(ReadingSessionSpan(at(hour, minute), minutes * 60_000L, "UTC", 0)), "changed", manual, corrected?.let { it * 60_000L }, excluded)

    @Test fun shortStopsStayOneSittingAndOtherBooksSplitIt() {
        val days = ReadingSittings.byDay(listOf(session("1", 8, 0, 10), session("2", 8, 15, 10), session("3", 9, 0, 5),
            session("4", 9, 6, 5, book = "b"), session("5", 23, 0, 0)))
        assertEquals(listOf(listOf("4"), listOf("3"), listOf("2", "1")), days.getValue(day).map { it.sessions.map(ReadingSession::id) })
        val sitting = days.getValue(day).last()
        assertEquals(20 * 60_000L, sitting.millis)
        assertEquals(at(8, 0) to at(8, 25), sitting.startedAt to sitting.endedAt)
    }

    @Test fun aSittingLeftOutOfTheTotalsCanStillBeOpened() {
        val sitting = ReadingSittings.byDay(listOf(session("1", 8, 0, 10, excluded = true))).getValue(day).single()
        assertEquals(0L to 10 * 60_000L, sitting.millis to sitting.shownMillis)
    }

    @Test fun aCorrectedTimeIsSharedWithoutLosingAMillisecond() {
        val parts = ReadingSittings.share(1_000_001L, listOf(session("1", 8, 0, 1), session("2", 8, 2, 1), session("3", 8, 4, 1)))
        assertEquals(1_000_001L, parts.sum())
        assertTrue(parts.max() - parts.min() < 5)
    }

    @Test fun aTuesdayIsComparedWithLastTuesdayAndAPastWeekWithAWholeOne() {
        assertEquals(listOf("2026-12-14", "2026-12-15"), InsightsPeriods.previousDays(InsightsRange.WEEK, day))
        assertEquals(7, InsightsPeriods.previousDays(InsightsRange.WEEK, day.minusWeeks(1), day).size)
    }

    @Test fun hoursLeaveOutSessionsAddedByHandAndUseTheCorrectedTime() {
        val hours = InsightsPeriods.hours(listOf(session("hand", 12, 0, 30, manual = true), session("fixed", 7, 0, 40, corrected = 10)), setOf(day.toString()))
        assertEquals(0L, hours[12])
        assertEquals(10 * 60_000L, hours[7])
    }

    @Test fun aSittingOverMidnightIsDrawnInBothDaysAndOneAddedByHandInNone() {
        val sittings = listOf(ReadingSitting(listOf(session("late", 23, 0, 120))), ReadingSitting(listOf(session("hand", 12, 0, 30, manual = true))))
        val zone = java.time.ZoneId.systemDefault()
        val first = com.veritas.reader.ui.screens.dayBlocks(sittings, day, zone).single()
        assertEquals(23 / 24f to 1f, first.from to first.to)
        val second = com.veritas.reader.ui.screens.dayBlocks(sittings, day.plusDays(1), zone).single()
        assertEquals(0f, second.from, 0f); assertEquals(1 / 24f, second.to, .001f)
        assertTrue(com.veritas.reader.ui.screens.dayBlocks(sittings, day.plusDays(2), zone).isEmpty())
    }

    @Test fun skippingToTheEndDoesNotFinishABook() {
        assertFalse(ReaderTrackerMath.readRatherThanSkipped(60_000L, 500_000))
        assertTrue(ReaderTrackerMath.readRatherThanSkipped(2 * 60 * 60_000L, 500_000))
    }

    @Test fun booksSortByLastReadTimeAndFinish() {
        fun book(id: String) = SavedDocument(id, "Book $id", "$id.txt", "TXT", 1, 1, 0, 10, 100, "")
        val books = listOf(book("a"), book("b"), book("c"))
        val sessions = listOf(session("1", 8, 0, 50), session("2", 9, 0, 5, book = "b")).groupBy { it.documentId }
        fun order(sort: InsightsBookSort, query: String = "") = sortInsightsBooks(books, sort, query, sessions, mapOf("c" to 1L, "a" to 2L)).map { it.id }
        assertEquals(listOf("b", "a", "c"), order(InsightsBookSort.RECENT))
        assertEquals(listOf("a", "b", "c"), order(InsightsBookSort.TIME))
        assertEquals(listOf("a", "c"), order(InsightsBookSort.FINISHED))
        assertEquals(listOf("b"), order(InsightsBookSort.RECENT, " BOOK B"))
    }
}
