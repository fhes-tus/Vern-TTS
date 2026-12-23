package com.veritas.reader

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

/** Where sessions were kept before 15 December 2026: one JSON text in the settings file, read at every start. */
internal const val READING_SESSIONS_KEY = "reading_sessions_v1"

fun DocumentRepository.loadReadingSessions(): List<ReadingSession> = ReadingSessionStore.all(this)

/**
 * Sessions live in the library database, one row each, so saving a checkpoint writes one row instead of rewriting
 * every session. The list is kept in memory after the first read and changed in place by each write.
 * Never take [DocumentRepository.LIBRARY_WRITE_LOCK] in here: writers already hold it when they call in.
 */
internal object ReadingSessionStore {
    private const val TABLE = "reading_sessions"
    private var owner: VeritasDatabaseHelper? = null
    private var cached: List<ReadingSession>? = null

    @Synchronized fun all(repository: DocumentRepository): List<ReadingSession> {
        cached?.takeIf { owner === repository.dbHelper }?.let { return it }
        val db = open(repository)
        val sessions = db.rawQuery("SELECT json FROM $TABLE", null).use { cursor ->
            buildList { while (cursor.moveToNext()) runCatching { ReadingSession.fromJson(JSONObject(cursor.getString(0))) }.getOrNull()?.let(::add) }
        }.distinctBy { it.id }.sortedByDescending { it.startedAt }
        cached = sessions
        return sessions
    }

    @Synchronized fun put(repository: DocumentRepository, session: ReadingSession) {
        val db = open(repository)
        db.insertWithOnConflict(TABLE, null, row(session), SQLiteDatabase.CONFLICT_REPLACE)
        cached = cached?.let { list -> (list.filterNot { it.id == session.id } + session).sortedByDescending { it.startedAt } }
    }

    @Synchronized fun delete(repository: DocumentRepository, ids: Set<String>) {
        val db = open(repository)
        ids.forEach { db.delete(TABLE, "id = ?", arrayOf(it)) }
        cached = cached?.filterNot { it.id in ids }
    }

    @Synchronized fun replaceAll(repository: DocumentRepository, sessions: List<ReadingSession>) {
        val db = open(repository)
        db.beginTransaction()
        try {
            db.delete(TABLE, null, null)
            sessions.forEach { db.insertWithOnConflict(TABLE, null, row(it), SQLiteDatabase.CONFLICT_REPLACE) }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
        // Read again next time: a restore can still roll this transaction back.
        cached = null
    }

    /** Forget the copy in memory, as after a restore that was rolled back. */
    @Synchronized fun invalidate() { cached = null }

    private fun row(session: ReadingSession) = ContentValues().apply {
        put("id", session.id); put("started_at", session.startedAt); put("json", session.toJson().toString())
    }

    private fun open(repository: DocumentRepository): SQLiteDatabase {
        if (owner !== repository.dbHelper) { owner = repository.dbHelper; cached = null }
        val db = repository.dbHelper.writableDatabase
        db.execSQL("CREATE TABLE IF NOT EXISTS $TABLE (id TEXT PRIMARY KEY, started_at INTEGER NOT NULL, json TEXT NOT NULL)")
        moveOutOfSettings(repository, db)
        return db
    }

    /**
     * Copies sessions still in the settings file into the table, keeping any row already there, then removes them
     * from the settings file. Runs whenever the old key is present, so a restore of an old backup is moved too.
     */
    private fun moveOutOfSettings(repository: DocumentRepository, db: SQLiteDatabase) {
        val stored = repository.prefs.getString(READING_SESSIONS_KEY, null) ?: return
        val array = runCatching { JSONArray(stored) }.getOrDefault(JSONArray())
        db.beginTransaction()
        try {
            for (i in 0 until array.length()) {
                val session = array.optJSONObject(i)?.let(ReadingSession::fromJson) ?: continue
                db.insertWithOnConflict(TABLE, null, row(session), SQLiteDatabase.CONFLICT_IGNORE)
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
        // Only once the rows are safely in the database; if this fails the copy is simply made again.
        repository.prefs.edit().remove(READING_SESSIONS_KEY).commit()
        cached = null
    }
}

internal fun DocumentRepository.saveReadingSessions(sessions: List<ReadingSession>) = synchronized(DocumentRepository.LIBRARY_WRITE_LOCK) {
    ReadingSessionStore.replaceAll(this, pruneEmptyReadingSessions(sessions.distinctBy { it.id }))
}

/** A closed session that never measured any time says nothing, and every one is parsed on each launch. */
internal fun pruneEmptyReadingSessions(sessions: List<ReadingSession>): List<ReadingSession> = sessions.filterNot {
    it.closedReason != null && !it.manual && it.correctedMillis == null && it.measuredMillis == 0L
}

internal fun DocumentRepository.putReadingSession(session: ReadingSession) = synchronized(DocumentRepository.LIBRARY_WRITE_LOCK) {
    val existing = loadReadingSessions().firstOrNull { it.id == session.id }
    // Never overwrite a deliberate correction while a measured session is still running.
    val kept = if (existing == null) session else session.copy(correctedMillis = existing.correctedMillis, excluded = existing.excluded)
    if (pruneEmptyReadingSessions(listOf(kept)).isEmpty()) ReadingSessionStore.delete(this, setOf(kept.id))
    else ReadingSessionStore.put(this, kept)
}

/** Removes a session the reader added by hand. Measured ones can only be left out of the totals. */
internal fun DocumentRepository.deleteManualReadingSession(id: String) = synchronized(DocumentRepository.LIBRARY_WRITE_LOCK) {
    check(loadReadingSessions().any { it.id == id && it.manual }) { "This reading session is no longer available" }
    ReadingSessionStore.delete(this, setOf(id))
}

/** The book the reader started a timer for, kept over restarts of the app. */
internal fun DocumentRepository.loadTimedDocument(): String? = prefs.getString("reading_timed_document", null)
internal fun DocumentRepository.saveTimedDocument(id: String?) = prefs.edit().putString("reading_timed_document", id).apply()

fun DocumentRepository.correctReadingSession(id: String, durationMillis: Long?, excluded: Boolean = false) = synchronized(DocumentRepository.LIBRARY_WRITE_LOCK) {
    val sessions = loadReadingSessions().toMutableList()
    val index = sessions.indexOfFirst { it.id == id }
    check(index >= 0) { "This reading session is no longer available" }
    val session = sessions[index]
    val correction = durationMillis?.coerceIn(0, 86_400_000) ?: session.correctedMillis.takeIf { excluded }
    sessions[index] = session.copy(correctedMillis = correction,
        excluded = excluded, modifiedAt = System.currentTimeMillis())
    ReadingSessionStore.put(this, sessions[index])
}

/** Corrects a whole sitting: [millis] is its new time, or null to go back to the measured one. */
internal fun DocumentRepository.correctSitting(sessions: List<ReadingSession>, millis: Long?, leftOut: Boolean) = synchronized(DocumentRepository.LIBRARY_WRITE_LOCK) {
    val shares = millis?.let { ReadingSittings.share(it, sessions) }
    sessions.forEachIndexed { i, session -> correctReadingSession(session.id, shares?.get(i), leftOut) }
}

fun DocumentRepository.addManualReadingSession(document: SavedDocument, mode: ReadingSessionMode, startedAt: Long, durationMillis: Long) {
    val duration = durationMillis.coerceIn(1, 86_400_000)
    putReadingSession(ReadingSession(UUID.randomUUID().toString(), document.id, document.title,
        "manual", mode, startedAt, startedAt + duration, document.currentIndex, document.currentIndex,
        listOf(ReadingSessionSpan(startedAt, duration, ZoneId.systemDefault().id, document.currentIndex)),
        closedReason = "manual", manual = true))
}

internal fun DocumentRepository.addManualReadingSession(
    id: String,
    documentId: String,
    mode: ReadingSessionMode,
    date: LocalDate,
    durationMillis: Long
) = synchronized(DocumentRepository.LIBRARY_WRITE_LOCK) {
    val zone = ZoneId.systemDefault()
    require(!date.isAfter(LocalDate.now(zone)))
    require(durationMillis in 1L..86_400_000L)
    val document = checkNotNull(findDocument(documentId)) { "This book is no longer available" }
    val startedAt = date.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
    val location = document.currentIndex
    putReadingSession(ReadingSession(id, document.id, document.title, "manual", mode, startedAt,
        startedAt + durationMillis, location, location, listOf(ReadingSessionSpan(startedAt, durationMillis, zone.id, location)),
        closedReason = "manual", manual = true, modifiedAt = System.currentTimeMillis(), manualDate = date))
}

internal data class ReadingTimerSettings(val idleSeconds: Int, val explicitOnly: Boolean)

private const val READING_IDLE_SECONDS = "reading_idle_seconds"
/** Two minutes, until 23 December 2026, stopped the clock on a long page or two pages side by side. */
internal const val DEFAULT_IDLE_SECONDS = 300
private const val READING_EXPLICIT_ONLY = "reading_explicit_only"

internal fun DocumentRepository.loadReadingTimerSettings() = synchronized(DocumentRepository.LIBRARY_WRITE_LOCK) {
    ReadingTimerSettings(prefs.getInt(READING_IDLE_SECONDS, DEFAULT_IDLE_SECONDS).coerceIn(30, 900),
        prefs.getBoolean(READING_EXPLICIT_ONLY, false))
}

internal fun DocumentRepository.saveReadingTimerSettings(idleSeconds: Int?, explicitOnly: Boolean?) =
    synchronized(DocumentRepository.LIBRARY_WRITE_LOCK) {
        val edit = prefs.edit()
        idleSeconds?.let { edit.putInt(READING_IDLE_SECONDS, it.coerceIn(30, 900)) }
        explicitOnly?.let { edit.putBoolean(READING_EXPLICIT_ONLY, it) }
        val previousIdle = prefs.getInt(READING_IDLE_SECONDS, DEFAULT_IDLE_SECONDS).takeIf { prefs.contains(READING_IDLE_SECONDS) }
        val previousExplicit = prefs.getBoolean(READING_EXPLICIT_ONLY, false).takeIf { prefs.contains(READING_EXPLICIT_ONLY) }
        if (!edit.commit()) {
            prefs.edit().apply {
                if (idleSeconds != null) {
                    if (previousIdle == null) remove(READING_IDLE_SECONDS) else putInt(READING_IDLE_SECONDS, previousIdle)
                }
                if (explicitOnly != null) {
                    if (previousExplicit == null) remove(READING_EXPLICIT_ONLY)
                    else putBoolean(READING_EXPLICIT_ONLY, previousExplicit)
                }
            }.commit()
            error("Could not save reading timer settings")
        }
        loadReadingTimerSettings()
    }

internal fun DocumentRepository.measuredReadingTimes(nowMillis: Long): Map<String, Long> {
    val month = trackerDateKey(nowMillis).take(7)
    return loadReadingSessions().groupBy { it.documentId }.mapValues { (_, sessions) ->
        sessions.sumOf { it.millisByDate().filterKeys { date -> date.startsWith(month) }.values.sum() }
    }
}
