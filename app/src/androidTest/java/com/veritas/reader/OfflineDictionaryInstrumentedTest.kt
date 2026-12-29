package com.veritas.reader

import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runners.MethodSorters
import java.io.File
import java.util.UUID
import java.util.concurrent.CancellationException

@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class OfflineDictionaryInstrumentedTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext.also {
        org.junit.Assume.assumeTrue("Dictionary checks require their own disposable package.", it.packageName.endsWith(".dictionarychecks"))
    }
    private fun archive(): File = File(context.cacheDir, "dictionary-fixture.zip").also { file ->
        InstrumentationRegistry.getInstrumentation().context.assets.open("english-wordnet-2026-json.zip").use { input ->
            file.outputStream().use { output -> input.copyTo(output) }
        }
    }

    @Test fun a_realPackInstallsAndLookupsRetainMeaningExamplesAndBookContext() = runBlocking {
        val ctx = context
        val fixture = archive()
        OfflineDictionaryStore.remove(ctx)
        val installed = OfflineDictionaryStore.install(ctx, fixture)
        android.util.Log.i("DictionaryChecks", "Installed ${installed.words} headwords, ${installed.bytes} bytes")
        assertEquals(WORDS_2026, installed.words)
        assertTrue(installed.bytes > 0)
        assertEquals("entity", OfflineDictionaryStore.lookup(ctx, "entity")!!.headword)
        assertTrue(OfflineDictionaryStore.lookup(ctx, "entity")!!.senses.any { it.definition.contains("existence") })
        assertEquals("aardwolf", OfflineDictionaryStore.lookup(ctx, "aardwolves")!!.headword)
        assertEquals("child", OfflineDictionaryStore.lookup(ctx, "“children,”")!!.headword)
        assertTrue("entity" in OfflineDictionaryStore.suggestions(ctx, "entit"))
        val repository = DocumentRepository(ctx)
        val document = repository.createDocument("Dictionary fixture", "The children read a book.", "TXT")
        val token = UUID.randomUUID().toString()
        val anchor = DictionaryLookupAnchor(document.id, 0, "The children read a book.")
        val result = lookupAndSaveDictionaryWord(ctx, "children", anchor, token)
        assertNotNull(result.entry)
        assertTrue(result.saved)
        lookupAndSaveDictionaryWord(ctx, "children", anchor, token)
        val entries = parseVocabularyNoteContent(repository.loadGeneralNotes().first { it.title == "__vocab__${document.id}" }.content)
        assertEquals(1, entries.count { it.lookupId == token })
        assertEquals(0, entries.single().sentenceIndex)
        assertEquals("The children read a book.", entries.single().contextSentence)
        assertEquals(EnglishDictionaryPack.SOURCE, entries.single().meaningSourceUrl)
        val standalone = lookupAndSaveDictionaryWord(ctx, "abandon")
        assertTrue(standalone.saved)
        assertTrue(standalone.meaning.examples.isNotEmpty())
        val saved = parseVocabularyNoteContent(repository.loadGeneralNotes().first { it.title == "__vocab__$DICTIONARY_VOCAB_ID" }.content).last()
        assertEquals(standalone.meaning.definition, saved.explanation)
        assertEquals(standalone.meaning.examples, saved.examples)
        fixture.delete()
        Unit
    }

    @Test fun b_cancelledAndInvalidImportsNeverReplaceTheInstalledDictionary() {
        val ctx = context
        val fixture = archive()
        if (OfflineDictionaryStore.info(ctx) == null) OfflineDictionaryStore.install(ctx, fixture)
        val before = OfflineDictionaryStore.info(ctx)
        var checks = 0
        assertTrue(runCatching { OfflineDictionaryStore.install(ctx, fixture, checkActive = {
            if (++checks >= 200) throw CancellationException("Fixture cancellation")
        }) }.exceptionOrNull() is CancellationException)
        assertEquals(before, OfflineDictionaryStore.info(ctx))
        val invalid = File(ctx.cacheDir, "invalid-dictionary.zip").apply { writeText("Not the pinned dictionary") }
        assertTrue(runCatching { OfflineDictionaryStore.install(ctx, invalid) }.isFailure)
        assertEquals(before, OfflineDictionaryStore.info(ctx))
        assertNotNull(OfflineDictionaryStore.lookup(ctx, "entity"))
        assertFalse(File(ctx.noBackupFilesDir, "offline-dictionary").listFiles().orEmpty().any { it.name.startsWith("staging-") })
        fixture.delete(); invalid.delete()
    }

    @Test fun c_removingThePackPreservesSavedVocabularyAndExamples() {
        val ctx = context
        val repository = DocumentRepository(ctx)
        val entry = VocabularyEntry("retained dictionary fixture", "A retained meaning.", "Dictionary", -1,
            meaningSourceUrl = EnglishDictionaryPack.SOURCE, examples = listOf("A retained example."))
        repository.saveVocabularyLookup(ctx, DICTIONARY_VOCAB_ID, entry)
        OfflineDictionaryStore.remove(ctx)
        assertNull(OfflineDictionaryStore.info(ctx))
        val saved = parseVocabularyNoteContent(repository.loadGeneralNotes().first { it.title == "__vocab__$DICTIONARY_VOCAB_ID" }.content).last()
        assertEquals(entry, saved)
    }

    /** A small pack with the tables Vern built from the 2025 edition. */
    private fun install2025(ctx: android.content.Context): File {
        val file = File(File(ctx.noBackupFilesDir, "offline-dictionary").apply { mkdirs() }, EnglishDictionaryPack.PREVIOUS.file)
        android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            for (sql in listOf("CREATE TABLE synsets(pos TEXT NOT NULL,offset INTEGER NOT NULL,gloss TEXT NOT NULL,words TEXT NOT NULL,PRIMARY KEY(pos,offset))",
                "CREATE TABLE entries(lemma TEXT COLLATE NOCASE NOT NULL,pos TEXT NOT NULL,rank INTEGER NOT NULL,offset INTEGER NOT NULL)",
                "CREATE TABLE exceptions(form TEXT NOT NULL,lemma TEXT NOT NULL)", "CREATE TABLE metadata(key TEXT PRIMARY KEY,value TEXT NOT NULL)",
                "INSERT INTO synsets VALUES('n',1740,'that which is perceived to have its own existence; \"an entity of its own\"','entity')",
                "INSERT INTO entries VALUES('entity','n',0,1740)", "INSERT INTO metadata VALUES('sha256','${EnglishDictionaryPack.PREVIOUS.sha256}')",
                "INSERT INTO metadata VALUES('words','1')")) db.execSQL(sql)
            db.version = 1
        }
        return file
    }

    @Test fun d_the2025PackWorksUntilTheNewOneIsInPlace() {
        val ctx = context
        OfflineDictionaryStore.remove(ctx)
        val old = install2025(ctx)
        fun works() {
            val entity = OfflineDictionaryStore.lookup(ctx, "entity")!!.senses.single()
            assertEquals("that which is perceived to have its own existence", entity.definition)
            assertEquals(listOf("an entity of its own"), entity.examples)
            assertTrue(OfflineDictionaryStore.info(ctx)!!.updateAvailable)
        }
        works()
        val fixture = archive()
        var checks = 0
        assertTrue(runCatching { OfflineDictionaryStore.install(ctx, fixture, checkActive = {
            // Looked up while the new one is being built.
            if (++checks == 300) works()
            if (checks >= 400) throw CancellationException("Fixture cancellation")
        }) }.exceptionOrNull() is CancellationException)
        works()
        val start = System.nanoTime()
        val installed = OfflineDictionaryStore.install(ctx, fixture)
        android.util.Log.i("DictionaryChecks", "Updated in ${(System.nanoTime() - start) / 1_000_000} ms, ${installed.bytes} bytes")
        assertFalse(installed.updateAvailable)
        assertFalse(old.exists())
        assertEquals("child", OfflineDictionaryStore.lookup(ctx, "children")!!.headword)
        val lead = OfflineDictionaryStore.lookup(ctx, "lead")!!
        assertNull(lead.pronunciation)
        assertEquals(setOf("/li\u02d0d/", "/l\u025bd/"), lead.senses.mapNotNull { it.pronunciation }.toSet())
        assertTrue("the verb is there too", lead.senses.any { it.partOfSpeech == "verb" })
        assertNotNull(OfflineDictionaryStore.lookup(ctx, "house")!!.senses.first().pronunciation)
        fixture.delete()
    }

    private companion object { const val WORDS_2026 = 127365 }
}
