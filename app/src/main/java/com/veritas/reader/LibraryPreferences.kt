package com.veritas.reader

import android.content.ContentValues
import android.content.SharedPreferences
import android.database.sqlite.SQLiteDatabase
import java.util.WeakHashMap
import java.util.concurrent.Executors

/**
 * The library's settings file, with its large lists kept in the database (16 December 2026).
 *
 * Android reads a settings file whole at first use and rewrites it whole on every change. Notes,
 * reading lists, the queue, history, AI history, study cards and the reading tracker all lived in
 * it, so every small change rewrote all of them. Those keys ([isMoved]) now live in the
 * `library_store` table of Vern's database, in the same JSON as before; everything else stays in
 * the settings file. Callers see one [SharedPreferences], so no reading or saving code changed.
 *
 * - The first use copies any of those keys still in the settings file into the table, then removes
 *   them from the file. A settings file restored from an older cloud backup is moved the same way.
 * - Writes made inside a database transaction (backup restore) commit or roll back with it.
 * - No lock is held while the database is written, so a writer can never wait on a restore that is
 *   waiting on it. After each write the value in memory is checked again and written once more if
 *   another thread changed it meanwhile, so the table always ends with the latest value.
 * - Values are stored in parts, because Android cannot read a database row larger than 2 MB.
 */
internal class LibraryPreferences private constructor(
    private val base: SharedPreferences,
    private val database: VeritasDatabaseHelper,
) : SharedPreferences {

    companion object {
        private const val TABLE = "library_store"
        private const val PART = 256 * 1024

        private val MOVED = setOf(
            "general_notes", "general_note_notebooks", "document_titles", DocumentRepository.KEY_DOCUMENT_NOTES,
            DocumentRepository.KEY_READING_LISTS, DocumentRepository.KEY_READING_HISTORY, DocumentRepository.KEY_QUEUE,
            DocumentRepository.KEY_AI_HISTORY, DocumentRepository.KEY_AI_TEMPLATES, DocumentRepository.KEY_PRONUNCIATION_RULES,
            DocumentRepository.KEY_TRACKER_DAYS, DocumentRepository.KEY_TRACKER_COMPLETIONS,
            "study_quizzes", "study_flashcards", "doc_voice_memory",
        )

        /** Copies of the library and annotations kept in the settings file before the database held them. */
        private val RETIRED = setOf(
            DocumentRepository.KEY_DOCUMENTS, "${DocumentRepository.KEY_DOCUMENTS}__bak", DocumentRepository.KEY_ANNOTATIONS,
        )

        fun isMoved(key: String): Boolean {
            val name = key.removeSuffix("__bak")
            return name in MOVED || name.startsWith("doc_note_audio_")
        }

        private val instances = WeakHashMap<VeritasDatabaseHelper, LibraryPreferences>()
        private val writer = Executors.newSingleThreadExecutor { Thread(it, "VernLibraryStore").apply { isDaemon = true } }

        fun get(base: SharedPreferences, database: VeritasDatabaseHelper): LibraryPreferences =
            synchronized(instances) { instances.getOrPut(database) { LibraryPreferences(base, database) } }
    }

    private val lock = Any()
    @Volatile private var memory: HashMap<String, String>? = null
    private val listeners = mutableSetOf<SharedPreferences.OnSharedPreferenceChangeListener>()

    private fun values(): HashMap<String, String> = memory ?: synchronized(lock) { memory ?: load().also { memory = it } }

    private fun ensureTable(db: SQLiteDatabase) =
        db.execSQL("CREATE TABLE IF NOT EXISTS $TABLE (key TEXT NOT NULL, part INTEGER NOT NULL, value TEXT NOT NULL, PRIMARY KEY(key, part))")

    private fun load(): HashMap<String, String> {
        val db = database.writableDatabase
        ensureTable(db)
        val parts = HashMap<String, StringBuilder>()
        db.rawQuery("SELECT key, value FROM $TABLE ORDER BY key, part", null).use { cursor ->
            while (cursor.moveToNext()) parts.getOrPut(cursor.getString(0)) { StringBuilder() }.append(cursor.getString(1))
        }
        val map = HashMap<String, String>(parts.size * 2)
        parts.forEach { (key, value) -> map[key] = value.toString() }
        // Values still in the settings file are newer than the table: this code never writes them there.
        val legacy = base.all.filter { (key, value) -> isMoved(key) && value is String }.mapValues { it.value as String }
        // Inside someone else's transaction a rollback could undo the copy after the file lost the keys:
        // use the old values then, and move them at the next start.
        if (legacy.isNotEmpty() && db.inTransaction()) {
            map.putAll(legacy)
        } else if (legacy.isNotEmpty()) {
            db.beginTransaction()
            try {
                legacy.forEach { (key, value) -> writeRow(db, key, value) }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
            map.putAll(legacy)
            base.edit().apply { legacy.keys.forEach(::remove) }.commit()
        }
        // Once the database holds the library, the old copies in the settings file are never read.
        if (!db.inTransaction() && base.getBoolean("db_migrated_v1", false) && RETIRED.any(base::contains)) {
            base.edit().apply { RETIRED.forEach(::remove) }.commit()
        }
        return map
    }

    private fun writeRow(db: SQLiteDatabase, key: String, value: String?) {
        db.delete(TABLE, "key = ?", arrayOf(key))
        if (value == null) return
        var part = 0
        var start = 0
        do {
            val end = minOf(value.length, start + PART)
            db.insertOrThrow(TABLE, null, ContentValues().apply {
                put("key", key); put("part", part); put("value", value.substring(start, end))
            })
            part++
            start = end
        } while (start < value.length)
    }

    /** Writes the value now in memory for each of [keys], again if another thread changed it meanwhile. */
    private fun persist(keys: Collection<String>) {
        if (keys.isEmpty()) return
        val db = database.writableDatabase
        for (key in keys) {
            var written: String?
            do {
                written = synchronized(lock) { values()[key] }
                db.beginTransaction()
                try {
                    writeRow(db, key, written)
                    db.setTransactionSuccessful()
                } finally {
                    db.endTransaction()
                }
            } while (synchronized(lock) { values()[key] } != written)
            // A copy left in the settings file (first read inside a transaction) must never outrank this write later.
            if (base.contains(key)) base.edit().remove(key).apply()
        }
    }

    override fun getAll(): MutableMap<String, *> = HashMap<String, Any?>(base.all).apply {
        keys.removeAll { isMoved(it) }
        putAll(synchronized(lock) { HashMap(values()) })
    }

    override fun getString(key: String, defValue: String?): String? =
        if (isMoved(key)) synchronized(lock) { values()[key] } ?: defValue else base.getString(key, defValue)

    override fun getStringSet(key: String, defValues: MutableSet<String>?): MutableSet<String>? = base.getStringSet(key, defValues)
    override fun getInt(key: String, defValue: Int): Int = base.getInt(key, defValue)
    override fun getLong(key: String, defValue: Long): Long = base.getLong(key, defValue)
    override fun getFloat(key: String, defValue: Float): Float = base.getFloat(key, defValue)
    override fun getBoolean(key: String, defValue: Boolean): Boolean = base.getBoolean(key, defValue)
    override fun contains(key: String): Boolean =
        if (isMoved(key)) synchronized(lock) { values().containsKey(key) } else base.contains(key)

    override fun edit(): SharedPreferences.Editor = Editor()

    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        synchronized(listeners) { listeners.add(listener) }
        base.registerOnSharedPreferenceChangeListener(listener)
    }

    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        synchronized(listeners) { listeners.remove(listener) }
        base.unregisterOnSharedPreferenceChangeListener(listener)
    }

    private inner class Editor : SharedPreferences.Editor {
        private val baseEditor = base.edit()
        private val changes = LinkedHashMap<String, String?>()
        private var clearMoved = false

        override fun putString(key: String, value: String?) = apply {
            if (isMoved(key)) changes[key] = value else baseEditor.putString(key, value)
        }
        override fun putStringSet(key: String, values: MutableSet<String>?) = apply { baseEditor.putStringSet(key, values) }
        override fun putInt(key: String, value: Int) = apply { baseEditor.putInt(key, value) }
        override fun putLong(key: String, value: Long) = apply { baseEditor.putLong(key, value) }
        override fun putFloat(key: String, value: Float) = apply { baseEditor.putFloat(key, value) }
        override fun putBoolean(key: String, value: Boolean) = apply { baseEditor.putBoolean(key, value) }
        override fun remove(key: String) = apply { if (isMoved(key)) changes[key] = null else baseEditor.remove(key) }
        override fun clear() = apply { clearMoved = true; baseEditor.clear() }

        /** Applies the changes in memory; returns the keys to write to the table. */
        private fun publish(): Set<String> {
            val touched = LinkedHashSet<String>()
            synchronized(lock) {
                val map = values()
                if (clearMoved) { touched += map.keys; map.clear() }
                changes.forEach { (key, value) -> touched += key; if (value == null) map.remove(key) else map[key] = value }
            }
            if (touched.isNotEmpty()) {
                val notify = synchronized(listeners) { listeners.toList() }
                if (notify.isNotEmpty()) touched.forEach { key -> notify.forEach { it.onSharedPreferenceChanged(this@LibraryPreferences, key) } }
            }
            return touched
        }

        override fun commit(): Boolean {
            val touched = publish()
            val stored = runCatching { persist(touched) }
                .onFailure { android.util.Log.e("LibraryPreferences", "Could not save the library store", it) }
                .isSuccess
            return baseEditor.commit() && stored
        }

        override fun apply() {
            val touched = publish()
            baseEditor.apply()
            if (touched.isNotEmpty()) writer.execute {
                runCatching { persist(touched) }
                    .onFailure { android.util.Log.e("LibraryPreferences", "Could not save the library store", it) }
            }
        }
    }
}
