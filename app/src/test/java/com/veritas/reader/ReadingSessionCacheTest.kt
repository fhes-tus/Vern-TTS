package com.veritas.reader

import org.junit.Assert.*
import org.junit.Test

class ReadingSessionCacheTest {
    private fun session(id: String, startedAt: Long) = ReadingSession(id, "doc", "Book", "r", ReadingSessionMode.READING,
        startedAt, startedAt + 60_000, 0, 1, listOf(ReadingSessionSpan(startedAt, 60_000, "UTC", 0)), closedReason = "changed")

    // Sessions moved into the database on 15 December 2026; ReadingSessionStoreInstrumentedTest covers storage on a device.

    @Test fun dayTotalsAreWorkedOutOnceAndFollowACorrection() {
        val original = session("a", 1_000)
        assertSame(original.millisByDate(), original.millisByDate())
        assertEquals(mapOf("1970-01-01" to 60_000L), original.millisByDate())
        assertEquals(mapOf("1970-01-01" to 5_000L), original.copy(correctedMillis = 5_000).millisByDate())
        assertTrue(original.copy(excluded = true).millisByDate().isEmpty())
    }
}
