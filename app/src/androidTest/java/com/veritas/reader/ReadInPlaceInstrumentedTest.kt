package com.veritas.reader

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.os.Environment
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/**
 * Books read where they are, on a real phone (owner, 21 December 2026). Separate files, preferences and database;
 * the test files live in Download/vern-read-in-place-test and are removed afterwards.
 */
@RunWith(AndroidJUnit4::class)
class ReadInPlaceInstrumentedTest {
    private class IsolatedContext(base: Context) : ContextWrapper(base) {
        val prefix = "inplace_${UUID.randomUUID()}_"
        val directory = File(base.cacheDir, prefix).apply { mkdirs() }
        override fun getApplicationContext(): Context = this
        override fun getFilesDir(): File = directory
        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences = baseContext.getSharedPreferences(prefix + name, mode)
        override fun getDatabasePath(name: String) = baseContext.getDatabasePath(prefix + name)
        override fun openOrCreateDatabase(name: String, mode: Int, factory: SQLiteDatabase.CursorFactory?) =
            baseContext.openOrCreateDatabase(prefix + name, mode, factory)
        override fun openOrCreateDatabase(name: String, mode: Int, factory: SQLiteDatabase.CursorFactory?, handler: DatabaseErrorHandler?) =
            baseContext.openOrCreateDatabase(prefix + name, mode, factory, handler)
    }

    private lateinit var context: IsolatedContext
    private lateinit var database: VeritasDatabaseHelper
    private lateinit var repository: DocumentRepository
    private val folder = File(Environment.getExternalStorageDirectory(), "Download/vern-read-in-place-test")

    @Before fun setUp() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val pkg = instrumentation.targetContext.packageName
        // The app asks for all-files access at first run; the test grants it the same way the settings switch does.
        instrumentation.uiAutomation.executeShellCommand("appops set $pkg MANAGE_EXTERNAL_STORAGE allow").close()
        Thread.sleep(500)
        context = IsolatedContext(instrumentation.targetContext)
        database = VeritasDatabaseHelper(context)
        repository = DocumentRepository(context, database)
        folder.mkdirs()
    }

    @After fun tearDown() {
        database.close()
        context.baseContext.deleteDatabase(context.prefix + VeritasDatabaseHelper.DATABASE_NAME)
        context.directory.deleteRecursively()
        folder.deleteRecursively()
    }

    private fun book(file: File) = repository.createDocumentWithResult(
        title = "In place", text = "One sentence. Another sentence.", sourceLabel = "File",
        originalUri = Uri.fromFile(file), originalDisplayName = file.name, originalMimeType = "text/plain"
    ).document

    @Test
    fun aBookFromThePhonesStorageIsReadWhereItIsAndNeverDeletedWithTheBook() {
        val own = File(folder, "Clear Thinking.txt").apply { writeText("One sentence. Another sentence.") }
        val doc = book(own)

        assertEquals(own.absolutePath, doc.originalFileName)
        assertEquals(own.absolutePath, repository.originalFile(doc)?.absolutePath)
        assertFalse(repository.originalIsMissing(doc))
        assertTrue("no copy in Vern", File(context.filesDir, "original_documents").listFiles().orEmpty().none { it.isFile })

        repository.deleteDocument(doc.id)
        assertTrue("the reader's own file stays", own.isFile)
    }

    @Test
    fun aFileInAMessagingAppFolderIsCopied() {
        val whatsapp = File(folder, "WhatsApp/Media/WhatsApp Documents").apply { mkdirs() }
        val own = File(whatsapp, "Shared book.txt").apply { writeText("One sentence. Another sentence.") }
        val doc = book(own)

        assertNotEquals(own.absolutePath, doc.originalFileName)
        assertTrue(repository.originalFile(doc)?.absolutePath.orEmpty().contains("original_documents"))
    }

    @Test
    fun findTheFileRelinksAMovedBook() {
        val own = File(folder, "Before.txt").apply { writeText("One sentence. Another sentence.") }
        val doc = book(own)
        val moved = File(folder, "Moved/After.txt").apply { parentFile?.mkdirs() }
        assertTrue(own.renameTo(moved))

        assertTrue(repository.originalIsMissing(doc))
        val relinked = repository.relinkOriginal(doc, Uri.fromFile(moved), moved.name).getOrThrow()

        assertEquals(moved.absolutePath, relinked.originalFileName)
        assertFalse(repository.originalIsMissing(relinked))
        assertEquals(moved.absolutePath, repository.findDocument(doc.id)?.originalFileName)
    }
}
