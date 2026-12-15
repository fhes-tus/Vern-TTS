package com.veritas.reader

import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Reading sessions moved from the settings file into the library database on 15 December 2026. */
class ReadingSessionStoreInstrumentedTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext.also { check(it.packageName.endsWith(".checks")) }

    private fun session(id: String, startedAt: Long, millis: Long = 60_000) = ReadingSession(id, "doc", "Book", "r",
        ReadingSessionMode.READING, startedAt, startedAt + millis, 0, 1, listOf(ReadingSessionSpan(startedAt, millis, "UTC", 0)), "changed")

    @Test fun sessionsInTheSettingsFileMoveIntoTheDatabaseOnceAndKeepNewerRows() {
        val repository = DocumentRepository(context)
        val before = repository.loadReadingSessions()
        try {
            repository.saveReadingSessions(listOf(session("kept", 3_000, 90_000)))
            // An old install, or a restore of an old backup, puts sessions back in the settings file.
            val old = JSONArray().apply { listOf(session("old", 1_000), session("kept", 3_000, 5_000)).forEach { put(it.toJson()) } }
            check(repository.prefs.edit().putString(READING_SESSIONS_KEY, old.toString()).commit())
            ReadingSessionStore.invalidate()

            val loaded = repository.loadReadingSessions()
            assertEquals(listOf("kept", "old"), loaded.map { it.id })
            assertEquals(90_000L, loaded.first().measuredMillis) // the row already in the database wins
            assertFalse(repository.prefs.contains(READING_SESSIONS_KEY))

            // One row per write, seen at once and after the copy in memory is dropped.
            repository.putReadingSession(session("new", 5_000))
            assertEquals(listOf("new", "kept", "old"), repository.loadReadingSessions().map { it.id })
            ReadingSessionStore.invalidate()
            assertEquals(listOf("new", "kept", "old"), repository.loadReadingSessions().map { it.id })

            // Empty closed sessions are not kept by a full save.
            repository.saveReadingSessions(repository.loadReadingSessions() + session("empty", 6_000).copy(spans = emptyList()))
            assertTrue(repository.loadReadingSessions().none { it.id == "empty" })
        } finally {
            repository.saveReadingSessions(before)
        }
    }
}
