package com.veritas.reader

import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.Callable
import java.util.concurrent.Executors

class ReadingSessionCacheTest {
    private fun session(id: String, startedAt: Long) = ReadingSession(id, "doc", "Book", "r", ReadingSessionMode.READING,
        startedAt, startedAt + 60_000, 0, 1, listOf(ReadingSessionSpan(startedAt, 60_000, "UTC", 0)), closedReason = "changed")
    private fun raw(vararg sessions: ReadingSession) = JSONArray().apply { sessions.forEach { put(it.toJson()) } }.toString()

    @Test fun savedHistoryIsReadOnceHoweverManyScreensAskForIt() {
        val stored = raw(session("a", 1_000), session("b", 2_000))
        val pool = Executors.newFixedThreadPool(6)
        try {
            val results = pool.invokeAll(List(24) { Callable { ReadingSessionCache.sessions(String(stored.toCharArray())) } }).map { it.get() }
            assertEquals(listOf("b", "a"), results.first().map { it.id })
            results.forEach { assertSame(results.first(), it) }
        } finally { pool.shutdownNow() }
    }

    @Test fun aChangedHistoryIsReadAgain() {
        assertEquals(1, ReadingSessionCache.sessions(raw(session("a", 1_000))).size)
        assertEquals(2, ReadingSessionCache.sessions(raw(session("a", 1_000), session("b", 2_000))).size)
        assertTrue(ReadingSessionCache.sessions(null).isEmpty())
        assertTrue(ReadingSessionCache.sessions("not json").isEmpty())
    }

    @Test fun dayTotalsAreWorkedOutOnceAndFollowACorrection() {
        val original = session("a", 1_000)
        assertSame(original.millisByDate(), original.millisByDate())
        assertEquals(mapOf("1970-01-01" to 60_000L), original.millisByDate())
        assertEquals(mapOf("1970-01-01" to 5_000L), original.copy(correctedMillis = 5_000).millisByDate())
        assertTrue(original.copy(excluded = true).millisByDate().isEmpty())
    }
}
