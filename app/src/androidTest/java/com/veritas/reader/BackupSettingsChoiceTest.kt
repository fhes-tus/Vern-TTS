package com.veritas.reader

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(androidx.test.ext.junit.runners.AndroidJUnit4::class)
class BackupSettingsChoiceTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext

    /** "Use its voice and look settings" decides about settings only; the books come either way. */
    @Test fun aBackupBringsItsSettingsOnlyWhenAsked() {
        val repository = DocumentRepository(context)
        val original = repository.loadReaderSettings()
        val book = repository.createDocument("Settings choice", "One sentence. Another sentence.", "TXT")
        val file = File(context.cacheDir, "settings-choice.json")
        try {
            repository.saveReaderSettings(original.copy(fontSizeSp = 26))
            file.writeText(repository.buildBackupJson())
            for (apply in listOf(false, true)) {
                repository.deleteDocument(book.id)
                repository.saveReaderSettings(original.copy(fontSizeSp = 18))
                val review = repository.inspectBackup(file, "check", {}, allowSettings = true)
                assertTrue(review.includesSettings)
                review.applySettings = apply
                file.inputStream().use { repository.restoreBackupAuto(it, replaceExisting = false, expected = review) }
                assertTrue(repository.loadDocuments().any { it.title == "Settings choice" })
                assertEquals(if (apply) 26 else 18, repository.loadReaderSettings().fontSizeSp)
            }
        } finally {
            repository.loadDocuments().filter { it.title == "Settings choice" }.forEach { repository.deleteDocument(it.id) }
            repository.saveReaderSettings(original)
            file.delete()
        }
    }
}
