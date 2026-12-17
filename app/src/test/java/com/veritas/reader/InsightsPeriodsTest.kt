package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class InsightsPeriodsTest {
    private val today = LocalDate.parse("2026-12-15") // a Tuesday

    @Test fun periodsCoverTheirDays() {
        assertEquals("2026-12-14", InsightsPeriods.days(InsightsRange.WEEK, today).first())
        assertEquals(31, InsightsPeriods.days(InsightsRange.MONTH, today).size)
        assertEquals(365, InsightsPeriods.days(InsightsRange.YEAR, today).size)
        assertEquals("2026-11-01", InsightsPeriods.previousDays(InsightsRange.MONTH, today).first())
    }

    @Test fun barsGroupByDayWeekAndMonth() {
        val millis = mapOf("2026-12-15" to 60_000L, "2026-12-02" to 30_000L, "2026-03-10" to 10_000L)
        assertEquals(60_000L, InsightsPeriods.bars(InsightsRange.WEEK, today, millis)[1].second)
        val month = InsightsPeriods.bars(InsightsRange.MONTH, today, millis)
        assertEquals(listOf(1, 8, 15, 22, 29), month.map { it.first })
        assertEquals(listOf(30_000L, 0L, 60_000L, 0L, 0L), month.map { it.second })
        assertEquals(10_000L, InsightsPeriods.bars(InsightsRange.YEAR, today, millis)[2].second)
    }

    @Test fun recordsFindTheBestDayAndWeek() {
        val millis = mapOf("2026-12-01" to 50L, "2026-12-02" to 50L, "2026-12-09" to 80L)
        assertEquals("2026-12-09" to 80L, InsightsPeriods.bestDay(millis))
        assertEquals("2026-11-30" to 100L, InsightsPeriods.bestWeek(millis))
    }

    @Test fun hoursAndBooksStayInsideThePeriod() {
        fun session(id: String, doc: String, date: String, hour: Int, minutes: Long): ReadingSession {
            val start = LocalDate.parse(date).atTime(hour, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
            return ReadingSession(id, doc, "T$doc", "r", ReadingSessionMode.READING, start, start, 0, 1,
                listOf(ReadingSessionSpan(start, minutes * 60_000, "UTC", 1)), "changed")
        }
        val sessions = listOf(session("1", "a", "2026-12-15", 21, 30), session("2", "b", "2026-12-15", 8, 10), session("3", "a", "2026-11-01", 21, 99))
        val days = InsightsPeriods.days(InsightsRange.WEEK, today).toSet()
        val hours = InsightsPeriods.hours(sessions, days)
        assertEquals(30 * 60_000L, hours[21])
        assertEquals(10 * 60_000L, hours[8])
        assertEquals(listOf("a", "b"), InsightsPeriods.books(sessions, days).map { it.first })
    }
}
