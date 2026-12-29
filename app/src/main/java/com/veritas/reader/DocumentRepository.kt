package com.veritas.reader

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.core.content.FileProvider
import androidx.core.content.edit
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionGoTo
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDNamedDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipInputStream
import kotlin.math.roundToInt

private val NON_ALPHANUM_LOWER_REGEX = Regex("[^a-z0-9 ]")
class DocumentRepository(context: Context, internal val dbHelper: VeritasDatabaseHelper = VeritasDatabaseHelper.getInstance(context)) {
    internal val appContext = context.applicationContext
    /** The settings file, with its large lists kept in the database: see [LibraryPreferences]. */
    internal val prefs: android.content.SharedPreferences =
        LibraryPreferences.get(appContext.getSharedPreferences("veritas_reader_library", Context.MODE_PRIVATE), dbHelper)
    internal val docsDir: File = File(appContext.filesDir, "reader_documents").apply { mkdirs() }
    internal val originalsDir: File = File(appContext.filesDir, "original_documents").apply { mkdirs() }

    init {
        FreeSpace.remember(appContext)
        // Screens create this on the main thread, and background work can hold the lock for seconds. Wait only when
        // there is something to repair.
        if (RestoreRecoveryJournal.isPending(appContext.filesDir) || ApiCredentialStore.needsMigration(appContext)) {
            synchronized(LIBRARY_WRITE_LOCK) {
                RestoreRecoveryJournal.recover(appContext.filesDir, prefs, dbHelper.writableDatabase)
                ApiCredentialStore.migrate(appContext)
            }
        }
        dbHelper.ensureMigratedFromPrefs(
            context = appContext,
            loadDocsFromPrefs = { loadDocumentsFromPrefsRaw() },
            loadAnnotationsFromPrefs = { loadAllAnnotationsFromPrefsRaw() },
            loadFlashcardsFromPrefs = { loadAllFlashcardsFromPrefsRaw() }
        )
    }

    // applyPronunciationRules() runs once per spoken sentence. Re-reading prefs, re-parsing the
    // JSON, and recompiling every rule's Regex on each call was measurable TTS-start latency
    // once a user had several rules. Cache the compiled rules keyed by the raw stored string so
    // the expensive work happens only when the rules actually change.
    internal class CompiledPronunciationRule(val edits: (String) -> Sequence<PronunciationRulesEngine.Edit>)
    internal var pronunciationRulesRaw: String? = null
    internal var compiledPronunciationRules: List<CompiledPronunciationRule> = emptyList()

    fun saveDocumentTitle(documentId: String, title: String) {
        val raw = prefs.getString("document_titles", "{}") ?: "{}"
        val json = JSONObject(raw)
        json.put(documentId, title)
        prefs.edit().putString("document_titles", json.toString()).apply()
    }

    fun loadAllDocumentTitles(): Map<String, String> {
        val raw = prefs.getString("document_titles", "{}") ?: "{}"
        val json = JSONObject(raw)
        val map = mutableMapOf<String, String>()

        // Auto-backfill active document titles
        runCatching {
            loadDocuments().forEach { doc ->
                map[doc.id] = doc.title
                if (!json.has(doc.id)) {
                    json.put(doc.id, doc.title)
                }
            }
        }

        json.keys().forEach { key ->
            map[key] = json.optString(key, "Deleted Book")
        }

        runCatching {
            prefs.edit().putString("document_titles", json.toString()).apply()
        }
        return map
    }

    // Sleep timer state is mirrored to prefs so a process kill mid-timer does not
    // silently lose it; the service restores and re-schedules on creation.
    fun saveSleepTimerState(durationMillis: Long, endsAtMillis: Long, actionName: String, stopAtEndOfSection: Boolean) {
        prefs.edit()
            .putLong("sleep_timer_duration", durationMillis)
            .putLong("sleep_timer_ends_at", endsAtMillis)
            .putString("sleep_timer_action", actionName)
            .putBoolean("sleep_timer_stop_at_section_end", stopAtEndOfSection)
            .apply()
    }

    fun clearSleepTimerState() {
        prefs.edit()
            .remove("sleep_timer_duration")
            .remove("sleep_timer_ends_at")
            .remove("sleep_timer_action")
            .remove("sleep_timer_stop_at_section_end")
            .apply()
    }

    fun savePersistedResumePoint(documentId: String, chunkIndex: Int, charOffset: Int, wordCount: Int) {
        prefs.edit()
            .putString("resume_document_id", documentId)
            .putInt("resume_chunk_index", chunkIndex)
            .putInt("resume_char_offset", charOffset)
            .putInt("resume_word_count", wordCount)
            .apply()
    }

    fun loadPersistedResumePoint(): PersistedResumePoint? {
        val docId = prefs.getString("resume_document_id", null) ?: return null
        val index = prefs.getInt("resume_chunk_index", -1)
        if (index < 0) return null
        val offset = prefs.getInt("resume_char_offset", 0)
        val words = prefs.getInt("resume_word_count", 0)
        return PersistedResumePoint(docId, index, offset, words)
    }

    fun clearPersistedResumePoint() {
        prefs.edit()
            .remove("resume_document_id")
            .remove("resume_chunk_index")
            .remove("resume_char_offset")
            .remove("resume_word_count")
            .apply()
    }

    fun loadPersistedSleepTimer(nowMillis: Long = System.currentTimeMillis()): VeritasSleepTimerSnapshot? {
        val duration = prefs.getLong("sleep_timer_duration", 0L)
        val endsAt = prefs.getLong("sleep_timer_ends_at", 0L)
        val stopAtEnd = prefs.getBoolean("sleep_timer_stop_at_section_end", false)
        if (!stopAtEnd && (duration <= 0L || endsAt <= nowMillis)) {
            clearSleepTimerState()
            return null
        }
        return VeritasSleepTimerSnapshot(
            durationMillis = duration,
            endsAtMillis = endsAt,
            action = VeritasSleepTimerAction.fromName(prefs.getString("sleep_timer_action", null)),
            stopAtEndOfSection = stopAtEnd
        )
    }

    fun recordDocReadingTime(documentId: String, durationMillis: Long, nowMillis: Long = System.currentTimeMillis(), trackSession: Boolean = true) {
        if (documentId.isBlank() || durationMillis <= 0L) return
        val duration = if (trackSession) durationMillis.coerceAtMost(MAX_TRACKER_SESSION_MILLIS) else durationMillis
        synchronized(LIBRARY_WRITE_LOCK) {
            val days = loadTrackerDays().toMutableMap()
            // Split at local midnight: sessions spanning a month/day retain correct ownership.
            var cursor = if (trackSession) nowMillis - duration else nowMillis - 1
            while (cursor < nowMillis) {
                val nextDay = java.util.Calendar.getInstance().apply {
                    timeInMillis = cursor
                    set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0)
                    set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
                    add(java.util.Calendar.DAY_OF_YEAR, 1)
                }.timeInMillis
                val end = minOf(nextDay, nowMillis)
                val segment = if (trackSession) end - cursor else duration
                val dayKey = trackerDateKey(cursor)
                val prefKey = "monthly_reading_time_${dayKey.take(7)}"
                val json = runCatching { JSONObject(prefs.getString(prefKey, "{}") ?: "{}") }.getOrDefault(JSONObject())
                json.put(documentId, json.optLong(documentId, 0L).coerceAtLeast(0L) + segment)
                prefs.edit().putString(prefKey, json.toString()).apply()
                val day = days[dayKey] ?: ReaderTrackerDay(dayKey)
                if (trackSession) days[dayKey] = day.copy(readingMillis = day.readingMillis + segment, readDocumentIds = day.readDocumentIds + documentId)
                cursor = end
            }
            if (trackSession) saveTrackerDays(days.values)
        }
    }

    fun loadDocReadingTimes(nowMillis: Long = System.currentTimeMillis()): Map<String, Long> {
        val legacy = loadLegacyDocReadingTimes(nowMillis)
        val measured = measuredReadingTimes(nowMillis)
        return (legacy.keys + measured.keys).associateWith { (legacy[it] ?: 0) + (measured[it] ?: 0) }
    }

    internal fun loadLegacyDocReadingTimes(nowMillis: Long = System.currentTimeMillis()): Map<String, Long> {
        val monthKey = SimpleDateFormat("yyyy-MM", Locale.US).format(Date(nowMillis))
        val prefKey = "monthly_reading_time_$monthKey"
        val raw = prefs.getString(prefKey, "{}") ?: "{}"
        val json = runCatching { JSONObject(raw) }.getOrDefault(JSONObject())
        val map = mutableMapOf<String, Long>()
        json.keys().forEach { key ->
            map[key] = json.optLong(key, 0L)
        }
        return map
    }

    fun computeStorageBreakdown(): StorageBreakdown {
        val database = appContext.getDatabasePath(VeritasDatabaseHelper.DATABASE_NAME).parentFile
        val covers = CoverExtractor.coversDir(appContext)
        val voice = File(appContext.filesDir, "tts")
        val dictionary = File(appContext.noBackupFilesDir, "offline-dictionary")
        val noteMedia = listOf(File(appContext.filesDir, "notes_media"), File(appContext.filesDir, "voice_notes"))
        val backups = AutomaticBackupLocation.entries.mapNotNull { AutomaticBackupFiles.directory(appContext, it) }
        val caches = listOfNotNull(appContext.cacheDir, appContext.externalCacheDir)
        val roots = listOf(docsDir, originalsDir, covers, voice, dictionary) + noteMedia + backups + caches + listOfNotNull(database)
        val recognized = roots.mapTo(mutableSetOf()) { it.absoluteFile.normalize() }
        val external = appContext.getExternalFilesDirs(null).filterNotNull()
        return StorageBreakdown(
            textBytes = docsDir.storageBytes(),
            originalsBytes = originalsDir.storageBytes(),
            coversBytes = covers.storageBytes(),
            cacheBytes = caches.sumOf { it.storageBytes() },
            databaseBytes = database.storageBytes(),
            documentCount = loadDocuments().size,
            voiceBytes = voice.storageBytes(),
            dictionaryBytes = dictionary.storageBytes(),
            noteMediaBytes = noteMedia.sumOf { it.storageBytes() },
            backupBytes = backups.sumOf { it.storageBytes() },
            otherBytes = (listOf(appContext.dataDir) + external).distinct().sumOf { it.storageBytes(recognized) }
        )
    }

    /**
     * Clears temporary application cache from internal and external cache directories.
     * Returns the total number of bytes freed.
     */
    fun clearAppCache(): Long {
        var freed = 0L
        fun deleteContents(dir: File?) {
            if (dir == null || !dir.exists()) return
            dir.listFiles()?.forEach { child ->
                if (Files.isSymbolicLink(child.toPath())) {
                    runCatching { child.delete() }
                } else if (child.isDirectory) {
                    deleteContents(child)
                    runCatching { child.delete() }
                } else {
                    val size = child.length()
                    if (runCatching { child.delete() }.getOrDefault(false)) {
                        freed += size
                    }
                }
            }
        }
        deleteContents(appContext.cacheDir)
        deleteContents(appContext.externalCacheDir)
        return freed
    }


    /**
     * Smart-cleanup candidates: documents whose ORIGINAL file (the heavy part) can
     * be safely dropped — fully read or untouched for 90+ days, and not favorited.
     * Extracted text, progress, notes, and highlights are never touched; losing the
     * original only costs Original View until a re-import.
     */
    fun findCleanupCandidates(nowMillis: Long = System.currentTimeMillis()): List<Pair<SavedDocument, Long>> {
        val cutoff = nowMillis - 90L * 24 * 60 * 60 * 1000
        val completedIds = loadTrackerCompletions().mapTo(mutableSetOf()) { it.documentId }
        return loadDocuments().mapNotNull { doc ->
            if (doc.favorite || doc.partial || doc.chunkCount <= 0) return@mapNotNull null
            val original = originalFile(doc)?.takeIf {
                it.isFile && it.absoluteFile.normalize().parentFile == originalsDir.absoluteFile.normalize() &&
                    !Files.isSymbolicLink(it.toPath())
            } ?: return@mapNotNull null
            val fullyRead = doc.id in completedIds
            val stale = doc.updatedAt < cutoff
            if (fullyRead || stale) doc to original.length() else null
        }.sortedByDescending { it.second }
    }

    /**
     * Deletes the stored original files for the given documents.
     *
     * A cover can only ever be extracted from the original, so removing it without
     * one first makes that document's cover unrecoverable — the backfill in
     * ReaderViewModel needs the file that is about to be deleted. A cover is ~40KB
     * against an original of several megabytes, so it is always worth rendering
     * before the file goes.
     */
    fun removeOriginals(documentIds: Set<String>): OriginalCleanupResult = synchronized(LIBRARY_WRITE_LOCK) {
        var freed = 0L
        var removed = 0
        findCleanupCandidates().map { it.first }.filter { it.id in documentIds }.forEach { doc ->
            originalFile(doc)?.let { file ->
                if (CoverExtractor.coverFile(appContext, doc.id) == null) {
                    runCatching { CoverExtractor.extractCoverFromFile(appContext, doc.id, file) }
                }
                val bytes = file.length()
                if (runCatching { file.delete() }.getOrDefault(false)) {
                    freed += bytes
                    removed++
                }
            }
        }
        OriginalCleanupResult(freed, removed)
    }

    /**
     * Efficiently checks whether [file] contains [needle] using a 64KB streaming window
     * with an overlap buffer. Avoids reading multi-megabyte document texts into heap memory
     * when scanning through large libraries.
     */
    private fun fileContainsNeedle(file: File, needle: String): Boolean {
        if (!file.exists() || file.length() == 0L) return false
        val bufferSize = 65536
        val overlap = (needle.length - 1).coerceAtLeast(0)
        val charBuffer = CharArray(bufferSize)
        return runCatching {
            file.bufferedReader(Charsets.UTF_8).use { reader ->
                val carryOver = StringBuilder(overlap)
                var charsRead: Int
                while (reader.read(charBuffer, 0, bufferSize).also { charsRead = it } != -1) {
                    val chunk = buildString(carryOver.length + charsRead) {
                        append(carryOver)
                        appendRange(charBuffer, 0, charsRead)
                    }
                    if (chunk.contains(needle, ignoreCase = true)) {
                        return@use true
                    }
                    carryOver.clear()
                    if (chunk.length >= overlap) {
                        carryOver.append(chunk.substring(chunk.length - overlap))
                    } else {
                        carryOver.append(chunk)
                    }
                }
                false
            }
        }.getOrDefault(false)
    }

    /**
     * Full-text search across every document's extracted text. Returns sentence-level
     * hits so a tap can jump straight to the match. Caps per-document and total hits
     * to keep the scan bounded on large libraries. Uses streaming candidate filtering
     * to prevent OutOfMemoryError on large libraries.
     */
    fun searchLibraryContent(query: String, maxPerDocument: Int = 3, maxTotal: Int = 60): List<LibrarySearchHit> {
        val needle = query.trim()
        if (needle.length < 3) return emptyList()
        val hits = mutableListOf<LibrarySearchHit>()
        for (document in loadDocuments()) {
            if (hits.size >= maxTotal) break
            val file = File(docsDir, document.fileName)
            if (!fileContainsNeedle(file, needle)) continue
            val text = runCatching { readText(document) }.getOrDefault("")
            if (text.isBlank() || !text.contains(needle, ignoreCase = true)) continue
            val sentences = TextChunker.chunk(text, document.pageCount)
            var found = 0
            for ((index, sentence) in sentences.withIndex()) {
                if (found >= maxPerDocument || hits.size >= maxTotal) break
                val at = sentence.indexOf(needle, ignoreCase = true)
                if (at < 0) continue
                val start = (at - 60).coerceAtLeast(0)
                val snippet = buildString {
                    if (start > 0) append("…")
                    append(sentence.substring(start, (at + needle.length + 90).coerceAtMost(sentence.length)).trim())
                    if (at + needle.length + 90 < sentence.length) append("…")
                }
                hits.add(LibrarySearchHit(document, index, snippet))
                found++
            }
        }
        return hits
    }

    // Per-document narration memory: the rate/pitch last used while reading a
    // document follow it (novel fast, textbook slow) instead of one global dial.
    // Voice selection deliberately stays global — per-doc voices proved confusing.
    fun saveDocVoiceMemory(documentId: String, rate: Float, pitch: Float) {
        if (documentId.isBlank()) return
        synchronized(LIBRARY_WRITE_LOCK) {
            val raw = prefs.getString("doc_voice_memory", "{}") ?: "{}"
            val json = runCatching { JSONObject(raw) }.getOrDefault(JSONObject())
            json.put(documentId, JSONObject().put("rate", SpeechDelivery.userRate(rate).toDouble())
                .put("pitch", SpeechDelivery.userPitch(pitch).toDouble()))
            prefs.edit().putString("doc_voice_memory", json.toString()).apply()
        }
    }

    fun loadDocVoiceMemory(documentId: String): Pair<Float, Float>? {
        val raw = prefs.getString("doc_voice_memory", "{}") ?: "{}"
        val json = runCatching { JSONObject(raw) }.getOrDefault(JSONObject())
        val entry = json.optJSONObject(documentId) ?: return null
        return SpeechDelivery.userRate(entry.optDouble("rate", 1.0).toFloat()) to
            SpeechDelivery.userPitch(entry.optDouble("pitch", 1.0).toFloat())
    }

    fun loadDocuments(): List<SavedDocument> {
        val docs = dbHelper.getAllDocuments(docsDir)
        if (docs.isEmpty() && !prefs.getBoolean("db_migrated_v1", false)) {
            val fallback = loadDocumentsFromPrefsRaw()
            if (fallback.isNotEmpty()) {
                dbHelper.upsertDocuments(fallback)
                return fallback.map(::ensureSentenceIndex)
            }
        }
        return docs.map(::ensureSentenceIndex)
    }

    private fun loadDocumentsFromPrefsRaw(): List<SavedDocument> {
        val array = readResilientJsonArray(KEY_DOCUMENTS)
        val docs = mutableListOf<SavedDocument>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val doc = runCatching { SavedDocument.fromJson(item) }.getOrNull() ?: continue
            if (doc.id.isNotBlank() && doc.fileName.isNotBlank() && File(docsDir, doc.fileName).exists()) {
                docs.add(doc)
            }
        }
        return docs.sortedByDescending { it.updatedAt }
    }

    fun findDocument(documentId: String): SavedDocument? {
        if (documentId.isBlank()) return null
        return dbHelper.getDocumentById(documentId, docsDir)?.let(::ensureSentenceIndex)
            ?: loadDocuments().firstOrNull { it.id == documentId }
    }

    fun createDocument(
        title: String,
        text: String,
        sourceLabel: String,
        originalUri: Uri? = null,
        originalDisplayName: String = title,
        originalMimeType: String = "",
        pageCount: Int = 0,
        partial: Boolean = false,
        language: String = ""
    ): SavedDocument = createDocumentWithResult(
        title = title,
        text = text,
        sourceLabel = sourceLabel,
        originalUri = originalUri,
        originalDisplayName = originalDisplayName,
        originalMimeType = originalMimeType,
        pageCount = pageCount,
        partial = partial,
        language = language
    ).document

    fun createDocumentWithResult(
        title: String,
        text: String,
        sourceLabel: String,
        originalUri: Uri? = null,
        originalDisplayName: String = title,
        originalMimeType: String = "",
        pageCount: Int = 0,
        partial: Boolean = false,
        language: String = "",
        documentId: String = UUID.randomUUID().toString(),
        catalogId: String = "",
        tableLayouts: String = ""
    ): DocumentCreateResult = synchronized(LIBRARY_WRITE_LOCK) {
        val normalizedTitle = title.trim().ifBlank { "Untitled reading" }
        BackupRestoreSafety.requireFileName(documentId)
        val id = documentId
        val fileName = "$id.txt"
        File(docsDir, fileName).writeText(text, Charsets.UTF_8)
        TableLayoutFile.write(File(docsDir, fileName), tableLayouts)
        saveDocumentTitle(id, normalizedTitle)
        val originalFileResult = originalUri?.let {
            saveOriginalFileReference(id, it, originalDisplayName, sourceLabel, originalMimeType)
        }
        val originalFileName = originalFileResult?.getOrNull().orEmpty()
        val fileErrorNote = originalFileResult?.exceptionOrNull()?.let {
            "Note: Original file could not be saved (${it.message}). PDF/image viewer may not be available."
        }

        val chunks = TextChunker.chunk(text, pageCount)
        val now = System.currentTimeMillis()
        val doc = SavedDocument(
            id = id,
            title = normalizedTitle,
            fileName = fileName,
            sourceLabel = sourceLabel.ifBlank { "Text" },
            createdAt = now,
            updatedAt = now,
            currentIndex = 0,
            chunkCount = chunks.size,
            charCount = text.length,
            preview = previewText(text),
            originalFileName = originalFileName,
            originalMimeType = originalMimeType,
            pageCount = pageCount.coerceAtLeast(0),
            partial = partial,
            language = language,
            catalogId = catalogId
        )

        dbHelper.upsertDocument(doc)
        updateVeritasWidgets(appContext)

        // Log file copy errors
        if (fileErrorNote != null) {
            Log.w(TAG, "Original file save error for $id: ${originalFileResult.exceptionOrNull()?.message}")
        }

        DocumentCreateResult(doc, fileErrorNote)
    }

    fun readText(document: SavedDocument): String = synchronized(LIBRARY_WRITE_LOCK) {
        runCatching {
            val previous = File(docsDir, document.fileName)
            val body = if (previous.exists()) previous else {
                dbHelper.getDocumentById(document.id, docsDir)?.let { File(docsDir, it.fileName) } ?: previous
            }
            body.readText(Charsets.UTF_8)
        }.getOrDefault("")
    }

    /** How the tables of [document] are drawn, as it was written at import; empty when nothing is known. */
    internal fun readTableLayouts(document: SavedDocument): String = TableLayoutFile.read(File(docsDir, document.fileName))

    internal fun saveTableLayouts(documentId: String, layouts: String) = synchronized(LIBRARY_WRITE_LOCK) {
        findDocument(documentId)?.let { TableLayoutFile.write(File(docsDir, it.fileName), layouts) }
    }

    fun updateDocumentText(documentId: String, text: String, partial: Boolean? = null, tableLayouts: String? = null): SavedDocument? = synchronized(LIBRARY_WRITE_LOCK) {
        val cleanText = text.trim()
        if (cleanText.isBlank()) return@synchronized null
        val documents = loadDocuments()
        val target = documents.firstOrNull { it.id == documentId } ?: return@synchronized null
        val oldChunks = runCatching {
            File(docsDir, target.fileName).takeIf { it.exists() }
                ?.readText(Charsets.UTF_8)
                ?.let { TextChunker.chunk(it, target.pageCount) }
        }.getOrNull().orEmpty()
        ReaderTextModelCache.invalidate(documentId)
        File(docsDir, target.fileName).writeText(cleanText, Charsets.UTF_8)
        if (tableLayouts != null) TableLayoutFile.write(File(docsDir, target.fileName), tableLayouts)
        val chunks = TextChunker.chunk(cleanText, target.pageCount)
        remapAnnotationsAfterEdit(documentId, oldChunks, chunks)
        val now = System.currentTimeMillis()
        val updatedTarget = target.copy(
            updatedAt = now,
            currentIndex = target.currentIndex.coerceIn(0, (chunks.size - 1).coerceAtLeast(0)),
            chunkCount = chunks.size,
            charCount = cleanText.length,
            preview = previewText(cleanText),
            pageCount = target.pageCount.takeIf { it > 0 } ?: ReaderTextIndex.build(cleanText).pageCount,
            partial = partial ?: target.partial
        )
        saveDocuments(documents.map { if (it.id == documentId) updatedTarget else it })
        updatedTarget
    }

    internal fun saveEditedDocumentText(documentId: String, expectedText: String, text: String): SavedDocument? =
        replaceDocumentText(documentId, expectedText, text, "${UUID.randomUUID()}.txt", null) { previousChunks, chunks, annotations, place ->
            remapEditedAnnotations(annotations, documentId, previousChunks, chunks) to EditedSentences(previousChunks, chunks).position(place)
        }

    /** What reading [document] anew would change; nothing is saved. */
    internal fun previewRefresh(document: SavedDocument, newText: String, pageCount: Int): TextRefreshPreview {
        val previousText = readText(document)
        val places = SentenceMatch.place(TextChunker.chunk(previousText, document.pageCount), TextChunker.chunk(newText.trim(), pageCount))
        val marks = loadAllAnnotations().filter { it.documentId == document.id }
        val matched = marks.count { places.getOrNull(it.chunkIndex)?.sure == true }
        return TextRefreshPreview(document.id, previousText, newText.trim(), pageCount, matched, marks.size - matched, mayHoldEdits(document.id, document.fileName))
    }

    /** Null when the book changed since the preview was made. */
    internal fun saveRefreshedText(preview: TextRefreshPreview): SavedDocument? =
        replaceDocumentText(preview.documentId, preview.previousText, preview.newText, freshFileName(), preview.pageCount, preview.tableLayouts) { previousChunks, chunks, annotations, place ->
            val places = SentenceMatch.place(previousChunks, chunks)
            moveAnnotations(annotations, places, chunks.size) to (places.getOrNull(place)?.index ?: 0)
        }?.also { PictureWordsStore(appContext).remove(it.id) } // Its pictures may have other numbers now.

    /**
     * The new text, the notes on it and the row of the book change together or not at all. [follow] gives the notes and the reading
     * place in the new text. Without [tableLayouts] the old ones stay, for the tables whose words are still the same.
     */
    private fun replaceDocumentText(documentId: String, expectedText: String, text: String, newFileName: String, newPageCount: Int?, tableLayouts: String? = null,
        follow: (List<String>, List<String>, List<ReaderAnnotation>, Int) -> Pair<List<ReaderAnnotation>, Int>): SavedDocument? =
        synchronized(LIBRARY_WRITE_LOCK) {
            val cleanText = text.trim()
            if (cleanText.isBlank()) return@synchronized null
            val documents = loadDocuments()
            val current = documents.firstOrNull { it.id == documentId } ?: return@synchronized null
            val previous = File(docsDir, current.fileName)
            val previousText = previous.readText(Charsets.UTF_8)
            if (current.partial || previousText != expectedText) return@synchronized null
            if (previousText == cleanText) return@synchronized current

            val pageCount = newPageCount ?: current.pageCount
            val chunks = TextChunker.chunk(cleanText, pageCount)
            val previousChunks = TextChunker.chunk(previousText, current.pageCount)
            val (updatedAnchors, place) = follow(previousChunks, chunks, loadAllAnnotations().filter { it.documentId == documentId }, current.currentIndex)
            val updated = current.copy(
                fileName = newFileName,
                updatedAt = System.currentTimeMillis(),
                currentIndex = place,
                chunkCount = chunks.size,
                charCount = cleanText.length,
                preview = previewText(cleanText),
                pageCount = pageCount.takeIf { it > 0 } ?: ReaderTextIndex.build(cleanText).pageCount
            )
            val temporary = File.createTempFile(".vern-edit-", ".tmp", docsDir)
            val replacement = File(docsDir, updated.fileName)
            try {
                FileOutputStream(temporary).use { output ->
                    val writer = output.writer(Charsets.UTF_8)
                    writer.write(cleanText)
                    writer.flush()
                    output.fd.sync()
                }
                Files.move(temporary.toPath(), replacement.toPath(), StandardCopyOption.ATOMIC_MOVE)
                TableLayoutFile.write(replacement, tableLayouts ?: TableLayoutFile.read(previous))
                // The row and its anchors commit together. The old row still points at its
                // original file until SQLite commits the new filename.
                dbHelper.migrateSentenceAnchors(updated, updatedAnchors)
            } catch (error: Exception) {
                // A commit error may leave an uncertain outcome. Remove the new body only
                // when SQLite confirms that the old row still owns this book.
                val oldRowRetained = runCatching { dbHelper.getDocumentById(documentId, docsDir)?.fileName == current.fileName }.getOrDefault(false)
                if (oldRowRetained) TableLayoutFile.deleteBoth(replacement)
                throw error
            } finally {
                runCatching { temporary.delete() }
            }

            // A saved place inside a sentence counts letters of the old text.
            if (loadPersistedResumePoint()?.documentId == documentId) clearPersistedResumePoint()

            // The database row now names the new body; the old one goes unless another book shares it.
            if (documents.none { it.id != documentId && it.fileName == current.fileName }) {
                TableLayoutFile.deleteBoth(previous)
            }
            ReaderTextModelCache.invalidate(documentId)
            outlineCache.remove(documentId)
            updateVeritasWidgets(appContext)
            updated
        }

    // Annotations are anchored by chunk index; an edit can renumber chunks and leave
    // bookmarks/notes pointing at the wrong sentence. Re-anchor each one by matching
    // its original sentence text in the new chunk list.
    private fun remapAnnotationsAfterEdit(documentId: String, oldChunks: List<String>, newChunks: List<String>) {
        if (oldChunks.isEmpty() || newChunks.isEmpty()) return
        val all = loadAllAnnotations()
        if (all.none { it.documentId == documentId }) return
        val updated = remapEditedAnnotations(all, documentId, oldChunks, newChunks)
        if (updated != all) saveAllAnnotations(updated)
    }

    fun appendDocumentText(documentId: String, text: String, isComplete: Boolean = false): SavedDocument? = synchronized(LIBRARY_WRITE_LOCK) {
        val cleanText = text.trim()
        if (cleanText.isBlank() && !isComplete) return@synchronized null

        val target = findDocument(documentId) ?: return@synchronized null
        ReaderTextModelCache.invalidate(documentId)
        outlineCache.remove(documentId)

        val file = File(docsDir, target.fileName)
        if (cleanText.isNotBlank()) {
            file.appendText("\n\n" + cleanText, Charsets.UTF_8)
        }

        val combinedText = file.readText(Charsets.UTF_8)
        val newChunks = TextChunker.chunk(combinedText, target.pageCount)
        val now = System.currentTimeMillis()

        val updatedTarget = target.copy(
            updatedAt = now,
            chunkCount = newChunks.size,
            charCount = combinedText.length,
            partial = !isComplete
        )
        dbHelper.upsertDocument(updatedTarget)
        updateVeritasWidgets(appContext)
        updatedTarget
    }

    fun originalFile(document: SavedDocument): File? {
        if (document.originalFileName.isBlank() || document.originalFileName.startsWith("content://")) return null
        // Read in place: the reader's own file, wherever it is on the phone (InPlaceOriginals.kt).
        if (InPlaceOriginals.isInPlace(document.originalFileName)) return File(document.originalFileName).takeIf { it.isFile && it.canRead() }
        return File(originalsDir, document.originalFileName).takeIf { it.exists() }
    }

    /** True when a book read in place has lost its file: moved, renamed, deleted, or storage access taken away. */
    fun originalIsMissing(document: SavedDocument): Boolean =
        originalIsInPlace(document) && originalFile(document) == null

    /**
     * "Find the file" (owner, 21 December 2026): points the book at the file the reader picked. Read in place again
     * when Vern can; otherwise a copy is kept, as at import. The book's text, notes and progress are untouched.
     */
    fun relinkOriginal(document: SavedDocument, uri: Uri, displayName: String): Result<SavedDocument> =
        synchronized(LIBRARY_WRITE_LOCK) {
            val mime = runCatching { appContext.contentResolver.getType(uri) }.getOrNull().orEmpty()
            saveOriginalFileReference(document.id, uri, displayName, mimeType = mime).map { name ->
                val current = findDocument(document.id) ?: document
                current.copy(originalFileName = name, originalMimeType = mime.ifBlank { current.originalMimeType })
                    .also { dbHelper.upsertDocument(it) }
            }
        }

    /** True when the book's original is the reader's own file in place (never deleted or written by Vern). */
    fun originalIsInPlace(document: SavedDocument): Boolean = InPlaceOriginals.isInPlace(document.originalFileName)

    fun originalUri(document: SavedDocument): Uri? {
        val name = document.originalFileName
        if (name.isBlank()) return null
        if (name.startsWith("content://")) {
            return Uri.parse(name)
        }
        if (InPlaceOriginals.isInPlace(name)) {
            val own = File(name).takeIf { it.isFile && it.canRead() } ?: return null
            // Served straight from its place (res/xml/file_paths.xml "device_books"), not copied.
            return runCatching { androidx.core.content.FileProvider.getUriForFile(appContext, "${appContext.packageName}.fileprovider", own) }.getOrNull()
        }
        val file = File(originalsDir, name)
        if (!file.exists()) return null
        return runCatching {
            com.veritas.reader.SafeFileSharing.uri(appContext, "${appContext.packageName}.fileprovider", file)
        }.getOrNull()
    }

    fun detectExtensionFromNameOrType(displayName: String, sourceLabel: String = "", mimeType: String = "", fileName: String = ""): String {
        val rawExt = displayName.substringAfterLast('.', "").lowercase().takeIf { it.length in 1..8 && it !in setOf("bin", "tmp") }
            ?: fileName.substringAfterLast('.', "").lowercase().takeIf { it.length in 1..8 && it !in setOf("bin", "tmp") }
        if (rawExt != null && rawExt in setOf("pdf", "epub", "docx", "pptx", "txt", "md", "html", "rtf", "png", "jpg", "jpeg")) {
            return rawExt
        }

        val mime = mimeType.lowercase()
        when {
            mime.contains("pdf") -> return "pdf"
            mime.contains("epub") -> return "epub"
            mime.contains("wordprocessingml") || mime.contains("msword") -> return "docx"
            mime.contains("presentationml") || mime.contains("powerpoint") -> return "pptx"
            mime.contains("plain") || mime.contains("text") -> return "txt"
            mime.contains("html") -> return "html"
        }

        val label = sourceLabel.trim().lowercase()
        when {
            label == "pdf" -> return "pdf"
            label == "epub" -> return "epub"
            label == "docx" || label == "word" -> return "docx"
            label == "pptx" || label == "powerpoint" -> return "pptx"
            label == "txt" || label == "text" || label == "plain" -> return "txt"
            label == "md" || label == "markdown" -> return "md"
        }

        return "txt"
    }

    fun detectExtension(file: File, sourceLabel: String = "", mimeType: String = ""): String {
        val labelExt = detectExtensionFromNameOrType(file.name, sourceLabel, mimeType)
        if (labelExt != "txt" || sourceLabel.isNotBlank() || mimeType.isNotBlank()) {
            val labelLower = sourceLabel.lowercase()
            if (labelLower in setOf("pdf", "epub", "docx", "pptx", "txt")) return labelLower
        }

        val nameExt = file.name.substringAfterLast('.', "").lowercase()
        if (nameExt in setOf("pdf", "epub", "docx", "pptx", "txt", "png", "jpg", "jpeg", "webp")) {
            return nameExt
        }

        return runCatching {
            file.inputStream().use { input ->
                val bytes = ByteArray(4)
                val read = input.read(bytes)
                if (read >= 4) {
                    if (bytes[0] == '%'.code.toByte() && bytes[1] == 'P'.code.toByte() && bytes[2] == 'D'.code.toByte() && bytes[3] == 'F'.code.toByte()) {
                        return "pdf"
                    }
                    if (bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte() && bytes[2] == 0x03.toByte() && bytes[3] == 0x04.toByte()) {
                        file.inputStream().use { zipStream ->
                            val zip = ZipInputStream(zipStream)
                            var count = 0
                            while (count < 20) {
                                val entry = zip.nextEntry ?: break
                                val name = entry.name.lowercase()
                                if (name.contains("word/")) return "docx"
                                if (name.contains("ppt/")) return "pptx"
                                if (name.contains("epub") || name.contains("oebps") || name.contains("container.xml")) return "epub"
                                count++
                            }
                        }
                        return "epub"
                    }
                }
            }
            if (sourceLabel.isNotBlank()) detectExtensionFromNameOrType("", sourceLabel, mimeType) else "pdf"
        }.getOrDefault(if (sourceLabel.isNotBlank()) detectExtensionFromNameOrType("", sourceLabel, mimeType) else "pdf")
    }

    fun getShareableUri(document: SavedDocument): Uri? {
        val shareDir = File(appContext.cacheDir, "shared_documents").apply { mkdirs() }
        runCatching {
            shareDir.listFiles()?.filter { it.lastModified() < System.currentTimeMillis() - 3600_000L }?.forEach { it.delete() }
        }
        val sanitizedTitle = document.title
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .trim()
            .ifBlank { "Vern_Document" }
            .take(64)

        val original = originalFile(document)
        if (original != null && original.exists()) {
            val ext = detectExtension(original, document.sourceLabel, document.originalMimeType)
            val shareFile = File(shareDir, "$sanitizedTitle.$ext")
            return runCatching {
                original.copyTo(shareFile, overwrite = true)
                com.veritas.reader.SafeFileSharing.uri(appContext, "${appContext.packageName}.fileprovider", shareFile)
            }.getOrNull() ?: originalUri(document)
        }

        originalUri(document)?.let { return it }
        // Extracted text is a TXT document, even when the missing original was a PDF or EPUB.
        val ext = "txt"
        val shareFile = File(shareDir, "$sanitizedTitle.$ext")
        return runCatching {
            val docFile = File(docsDir, document.fileName)
            val textContent = if (docFile.exists()) docFile.readText(Charsets.UTF_8) else document.title
            shareFile.writeText(textContent, Charsets.UTF_8)
            com.veritas.reader.SafeFileSharing.uri(appContext, "${appContext.packageName}.fileprovider", shareFile)
        }.getOrNull() ?: originalUri(document)
    }

    fun getShareMimeType(document: SavedDocument): String {
        val original = originalFile(document)
        if (original == null && !document.originalFileName.startsWith("content://")) return "text/plain"
        val ext = if (original != null) detectExtension(original, document.sourceLabel, document.originalMimeType)
                  else detectExtensionFromNameOrType(document.originalFileName, document.sourceLabel, document.originalMimeType)
        return when (ext) {
            "pdf" -> "application/pdf"
            "epub" -> "application/epub+zip"
            "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            "txt", "md" -> "text/plain"
            "html" -> "text/html"
            else -> document.originalMimeType.ifBlank {
                when (document.sourceLabel.uppercase()) {
                    "PDF" -> "application/pdf"
                    "EPUB" -> "application/epub+zip"
                    "DOCX" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                    "PPTX" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
                    else -> "text/plain"
                }
            }
        }
    }

    private fun saveOriginalFileReference(
        documentId: String,
        uri: Uri,
        displayName: String,
        sourceLabel: String = "",
        mimeType: String = ""
    ): Result<String> {
        // A file in the phone's own storage is read where it is (owner, 21 December 2026); a copy is kept only when
        // it may vanish or cannot be read directly (InPlaceOriginals.kt).
        InPlaceOriginals.fileFor(appContext, uri)?.let { own ->
            val ownFormat = ImportFilePolicy.detect(own.name, mimeType)
            val limit = ownFormat?.let(ImportFilePolicy::byteLimit) ?: ResourceLimits.DOCUMENT_INPUT_BYTES
            if (own.length() <= limit) return Result.success(own.absolutePath)
        }
        val detectedExt = detectExtensionFromNameOrType(displayName, sourceLabel, mimeType)
        val initialSafeExt = detectedExt.ifBlank { "bin" }
        val fileName = "$documentId.$initialSafeExt"
        val format = ImportFilePolicy.detect(displayName, mimeType)
            ?: ImportFilePolicy.detect(fileName, mimeType)
        val maxBytes = format?.let(ImportFilePolicy::byteLimit) ?: ResourceLimits.DOCUMENT_INPUT_BYTES
        var temporary: File? = null
        return try {
            val staged = File.createTempFile(".vern-original-", ".$initialSafeExt", originalsDir).also { temporary = it }
            appContext.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(staged).use { output ->
                    val copied = ResourceLimits.copy(input, output, maxBytes)
                    require(copied > 0L) { "The original file is empty." }
                    output.fd.sync()
                }
            } ?: return Result.failure(IllegalStateException("Could not open original file for reading."))

            // If extension was defaulted to bin or txt, sniff magic bytes and rename to genuine format
            val finalFileName = if (initialSafeExt == "bin" || initialSafeExt == "txt") {
                val detected = detectExtension(staged, sourceLabel, mimeType)
                if (detected != "bin" && detected != initialSafeExt) "$documentId.$detected" else fileName
            } else fileName

            Files.move(staged.toPath(), File(originalsDir, finalFileName).toPath(),
                StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            Result.success(finalFileName)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to copy original file $displayName to $fileName", e)
            Result.failure(e)
        } finally {
            runCatching { temporary?.delete() }
        }
    }

    fun hasSeenOnboardingTutorial(): Boolean {
        return prefs.getBoolean(KEY_ONBOARDING_TUTORIAL_SEEN, false)
    }

    fun markOnboardingTutorialSeen() {
        prefs.edit { putBoolean(KEY_ONBOARDING_TUTORIAL_SEEN, true) }
    }

    fun resetOnboardingState() {
        prefs.edit {
            putBoolean(KEY_ONBOARDING_TUTORIAL_SEEN, false)
            putBoolean(KEY_QUEST_CELEBRATED, false)
            putBoolean(KEY_QUEST_CHECKLIST_DISMISSED, false)
        }
    }

    fun loadUserName(): String {
        return prefs.getString(KEY_USER_NAME, "")?.trim().orEmpty()
    }

    fun saveUserName(name: String) = prefs.edit { putString(KEY_USER_NAME, name.trim().take(48)) }

    fun loadReadingInterest(): String {
        return prefs.getString(KEY_READING_INTEREST, "Books & Novels") ?: "Books & Novels"
    }

    fun saveReadingInterest(interest: String) {
        prefs.edit { putString(KEY_READING_INTEREST, interest) }
    }

    fun markOnboardingComplete(name: String) {
        prefs.edit {
            putBoolean(KEY_ONBOARDING_TUTORIAL_SEEN, true)
            putString(KEY_USER_NAME, name.trim().take(48))
        }
    }

    fun loadQuestProgress(): QuestProgress {
        return QuestProgress(
            tourDone = prefs.getBoolean(KEY_QUEST_TOUR_DONE, false),
            importDone = prefs.getBoolean(KEY_QUEST_IMPORT_DONE, false),
            speedDone = prefs.getBoolean(KEY_QUEST_SPEED_DONE, false),
            bookmarkDone = prefs.getBoolean(KEY_QUEST_BOOKMARK_DONE, false),
            noteDone = prefs.getBoolean(KEY_QUEST_NOTE_DONE, false)
        )
    }

    fun saveQuestProgress(tour: Boolean, import: Boolean, speed: Boolean, bookmark: Boolean, note: Boolean = false) {
        prefs.edit {
            putBoolean(KEY_QUEST_TOUR_DONE, tour)
            putBoolean(KEY_QUEST_IMPORT_DONE, import)
            putBoolean(KEY_QUEST_SPEED_DONE, speed)
            putBoolean(KEY_QUEST_BOOKMARK_DONE, bookmark)
            putBoolean(KEY_QUEST_NOTE_DONE, note)
        }
    }

    internal fun completeFirstChapterMilestone(milestone: FirstChapterMilestone) {
        val key = when (milestone) {
            FirstChapterMilestone.IMPORT -> KEY_QUEST_IMPORT_DONE
            FirstChapterMilestone.PACE -> KEY_QUEST_SPEED_DONE
            FirstChapterMilestone.BOOKMARK -> KEY_QUEST_BOOKMARK_DONE
            FirstChapterMilestone.NOTE -> KEY_QUEST_NOTE_DONE
            FirstChapterMilestone.TOUR -> KEY_QUEST_TOUR_DONE
        }
        if (!prefs.getBoolean(key, false)) prefs.edit { putBoolean(key, true) }
    }

    fun isQuestChecklistDismissed(): Boolean {
        return prefs.getBoolean(KEY_QUEST_CHECKLIST_DISMISSED, false)
    }

    fun setQuestChecklistDismissed(dismissed: Boolean) {
        prefs.edit { putBoolean(KEY_QUEST_CHECKLIST_DISMISSED, dismissed) }
    }

    fun hasCelebratedQuests(): Boolean {
        return prefs.getBoolean(KEY_QUEST_CELEBRATED, false)
    }

    fun markQuestsCelebrated() {
        prefs.edit { putBoolean(KEY_QUEST_CELEBRATED, true) }
    }

    fun hasImportedOrOpenedDocument(): Boolean {
        return prefs.getBoolean(KEY_HAS_IMPORTED_OR_OPENED_DOCUMENT, loadDocuments().isNotEmpty())
    }

    fun markImportedOrOpenedDocument() {
        prefs.edit { putBoolean(KEY_HAS_IMPORTED_OR_OPENED_DOCUMENT, true) }
    }

    private val outlineCache = java.util.concurrent.ConcurrentHashMap<String, List<VeritasDocumentOutlineEntry>>()

    fun loadDocumentOutline(document: SavedDocument, chunks: List<String>): List<VeritasDocumentOutlineEntry> {
        val docId = document.id
        if (!docId.isNullOrBlank()) {
            outlineCache[docId]?.let { return it }
        }
        val original = originalFile(document) ?: return emptyList()
        // Sniff the header rather than trusting the name or the mime type. Originals
        // are stored as "<uuid>.bin" and originalMimeType is empty on every document,
        // so all three of the old checks failed for every file — which meant the
        // embedded table of contents was never read for any PDF, and the reader always
        // fell back to guessing headings out of the prose.
        val isPdf = runCatching {
            original.inputStream().use { input ->
                val header = ByteArray(5)
                input.read(header) == 5 && header.decodeToString() == "%PDF-"
            }
        }.getOrDefault(false)
        if (!isPdf) return emptyList()
        return runCatching {
            PDFBoxResourceLoader.init(appContext)
            val memorySetting = DocumentExtractor.defaultPdfMemorySetting(appContext)
            PDDocument.load(original, memorySetting).use { pdf ->
                val outline = pdf.documentCatalog.documentOutline ?: return@use emptyList()
                val pageToIndexMap = HashMap<PDPage, Int>(pdf.numberOfPages)
                pdf.pages.forEachIndexed { idx, page -> pageToIndexMap[page] = idx }
                val textModel = runCatching {
                    ReaderTextModelCache.get(document.id, readText(document), pdf.numberOfPages)
                }.getOrNull()
                val sentencesByPage = textModel?.sentences?.groupBy { it.pageNumber }
                val all = mutableListOf<VeritasDocumentOutlineEntry>()
                var child = outline.firstChild
                while (child != null) {
                    collectPdfOutlineEntries(pdf, child, chunks, 0, all, textModel, pageToIndexMap, sentencesByPage)
                    child = child.nextSibling
                }
                val entries = OutlineTitles.usefulBookmarks(all, pdf.numberOfPages, { it.title }, { it.pageNumber })
                if (!docId.isNullOrBlank() && !document.partial) {
                    outlineCache[docId] = entries
                }
                entries
            }
        }.getOrElse { error ->
            Log.w(TAG, "Could not read PDF outline for ${document.id}: ${error.message}")
            emptyList()
        }
    }

    private fun collectPdfOutlineEntries(
        pdf: PDDocument,
        item: PDOutlineItem,
        chunks: List<String>,
        level: Int,
        entries: MutableList<VeritasDocumentOutlineEntry>,
        textModel: ReaderTextModel? = null,
        pageToIndexMap: Map<PDPage, Int>? = null,
        sentencesByPage: Map<Int, List<ReaderSentence>>? = null
    ) {
        val title = item.title.orEmpty().replace(Regex("\\s+"), " ").trim()
        val pageIndex = pdfOutlinePageIndex(item, pdf, pageToIndexMap)
        if (title.isNotBlank() && !title.all { it == '.' || it.isWhitespace() || it == '•' || it == '·' }) {
            entries.add(
                VeritasDocumentOutlineEntry(
                    title = title.take(120),
                    targetIndex = outlineTargetIndex(pageIndex, pdf.numberOfPages, chunks, textModel, title, sentencesByPage),
                    pageNumber = pageIndex?.plus(1),
                    level = level.coerceIn(0, 6)
                )
            )
        }
        var child = item.firstChild
        while (child != null) {
            collectPdfOutlineEntries(pdf, child, chunks, level + 1, entries, textModel, pageToIndexMap, sentencesByPage)
            child = child.nextSibling
        }
    }

    private fun pdfOutlinePageIndex(
        item: PDOutlineItem,
        pdDoc: PDDocument,
        pageToIndexMap: Map<PDPage, Int>? = null
    ): Int? {
        return runCatching {
            var dest = item.destination
            if (dest == null && item.action is PDActionGoTo) {
                dest = (item.action as PDActionGoTo).destination
            }
            if (dest is PDPageDestination) {
                val p = dest.page
                if (p != null) {
                    val idx = pageToIndexMap?.get(p) ?: pdDoc.pages.indexOf(p)
                    if (idx >= 0) return idx
                }
                val pageNumber = dest.pageNumber
                if (pageNumber >= 0) return pageNumber
            } else if (dest is PDNamedDestination) {
                val pageDest = pdDoc.documentCatalog.findNamedDestinationPage(dest)
                if (pageDest is PDPageDestination) {
                    val p = pageDest.page
                    if (p != null) {
                        val idx = pageToIndexMap?.get(p) ?: pdDoc.pages.indexOf(p)
                        if (idx >= 0) return idx
                    }
                    if (pageDest.pageNumber in 0 until pdDoc.numberOfPages) return pageDest.pageNumber
                }
            }
            null
        }.getOrNull()
    }

    private fun outlineTargetIndex(
        pageIndex: Int?,
        pageCount: Int,
        chunks: List<String>,
        textModel: ReaderTextModel? = null,
        title: String? = null,
        sentencesByPage: Map<Int, List<ReaderSentence>>? = null
    ): Int {
        if (chunks.isEmpty()) return 0
        if (pageIndex != null && textModel != null) {
            val targetPage = pageIndex + 1
            val pageSentences = sentencesByPage?.get(targetPage) ?: textModel.sentences.filter { it.pageNumber == targetPage }
            if (pageSentences.isNotEmpty()) {
                if (!title.isNullOrBlank()) {
                    val cleanHeading = title.trim().lowercase().replace(NON_ALPHANUM_LOWER_REGEX, "")
                    if (cleanHeading.isNotBlank()) {
                        val match = pageSentences.firstOrNull { s ->
                            val cleanS = s.text.trim().lowercase().replace(NON_ALPHANUM_LOWER_REGEX, "")
                            cleanS.startsWith(cleanHeading) || cleanHeading.startsWith(cleanS) || cleanS.contains(cleanHeading)
                        }
                        if (match != null && match.index in chunks.indices) {
                            return match.index
                        }
                    }
                }
                val firstSentence = pageSentences.first()
                if (firstSentence.index in chunks.indices) {
                    return firstSentence.index
                }
            }
            val nextSentence = if (sentencesByPage != null) {
                val nextP = sentencesByPage.keys.filter { it > targetPage }.minOrNull()
                nextP?.let { sentencesByPage[it]?.firstOrNull() }
            } else {
                textModel.sentences.firstOrNull { it.pageNumber > targetPage }
            }
            if (nextSentence != null && nextSentence.index in chunks.indices) {
                return nextSentence.index
            }
        }
        val page = pageIndex ?: 0
        val denominator = (pageCount - 1).coerceAtLeast(1)
        return ((page.toFloat() / denominator.toFloat()) * chunks.lastIndex.toFloat())
            .roundToInt()
            .coerceIn(0, chunks.lastIndex)
    }

    fun getDismissedHeroDocId(): String? = prefs.getString("dismissed_hero_doc_id", null)

    fun setDismissedHeroDocId(documentId: String?) {
        prefs.edit().apply {
            if (documentId != null) putString("dismissed_hero_doc_id", documentId)
            else remove("dismissed_hero_doc_id")
        }.apply()
    }

    fun isHeroContinueDismissed(): Boolean = prefs.getBoolean("hero_continue_dismissed", false)

    fun setHeroContinueDismissed(dismissed: Boolean) {
        prefs.edit().putBoolean("hero_continue_dismissed", dismissed).apply()
    }

    fun getDismissedHeroDocIds(): Set<String> =
        prefs.getStringSet("dismissed_hero_doc_ids", emptySet()) ?: emptySet()

    fun addDismissedHeroDocId(documentId: String) {
        val current = getDismissedHeroDocIds().toMutableSet()
        current.add(documentId)
        prefs.edit().putStringSet("dismissed_hero_doc_ids", current).apply()
    }

    fun removeDismissedHeroDocId(documentId: String) {
        val current = getDismissedHeroDocIds().toMutableSet()
        if (current.remove(documentId)) {
            prefs.edit().putStringSet("dismissed_hero_doc_ids", current).apply()
        }
    }

    /**
     * [known] is the caller's copy of the book when it already has one (playback does, for every
     * sentence), so finishing the book is detected without reading its row back.
     */
    fun saveProgress(documentId: String, currentIndex: Int, known: SavedDocument? = null) = synchronized(LIBRARY_WRITE_LOCK) {
        removeDismissedHeroDocId(documentId)
        setHeroContinueDismissed(false)
        if (documentId == getDismissedHeroDocId()) setDismissedHeroDocId(null)
        dbHelper.updateDocumentProgress(documentId, currentIndex, System.currentTimeMillis())
        // Reading to the last sentence finishes a book, as Listen reaching the end does.
        val book = known?.takeIf { it.id == documentId && it.chunkCount > 0 } ?: dbHelper.getDocumentById(documentId, docsDir)
        book?.takeIf { ReaderTrackerMath.reachesEnd(currentIndex, it.chunkCount) }
            ?.let { recordEndReached(it) }
        scheduleReadingWidgetRefresh(appContext)
    }

    internal fun loadDocumentsForTracker(): List<SavedDocument> = dbHelper.getAllDocuments(docsDir, verifyFiles = false)

    @Suppress("UNUSED_PARAMETER")
    fun updateProgress(documentId: String, currentIndex: Int, chunkCount: Int): List<SavedDocument> = synchronized(LIBRARY_WRITE_LOCK) {
        saveProgress(documentId, currentIndex)
        // UI callers need metadata; checking every stored file is unnecessary here.
        dbHelper.getAllDocuments(docsDir, verifyFiles = false)
    }

    fun clearProgress(documentId: String): List<SavedDocument> = synchronized(LIBRARY_WRITE_LOCK) {
        saveProgress(documentId, 0)
        dbHelper.getAllDocuments(docsDir, verifyFiles = false)
    }

    fun deleteDocument(documentId: String): List<SavedDocument> = synchronized(LIBRARY_WRITE_LOCK) {
        ReaderTextModelCache.invalidate(documentId)
        dbHelper.getDocumentById(documentId, docsDir)?.let { doc ->
            TableLayoutFile.deleteBoth(File(docsDir, doc.fileName))
            // Never the reader's own file: only Vern's copy goes with the book.
            originalFile(doc)?.takeUnless { originalIsInPlace(doc) }?.let { runCatching { it.delete() } }
            CoverExtractor.deleteCover(appContext, documentId)
        }
        CacheJanitor.removeBookFiles(appContext, documentId)
        dbHelper.deleteDocumentById(documentId)
        removeFromQueue(documentId)
        // Keep annotations, document notes, and history available after book deletion.
        saveReadingListCatalog(loadReadingListCatalog().removeDocumentEverywhere(documentId))
        updateVeritasWidgets(appContext)
        dbHelper.getAllDocuments(docsDir, verifyFiles = false)
    }

    fun renameDocument(documentId: String, newTitle: String): List<SavedDocument> = synchronized(LIBRARY_WRITE_LOCK) {
        dbHelper.renameDocument(documentId, newTitle.trim().ifBlank { "Untitled reading" }, System.currentTimeMillis())
        updateVeritasWidgets(appContext)
        dbHelper.getAllDocuments(docsDir, verifyFiles = false)
    }

    fun toggleFavorite(documentId: String): List<SavedDocument> = synchronized(LIBRARY_WRITE_LOCK) {
        dbHelper.toggleDocumentFavorite(documentId, System.currentTimeMillis())
        updateVeritasWidgets(appContext)
        dbHelper.getAllDocuments(docsDir, verifyFiles = false)
    }

    fun setCollection(documentId: String, collectionName: String): List<SavedDocument> = synchronized(LIBRARY_WRITE_LOCK) {
        dbHelper.setDocumentCollection(documentId, collectionName.trim(), System.currentTimeMillis())
        updateVeritasWidgets(appContext)
        dbHelper.getAllDocuments(docsDir, verifyFiles = false)
    }

    fun loadReaderSettings(): ReaderSettings {
        val raw = prefs.getString(KEY_READER_SETTINGS, null) ?: return ReaderSettings()
        return runCatching { ReaderSettings.fromJson(JSONObject(raw)) }.getOrDefault(ReaderSettings())
    }

    fun saveReaderSettings(settings: ReaderSettings): ReaderSettings =
        saveReaderSettings(settings, reconcileBackupSchedule = true)

    internal fun saveReaderSettings(settings: ReaderSettings, reconcileBackupSchedule: Boolean): ReaderSettings =
        saveReaderSettings(settings, reconcileBackupSchedule, requireDurableWrite = false)

    internal fun saveReaderSettings(
        settings: ReaderSettings,
        reconcileBackupSchedule: Boolean,
        requireDurableWrite: Boolean
    ): ReaderSettings {
        val normalized = settings.copy(
            fontSizeSp = settings.fontSizeSp.coerceIn(10, 28),
            sectionSpacingDp = settings.sectionSpacingDp.coerceIn(6, 24),
            themeId = VeritasThemeCatalog.normalizeThemeId(settings.themeId),
            themePackId = VeritasThemePackCatalog.normalizePackId(settings.themePackId),
            customAccentColor = normalizeCustomAccent(settings.customAccentColor)
        )
        synchronized(READER_SETTINGS_WRITE_LOCK) {
            val raw = normalized.toJson().toString()
            val backupChanged = loadReaderSettings().autoBackupWeekly != normalized.autoBackupWeekly
            if (backupChanged || requireDurableWrite) {
                val previous = prefs.getString(KEY_READER_SETTINGS, null)
                if (!prefs.edit().putString(KEY_READER_SETTINGS, raw).commit()) {
                    prefs.edit().putString(KEY_READER_SETTINGS, previous).apply()
                    throw java.io.IOException("Could not save reader preferences.")
                }
                if (backupChanged && reconcileBackupSchedule) {
                    runCatching { AutoBackupWorker.configure(appContext, normalized.autoBackupWeekly) }
                        .onFailure { android.util.Log.w("AutoBackupWorker", "Could not update weekly backup scheduling.", it) }
                }
            } else {
                prefs.edit { putString(KEY_READER_SETTINGS, raw) }
            }
        }
        PlaybackStateStore.autoPlayQueue = normalized.autoPlayQueue
        updateVeritasWidgets(appContext)
        return normalized
    }

    fun loadVoiceSettings(): VoiceSettings {
        val raw = prefs.getString(KEY_VOICE_SETTINGS, null) ?: return VoiceSettings()
        val loaded = runCatching { VoiceSettings.fromJson(JSONObject(raw)) }.getOrDefault(VoiceSettings())
        val detectedEngine = VoiceManager.engineForVoice(loaded.voiceName)
        return if (detectedEngine != null && !VoiceManager.isVeritasEngine(loaded.enginePackage)) {
            loaded.copy(
                enginePackage = detectedEngine,
                engineLabel = when(detectedEngine) { VoiceManager.VERITAS_LITE -> "Vern Lite"; else -> "Kitten" }
            )
        } else {
            loaded
        }
    }

    fun saveVoiceSettings(settings: VoiceSettings): VoiceSettings {
        val detectedEngine = VoiceManager.engineForVoice(settings.voiceName)
        val resolvedEnginePackage = if (detectedEngine != null && !VoiceManager.isVeritasEngine(settings.enginePackage)) {
            detectedEngine
        } else {
            settings.enginePackage
        }
        val resolvedEngineLabel = if (detectedEngine != null && !VoiceManager.isVeritasEngine(settings.enginePackage)) {
            when(detectedEngine) { VoiceManager.VERITAS_LITE -> "Vern Lite"; else -> "Kitten" }
        } else {
            settings.engineLabel.ifBlank { "System default" }
        }
        val normalized = settings.copy(
            enginePackage = resolvedEnginePackage,
            engineLabel = resolvedEngineLabel,
            voiceLabel = settings.voiceLabel.ifBlank { "System default voice" },
            profileName = settings.profileName.ifBlank { "Balanced" },
            preferredRate = SpeechDelivery.userRate(settings.preferredRate),
            preferredPitch = SpeechDelivery.userPitch(settings.preferredPitch)
        )
        prefs.edit { putString(KEY_VOICE_SETTINGS, normalized.toJson().toString()) }
        return normalized
    }

    fun loadNarrationSettings(): NarrationSettings {
        val raw = prefs.getString(KEY_NARRATION_SETTINGS, null) ?: return NarrationSettings()
        return runCatching { NarrationSettings.fromJson(JSONObject(raw)) }.getOrDefault(NarrationSettings())
    }

    fun saveNarrationSettings(settings: NarrationSettings): NarrationSettings {
        val normalized = settings.normalizedDelivery()
        prefs.edit { putString(KEY_NARRATION_SETTINGS, normalized.toJson().toString()) }
        return normalized
    }

    fun loadAskAiSettings(): AskAiSettings {
        val raw = prefs.getString(KEY_ASK_AI_SETTINGS, null) ?: return AskAiSettings()
        return runCatching { AskAiSettings.fromJson(JSONObject(raw)) }.getOrDefault(AskAiSettings())
    }

    fun saveAskAiSettings(settings: AskAiSettings): AskAiSettings {
        val normalized = settings.copy(
            assistantId = settings.assistantId.ifBlank { "chooser" },
            assistantLabel = settings.assistantLabel.ifBlank { "Choose each time" },
            promptTemplate = settings.promptTemplate.ifBlank { "Answer clearly using this selected Vern text:\n\n{selection}" }
        )
        prefs.edit { putString(KEY_ASK_AI_SETTINGS, normalized.toJson().toString()) }
        return normalized
    }

    /**
     * Reads a JSON array from [key], verifying it parses. If the primary value is corrupt,
     * falls back to the last-known-good backup rather than returning empty — which would look
     * to the user like their library/notes had been wiped.
     */
    internal fun readResilientJsonArray(key: String): JSONArray {
        return ResilientJson.chooseArray(
            primary = prefs.getString(key, null),
            backup = prefs.getString("${key}__bak", null)
        )
    }

    internal fun saveDocuments(documents: List<SavedDocument>) = synchronized(LIBRARY_WRITE_LOCK) {
        // The database is the library. Until 16 December 2026 every save also wrote the whole list into
        // the settings file twice (JSON and a backup copy); nothing has read those copies since the move.
        dbHelper.replaceAllDocuments(documents)
        updateVeritasWidgets(appContext)
    }

    internal fun saveQueueEntries(entries: List<QueueEntry>) {
        val array = JSONArray()
        entries.forEach { array.put(it.toJson()) }
        prefs.edit { putString(KEY_QUEUE, array.toString()) }
        PlaybackStateStore.queueCount = entries.size
    }

    internal fun saveReadingHistory(history: List<ReadingHistoryEntry>): Unit = synchronized(LIBRARY_WRITE_LOCK) {
        val array = JSONArray()
        history.take(MAX_READING_HISTORY).forEach { array.put(it.toJson()) }
        prefs.edit { putString(KEY_READING_HISTORY, array.toString()) }
        updateVeritasWidgets(appContext)
    }

    internal fun saveReadingListCatalog(catalog: VeritasReadingListCatalog): VeritasReadingListCatalog {
        val normalized = normalizeReadingListCatalog(catalog)
        prefs.edit { putString(KEY_READING_LISTS, normalized.toJsonArray().toString()) }
        return normalized
    }

    internal fun normalizeReadingListCatalog(catalog: VeritasReadingListCatalog): VeritasReadingListCatalog {
        val existingIds = loadDocuments().map { it.id }.toSet()
        val now = System.currentTimeMillis()
        return VeritasReadingListCatalog(
            lists = catalog.lists.map { list ->
                val filteredItems = VeritasReadingList.normalizeItems(
                    list.items.filter { item -> item.documentId in existingIds }
                )
                if (filteredItems == list.items) list else list.copy(items = filteredItems, updatedAt = now)
            }
        )
    }

    companion object {
        internal const val TAG = "DocumentRepository"
        internal const val MAX_READING_HISTORY = 40
        // Process-wide lock for read-modify-write of shared prefs counters that are touched
        // from multiple components/threads (UI + PlaybackService).
        internal val LIBRARY_WRITE_LOCK = Any()
        private val READER_SETTINGS_WRITE_LOCK = Any()
        internal const val KEY_DOCUMENTS = "documents"
        internal const val KEY_QUEUE = "reading_queue"
        internal const val KEY_READING_LISTS = "reading_lists"
        internal const val KEY_READING_HISTORY = "reading_history"
        internal const val KEY_ANNOTATIONS = "reader_annotations"
        internal const val KEY_DOCUMENT_NOTES = "document_notes"
        internal const val KEY_PRONUNCIATION_RULES = "pronunciation_rules"
        internal const val KEY_READER_SETTINGS = "reader_settings"
        internal const val KEY_VOICE_SETTINGS = "voice_settings"
        internal const val KEY_NARRATION_SETTINGS = "narration_settings"
        internal const val KEY_ASK_AI_SETTINGS = "ask_ai_settings"
        internal const val KEY_AI_TEMPLATES = "ai_prompt_templates"
        internal const val KEY_AI_HISTORY = "ai_prompt_history"
        internal const val KEY_ONBOARDING_TUTORIAL_SEEN = "onboarding_tutorial_seen"
        internal const val KEY_USER_NAME = "user_name"
        internal const val KEY_READING_INTEREST = "reading_interest"
        internal const val KEY_HAS_IMPORTED_OR_OPENED_DOCUMENT = "has_imported_or_opened_document"
        internal const val KEY_QUEST_TOUR_DONE = "quest_tour_done"
        internal const val KEY_QUEST_IMPORT_DONE = "quest_import_done"
        internal const val KEY_QUEST_SPEED_DONE = "quest_speed_done"
        internal const val KEY_QUEST_BOOKMARK_DONE = "quest_bookmark_done"
        internal const val KEY_QUEST_NOTE_DONE = "quest_note_done"
        internal const val KEY_QUEST_CHECKLIST_DISMISSED = "quest_checklist_dismissed"
        internal const val KEY_QUEST_CELEBRATED = "quest_celebrated"
        internal const val KEY_TRACKER_DAYS = "reader_tracker_days"
        internal const val KEY_TRACKER_COMPLETIONS = "reader_tracker_completions"
        // Ten years of days and finished books (16 December 2026; it was 370 days and 500 books, so a yearly review
        // or a long streak lost its start). They live in the database store now, so size is not a concern.
        internal const val MAX_TRACKER_DAYS = 3700
        internal const val MAX_TRACKER_COMPLETIONS = 5000
        internal const val MAX_TRACKER_SESSION_MILLIS = 12L * 60L * 60L * 1000L
    }
}

internal fun File?.storageBytes(exclude: Set<File> = emptySet()): Long {
    if (this == null || absoluteFile.normalize() in exclude || Files.isSymbolicLink(toPath())) return 0L
    return if (isDirectory) listFiles().orEmpty().sumOf { it.storageBytes(exclude) }
    else takeIf(File::isFile)?.length() ?: 0L
}
