package com.veritas.reader

import android.content.Context
import android.content.ContextWrapper
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/** The library's large lists in the database (16 December 2026). Separate files; never touches the user's library. */
@RunWith(AndroidJUnit4::class)
class LibraryPreferencesInstrumentedTest {
    private class IsolatedContext(base: Context) : ContextWrapper(base) {
        val prefix = "store_${UUID.randomUUID()}_"
        val directory = File(base.cacheDir, prefix).apply { mkdirs() }
        override fun getApplicationContext(): Context = this
        override fun getFilesDir(): File = directory
        override fun getSharedPreferences(name: String, mode: Int) = baseContext.getSharedPreferences(prefix + name, mode)
        override fun getDatabasePath(name: String) = baseContext.getDatabasePath(prefix + name)
        override fun openOrCreateDatabase(name: String, mode: Int, factory: SQLiteDatabase.CursorFactory?) =
            baseContext.openOrCreateDatabase(prefix + name, mode, factory)
        override fun openOrCreateDatabase(name: String, mode: Int, factory: SQLiteDatabase.CursorFactory?, handler: DatabaseErrorHandler?) =
            baseContext.openOrCreateDatabase(prefix + name, mode, factory, handler)
    }

    private lateinit var context: IsolatedContext
    private lateinit var database: VeritasDatabaseHelper
    private val file get() = context.getSharedPreferences("veritas_reader_library", Context.MODE_PRIVATE)

    @Before fun setUp() {
        context = IsolatedContext(InstrumentationRegistry.getInstrumentation().targetContext)
        database = VeritasDatabaseHelper(context)
    }

    @After fun tearDown() {
        database.close()
        context.baseContext.deleteDatabase(context.prefix + VeritasDatabaseHelper.DATABASE_NAME)
        context.baseContext.deleteSharedPreferences(context.prefix + "veritas_reader_library")
        context.directory.deleteRecursively()
    }

    @Test fun oldValuesMoveIntoTheDatabaseOnce() {
        file.edit().putString("general_notes", "[1]").putString("general_notes__bak", "[0]")
            .putString("user_name", "Ama").putBoolean("db_migrated_v1", true)
            .putString(DocumentRepository.KEY_DOCUMENTS, "[]").commit()
        val prefs = DocumentRepository(context, database).prefs

        assertEquals("[1]", prefs.getString("general_notes", null))
        assertEquals("[0]", prefs.getString("general_notes__bak", null))
        assertEquals("Ama", prefs.getString("user_name", null))
        assertFalse(file.contains("general_notes"))
        assertFalse(file.contains(DocumentRepository.KEY_DOCUMENTS))
        assertTrue(file.contains("user_name"))
    }

    @Test fun largeValuesSurviveAReopen() {
        val big = "x".repeat(3 * 1024 * 1024 + 17)
        DocumentRepository(context, database).prefs.edit().putString("reading_history", big).commit()
        database.close()
        val reopened = VeritasDatabaseHelper(context)
        try {
            assertEquals(big, DocumentRepository(context, reopened).prefs.getString("reading_history", null))
        } finally {
            reopened.close()
        }
    }

    @Test fun aRolledBackTransactionLeavesThePreviousValue() {
        val prefs = DocumentRepository(context, database).prefs
        prefs.edit().putString("reading_lists", "before").commit()
        val db = database.writableDatabase
        db.beginTransaction()
        try {
            prefs.edit().putString("reading_lists", "during").commit()
        } finally {
            db.endTransaction()
        }
        prefs.edit().putString("reading_lists", "before").commit()
        database.close()
        val reopened = VeritasDatabaseHelper(context)
        try {
            assertEquals("before", DocumentRepository(context, reopened).prefs.getString("reading_lists", null))
        } finally {
            reopened.close()
        }
    }

    @Test fun clearAndAllCoverBothPlaces() {
        val prefs = DocumentRepository(context, database).prefs
        prefs.edit().putString("study_quizzes", "[]").putInt("reading_idle_seconds", 5).commit()
        assertEquals("[]", prefs.all["study_quizzes"])
        assertEquals(5, prefs.all["reading_idle_seconds"])
        prefs.edit().clear().commit()
        assertNull(prefs.getString("study_quizzes", null))
        assertFalse(prefs.contains("reading_idle_seconds"))
    }
}
