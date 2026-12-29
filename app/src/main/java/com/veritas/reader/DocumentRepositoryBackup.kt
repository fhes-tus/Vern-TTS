package com.veritas.reader

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.io.ByteArrayOutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

fun DocumentRepository.buildBackupJson(): String = synchronized(DocumentRepository.LIBRARY_WRITE_LOCK) {
    encodeBackupSnapshot(buildBackupSnapshot(loadDocuments()))
}

/** Device-specific settings and AI handoff history stay on the sending device. */
internal fun DocumentRepository.buildSharedSyncJson(): String = synchronized(DocumentRepository.LIBRARY_WRITE_LOCK) {
    val root = buildBackupSnapshot(loadDocuments(), includeDeviceSettings = false)
    encodeBackupSnapshot(root)
}

private fun encodeBackupSnapshot(root: JSONObject): String {
    BackupRestoreSafety.validate(root)
    val json = root.toString()
    BackupRestoreSafety.requireJsonSize(json.toByteArray(Charsets.UTF_8).size.toLong())
    return json
}

private fun DocumentRepository.buildBackupSnapshot(
    documents: List<SavedDocument>,
    includeDeviceSettings: Boolean = true
): JSONObject {
    val root = JSONObject()
        .put("schema", "veritas.reader.backup.v1")
        .put("createdAt", System.currentTimeMillis())
        .put(
            "appVersion",
            runCatching {
                appContext.packageManager.getPackageInfo(appContext.packageName, 0).versionName
            }.getOrNull() ?: "unknown"
        )
        .put("syncPeer", "android")

    val documentArray = JSONArray()
    documents.forEach { document ->
        val json = document.toJson().put("text", readText(document))
        readTableLayouts(document).takeIf { it.isNotEmpty() }?.let { json.put("tableLayouts", it) }
        // A book read in place keeps its place, and a plain name for the copy a full backup carries.
        if (originalIsInPlace(document)) json.put("originalPath", document.originalFileName).put("originalFileName", backupOriginalName(document))
        documentArray.put(json)
    }
    root.put("documents", documentArray)

    val queueArray = JSONArray()
    loadQueueEntries().forEach { queueArray.put(it.toJson()) }
    root.put("queue", queueArray)

    root.put("readingLists", loadReadingListCatalog().toJsonArray())

    val readingHistoryArray = JSONArray()
    loadReadingHistory().forEach { readingHistoryArray.put(it.toJson()) }
    root.put("readingHistory", readingHistoryArray)

    val annotationArray = JSONArray()
    val documentIds = documents.mapTo(mutableSetOf()) { it.id }
    loadAllAnnotations().forEach { annotationArray.put(it.toJson().put("sourceDeleted", it.documentId !in documentIds)) }
    root.put("annotations", annotationArray)

    val documentNotesArray = JSONArray()
    loadDocumentNotes().forEach { (documentId, note) ->
        documentNotesArray.put(
            JSONObject()
                .put("documentId", documentId)
                .put("note", note)
                .put("sourceDeleted", documentId !in documentIds)
        )
    }
    root.put("documentNotes", documentNotesArray)
    root.put("documentNoteAudio", JSONArray().apply {
        loadAllDocumentNoteAudio().forEach { (documentId, memos) ->
            put(JSONObject().put("documentId", documentId).put("sourceDeleted", documentId !in documentIds)
                .put("memos", JSONArray().apply { memos.forEach { (path, seconds) -> put(JSONObject().put("path", path).put("seconds", seconds)) } }))
        }
    })

    val pronunciationArray = JSONArray()
    loadPronunciationRules().forEach { pronunciationArray.put(it.toJson()) }
    root.put("pronunciationRules", pronunciationArray)

    if (includeDeviceSettings) {
        root.put("notesSettings", com.veritas.reader.ui.NotesSettingsStore.load(appContext).toJson())
        root.put("readerSettings", loadReaderSettings().toJson())
        root.put("voiceSettings", loadVoiceSettings().toJson())
        root.put("narrationSettings", loadNarrationSettings().toJson())
        root.put("askAiSettings", loadAskAiSettings().toJson())
        root.put("aiPromptHistory", JSONArray().apply { loadAiPromptHistory().forEach { put(it.toJson()) } })
    }

    val aiTemplateArray = JSONArray()
    loadAiPromptTemplates().forEach { aiTemplateArray.put(it.toJson()) }
    root.put("aiPromptTemplates", aiTemplateArray)


    // General Notes: includes vocabulary automatically — vocab entries are
    // stored as hidden notes titled "__vocab__<documentId>".
    val generalNotesArray = JSONArray()
    (loadGeneralNotes() + loadTrashedGeneralNotes()).distinctBy { it.id }.forEach { generalNotesArray.put(it.toJson()) }
    root.put("generalNotes", generalNotesArray)
    val notebooksArray = JSONArray()
    loadNoteNotebooks().forEach { notebooksArray.put(it.toJson()) }
    root.put("noteNotebooks", notebooksArray)
    val revisionsArray = JSONArray()
    loadAllNoteRevisions().forEach { revision ->
        revisionsArray.put(JSONObject().put("noteId", revision.noteId).put("savedAt", revision.savedAt).put("snapshot", revision.snapshot.withManagedAttachments(appContext).toJson()))
    }
    root.put("noteRevisions", revisionsArray)

    // Per-day reading data behind streaks, the heatmap, and weekly stats.
    val trackerDaysArray = JSONArray()
    loadTrackerDays().values.forEach { trackerDaysArray.put(it.toJson()) }
    root.put("trackerDays", trackerDaysArray)
    root.put("trackerCompletions", JSONArray().apply { loadTrackerCompletions().forEach { put(it.toJson()) } })
    root.put("streakRestoredDays", JSONArray(loadRestoredStreakDays().sorted()))
    root.put("streakRestores", JSONArray(prefs.getStringSet(STREAK_RESTORES, emptySet()).orEmpty().sorted()))
    prefs.getString(READING_GOAL, null)?.let { root.put("readingGoal", it) }
    root.put("readingSessions", JSONArray().apply { loadReadingSessions().forEach { put(it.toJson()) } })
    if (includeDeviceSettings) {
        root.put("readingTrackingSettings", JSONObject().put("idleSeconds", loadReadingTimerSettings().idleSeconds)
            .put("explicitOnly", prefs.getBoolean("reading_explicit_only", false)))
    }

    // Spaced-repetition deck including scheduling state.
    val flashcardsArray = JSONArray()
    loadAllFlashcards().forEach { flashcardsArray.put(it.toJson()) }
    root.put("flashcards", flashcardsArray)
    root.put("quizzes", JSONArray().apply { loadAllQuizzes().forEach { put(it.toJson()) } })

    // Current month's per-document reading time (Time Allocation donut).
    val readingTimes = JSONObject()
    loadLegacyDocReadingTimes().forEach { (docId, millis) -> readingTimes.put(docId, millis) }
    root.put("docReadingTimesThisMonth", readingTimes)
    return root
}

fun DocumentRepository.restoreBackupJson(rawJson: String, replaceExisting: Boolean = false): BackupRestoreResult =
    restoreBackupJsonWithMap(rawJson, replaceExisting).first

/** Restores either a plain JSON backup or a full .zip backup (sniffed by PK magic). */
fun DocumentRepository.restoreBackupAuto(input: InputStream, replaceExisting: Boolean = false): BackupRestoreResult {
    return restoreBackupAuto(input, replaceExisting, expected = null)
}

internal fun DocumentRepository.restoreBackupAuto(
    input: InputStream,
    replaceExisting: Boolean,
    expected: BackupRestoreInspection?
): BackupRestoreResult {
    val buffered = BufferedInputStream(input)
    return if (isBackupZip(buffered)) {
        restoreFullBackupZip(buffered, replaceExisting, expected)
    } else {
        val bytes = ByteArrayOutputStream()
        BackupRestoreSafety.copyBounded(buffered, bytes, BackupRestoreSafety.MAX_JSON_BYTES)
        val root = BackupRestoreSafety.parseAndValidate(bytes.toString(Charsets.UTF_8.name()))
        restoreValidatedBackupWithMap(root, replaceExisting, expected).first
    }
}

/** Rough size of a full backup so the UI can warn before writing a large zip. */
fun DocumentRepository.estimateFullBackupBytes(): Long {
    var total = 0L
    loadDocuments().forEach { doc ->
        total += File(docsDir, doc.fileName).length() + TableLayoutFile.of(File(docsDir, doc.fileName)).length()
        originalFile(doc)?.let { total += it.length() }
        CoverExtractor.coverFile(appContext, doc.id)?.let { total += it.length() }
    }
    total += backedUpNoteMedia().sumOf { it.second.length() }
    return total
}

/** Only referenced files owned by the notes store are included, never arbitrary note paths. */
private fun DocumentRepository.backedUpNoteMedia(): List<Pair<String, File>> {
    val directories = listOf("notes_media", "voice_notes").map { File(appContext.filesDir, it).canonicalFile }
    val noteVersions = (loadGeneralNotes() + loadTrashedGeneralNotes()).distinctBy { it.id } + loadAllNoteRevisions().map { it.snapshot }
    val paths = noteVersions.flatMap { com.veritas.reader.ui.screens.NoteSharing.blocks(it).mapNotNull(com.veritas.reader.ui.screens.NoteSharing::path) } +
        loadAllAnnotations().flatMap { it.audioPaths } + loadAllDocumentNoteAudio().values.flatten().map { it.first } +
        loadAllQuizzes().flatMap { it.questions }.flatMap { it.attachments }.mapNotNull { it.resolve(appContext)?.path }
    return paths.distinct()
        .mapNotNull { path ->
            val file = runCatching { File(path).canonicalFile }.getOrNull() ?: return@mapNotNull null
            if (file.isFile && directories.any { it == file.parentFile }) path to file else null
        }
}

private data class BackupArchiveAsset(val name: String, val file: File, val size: Long = file.length())

private data class FullBackupSnapshot(
    val root: JSONObject,
    val noteMedia: List<Pair<String, File>>,
    val identities: Map<String, String>,
    val assets: List<BackupArchiveAsset>
)

/** The name a book's original goes by in a backup: its own name, or for a file read in place, the book's id. */
internal fun DocumentRepository.backupOriginalName(document: SavedDocument): String =
    if (!originalIsInPlace(document)) document.originalFileName
    else document.id + "." + java.io.File(document.originalFileName).extension.lowercase().ifBlank { "bin" }

/** Full backup including originals, covers, and managed attachments. */
fun DocumentRepository.writeFullBackupZip(output: OutputStream) {
    val (root, noteMedia, identities, assets) = synchronized(DocumentRepository.LIBRARY_WRITE_LOCK) {
        val documents = loadDocuments()
        val snapshot = buildBackupSnapshot(documents)
        val media = backedUpNoteMedia()
        val ids = managedAttachmentRecords().mapNotNull { record -> record.resolve(appContext)?.canonicalPath?.let { it to record.id } }.toMap()
        val originals = documents.mapNotNull { doc -> originalFile(doc)?.let { backupOriginalName(doc) to it } }.distinctBy { it.first }
            .map { (name, file) -> BackupArchiveAsset("originals/$name", file) }
        val covers = documents.mapNotNull { CoverExtractor.coverFile(appContext, it.id) }
            .map { BackupArchiveAsset("covers/${it.name}", it) }
        val attachments = media.mapIndexed { index, (_, file) -> BackupArchiveAsset("note_media/${index}_${file.name}", file) }
        val archiveAssets = originals + covers + attachments
        BackupRestoreSafety.requireArchiveBounds(0, archiveAssets.map { it.size })
        media.forEach { ManagedMediaLeases.acquire(it.second.canonicalPath) }
        FullBackupSnapshot(snapshot, media, ids, archiveAssets)
    }
    try {
        val manifest = JSONArray()
        val attachmentAssets = assets.takeLast(noteMedia.size)
        val usedIds = mutableSetOf<String>()
        noteMedia.zip(attachmentAssets).forEach { (reference, asset) ->
            val (path, file) = reference
            manifest.put(JSONObject().put("version", 1)
                // A note keeps its attachment id when its first memo is replaced, so two files can claim one id.
                .put("id", (identities[file.canonicalPath] ?: managedAttachment(appContext, path, AttachmentKind.FILE, "archive").id)
                    .takeIf(usedIds::add) ?: UUID.randomUUID().toString().also(usedIds::add))
                .put("path", path).put("fileName", asset.name.substringAfter('/'))
                .put("size", asset.size).put("sha256", mediaSha256(file)))
        }
        root.put("noteMedia", manifest)
        BackupRestoreSafety.validate(root)
        val json = root.toString().toByteArray(Charsets.UTF_8)
        BackupRestoreSafety.requireArchiveBounds(json.size.toLong(), assets.map { it.size })
        ZipOutputStream(BufferedOutputStream(output)).use { zip ->
            zip.putNextEntry(ZipEntry("backup.json"))
            zip.write(json)
            zip.closeEntry()
            assets.forEach { asset ->
                zip.putNextEntry(ZipEntry(asset.name))
                val written = asset.file.inputStream().use { BackupRestoreSafety.copyBounded(it, zip, asset.size) }
                check(written == asset.size) { "A backup file changed during export. Please retry." }
                zip.closeEntry()
            }
        }
    } finally {
        noteMedia.forEach { ManagedMediaLeases.release(it.second.canonicalPath) }
    }
}

/** Points the voice memos of sentence notes and Booknotes at their restored files. */
internal fun rebaseVoiceMemos(root: JSONObject, pathMap: Map<String, String>) {
    root.optJSONArray("annotations")?.let { annotations ->
        for (i in 0 until annotations.length()) {
            val annotation = annotations.optJSONObject(i) ?: continue
            if (annotation.isNull("audioPath")) continue
            annotation.put("audioPath", annotation.optString("audioPath").split("||").joinToString("||") { pathMap[it.trim()] ?: it })
        }
    }
    root.optJSONArray("documentNoteAudio")?.let { books ->
        for (i in 0 until books.length()) {
            val memos = books.optJSONObject(i)?.optJSONArray("memos") ?: continue
            for (j in 0 until memos.length()) memos.optJSONObject(j)?.let { memo ->
                pathMap[memo.optString("path")]?.let { memo.put("path", it) }
            }
        }
    }
}

internal fun DocumentRepository.restoreFullBackupZip(
    input: InputStream,
    replaceExisting: Boolean,
    expected: BackupRestoreInspection? = null
): BackupRestoreResult {
    var backupJson: String? = null
    val stagedOriginals = mutableListOf<Pair<String, File>>()
    val stagedCovers = mutableListOf<Pair<String, File>>()
    val stagedNoteMedia = mutableMapOf<String, File>()
    val stagingDir = File(appContext.cacheDir, "restore_staging_${UUID.randomUUID()}").apply {
        check(mkdirs()) { "Could not create a backup staging directory." }
    }
    try {
        var entryCount = 0
        var expandedBytes = 0L
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                require(++entryCount <= BackupRestoreSafety.MAX_ENTRIES) { "The backup contains too many archive entries." }
                if (entry.isDirectory) {
                    expandedBytes += BackupRestoreSafety.copyBounded(zip, object : OutputStream() {
                        override fun write(value: Int) = Unit
                        override fun write(bytes: ByteArray, offset: Int, length: Int) = Unit
                    }, BackupRestoreSafety.MAX_ARCHIVE_BYTES - expandedBytes)
                    continue
                }
                val name = entry.name.trimStart('/')
                when {
                    name == "backup.json" -> {
                        require(backupJson == null) { "Duplicate backup.json in archive." }
                        val bytes = ByteArrayOutputStream()
                        expandedBytes += BackupRestoreSafety.copyBounded(zip, bytes,
                            minOf(BackupRestoreSafety.MAX_JSON_BYTES, BackupRestoreSafety.MAX_ARCHIVE_BYTES - expandedBytes))
                        backupJson = bytes.toString(Charsets.UTF_8.name())
                    }
                    name.startsWith("originals/") -> {
                        // File(...).name strips any path segments — zip-slip guard.
                        val fileName = name.removePrefix("originals/")
                        BackupRestoreSafety.requireFileName(fileName)
                        require(stagedOriginals.none { it.first == fileName }) { "Duplicate original in archive." }
                        if (fileName.isNotBlank()) {
                            val temp = File(stagingDir, "orig_${stagedOriginals.size}")
                            temp.outputStream().use { expandedBytes += BackupRestoreSafety.copyBounded(zip, it, BackupRestoreSafety.MAX_ARCHIVE_BYTES - expandedBytes) }
                            stagedOriginals.add(fileName to temp)
                        }
                    }
                    name.startsWith("note_media/") -> {
                        val fileName = name.removePrefix("note_media/")
                        BackupRestoreSafety.requireFileName(fileName)
                        require(fileName !in stagedNoteMedia) { "Duplicate note media in archive." }
                        val temp = File(stagingDir, "note_${stagedNoteMedia.size}")
                        temp.outputStream().use { expandedBytes += BackupRestoreSafety.copyBounded(zip, it, BackupRestoreSafety.MAX_ARCHIVE_BYTES - expandedBytes) }
                        stagedNoteMedia[fileName] = temp
                    }
                    name.startsWith("covers/") -> {
                        val fileName = name.removePrefix("covers/")
                        BackupRestoreSafety.requireFileName(fileName)
                        require(stagedCovers.none { it.first == fileName }) { "Duplicate cover in archive." }
                        if (fileName.isNotBlank()) {
                            val temp = File(stagingDir, "cover_${stagedCovers.size}")
                            temp.outputStream().use { expandedBytes += BackupRestoreSafety.copyBounded(zip, it, BackupRestoreSafety.MAX_ARCHIVE_BYTES - expandedBytes) }
                            stagedCovers.add(fileName to temp)
                        }
                    }
                    else -> expandedBytes += BackupRestoreSafety.copyBounded(zip, object : OutputStream() {
                        override fun write(value: Int) = Unit
                        override fun write(bytes: ByteArray, offset: Int, length: Int) = Unit
                    }, BackupRestoreSafety.MAX_ARCHIVE_BYTES - expandedBytes)
                }
            }
        }
        val json = backupJson
            ?: throw IllegalArgumentException("This zip does not contain a Vern backup.json.")
        val root = BackupRestoreSafety.parseAndValidate(json)
        val mediaTargets = mutableMapOf<String, File>()
        val pathMap = mutableMapOf<String, String>()
        val mediaById = mutableMapOf<String, File>()
        root.optJSONArray("noteMedia")?.let { manifest ->
            for (i in 0 until manifest.length()) {
                val media = manifest.getJSONObject(i)
                val fileName = media.getString("fileName")
                require(fileName in stagedNoteMedia) { "A backed-up note attachment is missing." }
                val staged = stagedNoteMedia.getValue(fileName)
                if (media.has("size")) require(media.getLong("size") == staged.length()) { "Attachment size does not match the backup." }
                if (media.has("sha256")) require(media.getString("sha256").equals(mediaSha256(staged), true)) { "Attachment checksum does not match the backup." }
                val extension = fileName.substringAfterLast('.', "bin").takeIf { it.matches(Regex("[a-zA-Z0-9]{1,10}")) } ?: "bin"
                val target = File(appContext.filesDir, "notes_media/${UUID.randomUUID()}.$extension")
                mediaTargets[fileName] = target
                media.optString("id").takeIf { it.isNotBlank() }?.let { id ->
                    require(mediaById.put(id, target) == null) { "Duplicate attachment identity in archive." }
                }
                pathMap[media.getString("path")] = target.absolutePath
            }
        }
        rebaseVoiceMemos(root, pathMap)
        root.optJSONArray("generalNotes")?.let { notes ->
            for (i in 0 until notes.length()) {
                val note = notes.getJSONObject(i)
                listOf("imageUrl", "audioUrl").forEach { key -> pathMap[note.optString(key)]?.let { note.put(key, it) } }
                var content = note.optString("content")
                pathMap.entries.sortedByDescending { it.key.length }.forEach { (old, target) -> content = content.replace(old, target) }
                note.put("content", content)
                note.optJSONArray("audioUrls")?.let { audios ->
                    for (j in 0 until audios.length()) pathMap[audios.optString(j)]?.let { audios.put(j, it) }
                }
            }
        }
        root.optJSONArray("noteRevisions")?.let { revisions ->
            for (i in 0 until revisions.length()) {
                val snapshot = revisions.optJSONObject(i)?.optJSONObject("snapshot") ?: continue
                listOf("imageUrl", "audioUrl").forEach { key -> pathMap[snapshot.optString(key)]?.let { snapshot.put(key, it) } }
                var content = snapshot.optString("content")
                pathMap.entries.sortedByDescending { it.key.length }.forEach { (old, target) -> content = content.replace(old, target) }
                snapshot.put("content", content)
                snapshot.optJSONArray("audioUrls")?.let { audios ->
                    for (j in 0 until audios.length()) pathMap[audios.optString(j)]?.let { audios.put(j, it) }
                }
            }
        }
        fun rebaseAttachment(record: JSONObject?) {
            if (record == null) return
            val relative = record.optString("relativePath")
            val name = relative.substringAfterLast('/')
            val target = mediaById[record.optString("id")]?.absolutePath
                ?: pathMap.entries.firstOrNull { File(it.key).name == name }?.value
            if (target != null) record.put("relativePath", "notes_media/${File(target).name}")
            else record.put("relativePath", "") // text-only restores keep a visible unavailable attachment
        }
        fun rebaseList(owner: JSONObject) {
            owner.optJSONArray("attachments")?.let { records -> for (i in 0 until records.length()) rebaseAttachment(records.optJSONObject(i)) }
        }
        root.optJSONArray("annotations")?.let { records -> for (i in 0 until records.length()) rebaseAttachment(records.optJSONObject(i)?.optJSONObject("audioAttachment")) }
        root.optJSONArray("generalNotes")?.let { records -> for (i in 0 until records.length()) records.optJSONObject(i)?.let(::rebaseList) }
        root.optJSONArray("noteRevisions")?.let { records -> for (i in 0 until records.length()) records.optJSONObject(i)?.optJSONObject("snapshot")?.let(::rebaseList) }
        root.optJSONArray("quizzes")?.let { quizzes -> for (i in 0 until quizzes.length()) {
            quizzes.optJSONObject(i)?.optJSONArray("questions")?.let { questions -> for (j in 0 until questions.length()) questions.optJSONObject(j)?.let(::rebaseList) }
        } }
        val (result, _) = restoreValidatedBackupWithMap(root, replaceExisting, expected) { files, idMap, finalDocuments ->
            mediaTargets.forEach { (fileName, target) ->
                val temp = stagedNoteMedia.getValue(fileName)
                files.stage(target) { out -> temp.inputStream().use { it.copyTo(out) } }
            }
            val restoredIds = idMap.values.toSet()
            val restoredOriginals = finalDocuments.filter { it.id in restoredIds }.map { it.originalFileName }.toSet()
            stagedOriginals.forEach { (fileName, temp) ->
                if (fileName !in restoredOriginals) return@forEach
                val target = File(originalsDir, fileName)
                if (replaceExisting || !target.exists()) files.stage(target) { out -> temp.inputStream().use { it.copyTo(out) } }
            }
            stagedCovers.forEach { (fileName, temp) ->
                val oldId = fileName.substringBeforeLast(".cover.")
                val newId = idMap[oldId] ?: return@forEach
                if (!replaceExisting && CoverExtractor.coverFile(appContext, newId) != null) return@forEach
                val suffix = fileName.removePrefix(oldId)
                val target = File(CoverExtractor.coversDir(appContext), "$newId$suffix")
                files.stage(target) { out -> temp.inputStream().use { it.copyTo(out) } }
            }
        }
        return result
    } finally {
        runCatching { stagingDir.deleteRecursively() }
    }
}

internal fun DocumentRepository.restoreBackupJsonWithMap(
    rawJson: String,
    replaceExisting: Boolean = false
): Pair<BackupRestoreResult, Map<String, String>> =
    restoreValidatedBackupWithMap(BackupRestoreSafety.parseAndValidate(rawJson), replaceExisting)

private fun DocumentRepository.restoreValidatedBackupWithMap(
    root: JSONObject,
    replaceExisting: Boolean,
    expected: BackupRestoreInspection? = null,
    stageAssets: (RestoreFileTransaction, Map<String, String>, List<SavedDocument>) -> Unit = { _, _, _ -> }
): Pair<BackupRestoreResult, Map<String, String>> = synchronized(DocumentRepository.LIBRARY_WRITE_LOCK) {
    val previousDocuments = loadDocuments()
    require(expected?.allowSettings != false || !containsBackupDeviceSettings(root)) {
        "A shared snapshot cannot change device settings."
    }
    if (expected?.applySettings == false) deviceSettingsSections.forEach(root::remove)
    if (expected != null && classifyBackupReadings(root, previousDocuments, ::readText) != expected.readings) {
        throw BackupReviewChangedException()
    }
    val weeklyBefore = loadReaderSettings().autoBackupWeekly
    val result = allOrNothing { files -> applyBackupJsonWithMap(root, replaceExisting, files, stageAssets) }
    val weeklyAfter = loadReaderSettings().autoBackupWeekly
    if (weeklyBefore != weeklyAfter) {
        runCatching { AutoBackupWorker.configure(appContext, weeklyAfter) }
            .onFailure { android.util.Log.w("AutoBackupWorker", "Could not update weekly backup scheduling after restore.", it) }
    }
    // Old assets remain available throughout restore. Only obsolete text is
    // cleaned up after a successful commit; originals may still be referenced.
    val retainedFiles = loadDocuments().map { it.fileName }.toSet()
    previousDocuments.filter { it.fileName !in retainedFiles }.forEach {
        TableLayoutFile.deleteBoth(File(docsDir, it.fileName))
    }
    result
}

/** Runs [work] on the settings file, the database and staged files in one piece: when it fails or Vern is ended, all is as before. */
internal fun <T> DocumentRepository.allOrNothing(work: (RestoreFileTransaction) -> T): T = synchronized(DocumentRepository.LIBRARY_WRITE_LOCK) {
    val previousPreferences = prefs.all.toMap()
    val database = dbHelper.writableDatabase
    RestoreFileTransaction(appContext.filesDir).use { files ->
        RestoreRecoveryJournal.prepare(files, previousPreferences, database)
        var metadataCommitted = false
        database.beginTransaction()
        try {
            val result = work(files)
            RestoreRecoveryJournal.markCommitted(files, prefs, database)
            database.setTransactionSuccessful()
            database.endTransaction()
            metadataCommitted = true
            files.commit()
            result
        } catch (error: Throwable) {
            if (metadataCommitted) throw error
            if (database.inTransaction()) database.endTransaction()
            val editor = prefs.edit().clear()
            previousPreferences.forEach { (key, value) ->
                when (value) {
                    is String -> editor.putString(key, value)
                    is Boolean -> editor.putBoolean(key, value)
                    is Int -> editor.putInt(key, value)
                    is Long -> editor.putLong(key, value)
                    is Float -> editor.putFloat(key, value)
                    is Set<*> -> editor.putStringSet(key, value.filterIsInstance<String>().toSet())
                }
            }
            check(editor.commit()) { "Could not recover preferences after restore failure." }
            ReadingSessionStore.invalidate()
            throw error
        }
    }
}

private fun DocumentRepository.applyBackupJsonWithMap(
    root: JSONObject,
    replaceExisting: Boolean,
    files: RestoreFileTransaction,
    stageAssets: (RestoreFileTransaction, Map<String, String>, List<SavedDocument>) -> Unit
): Pair<BackupRestoreResult, Map<String, String>> {

    val documentArray = root.optJSONArray("documents")
        ?: throw IllegalArgumentException("The backup does not contain a documents section.")

    val existingDocuments = if (replaceExisting) emptyList() else loadDocuments()
    val existingById = existingDocuments.associateBy { it.id }
    val usedIds = existingDocuments.map { it.id }.toMutableSet()
    val idMap = mutableMapOf<String, String>()
    val documentConflicts = mutableSetOf<String>()
    val importedDocuments = mutableListOf<SavedDocument>()

    for (i in 0 until documentArray.length()) {
        val obj = documentArray.optJSONObject(i) ?: continue
        val originalId = obj.optString("id").trim()
        val incomingId = originalId.ifBlank { UUID.randomUUID().toString() }
        val text = obj.optString("text")
        if (text.isBlank()) continue

        val existingMatch = existingById[incomingId]
        if (existingMatch != null) {
            // Keep local progress and metadata even if their timestamps differ across devices.
            // Imported sentence positions are only meaningful against this exact text and index.
            if (backupReadingMatches(obj, existingMatch, ::readText)) idMap[incomingId] = existingMatch.id
            else documentConflicts.add(incomingId)
            continue
        }
        var newId = incomingId
        while (!usedIds.add(newId)) newId = UUID.randomUUID().toString()
        if (originalId.isNotBlank()) idMap[originalId] = newId

        // Publish a fresh text file so rollback can keep the previous body intact.
        val fileName = "${UUID.randomUUID()}.txt"
        files.stage(File(docsDir, fileName)) { it.write(text.toByteArray(Charsets.UTF_8)) }
        val layouts = obj.optString("tableLayouts")
        if (TableLayouts.read(layouts) != TableLayouts.NONE) files.stage(TableLayoutFile.of(File(docsDir, fileName))) { it.write(layouts.toByteArray(Charsets.UTF_8)) }
        val base = runCatching { SavedDocument.fromJson(obj) }.getOrNull()
        val chunks = TextChunker.chunk(text, base?.pageCount ?: 0)
        val now = System.currentTimeMillis()
        val document = (base ?: SavedDocument(
            id = newId,
            title = obj.optString("title", "Restored reading"),
            fileName = fileName,
            sourceLabel = obj.optString("sourceLabel", "Backup"),
            createdAt = obj.optLong("createdAt", now),
            updatedAt = now,
            currentIndex = 0,
            chunkCount = chunks.size,
            charCount = text.length,
            preview = previewText(text)
        )).copy(
            id = newId,
            fileName = fileName,
            currentIndex = obj.optInt("currentIndex", 0).coerceIn(0, (chunks.size - 1).coerceAtLeast(0)),
            chunkCount = chunks.size,
            charCount = text.length,
            preview = previewText(text),
            updatedAt = now
        )
        importedDocuments.add(document)
    }

    val finalDocuments = (importedDocuments + existingDocuments).distinctBy { it.id }
    stageAssets(files, idMap, finalDocuments)
    files.publish()
    saveDocuments(finalDocuments)

    val restoredDocumentIds = finalDocuments.mapTo(mutableSetOf()) { it.id }
    /** The book an item belongs to now. One of a book deleted before the backup keeps its old id. */
    fun ownerOf(item: JSONObject): String? = item.optString("documentId").let { id ->
        idMap[id] ?: id.takeIf { it.isNotBlank() && it !in restoredDocumentIds && item.optBoolean("sourceDeleted") }
    }

    val importedAnnotations = mutableListOf<ReaderAnnotation>()
    root.optJSONArray("annotations")?.let { array ->
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val annotation = ReaderAnnotation.fromJson(obj) ?: continue
            val mappedId = ownerOf(obj) ?: continue
            importedAnnotations.add(annotation.copy(documentId = mappedId))
        }
    }
    val finalAnnotations = if (replaceExisting) {
        importedAnnotations
    } else {
        loadAllAnnotations() + importedAnnotations
    }.distinctBy { it.stableKey }
    saveAllAnnotations(finalAnnotations)

    val importedDocumentNotes = mutableMapOf<String, String>()
    root.optJSONArray("documentNotes")?.let { array ->
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val mappedId = ownerOf(obj) ?: continue
            val note = obj.optString("note").trim()
            if (note.isNotBlank()) importedDocumentNotes[mappedId] = note
        }
    }
    val finalDocumentNotes = if (replaceExisting) {
        importedDocumentNotes
    } else {
        importedDocumentNotes + loadDocumentNotes()
    }
    saveDocumentNotes(finalDocumentNotes)

    // Backups made before 26 December 2026 have no Booknotes memos, so the ones on the phone stay.
    root.optJSONArray("documentNoteAudio")?.let { array ->
        if (replaceExisting) loadAllDocumentNoteAudio().keys.forEach { saveDocumentNoteAudio(it, emptyList()) }
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val mappedId = ownerOf(obj) ?: continue
            val memos = obj.optJSONArray("memos") ?: continue
            val playable = (0 until memos.length()).mapNotNull { memos.optJSONObject(it) }
                .map { it.optString("path") to it.optInt("seconds") }.filter { File(it.first).isFile }
            if (playable.isNotEmpty() && loadDocumentNoteAudio(mappedId).isEmpty()) saveDocumentNoteAudio(mappedId, playable)
        }
    }

    val importedQueue = mutableListOf<QueueEntry>()
    root.optJSONArray("queue")?.let { array ->
        for (i in 0 until array.length()) {
            val entry = QueueEntry.fromJson(array.optJSONObject(i) ?: continue)
            val mappedId = idMap[entry.documentId] ?: continue
            importedQueue.add(entry.copy(documentId = mappedId))
        }
    }
    val finalQueue = if (replaceExisting) importedQueue else loadQueueEntries() + importedQueue
    saveQueueEntries(finalQueue.distinctBy { it.documentId })

    val importedReadingLists = importReadingLists(root.optJSONArray("readingLists"), idMap, finalDocuments, replaceExisting)

    val importedHistory = mutableListOf<ReadingHistoryEntry>()
    root.optJSONArray("readingHistory")?.let { array ->
        for (i in 0 until array.length()) {
            val entry = ReadingHistoryEntry.fromJson(array.optJSONObject(i) ?: continue) ?: continue
            val mappedId = idMap[entry.documentId] ?: continue
            val mappedDocument = finalDocuments.firstOrNull { it.id == mappedId } ?: continue
            importedHistory.add(
                entry.copy(
                    documentId = mappedId,
                    title = mappedDocument.title,
                    sourceLabel = mappedDocument.sourceLabel,
                    currentIndex = entry.currentIndex.coerceIn(0, (mappedDocument.chunkCount - 1).coerceAtLeast(0)),
                    chunkCount = mappedDocument.chunkCount
                )
            )
        }
    }
    if (importedHistory.isNotEmpty() || replaceExisting) {
        val finalHistory = if (replaceExisting) importedHistory else importedHistory + loadReadingHistory()
        saveReadingHistory(finalHistory.sortedByDescending { it.openedAt }.distinctBy { it.documentId })
    }

    val importedRules = mutableListOf<PronunciationRule>()
    root.optJSONArray("pronunciationRules")?.let { array ->
        for (i in 0 until array.length()) {
            val rule = PronunciationRule.fromJson(array.optJSONObject(i) ?: continue) ?: continue
            importedRules.add(rule)
        }
    }
    if (importedRules.isNotEmpty() || (replaceExisting && root.has("pronunciationRules"))) {
        val finalRules = if (replaceExisting) importedRules else importedRules + loadPronunciationRules()
        savePronunciationRules(finalRules.distinctBy { it.id }.distinctBy(SpeechPatternRules::identity))
    }

    root.optJSONObject("notesSettings")?.let {
        com.veritas.reader.ui.NotesSettingsStore.save(appContext, com.veritas.reader.ui.NotesSettings.fromJson(it))
    }
    val restoredReaderSettings = root.optJSONObject("readerSettings")?.let {
        saveReaderSettings(ReaderSettings.fromJson(it), reconcileBackupSchedule = false); true
    } ?: false
    val restoredVoiceSettings = root.optJSONObject("voiceSettings")?.let {
        saveVoiceSettings(VoiceSettings.fromJson(it)); true
    } ?: false
    root.optJSONObject("narrationSettings")?.let {
        val restored = NarrationSettings.fromJson(it)
        // A character follows its book, which may have been given a new ID. One whose book did not come back is dropped.
        val people = restored.characterProfiles.mapNotNull { person ->
            if (person.bookId.isBlank()) person else idMap[person.bookId]?.let { id -> person.copy(bookId = id) }
        }
        val kept = if (replaceExisting) emptyList() else loadNarrationSettings().characterProfiles
            .filter { mine -> mine.bookId.isNotBlank() && people.none { it.bookId == mine.bookId && CastNames.same(it.name, mine.name) } }
        saveNarrationSettings(restored.copy(characterProfiles = (people + kept).distinctBy { person -> person.id }))
    }
    root.optJSONObject("askAiSettings")?.let {
        saveAskAiSettings(AskAiSettings.fromJson(it))
    }

    root.optJSONArray("aiPromptTemplates")?.let { array ->
        val imported = mutableListOf<AiPromptTemplate>()
        for (i in 0 until array.length()) {
            AiPromptTemplate.fromJson(array.optJSONObject(i) ?: continue)?.let { imported.add(it) }
        }
        if (imported.isNotEmpty()) {
            saveAiPromptTemplates((loadAiPromptTemplates() + imported).distinctBy { it.id })
        }
    }

    root.optJSONArray("aiPromptHistory")?.let { array ->
        val imported = mutableListOf<AiPromptHistoryEntry>()
        for (i in 0 until array.length()) {
            AiPromptHistoryEntry.fromJson(array.optJSONObject(i) ?: continue)?.let { imported.add(it) }
        }
        if (imported.isNotEmpty()) {
            saveAiPromptHistory((loadAiPromptHistory() + imported).distinctBy { it.id }.sortedByDescending { it.createdAt }.take(50))
        }
    }

    // General Notes (includes hidden "__vocab__<docId>" vocabulary notes —
    // their titles are rewritten through the document id map so restored
    // vocab reattaches to the right documents even when ids were remapped).
    var importedGeneralNotes = 0
    root.optJSONArray("generalNotes")?.let { array ->
        val imported = mutableListOf<GeneralNote>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val note = runCatching { GeneralNote.fromJson(obj) }.getOrNull() ?: continue
            if (note.id.isBlank()) continue
            val remapped = if (note.title.startsWith("__vocab__")) {
                val oldDocId = note.title.removePrefix("__vocab__")
                if (oldDocId in documentConflicts) continue
                note.copy(title = "__vocab__${idMap[oldDocId] ?: oldDocId}")
            } else note
            imported.add(remapped)
        }
        if (imported.isNotEmpty() || replaceExisting) {
            val existing = if (replaceExisting) emptyList() else loadGeneralNotes() + loadTrashedGeneralNotes()
            // Existing notes win on id collision (they may be newer edits).
            replaceStoredGeneralNotes((existing + imported).distinctBy { it.id })
            importedGeneralNotes = imported.size
        }
    }
    root.optJSONArray("noteNotebooks")?.let { array ->
        val imported = (0 until array.length()).mapNotNull { i -> array.optJSONObject(i)?.let { runCatching { NoteNotebook.fromJson(it) }.getOrNull() } }
        val existing = if (replaceExisting) emptyList() else loadNoteNotebooks()
        saveNoteNotebooks((existing + imported).distinctBy { it.id })
    }
    root.optJSONArray("noteRevisions")?.let { array ->
        val imported = (0 until array.length()).mapNotNull { i ->
            val item = array.optJSONObject(i) ?: return@mapNotNull null
            val id = item.optString("noteId")
            val snapshot = item.optJSONObject("snapshot")?.let { runCatching { GeneralNote.fromJson(it) }.getOrNull() } ?: return@mapNotNull null
            if (id.isBlank() || snapshot.id != id) null else {
                val remapped = if (snapshot.title.startsWith("__vocab__")) {
                    val oldDocId = snapshot.title.removePrefix("__vocab__")
                    if (oldDocId in documentConflicts) return@mapNotNull null
                    snapshot.copy(title = "__vocab__${idMap[oldDocId] ?: oldDocId}")
                } else snapshot
                NoteRevision(id, item.optLong("savedAt"), remapped)
            }
        }
        val existing = if (replaceExisting) emptyList() else loadAllNoteRevisions()
        saveNoteRevisions((existing + imported).distinctBy { "${it.noteId}:${it.savedAt}" })
    }

    root.optJSONArray("quizzes")?.let { array ->
        val incoming = (0 until array.length()).mapNotNull { array.optJSONObject(it)?.let { obj -> runCatching { QuizSet.fromJson(obj) }.getOrNull() } }
            .filterNot { it.documentId in documentConflicts }
            .map { quiz -> quiz.copy(documentId = idMap[quiz.documentId] ?: quiz.documentId) }
        val existing = if (replaceExisting) emptyList() else loadAllQuizzes()
        saveAllQuizzes((existing + incoming).distinctBy { it.id })
    }

    // Tracker days: merge by date, keeping the richer record per day so a
    // restore never lowers an existing streak. Read-document ids are remapped.
    var importedTrackerDays = 0
    root.optJSONArray("trackerDays")?.let { array ->
        val imported = mutableListOf<ReaderTrackerDay>()
        for (i in 0 until array.length()) {
            val day = array.optJSONObject(i)?.let(ReaderTrackerDay::fromJson) ?: continue
            if (day.dateKey.isBlank()) continue
            val documentIds = day.readDocumentIds.mapNotNull { id ->
                if (id in documentConflicts) null else idMap[id] ?: id
            }.toSet()
            imported.add(day.copy(readDocumentIds = documentIds))
        }
        if (imported.isNotEmpty()) {
            val merged = loadTrackerDays().toMutableMap()
            imported.forEach { day ->
                val existing = merged[day.dateKey]
                merged[day.dateKey] = if (existing == null) day else ReaderTrackerDay(
                    dateKey = day.dateKey,
                    appOpenCount = maxOf(existing.appOpenCount, day.appOpenCount),
                    usageMillis = maxOf(existing.usageMillis, day.usageMillis),
                    readingMillis = maxOf(existing.readingMillis, day.readingMillis),
                    readDocumentIds = existing.readDocumentIds + day.readDocumentIds
                )
            }
            saveTrackerDays(merged.values)
            importedTrackerDays = imported.size
        }
    }

    root.optJSONArray("readingSessions")?.let { array ->
        val incoming = (0 until array.length()).mapNotNull { array.optJSONObject(it)?.let(ReadingSession::fromJson) }
            .filterNot { it.documentId in documentConflicts }
            .map { it.copy(documentId = idMap[it.documentId] ?: it.documentId, closedReason = it.closedReason ?: "restored") }
        val existing = if (replaceExisting) emptyList() else loadReadingSessions()
        // Stable IDs make repeated restore idempotent; retain the newest explicit correction.
        saveReadingSessions((existing + incoming).groupBy { it.id }.values.map { group -> group.maxBy { it.modifiedAt } })
    } ?: if (replaceExisting) saveReadingSessions(emptyList()) else Unit
    root.optJSONObject("readingTrackingSettings")?.let { settings ->
        // 120 was the old default, written to every older backup whether or not the reader had chosen it.
        val idle = settings.optInt("idleSeconds", 120).takeIf { it != 120 }
        prefs.edit().apply { idle?.let { putInt("reading_idle_seconds", it.coerceIn(30, 900)) } }
            .putBoolean("reading_explicit_only", settings.optBoolean("explicitOnly")).apply()
    }

    // Finished books, the long-term goal and restored streak days. Backups made before 23 December 2026 have none
    // of these, so books at their last sentence count as finished on an unknown date, as they do on the phone.
    fun texts(name: String) = root.optJSONArray(name)?.let { array -> (0 until array.length()).map { array.optString(it) } }
        .orEmpty().filter { it.isNotBlank() }.toSet()
    val finishes = root.optJSONArray("trackerCompletions")
    val keptFinishes = if (replaceExisting && finishes != null) emptyList() else loadTrackerCompletions()
    saveTrackerCompletions(keptFinishes + if (finishes == null) ReaderTrackerMath.missingCompletions(loadDocumentsForTracker(), keptFinishes)
        else (0 until finishes.length()).mapNotNull { finishes.optJSONObject(it)?.let(ReaderTrackerCompletion::fromJson) }
            .filterNot { it.documentId in documentConflicts }.map { it.copy(documentId = idMap[it.documentId] ?: it.documentId) })
    prefs.edit().apply {
        putStringSet(STREAK_RESTORED_DAYS, loadRestoredStreakDays() + texts("streakRestoredDays"))
        putStringSet(STREAK_RESTORES, prefs.getStringSet(STREAK_RESTORES, emptySet()).orEmpty() + texts("streakRestores"))
        val goal = root.optString("readingGoal")
        if (goal.isNotBlank() && (replaceExisting || loadReadingGoal() == null)) putString(READING_GOAL, goal)
    }.apply()

    // Flashcards: existing cards win on id collision (local scheduling state
    // is the live one); document references are remapped like annotations.
    var importedFlashcards = 0
    root.optJSONArray("flashcards")?.let { array ->
        val imported = mutableListOf<FlashcardProgress>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val card = runCatching { FlashcardProgress.fromJson(obj) }.getOrNull() ?: continue
            if (card.documentId in documentConflicts) continue
            imported.add(card.copy(documentId = idMap[card.documentId] ?: card.documentId))
        }
        if (imported.isNotEmpty() || replaceExisting) {
            val existing = if (replaceExisting) emptyList() else loadAllFlashcards()
            saveAllFlashcards((existing + imported).distinctBy { it.id })
            importedFlashcards = imported.size
        }
    }

    // Monthly reading time: per-document max (not sum) so re-restoring the
    // same backup on the same device never double-counts.
    root.optJSONObject("docReadingTimesThisMonth")?.let { obj ->
        val current = loadLegacyDocReadingTimes().toMutableMap()
        obj.keys().forEach { docId ->
            if (docId in documentConflicts) return@forEach
            val mapped = idMap[docId] ?: docId
            val incoming = obj.optLong(docId, 0L)
            if (incoming > (current[mapped] ?: 0L)) {
                recordDocReadingTime(mapped, incoming - (current[mapped] ?: 0L), trackSession = false)
                current[mapped] = incoming
            }
        }
    }

    return BackupRestoreResult(
        documentCount = importedDocuments.size,
        annotationCount = importedAnnotations.size,
        queueCount = importedQueue.size,
        readingListCount = importedReadingLists,
        pronunciationRuleCount = importedRules.size,
        restoredReaderSettings = restoredReaderSettings,
        restoredVoiceSettings = restoredVoiceSettings,
        generalNoteCount = importedGeneralNotes,
        trackerDayCount = importedTrackerDays,
        flashcardCount = importedFlashcards,
        documentConflictCount = documentConflicts.size
    ) to idMap
}

internal fun DocumentRepository.importReadingLists(
    array: JSONArray?,
    documentIdMap: Map<String, String>,
    finalDocuments: List<SavedDocument>,
    replaceExisting: Boolean
): Int {
    if (array == null) {
        if (replaceExisting) saveReadingListCatalog(VeritasReadingListCatalog())
        return 0
    }
    val finalDocumentIds = finalDocuments.map { it.id }.toSet()
    val existingCatalog = if (replaceExisting) VeritasReadingListCatalog() else loadReadingListCatalog()
    val incoming = VeritasReadingListCatalog.fromJsonArray(array).lists.map { list ->
        val mappedItems = list.items.mapNotNull { item ->
            val mappedDocumentId = documentIdMap[item.documentId] ?: return@mapNotNull null
            if (mappedDocumentId !in finalDocumentIds) return@mapNotNull null
            item.copy(documentId = mappedDocumentId)
        }
        list.copy(items = VeritasReadingList.normalizeItems(mappedItems))
    }
    saveReadingListCatalog(existingCatalog.mergedWith(incoming))
    return incoming.size
}
