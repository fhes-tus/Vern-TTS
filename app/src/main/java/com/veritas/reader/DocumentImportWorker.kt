package com.veritas.reader

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

internal val importExtractionSlots = Semaphore(2)

/** What the reader should know about an added document, or null when there is nothing to say. */
internal fun importNote(context: Context, title: String, result: Data): String? {
    if (result.getBoolean("withoutText", false)) return AppText.get(context, R.string.import_without_text, title)
    val skipped = result.getInt("skippedPictures", 0)
    val read = result.getInt("picturePages", 0)
    val empty = result.getIntArray("emptyPicturePages") ?: IntArray(0)
    return listOfNotNull(
        if (skipped > 0) AppText.get(context, R.string.import_pictures_skipped, title, skipped)
        else if (read > 0) AppText.get(context, R.string.import_pages_from_pictures, title, read) else null,
        // A long list helps nobody; the first pages show which kind they are.
        empty.takeIf { it.isNotEmpty() }?.let { pages -> AppText.get(context, R.string.import_pictures_without_text, pages.take(10).joinToString(", ") + if (pages.size > 10) "…" else "") }
    ).joinToString(" ").ifEmpty { null }
}

class DocumentImportWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {
    private val notificationId = (id.hashCode() and 0x3fffffff) * 2

    private sealed interface ImportOutcome {
        data class Imported(val documentId: String?, val originalCopyWarning: String? = null, val duplicate: Boolean = false,
            val notes: Data = Data.EMPTY) : ImportOutcome
        data class Rejected(val output: Data = Data.EMPTY) : ImportOutcome
    }

    override suspend fun doWork(): Result {
        val outcome = try {
            importExtractionSlots.withPermit { importDocument() }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.e("DocumentImportWorker", "Could not start import", error)
            ImportOutcome.Rejected(workDataOf("error" to (error.message ?: "Could not start import")))
        } finally {
            inputData.getString("uri")?.let { ScanCaptureStore.discard(applicationContext, Uri.parse(it)) }
        }
        val isBatch = inputData.getBoolean("batchImport", false)
        when (outcome) {
            is ImportOutcome.Rejected -> {
                if (!isBatch) return Result.failure(outcome.output)
                // Complete the batch item so later files still run, while retaining the import error.
                return Result.success(workDataOf(
                    "error" to (outcome.output.getString("error") ?: "Import failed"),
                    "name" to inputData.getString("uri")?.let { getDisplayName(applicationContext, Uri.parse(it)).take(200) },
                    "partialDocumentId" to outcome.output.getString("partialDocumentId")
                ))
            }
            is ImportOutcome.Imported -> {
                val documentId = outcome.documentId
                if (isBatch && documentId != null && inputData.getBoolean("queueAfterImport", false)) {
                    // Commit before the next worker starts, keeping the selected order.
                    try {
                        DocumentRepository(applicationContext).addToQueue(documentId)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        Log.e("DocumentImportWorker", "Imported document could not be queued", error)
                        return Result.success(workDataOf("documentId" to documentId, "originalCopyWarning" to outcome.originalCopyWarning,
                            "queueError" to (error.message ?: "Could not add to reading queue")))
                    }
                }
                return Result.success(Data.Builder().putAll(outcome.notes).putAll(workDataOf("documentId" to documentId,
                    "originalCopyWarning" to outcome.originalCopyWarning, "duplicate" to outcome.duplicate)).build())
            }
        }
    }

    private suspend fun importDocument(): ImportOutcome {
        val importStarted = android.os.SystemClock.elapsedRealtime()
        val uriString = inputData.getString("uri") ?: return ImportOutcome.Rejected()
        val uri = Uri.parse(uriString)
        val repository = DocumentRepository(applicationContext)
        val existingImport = repository.findDocument(id.toString())
        if (existingImport != null && !existingImport.partial) {
            return ImportOutcome.Imported(existingImport.id, existingImport.takeIf { it.originalFileName.isBlank() }
                ?.let { "No original file was saved. Original View is unavailable." })
        }
        val validated = validateDocumentImport(applicationContext, uri)
        val title = inputData.getString("title") ?: cleanDocumentTitle(validated.name).ifBlank { "Imported document" }
        val context = currentCoroutineContext()
        val identity = requireNotNull(importFileIdentity(applicationContext, uri, validated) { context.ensureActive() }) {
            "Could not read the complete original file. Choose it again and retry."
        }
        return withImportIdentity(identity) {
            val saved = existingImport ?: repository.findImportedCopy(identity) { context.ensureActive() }
            val requestedEnd = inputData.getInt("pdf_endPage", -1)
            val refresh = saved != null && validated.format == ImportFormat.PDF &&
                inputData.getBoolean("pdf_forceFreshExtraction", false) &&
                inputData.getInt("pdf_startPage", -1) <= 1 && (requestedEnd < 0 || requestedEnd >= saved.pageCount) &&
                inputData.getFloat("pdf_cropLeft", -1f) == -1f
            if (saved != null && !saved.partial && !refresh) ImportOutcome.Imported(saved.id, duplicate = true)
            else extractDocument(uri, title, repository, validated, saved, importStarted)
        }
    }

    private suspend fun extractDocument(uri: Uri, title: String, repository: DocumentRepository,
        validated: ValidatedImport, existingImport: SavedDocument?, importStarted: Long): ImportOutcome {
        val isPartial = inputData.getBoolean("isPartial", false)
        var originalCopyWarning = existingImport?.takeIf { it.originalFileName.isBlank() }
            ?.let { "No original file was saved. Original View is unavailable." }
        var publishedDocumentId: String? = existingImport?.id
        var withoutText = false

        // Setup notification channel
        val notificationManager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            "import_channel",
            AppText.get(applicationContext, R.string.notif_channel_imports),
            NotificationManager.IMPORTANCE_LOW
        )
        notificationManager.createNotificationChannel(channel)

        // Show foreground notification while running
        val notification = NotificationCompat.Builder(applicationContext, "import_channel")
            .setContentTitle(AppText.get(applicationContext, R.string.notif_import_title, title))
            .setContentText(AppText.get(applicationContext, R.string.notif_import_text))
            .setSmallIcon(R.drawable.ic_stat_veritas)
            .setOngoing(true)
            .build()

        val foregroundInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(notificationId, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(notificationId, notification)
        }
        try {
            setForeground(foregroundInfo)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: IllegalStateException) {
            // Android 12 and later refuse this once Vern is in the background. The import still runs as ordinary work.
            Log.w("DocumentImportWorker", "Importing without a foreground notification", error)
        }

        return try {
            val pdfStartPage = inputData.getInt("pdf_startPage", -1).let { if (it == -1) null else it }
            val pdfEndPage = inputData.getInt("pdf_endPage", -1).let { if (it == -1) null else it }
            val cropLeft = inputData.getFloat("pdf_cropLeft", -1f)
            val cropTop = inputData.getFloat("pdf_cropTop", -1f)
            val cropRight = inputData.getFloat("pdf_cropRight", -1f)
            val cropBottom = inputData.getFloat("pdf_cropBottom", -1f)
            val cropRect = if (cropLeft != -1f && cropTop != -1f && cropRight != -1f && cropBottom != -1f) {
                android.graphics.RectF(cropLeft, cropTop, cropRight, cropBottom)
            } else null

            val pdfOptions = PdfImportOptions(
                startPage = pdfStartPage,
                endPage = pdfEndPage,
                cleanupRepeatedLines = inputData.getBoolean("pdf_cleanupRepeatedLines", true),
                removePageNumbers = inputData.getBoolean("pdf_removePageNumbers", true),
                repairHyphenation = inputData.getBoolean("pdf_repairHyphenation", true),
                includePageMarkers = inputData.getBoolean("pdf_includePageMarkers", false),
                forceOcr = inputData.getBoolean("pdf_forceOcr", false),
                preferOcrWhenLowText = inputData.getBoolean("pdf_preferOcrWhenLowText", true),
                extractionMode = inputData.getString("pdf_extractionMode") ?: "HTML with images",
                removeTopPageNoise = inputData.getBoolean("pdf_removeTopPageNoise", true),
                removeBottomPageNoise = inputData.getBoolean("pdf_removeBottomPageNoise", true),
                manualCropBeforeExtract = inputData.getBoolean("pdf_manualCropBeforeExtract", false),
                minWordGap = inputData.getString("pdf_minWordGap") ?: "0.1",
                separateWordsOnFontChange = inputData.getBoolean("pdf_separateWordsOnFontChange", true),
                markPdfLinesForCanvas = inputData.getBoolean("pdf_markPdfLinesForCanvas", true),
                forceFreshExtraction = inputData.getBoolean("pdf_forceFreshExtraction", false),
                cropRect = cropRect
            )
            val textOptions = TextImportOptions(
                encodingId = inputData.getString("text_encodingId") ?: TextImportEncodingCatalog.AUTO_DETECT_ID
            )
            val pptxOptions = PptxImportOptions(
                includeSpeakerNotes = inputData.getBoolean("pptx_includeSpeakerNotes", true),
                autoPunctuate = inputData.getBoolean("pptx_autoPunctuate", false),
                ocrSlideImages = inputData.getBoolean("pptx_ocrSlideImages", true)
            )

            val isPdf = validated.format == ImportFormat.PDF

            if (isPdf && existingImport == null) {
                try {
                    val managedPdf = DocumentExtractor.openPdfDocument(applicationContext, uri)
                    try {
                        val document = managedPdf.document
                        val totalPages = managedPdf.pageCount
                        if (totalPages > 0) {
                            // Apply crop rect once to all pages before chunking
                            if (pdfOptions.cropRect != null) {
                                DocumentExtractor.applyCropRect(document, pdfOptions.cropRect)
                            }

                            val normalizedOptions = pdfOptions.normalized(totalPages)
                            val start = normalizedOptions.startPage ?: 1
                            val end = normalizedOptions.endPage ?: totalPages
                            val chunkSize = if (inputData.getBoolean("batchImport", false)) 48 else 25
                            var currentStart = start
                            var documentId: String? = null
                            val scan = if (normalizedOptions.forceOcr) null else PdfFileScanner.scan(document, start..end)
                            Log.i("DocumentImportWorker", "Looked over the file after ${android.os.SystemClock.elapsedRealtime() - importStarted}ms")

                            while (currentStart <= end) {
                                currentCoroutineContext().ensureActive()
                                // Publish a small initial reading quickly; subsequent
                                // batches amortize cleanup and persistence work.
                                val batchSize = if (documentId == null) 5 else chunkSize
                                val currentEnd = minOf(currentStart + batchSize - 1, end)
                                val chunkOptions = normalizedOptions.copy(
                                    startPage = currentStart,
                                    endPage = currentEnd,
                                    cropRect = null, // already applied to document
                                    includePageMarkers = true // source-page mapping stays stable as pages arrive
                                )

                                val extracted = DocumentExtractor.extractPdfChunk(
                                    context = applicationContext,
                                    uri = uri,
                                    document = document,
                                    totalPageCount = totalPages,
                                    displayName = title,
                                    options = chunkOptions,
                                    scan = scan
                                )

                                currentCoroutineContext().ensureActive()
                                val isComplete = currentEnd >= end

                                if (documentId == null) {
                                    val blank = !ReaderTextIndex.hasText(extracted.text)
                                    if (blank && !isComplete) {
                                        currentStart = currentEnd + 1
                                        continue
                                    }
                                    withoutText = blank

                                    val detectedLanguage = LanguageDetector.detectLanguage(extracted.text)
                                    val (newDocument, originalCopyError) = repository.createDocumentWithResult(
                                        title = extracted.title,
                                        text = if (blank) "" else extracted.text,
                                        sourceLabel = extracted.sourceLabel,
                                        originalUri = uri,
                                        originalDisplayName = validated.name,
                                        originalMimeType = validated.mimeType,
                                        pageCount = totalPages,
                                        partial = !isComplete || isPartial,
                                        language = detectedLanguage,
                                        documentId = id.toString()
                                    )
                                    originalCopyWarning = originalCopyError?.take(1024)
                                    documentId = newDocument.id
                                    publishedDocumentId = documentId

                                    // Signal ViewModel to auto-open the document immediately
                                    setProgress(workDataOf("firstChunkDocumentId" to newDocument.id,
                                        "importedCharCount" to newDocument.charCount,
                                        "readyThroughPage" to currentEnd, "totalPages" to totalPages))
                                    Log.i("DocumentImportWorker", "Ready pages $start–$currentEnd after ${android.os.SystemClock.elapsedRealtime() - importStarted}ms; continuing in background")

                                     // Extract cover page synchronously from the copied original document
                                     runCatching {
                                         val originalFile = repository.originalFile(newDocument)
                                         if (originalFile != null && originalFile.exists()) {
                                             CoverExtractor.extractCoverFromFile(applicationContext, newDocument.id, originalFile)
                                         }
                                     }
                                } else {
                                    val updated = checkNotNull(repository.appendDocumentText(documentId, extracted.text, isComplete = isComplete && !isPartial)) {
                                        "The partial reading was removed while importing."
                                    }
                                    setProgress(workDataOf("firstChunkDocumentId" to documentId,
                                        "importedCharCount" to updated.charCount,
                                        "readyThroughPage" to currentEnd, "totalPages" to totalPages))
                                }
                                currentStart = currentEnd + 1
                            }

                            return completeImport(title, documentId, originalCopyWarning, workDataOf("withoutText" to withoutText))
                        }
                    } finally {
                        managedPdf.close()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Once visible, the partial reading owns this job. A second
                    // extraction must not create a duplicate behind the user's back.
                    if (publishedDocumentId != null) throw e
                    Log.w("DocumentImportWorker", "PDF chunked extraction failed, falling back to generic extract", e)
                }
            }

            val extracted = DocumentExtractor.extract(
                context = applicationContext,
                uri = uri,
                displayName = title,
                pdfOptions = if (isPdf) pdfOptions.copy(includePageMarkers = true) else pdfOptions,
                textOptions = textOptions,
                pptxOptions = pptxOptions,
                foregroundBudgetMillis = null,
                onProgress = { done, total -> setProgress(workDataOf("readyThroughPage" to done, "totalPages" to total)) }
            )

            currentCoroutineContext().ensureActive()
            withoutText = !ReaderTextIndex.hasText(extracted.text)
            // A document that opens can still be looked at in Original View; a text file or a photo without words is of no use.
            if (withoutText && validated.format in setOf(ImportFormat.TEXT, ImportFormat.HTML, ImportFormat.IMAGE)) {
                showCompletionNotification("Import Failed", "No readable text was found in $title.")
                ImportOutcome.Rejected(workDataOf("error" to "No readable text was found."))
            } else {
                val detectedLanguage = LanguageDetector.detectLanguage(extracted.text)
                val newDocument = if (existingImport != null) {
                    checkNotNull(repository.updateDocumentText(existingImport.id, extracted.text,
                        partial = extracted.partial || isPartial, tableLayouts = extracted.tableLayouts)) { "The partial reading could not be resumed." }
                } else {
                    val (document, originalCopyError) = repository.createDocumentWithResult(
                        title = extracted.title,
                        text = if (withoutText) "" else extracted.text,
                        sourceLabel = extracted.sourceLabel,
                        originalUri = uri,
                        originalDisplayName = validated.name,
                        originalMimeType = validated.mimeType,
                        pageCount = extracted.pageCount,
                        partial = extracted.partial || isPartial,
                        language = detectedLanguage,
                        documentId = id.toString(),
                        tableLayouts = extracted.tableLayouts
                    )
                    originalCopyWarning = originalCopyError?.take(1024)
                    document
                }

                runCatching {
                    val originalFile = repository.originalFile(newDocument)
                    if (originalFile != null && originalFile.exists()) {
                        CoverExtractor.extractCoverFromFile(applicationContext, newDocument.id, originalFile)
                    }
                }

                completeImport(title, newDocument.id, originalCopyWarning, workDataOf("withoutText" to withoutText,
                    "skippedPictures" to extracted.skippedPictures, "picturePages" to extracted.picturePages,
                    // The page numbers go into WorkManager's small record, which 1,000 of them cannot fill.
                    "emptyPicturePages" to extracted.emptyPicturePages.take(1_000).toIntArray()))
            }
        } catch (e: CancellationException) {
            Log.d("DocumentImportWorker", "Import cancelled")
            throw e
        } catch (e: Exception) {
            Log.e("DocumentImportWorker", "Failed to import document", e)
            showCompletionNotification("Import Failed", "Could not import $title: ${e.message}")
            ImportOutcome.Rejected(workDataOf("error" to (e.message ?: "Extraction failed"), "partialDocumentId" to publishedDocumentId))
        }
    }

    private fun completeImport(title: String, documentId: String?, originalCopyWarning: String?, notes: Data): ImportOutcome.Imported {
        val headline = if (originalCopyWarning == null) "Import Complete" else "Reading added without its original"
        val outcome = ImportOutcome.Imported(documentId, originalCopyWarning, notes = notes)
        val detail = importNote(applicationContext, title, notes) ?: "$title has been added to your library."
        showCompletionNotification(headline, detail + originalCopyWarning?.let { " $it" }.orEmpty())
        return outcome
    }

    private fun showCompletionNotification(title: String, message: String) {
        val notificationManager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val intent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(applicationContext, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

        val notification = NotificationCompat.Builder(applicationContext, "import_channel")
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setSmallIcon(R.drawable.ic_stat_veritas)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        notificationManager.notify(notificationId + 1, notification)
    }

}
