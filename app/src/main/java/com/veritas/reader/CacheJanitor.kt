package com.veritas.reader

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

/**
 * Keeps Vern's cache from growing without end (16 December 2026). Before, about ten cache folders
 * were never cleaned: every shared card left 1–3 MB behind, and contents lists and OCR pages
 * stayed after their book was deleted. Now, a few seconds after each start:
 *
 * - files made only to be shared or exported are removed after a day;
 * - unfinished OCR pages are removed after a week;
 * - a deleted book's contents list is removed;
 * - the whole cache is kept under one limit the reader can change in Storage, oldest first.
 *
 * Anything written in the last half hour is never touched, so a share, a download or an
 * import that is still running keeps its files.
 */
internal object CacheJanitor {
    const val DEFAULT_LIMIT_MB = 150
    val LIMIT_CHOICES_MB = listOf(100, 150, 250, 500, 1000)

    private const val PREFS = "vern_cache"
    private const val KEY_LIMIT = "limit_mb"
    private const val DAY = 24L * 60 * 60 * 1000
    private const val RECENT = 30L * 60 * 1000

    /** Folders whose files are made to be handed to another app, and are not needed after that. */
    private val shareFolders = setOf(
        "shares", "note_shares", "study_guides", "VernExports", "shared_exports", "shared_documents", "book_downloads",
        "note_camera", "backup_review",
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var scheduled = false

    fun limitMb(context: Context): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_LIMIT, DEFAULT_LIMIT_MB)

    fun setLimitMb(context: Context, megabytes: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY_LIMIT, megabytes).apply()
        scope.launch { runCatching { clean(context.applicationContext) } }
    }

    /** Cleans once per process, a few seconds after start so the first screen is not slowed. */
    fun scheduleAfterStart(context: Context) {
        if (scheduled) return
        scheduled = true
        val app = context.applicationContext
        scope.launch {
            delay(8_000)
            runCatching { clean(app) }
                .onFailure { android.util.Log.w("CacheJanitor", "Cache cleaning stopped", it) }
        }
    }

    /** Runs every rule now; returns the bytes freed. */
    fun clean(context: Context, now: Long = System.currentTimeMillis()): Long {
        val root = context.cacheDir ?: return 0L
        var freed = 0L
        root.listFiles().orEmpty().forEach { child ->
            when {
                child.isDirectory && child.name in shareFolders -> freed += deleteOlderThan(child, now - DAY, now)
                child.isDirectory && child.name.startsWith("ocr_") -> freed += deleteOlderThan(child, now - 7 * DAY, now, removeEmptyRoot = true)
                child.isDirectory && child.name.startsWith("restore_staging_") && now - child.lastModified() > DAY ->
                    freed += deleteTree(child)
                child.isFile && (child.name.startsWith("temp_pdf_load_") || child.name.startsWith("ocr_decode_") ||
                    child.name.startsWith("sys_tts_") || child.name.startsWith("vern-update-")) && now - child.lastModified() > RECENT ->
                    freed += child.length().also { if (!child.delete()) return@forEach }
            }
        }
        freed += removeOrphanOutlines(context, File(root, "pdf_outline"))
        freed += keepUnder(root, limitMb(context) * 1024L * 1024L, now)
        return freed
    }

    /** A deleted book's files that live in the cache. */
    fun removeBookFiles(context: Context, documentId: String) {
        if (documentId.isBlank()) return
        PictureWordsStore(context).remove(documentId)
        File(context.cacheDir, "pdf_outline").listFiles().orEmpty()
            .filter { it.name.startsWith("$documentId-") }
            .forEach { it.delete() }
    }

    /** Keeps only [current] among the contents lists cached for book [documentId], once the book's file has changed. */
    fun replaceOutline(documentId: String, current: File) {
        current.parentFile?.listFiles().orEmpty()
            .filter { it != current && it.name.startsWith("$documentId-") }
            .forEach { it.delete() }
    }

    private fun removeOrphanOutlines(context: Context, folder: File): Long {
        val files = folder.listFiles().orEmpty()
        if (files.isEmpty()) return 0L
        val ids = runCatching { DocumentRepository(context).loadDocumentsForTracker().mapTo(HashSet()) { it.id } }
            .getOrNull() ?: return 0L
        var freed = 0L
        // Names are "<book id>-<file stamp>.json"; both parts can hold dashes, so match by prefix.
        files.forEach { file ->
            if (ids.none { file.name.startsWith("$it-") }) { val size = file.length(); if (file.delete()) freed += size }
        }
        return freed
    }

    private fun deleteOlderThan(folder: File, cutoff: Long, now: Long, removeEmptyRoot: Boolean = false): Long {
        var freed = 0L
        folder.walkBottomUp().forEach { file ->
            if (file == folder) return@forEach
            if (file.isFile && file.lastModified() < cutoff && now - file.lastModified() > RECENT) {
                val size = file.length()
                if (file.delete()) freed += size
            } else if (file.isDirectory && file.list().isNullOrEmpty()) file.delete()
        }
        if (removeEmptyRoot && folder.list().isNullOrEmpty()) folder.delete()
        return freed
    }

    private fun deleteTree(folder: File): Long {
        val size = folder.walkBottomUp().filter { it.isFile }.sumOf { it.length() }
        return if (folder.deleteRecursively()) size else 0L
    }

    /** Removes the oldest files until the cache is under [limit]; recent files are skipped. */
    private fun keepUnder(root: File, limit: Long, now: Long): Long {
        val files = root.walkTopDown().filter { it.isFile }.toList()
        var total = files.sumOf { it.length() }
        if (total <= limit) return 0L
        var freed = 0L
        for (file in files.sortedBy { it.lastModified() }) {
            if (total <= limit) break
            if (now - file.lastModified() < RECENT) continue
            val size = file.length()
            if (file.delete()) { total -= size; freed += size }
        }
        return freed
    }
}
