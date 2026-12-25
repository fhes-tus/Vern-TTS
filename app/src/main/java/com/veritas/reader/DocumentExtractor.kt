package com.veritas.reader

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.provider.OpenableColumns
import android.text.Html
import androidx.core.graphics.createBitmap
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.yield
import java.io.File
import java.util.Locale
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.roundToInt
import android.graphics.Color as AndroidColor
import com.google.mlkit.vision.text.Text as MlText

data class PdfImportOptions(
    val startPage: Int? = null,
    val endPage: Int? = null,
    val cleanupRepeatedLines: Boolean = true,
    val removePageNumbers: Boolean = true,
    val repairHyphenation: Boolean = true,
    val includePageMarkers: Boolean = false,
    val forceOcr: Boolean = false,
    val preferOcrWhenLowText: Boolean = true,
    val extractionMode: String = "HTML with images",
    val removeTopPageNoise: Boolean = true,
    val removeBottomPageNoise: Boolean = true,
    val manualCropBeforeExtract: Boolean = false,
    val minWordGap: String = "0.1",
    val separateWordsOnFontChange: Boolean = true,
    val markPdfLinesForCanvas: Boolean = true,
    val forceFreshExtraction: Boolean = false,
    val cropRect: RectF? = null
) {
    fun normalized(pageCount: Int): PdfImportOptions {
        val safePageCount = pageCount.coerceAtLeast(1)
        val safeStart = (startPage ?: 1).coerceIn(1, safePageCount)
        val safeEnd = (endPage ?: safePageCount).coerceIn(safeStart, safePageCount)
        return copy(startPage = safeStart, endPage = safeEnd)
    }
}

object DocumentExtractor {
    const val DEFAULT_IMPORT_TIMEOUT_MS = 60_000L

    fun defaultPdfMemorySetting(context: Context): MemoryUsageSetting {
        val maxMemory = Runtime.getRuntime().maxMemory()
        // Allocate up to 25% of available JVM heap, clamped between 32MB and 128MB.
        // This ensures typical PDFs stay 100% in RAM with zero disk swapping,
        // while safely spilling giant or image-heavy PDFs to disk temp storage.
        val mainMemoryBytes = (maxMemory / 4).coerceIn(32L * 1024 * 1024, 128L * 1024 * 1024)
        return MemoryUsageSetting.setupMixed(mainMemoryBytes).apply {
            setTempDir(java.io.File(context.cacheDir, "pdfbox_temp").apply { mkdirs() })
        }
    }

    fun getPdfPageCount(context: Context, uri: Uri): Int {
        return runCatching {
            openPdfDocument(context, uri).use { it.pageCount }
        }.getOrDefault(0)
    }

    data class ManagedPdfDocument(
        val document: PDDocument,
        val pageCount: Int,
        private val tempFile: java.io.File? = null
    ) : java.io.Closeable {
        override fun close() {
            try {
                document.close()
            } finally {
                runCatching { tempFile?.delete() }
            }
        }
    }

    /**
     * Opens a PDF document and returns the ManagedPdfDocument (which holds the PDDocument,
     * total page count, and backing temporary file).
     * Caller MUST close the result via managedPdf.close() in a finally block.
     */
    fun openPdfDocument(context: Context, uri: Uri): ManagedPdfDocument {
        PDFBoxResourceLoader.init(context.applicationContext)
        val tempFile = java.io.File.createTempFile("temp_pdf_load_", ".pdf", context.cacheDir)
        try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                tempFile.outputStream().use { out ->
                    ResourceLimits.copy(stream, out, ResourceLimits.DOCUMENT_INPUT_BYTES)
                }
            } ?: throw IllegalStateException("Cannot open PDF URI")

            val document = try {
                PDDocument.load(tempFile, defaultPdfMemorySetting(context))
            } catch (e: com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException) {
                throw IllegalArgumentException("This PDF is password-protected. Please remove password protection before importing.", e)
            } catch (e: java.io.IOException) {
                if (e.message?.contains("password", ignoreCase = true) == true || e.message?.contains("encrypted", ignoreCase = true) == true) {
                    throw IllegalArgumentException("This PDF is password-protected or encrypted. Please remove password protection before importing.", e)
                }
                throw e
            }
            return ManagedPdfDocument(document, document.numberOfPages, tempFile)
        } catch (e: Exception) {
            runCatching { tempFile.delete() }
            throw e
        }
    }

    /**
     * Applies a crop rect to all pages of an already-open PDDocument.
     * Call once before chunked extraction begins.
     */
    fun applyCropRect(document: PDDocument, cropRect: RectF) {
        for (page in document.pages) {
            val mediaBox = page.mediaBox
            val cropX = mediaBox.lowerLeftX + cropRect.left * mediaBox.width
            val cropY = mediaBox.lowerLeftY + (1f - cropRect.bottom) * mediaBox.height
            val cropW = (cropRect.right - cropRect.left) * mediaBox.width
            val cropH = (cropRect.bottom - cropRect.top) * mediaBox.height
            page.cropBox = com.tom_roush.pdfbox.pdmodel.common.PDRectangle(cropX, cropY, cropW, cropH)
        }
    }

    /**
     * Extracts text from a chunk of pages in an already-open PDDocument.
     * Does NOT open or close the document.
     */
    internal suspend fun extractPdfChunk(
        context: Context,
        uri: Uri,
        document: PDDocument,
        totalPageCount: Int,
        displayName: String,
        options: PdfImportOptions,
        scan: PdfFileScan? = null
    ): ExtractedImport {
        coroutineContext.ensureActive()
        val normalizedOptions = options.normalized(totalPageCount)
        val startPage = normalizedOptions.startPage ?: 1
        val endPage = normalizedOptions.endPage ?: totalPageCount
        val selectedPageCount = (endPage - startPage + 1).coerceAtLeast(1)
        val diagnostics = mutableListOf<String>()

        val internalPdfTitle = runCatching { document.documentInformation?.title }.getOrNull()?.trim()
        val resolvedTitle = if (displayName.isNotBlank() && displayName != "Imported document" && displayName != "Imported Book" && !displayName.startsWith("Fetching Resource", ignoreCase = true)) {
            displayName
        } else if (!internalPdfTitle.isNullOrBlank() && !internalPdfTitle.equals("untitled", ignoreCase = true) && !internalPdfTitle.startsWith("Fetching Resource", ignoreCase = true)) {
            cleanDocumentTitle(internalPdfTitle)
        } else {
            displayName.ifBlank { "Imported document" }
        }

        if (normalizedOptions.forceOcr) {
            diagnostics.add("Forced OCR mode was used for this PDF import.")
            val ocr = extractPdfOcr(context, uri, normalizedOptions, null)
            val text = ocr.text.normalizeExtractedText().smartFormatPdfContent().let { MathText.beautify(it) }
            return ExtractedImport(
                title = resolvedTitle,
                text = text,
                sourceLabel = "PDF",
                note = (diagnostics + ocr.diagnostics).joinToString("\n").ifBlank { null },
                pageCount = selectedPageCount,
                partial = ocr.partial
            )
        }

        val pageNumbers = mutableListOf<Int>()
        val pageTexts = mutableListOf<String>()
        val read = mutableListOf<PdfPageText>()
        var partial = false

        for (pageNumber in startPage..endPage) {
            coroutineContext.ensureActive()
            pageNumbers.add(pageNumber)
            val page = extractPdfTextPage(context, uri, document, pageNumber, normalizedOptions, read)
            pageTexts.add(page.text)
            diagnostics.addAll(page.diagnostics)
            if (page.partial) { partial = true; break }
            yield()
        }

        yield()
        // A scanned page has no letters to read here, so no sentence can cross to it or from it.
        fun beside(number: Int, neighbour: PdfPageText?) = number.takeIf { scan != null && it in scan.pages && neighbour?.text?.isNotBlank() == true }
            ?.let { PdfPageTextExtractor.readPage(document, it) }
        val cleaned = PdfTextCleaner.cleanPages(pageTexts, pageNumbers, normalizedOptions, PdfPageContext(read.map { it.styles }, scan = scan,
            before = beside(startPage - 1, read.firstOrNull()), after = beside(endPage + 1, read.lastOrNull().takeIf { !partial })))

        if (normalizedOptions.cleanupRepeatedLines && cleaned.removedRepeatedLineCount > 0) {
            diagnostics.add("Removed ${cleaned.removedRepeatedLineCount} repeated header/footer line${if (cleaned.removedRepeatedLineCount == 1) "" else "s"}.")
        }
        if (normalizedOptions.removePageNumbers && cleaned.removedPageNumberCount > 0) {
            diagnostics.add("Removed ${cleaned.removedPageNumberCount} standalone page number${if (cleaned.removedPageNumberCount == 1) "" else "s"}.")
        }
        if (normalizedOptions.repairHyphenation && cleaned.joinedHyphenationCount > 0) {
            diagnostics.add("Joined ${cleaned.joinedHyphenationCount} hyphenated line break${if (cleaned.joinedHyphenationCount == 1) "" else "s"}.")
        }

        val extractedPageCount = pageTexts.size.coerceAtLeast(1)
        val averageCharsPerPage = cleaned.text.length / extractedPageCount
        if (normalizedOptions.preferOcrWhenLowText && (cleaned.text.isBlank() || averageCharsPerPage < 80)) {
            diagnostics.add("Very little extractable PDF text was found, so OCR was attempted.")
            val ocr = extractPdfOcr(context, uri, normalizedOptions, null)
            if (ocr.text.isNotBlank()) {
                val text = ocr.text.normalizeExtractedText().smartFormatPdfContent().let { MathText.beautify(it) }
                return ExtractedImport(
                    title = resolvedTitle,
                    text = text,
                    sourceLabel = "PDF",
                    note = (diagnostics + ocr.diagnostics).joinToString("\n").ifBlank { null },
                    pageCount = selectedPageCount,
                    partial = ocr.partial
                )
            }
            diagnostics.add("OCR did not find readable text.")
        }

        val text = cleaned.text.normalizeExtractedText().smartFormatPdfContent().let { MathText.beautify(it) }
        return ExtractedImport(
            title = resolvedTitle,
            text = text,
            sourceLabel = "PDF",
            note = diagnostics.joinToString("\n").ifBlank { null },
            pageCount = selectedPageCount,
            partial = partial
        )
    }

    /** A mixed PDF can have a scanned cover/page even when the book's average text count is high. */
    private suspend fun extractPdfTextPage(context: Context, uri: Uri, document: PDDocument, pageNumber: Int,
        options: PdfImportOptions, read: MutableList<PdfPageText>, deadlineMillis: Long? = null): ExtractionBody {
        val page = PdfPageTextExtractor.readPage(document, pageNumber)
        val direct = page.text
        read.add(page)
        if (direct.isNotBlank() || !options.preferOcrWhenLowText) return ExtractionBody(direct)
        fun hasImage(resources: com.tom_roush.pdfbox.pdmodel.PDResources?, depth: Int): Boolean {
            if (resources == null || depth > 3) return false
            return resources.xObjectNames.take(256).any { name ->
                when (val objectValue = runCatching { resources.getXObject(name) }.getOrNull()) {
                    is com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject -> true
                    is com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject -> hasImage(objectValue.resources, depth + 1)
                    else -> false
                }
            }
        }
        if (!hasImage(document.getPage(pageNumber - 1).resources, 0)) return ExtractionBody(direct)
        if (!hasImportTimeRemaining(deadlineMillis)) return ExtractionBody(direct, partial = true)
        val ocr = extractPdfOcr(context, uri, options.copy(startPage = pageNumber, endPage = pageNumber), deadlineMillis)
        return ocr.copy(text = ReaderTextIndex.stripInternalMarkers(ocr.text).trim(),
            diagnostics = if (ocr.text.isNotBlank()) listOf("OCR read image-only PDF page $pageNumber.") else ocr.diagnostics)
    }

    suspend fun extract(
        context: Context,
        uri: Uri,
        displayName: String,
        pdfOptions: PdfImportOptions = PdfImportOptions(),
        textOptions: TextImportOptions = TextImportOptions(),
        pptxOptions: PptxImportOptions = PptxImportOptions(),
        foregroundBudgetMillis: Long? = DEFAULT_IMPORT_TIMEOUT_MS,
        /** Pages that are pictures: how many were read, and of how many. */
        onProgress: suspend (Int, Int) -> Unit = { _, _ -> }
    ): ExtractedImport {
        coroutineContext.ensureActive()
        val validated = validateDocumentImport(context, uri)
        val sourceLabel = validated.format.sourceLabel

        val extracted = when (sourceLabel) {
            "OCR" -> extractImageOcr(context, uri)
            "PDF" -> extractPdf(context, uri, pdfOptions, foregroundBudgetMillis)
            "DOCX" -> withCopy(context, uri) { extractWord(context, it, onProgress) }
            "PPTX" -> withCopy(context, uri) { extractPptx(context, it, pptxOptions, onProgress) }
            "PPT" -> PptLegacyExtractor.extract(readAllBytes(context, uri))
            "EPUB" -> withCopy(context, uri) { extractBook(context, it, onProgress) }
            else -> extractPlainText(context, uri, textOptions, validated.format == ImportFormat.HTML, validated.name.ifBlank { displayName })
        }

        val text = extracted.text.normalizeExtractedText()
            .let { if (sourceLabel == "PDF") it.smartFormatPdfContent() else it }
            // Prettify equations once, at extraction, so every downstream consumer
            // (reader display, selection offsets, TTS) sees the same Unicode math.
            .let { MathText.beautify(it) }

        val baseNote = when (sourceLabel) {
            "PDF" -> "PDF text was extracted with the current import options. If very little text was found, OCR may have been attempted depending on your settings."
            "DOCX" -> "Word text was extracted, with lists, tables, notes and pictures. Comments and page layout are not included."
            "PPTX" -> buildString {
                append("PowerPoint slide text was extracted (titles, bullets, tables")
                if (pptxOptions.includeSpeakerNotes) append(", speaker notes")
                append(", SmartArt and chart values). Slide design is not included")
                if (pptxOptions.ocrSlideImages) append("; slides that are pictures of their text were read with OCR")
                append(". Use Open original for the visual deck.")
            }
            "EPUB" -> "EPUB spine text was extracted. DRM-protected books are not supported."
            "OCR" -> "OCR extracted text from this image-based file."
            else -> null
        }

        val note = buildList {
            baseNote?.let { add(it) }
            addAll(extracted.diagnostics)
        }.joinToString("\n").ifBlank { null }

        return ExtractedImport(
            title = displayName.ifBlank { "Imported document" },
            text = text,
            sourceLabel = sourceLabel,
            note = note,
            pageCount = extracted.pageCount,
            partial = extracted.partial,
            skippedPictures = extracted.skippedPictures,
            picturePages = extracted.picturePages,
            emptyPicturePages = extracted.emptyPicturePages,
            tableLayouts = extracted.tableLayouts
        )
    }

    /** Reads [document] again with the default choices, and of a PDF only the pages it was imported from. */
    internal suspend fun extractAgain(context: Context, original: Uri, document: SavedDocument, previousText: String,
        onProgress: suspend (Int, Int) -> Unit): ExtractedImport {
        if (validateDocumentImport(context, original).format != ImportFormat.PDF)
            return extract(context, original, document.title, foregroundBudgetMillis = null, onProgress = onProgress)
                // The classics are kept without the legal frame around the book.
                .let { if (document.sourceLabel == "Classic Book") it.copy(text = trimGutenbergFrame(it.text)) else it }
        return openPdfDocument(context, original).use { pdf ->
            val all = 1..pdf.pageCount
            val pages = importedPages(previousText)?.let { maxOf(it.first, 1)..minOf(it.last, pdf.pageCount) }?.takeUnless { it.isEmpty() } ?: all
            val scan = PdfFileScanner.scan(pdf.document, pages)
            val parts = mutableListOf<String>()
            for (batch in pages.chunked(25)) {
                onProgress(batch.first(), pages.last)
                parts += extractPdfChunk(context, original, pdf.document, pdf.pageCount, document.title,
                    PdfImportOptions(startPage = batch.first(), endPage = batch.last(), includePageMarkers = true), scan = scan).text.trim()
            }
            ExtractedImport(document.title, parts.filter { it.isNotEmpty() }.joinToString("\n\n"), "PDF", pageCount = pdf.pageCount)
        }
    }

    private suspend fun extractImageOcr(context: Context, uri: Uri): ExtractionBody {
        val importContext = coroutineContext
        val bitmap = OcrImageLoader.load(context, uri) { importContext.ensureActive() }
        val recognized = try {
            recognizeText(InputImage.fromBitmap(bitmap, 0))
        } finally { bitmap.recycle() }
        val text = formatRecognizedText(recognized)
        val diagnostics = buildList {
            add("OCR completed using on-device Latin-script text recognition.")
            add("Detected ${recognized.textBlocks.size} text block${if (recognized.textBlocks.size == 1) "" else "s"}.")
            if (text.length < 40) {
                add("Only a small amount of text was detected. Try a clearer, straighter, higher-resolution image if the result looks incomplete.")
            }
        }
        return ExtractionBody(text, diagnostics, pageCount = 1)
    }

    private suspend fun extractPdfOcr(
        context: Context,
        uri: Uri,
        options: PdfImportOptions = PdfImportOptions(),
        deadlineMillis: Long? = null
    ): ExtractionBody = kotlinx.coroutines.coroutineScope {
        val diagnostics = mutableListOf<String>()
        val output = StringBuilder()
        var partial = false
        var requestedPagesForResult = 0
        val descriptor = if (uri.scheme == "file") {
            try {
                val filePath = uri.path
                    ?: return@coroutineScope ExtractionBody("", listOf("Could not open PDF pages for OCR rendering."))
                android.os.ParcelFileDescriptor.open(java.io.File(filePath), android.os.ParcelFileDescriptor.MODE_READ_ONLY)
            } catch (e: Exception) {
                context.contentResolver.openFileDescriptor(uri, "r")
            }
        } else {
            context.contentResolver.openFileDescriptor(uri, "r")
        } ?: return@coroutineScope ExtractionBody("", listOf("Could not open PDF pages for OCR rendering."))

        descriptor.use { pfd ->
            val renderer = try {
                PdfRenderer(pfd)
            } catch (e: SecurityException) {
                return@coroutineScope ExtractionBody("", listOf("This PDF is password-protected or encrypted. Please remove password protection before running OCR."))
            } catch (e: Exception) {
                return@coroutineScope ExtractionBody("", listOf("Could not initialize PDF renderer for OCR: ${e.localizedMessage ?: "Unknown error"}"))
            }
            try {
                val normalizedOptions = options.normalized(renderer.pageCount)
                val startPage = normalizedOptions.startPage ?: 1
                val endPage = normalizedOptions.endPage ?: renderer.pageCount
                val requestedPages = (endPage - startPage + 1).coerceAtLeast(1)
                requestedPagesForResult = requestedPages
                val pagesToProcess = requestedPages.coerceAtMost(MAX_PDF_OCR_PAGES)
                if (requestedPages > MAX_PDF_OCR_PAGES) {
                    diagnostics.add("OCR was limited to $MAX_PDF_OCR_PAGES page${if (MAX_PDF_OCR_PAGES == 1) "" else "s"} from the selected range to protect memory and keep the app responsive.")
                    partial = true
                }

                val cacheKey = "ocr_" + uri.toString().hashCode().toString()
                val cacheDir = java.io.File(context.cacheDir, cacheKey)
                cacheDir.mkdirs()

                // Each OCR page holds a full-size page picture; phones with little memory do one at a time.
                val ocrSemaphore = kotlinx.coroutines.sync.Semaphore(if (AppMemory.lowRam) 1 else 3)
                // PdfRenderer has one page open at a time.
                val drawing = kotlinx.coroutines.sync.Mutex()

                val deferredResults = (0 until pagesToProcess).map { offset ->
                    coroutineContext.ensureActive()
                    val pageIndex = startPage - 1 + offset
                    val cacheFile = java.io.File(cacheDir, "page_${pageIndex}.txt")

                    if (cacheFile.exists()) {
                        kotlinx.coroutines.CompletableDeferred(pageIndex to cacheFile.readText(Charsets.UTF_8))
                    } else this@coroutineScope.async(kotlinx.coroutines.Dispatchers.Default) {
                        // The page is drawn only when its turn comes: 60 pages drawn at once ended the app.
                        ocrSemaphore.withPermit {
                        coroutineContext.ensureActive()
                        if (!hasImportTimeRemaining(deadlineMillis)) return@withPermit pageIndex to ""
                        val bitmap = drawing.withLock {
                            val page = renderer.openPage(pageIndex)
                            try {
                                renderPdfPage(page)
                            } finally {
                                page.close()
                            }
                        }

                        val croppedBitmap = if (options.cropRect != null) {
                            val r = options.cropRect
                            val left = (r.left * bitmap.width).toInt().coerceIn(0, bitmap.width - 1)
                            val top = (r.top * bitmap.height).toInt().coerceIn(0, bitmap.height - 1)
                            val right = (r.right * bitmap.width).toInt().coerceIn(left + 1, bitmap.width)
                            val bottom = (r.bottom * bitmap.height).toInt().coerceIn(top + 1, bitmap.height)
                            Bitmap.createBitmap(bitmap, left, top, right - left, bottom - top).also {
                                bitmap.recycle()
                            }
                        } else {
                            bitmap
                        }

                        try {
                            val recognized = recognizeText(InputImage.fromBitmap(croppedBitmap, 0))
                            val formatted = formatRecognizedText(recognized)
                            runCatching { cacheFile.writeText(formatted, Charsets.UTF_8) }
                            pageIndex to formatted
                        } finally {
                            croppedBitmap.recycle()
                        }
                        }
                    }
                }

                val results = deferredResults.awaitAll()
                var droppedPageCount = 0
                results.forEach { (pageIndex, pageText) ->
                    if (pageText.isNotBlank()) {
                        if (output.isNotBlank()) output.append("\n\n")
                        output.append(ReaderTextIndex.pageMarker(pageIndex + 1)).append('\n')
                        output.append(pageText)
                    } else {
                        val cacheFile = java.io.File(cacheDir, "page_${pageIndex}.txt")
                        if (!cacheFile.exists()) {
                            partial = true
                            droppedPageCount++
                        }
                    }
                }

                if (partial && !hasImportTimeRemaining(deadlineMillis)) {
                    diagnostics.add(
                        "$droppedPageCount page${if (droppedPageCount == 1) "" else "s"} ran out of time during OCR and will finish in the background, or can be re-imported with a smaller page range."
                    )
                }

                if (!partial) {
                    runCatching { cacheDir.deleteRecursively() }
                }
            } finally {
                renderer.close()
            }
        }

        if (output.isNotBlank()) {
            diagnostics.add("OCR extracted text from rendered PDF pages.")
        }
        ExtractionBody(output.toString(), diagnostics, pageCount = requestedPagesForResult, partial = partial)
    }

    private fun hasImportTimeRemaining(deadlineMillis: Long?): Boolean =
        deadlineMillis == null || System.currentTimeMillis() <= deadlineMillis

    private fun renderPdfPage(page: PdfRenderer.Page): Bitmap {
        val scale = (OCR_RENDER_TARGET_WIDTH.toFloat() / page.width.toFloat()).coerceIn(1.0f, 3.0f)
        val width = (page.width * scale).roundToInt().coerceAtLeast(1)
        val height = (page.height * scale).roundToInt().coerceAtLeast(1)
        val bitmap = createBitmap(width, height)
        Canvas(bitmap).drawColor(AndroidColor.WHITE)
        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        return bitmap
    }

    internal suspend fun recognizeText(image: InputImage): MlText {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        return try {
            // ML Kit's Task cannot be cancelled. Keep its pixels alive until it completes.
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                recognizer.process(image).awaitResult()
            }.also { coroutineContext.ensureActive() }
        } finally {
            recognizer.close()
        }
    }

    private fun formatRecognizedText(result: MlText): String {
        return result.textBlocks
            .sortedWith(compareBy<MlText.TextBlock> { it.boundingBox?.top ?: 0 }.thenBy { it.boundingBox?.left ?: 0 })
            .joinToString("\n\n") { block ->
                block.lines
                    .sortedWith(compareBy<MlText.Line> { it.boundingBox?.top ?: 0 }.thenBy { it.boundingBox?.left ?: 0 })
                    .joinToString("\n") { it.text }
            }
            .normalizeExtractedText()
    }

    private suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { continuation ->
        addOnSuccessListener { result ->
            if (continuation.isActive) continuation.resume(result)
        }
        addOnFailureListener { error ->
            if (continuation.isActive) continuation.resumeWithException(error)
        }
        addOnCanceledListener {
            if (continuation.isActive) continuation.resumeWithException(CancellationException("ML Kit OCR task was cancelled."))
        }
    }

    private val PARAGRAPH_SPLIT_REGEX = Regex("""\n\s*\n+""")
    private val NUMBERED_LIST_ITEM_REGEX = Regex("""^\d+\.""")

    internal fun normalizePlainTextParagraphs(raw: String): String {
        val clean = raw.replace("\r\n", "\n").replace('\r', '\n')
        val blocks = clean.split(PARAGRAPH_SPLIT_REGEX)
        val width = PlainTextLayout.width(clean)
        return blocks.mapNotNull { block ->
            val lines = block.lines().map { it.trim() }.filter { it.isNotBlank() }
            if (lines.isEmpty()) return@mapNotNull null

            val isTable = lines.all { it.startsWith("|") && it.endsWith("|") }
            val isList = lines.all { it.startsWith("•") || it.startsWith("-") || it.startsWith("*") || NUMBERED_LIST_ITEM_REGEX.containsMatchIn(it) }

            if (isTable || isList) {
                lines.joinToString("\n")
            } else if (width == null || lines.size > 2 && lines.dropLast(1).all { it.length < width - 15 }) {
                // Verse, addresses, code: the lines are the writer's own. Long ones are paragraphs.
                block.lines().map { it.trimEnd() }.filter { it.isNotEmpty() }
                    .reduce { text, line -> text + (if (line.length > 100 || text.length - text.lastIndexOf('\n') > 101) "\n\n" else "\n") + line }
            } else {
                val sb = StringBuilder()
                lines.forEachIndexed { idx, line ->
                    if (idx == 0) {
                        sb.append(line)
                    } else if (sb.endsWith("-") && line.firstOrNull()?.isLowerCase() == true) {
                        sb.deleteCharAt(sb.length - 1)
                        sb.append(line)
                    } else {
                        sb.append(" ").append(line)
                    }
                }
                sb.toString()
            }
        }.joinToString("\n\n").trim()
    }

    private fun extractPlainText(
        context: Context,
        uri: Uri,
        options: TextImportOptions,
        htmlish: Boolean,
        fileName: String = ""
    ): ExtractionBody {
        val bytes = readAllBytes(context, uri, ImportFilePolicy.byteLimit(ImportFormat.TEXT))
        if (bytes.isEmpty()) return ExtractionBody("")
        val decoded = TextImportDecoder.decode(bytes, options, isHtml = htmlish)
        ImportFilePolicy.validateText(decoded.text)
        if (fileName.substringAfterLast('.', "").lowercase(Locale.ROOT) in setOf("csv", "tsv")) PlainTextLayout.table(decoded.text)?.let { table ->
            val pages = PlainTextLayout.pages(table)
            return ExtractionBody(DocumentTextWriter.write(pages), decoded.diagnostics, pageCount = pages.size)
        }
        // Subtitles and Markdown lose their markup first (ImportTextCleanup), so it is not read aloud.
        val text = if (htmlish) htmlishToText(decoded.text)
            else normalizePlainTextParagraphs(ImportTextCleanup.forFile(fileName, decoded.text))
        return ExtractionBody(text, decoded.diagnostics)
    }

    private suspend fun extractPdf(
        context: Context,
        uri: Uri,
        options: PdfImportOptions = PdfImportOptions(),
        foregroundBudgetMillis: Long? = DEFAULT_IMPORT_TIMEOUT_MS
    ): ExtractionBody {
        PDFBoxResourceLoader.init(context.applicationContext)
        val managed = openPdfDocument(context, uri)
        val document = managed.document
        return try {
            val pageCount = document.numberOfPages.coerceAtLeast(1)
            val normalizedOptions = options.normalized(pageCount)
            val startPage = normalizedOptions.startPage ?: 1
            val endPage = normalizedOptions.endPage ?: pageCount
            val selectedPageCount = (endPage - startPage + 1).coerceAtLeast(1)
            val diagnostics = mutableListOf<String>()

            if (startPage != 1 || endPage != pageCount) {
                diagnostics.add("Imported selected PDF page range: $startPage–$endPage of $pageCount pages.")
            }
            if (normalizedOptions.extractionMode.isNotBlank()) {
                diagnostics.add("Import mode: ${normalizedOptions.extractionMode}.")
            }
            if (normalizedOptions.markPdfLinesForCanvas) {
                diagnostics.add("Canvas line marks are enabled for comparing extracted text with the original PDF view.")
            }
            if (normalizedOptions.cropRect != null) {
                diagnostics.add("Manual crop applied to the extraction area.")
                val r = normalizedOptions.cropRect
                for (page in document.pages) {
                    val mediaBox = page.mediaBox
                    val cropX = mediaBox.lowerLeftX + r.left * mediaBox.width
                    val cropY = mediaBox.lowerLeftY + (1f - r.bottom) * mediaBox.height
                    val cropW = (r.right - r.left) * mediaBox.width
                    val cropH = (r.bottom - r.top) * mediaBox.height
                    page.cropBox = com.tom_roush.pdfbox.pdmodel.common.PDRectangle(cropX, cropY, cropW, cropH)
                }
            }
            if (normalizedOptions.forceFreshExtraction) {
                diagnostics.add("Fresh extraction was requested for this import.")
            }

            val deadlineMillis = foregroundBudgetMillis?.let { System.currentTimeMillis() + it }

            if (normalizedOptions.forceOcr) {
                diagnostics.add("Forced OCR mode was used for this PDF import.")
                val ocr = extractPdfOcr(context, uri, normalizedOptions, deadlineMillis)
                return ExtractionBody(
                    text = ocr.text,
                    diagnostics = diagnostics + ocr.diagnostics,
                    pageCount = selectedPageCount,
                    partial = ocr.partial
                )
            }

            val pageNumbers = mutableListOf<Int>()
            val pageTexts = mutableListOf<String>()
            val read = mutableListOf<PdfPageText>()
            var partial = false

            for (pageNumber in startPage..endPage) {
                coroutineContext.ensureActive()
                if (deadlineMillis != null && pageTexts.isNotEmpty() && System.currentTimeMillis() >= deadlineMillis) {
                    partial = true
                    break
                }
                pageNumbers.add(pageNumber)
                val page = extractPdfTextPage(context, uri, document, pageNumber, normalizedOptions, read, deadlineMillis)
                pageTexts.add(page.text)
                diagnostics.addAll(page.diagnostics)
                if (page.partial) { partial = true; break }
                yield()
            }

            yield()
            val cleaned = PdfTextCleaner.cleanPages(pageTexts, pageNumbers, normalizedOptions, PdfPageContext(read.map { it.styles }, scan = PdfFileScanner.summarize(read)))
            if (partial) {
                diagnostics.add("Opened ${pageTexts.size} of $selectedPageCount selected PDF pages after the foreground import window. Vern will continue extracting the rest in the background.")
            }
            if (normalizedOptions.cleanupRepeatedLines && cleaned.removedRepeatedLineCount > 0) {
                diagnostics.add("Removed ${cleaned.removedRepeatedLineCount} repeated header/footer line${if (cleaned.removedRepeatedLineCount == 1) "" else "s"}.")
            }
            if (normalizedOptions.removePageNumbers && cleaned.removedPageNumberCount > 0) {
                diagnostics.add("Removed ${cleaned.removedPageNumberCount} standalone page number${if (cleaned.removedPageNumberCount == 1) "" else "s"}.")
            }
            if (normalizedOptions.repairHyphenation && cleaned.joinedHyphenationCount > 0) {
                diagnostics.add("Joined ${cleaned.joinedHyphenationCount} hyphenated line break${if (cleaned.joinedHyphenationCount == 1) "" else "s"}.")
            }
            if (normalizedOptions.includePageMarkers) {
                diagnostics.add("Inserted page markers into the imported text.")
            }

            val extractedPageCount = pageTexts.size.coerceAtLeast(1)
            val averageCharsPerPage = cleaned.text.length / extractedPageCount
            if (!partial && normalizedOptions.preferOcrWhenLowText && (cleaned.text.isBlank() || averageCharsPerPage < 80)) {
                diagnostics.add("Very little extractable PDF text was found in the selected range, so OCR was attempted on rendered PDF pages.")
                val ocr = extractPdfOcr(context, uri, normalizedOptions, deadlineMillis)
                if (ocr.text.isNotBlank()) {
                    return ExtractionBody(
                        text = ocr.text,
                        diagnostics = diagnostics + ocr.diagnostics,
                        pageCount = selectedPageCount,
                        partial = ocr.partial
                    )
                }
                diagnostics.add("OCR did not find readable text. The PDF may be low-resolution, handwritten, encrypted, or image quality may be too poor.")
            }
            ExtractionBody(cleaned.text, diagnostics, pageCount = selectedPageCount, partial = partial)
        } finally {
            managed.close()
        }
    }

    /**
     * DOCX text comes from [DocxDocumentParser] rather than a second XML walk of its own.
     * The original-document view already renders that parser's pages, so deriving the
     * reading text from the same parse is what makes a page marker mean the same page in
     * both views. Word stores no page boundaries in document.xml — the parser synthesises
     * them by block weight — so these numbers are arbitrary but, crucially, identical on
     * both sides.
     */
    internal fun extractDocx(file: File, parsed: DocxDocument = readMainText("Word") { DocxDocumentParser.parse(file, "") },
        pictureText: Map<Pair<Int, Int>, List<DocBlock>> = emptyMap()): ExtractionBody {
        if (parsed.damaged) throw DamagedDocumentException.mainText("Word")
        if (!parsed.readable) return ExtractionBody("", pageCount = parsed.totalPages)
        val pages = parsed.pages.map { page -> DocumentPage(page.pageNumber, page.blocks.flatMapIndexed { place, block ->
            listOf(docBlock(block)) + pictureText[page.pageNumber to place].orEmpty() } + page.notes.map { (label, text) -> DocBlock.Note(label, text) }) }
        return ExtractionBody(DocumentTextWriter.write(pages), pageCount = parsed.totalPages, skippedPictures = picturesTooLarge(file), tableLayouts = TableLayouts.write(pages))
    }

    private fun docBlock(block: DocxBlock): DocBlock = when (block) {
        is DocxBlock.Heading -> DocBlock.Heading(block.level, block.text)
        is DocxBlock.Paragraph -> DocBlock.Paragraph(block.text)
        is DocxBlock.Bullet -> DocBlock.ListItem(block.level, block.marker, block.text)
        is DocxBlock.Table -> DocBlock.Table(block.rows).also { it.layout = block.layout }
        is DocxBlock.Image -> DocBlock.Image(block.path)
    }

    private fun <T> readMainText(kind: String, read: () -> T): T = try { read() }
        catch (_: java.io.IOException) { throw DamagedDocumentException.mainText(kind) }
        catch (_: org.xml.sax.SAXException) { throw DamagedDocumentException.mainText(kind) }

    private fun picturesTooLarge(file: File): Int = OriginalArchiveEntries(file).tooLarge {
        it.substringAfterLast('.').lowercase(Locale.ROOT) in PICTURE_EXTENSIONS
    }

    /** The words on Word pages that hold nothing but pictures, as in a scanned document, by page and place on the page. */
    private suspend fun extractWord(context: Context, file: File, onProgress: suspend (Int, Int) -> Unit): ExtractionBody {
        val document = readMainText("Word") { DocxDocumentParser.parse(file, "") }
        val pages = document.pages.filter { page -> page.blocks.isNotEmpty() && page.blocks.all { it is DocxBlock.Image } }
        val pictures = pages.flatMap { page -> page.blocks.mapIndexed { place, block -> Triple(page.pageNumber, place, block as DocxBlock.Image) } }
        return withWordsOfPictures(context, file, pictures.map { (page, place, picture) -> Triple(page, place, picture.path) },
            { path -> pictures.first { it.third.path == path }.third.imageBytes }, onProgress) { extractDocx(file, document, it) }
    }

    /** [pictures]: page, place on the page and path of every picture that stands on a page without text. */
    private suspend fun withWordsOfPictures(context: Context, file: File, pictures: List<Triple<Int, Int, String>>, load: (String) -> ByteArray?,
        onProgress: suspend (Int, Int) -> Unit, write: (Map<Pair<Int, Int>, List<DocBlock>>) -> ExtractionBody): ExtractionBody {
        val jobs = pictures.map { (page, place, path) -> PictureScanner.Job("${page}_$place", page, listOf(PlacedPicture(path, SlideBox.WHOLE)), null) }
        val seen = PictureScanner.scanAll(context.cacheDir, file, jobs, onProgress) { PictureScanner.scan(it.pictures, it.aspectRatio, load) }
        val blocks = pictures.associate { (page, place, _) -> (page to place) to PictureText.merge(emptyList(), seen["${page}_$place"].orEmpty()).map {
            if (it is DocBlock.Title) DocBlock.Heading(2, it.text) else it
        } }.filterValues { it.isNotEmpty() }
        val read = blocks.keys.map { it.first }.toSet()
        return write(blocks).copy(picturePages = read.size, emptyPicturePages = pictures.map { it.first }.distinct() - read)
    }

    private suspend fun extractPptx(
        context: Context,
        file: File,
        options: PptxImportOptions,
        onProgress: suspend (Int, Int) -> Unit
    ): ExtractionBody {
        val deck = readMainText("PowerPoint") { PptxExtractor.parseDeck(file, includeSpeakerNotes = options.includeSpeakerNotes) }
        if (deck.damaged) throw DamagedDocumentException.mainText("PowerPoint")
        if (deck.slides.isEmpty()) {
            return ExtractionBody("", listOf("No slides were found in this presentation."))
        }
        val jobs = if (options.ocrSlideImages) PptxExtractor.pictureSlides(deck).map { slide ->
            PictureScanner.Job("${slide.number}", slide.number, slide.placement?.pictures.orEmpty(), deck.aspectRatio)
        } else emptyList()
        val seen = PictureScanner.scanAll(context.cacheDir, file, jobs, onProgress) { PictureScanner.scan(it.pictures, it.aspectRatio) { path -> deck.media[path] } }
        val lines = PictureText.withoutRepeats(jobs.map { seen[it.key].orEmpty() })
        val read = jobs.indices.associate { jobs[it].page to lines[it] }
        return ExtractionBody(
            text = PptxExtractor.renderDeckText(PptxExtractor.withPictureText(deck, read), autoPunctuate = options.autoPunctuate),
            pageCount = deck.slideCount,
            picturePages = read.count { it.value.isNotEmpty() },
            emptyPicturePages = jobs.filter { seen[it.key].isNullOrEmpty() }.map { it.page },
            skippedPictures = picturesTooLarge(file),
            tableLayouts = PptxExtractor.tableLayouts(deck)
        )
    }

    /**
     * EPUB text comes from [EpubDocumentParser] rather than a second spine walk of its own,
     * so a `[[VERITAS_PAGE:n]]` marker refers to the same chapter the original-document view
     * is showing. The parser numbers chapters contiguously from 1 and only counts chapters
     * that actually produced paragraphs, so marker numbers and chapter indices cannot drift.
     */
    internal fun extractEpub(file: File, book: EpubBook = readMainText("EPUB") { EpubDocumentParser.parse(file, "") },
        pictureText: Map<Pair<Int, Int>, List<DocBlock>> = emptyMap()): ExtractionBody {
        if (book.damaged) throw DamagedDocumentException.mainText("EPUB")
        if (!book.readable) return ExtractionBody("")
        val text = book.chapters.map { chapter ->
            chapter.number to if (pictureText.keys.none { it.first == chapter.number }) chapter.text
                else EpubDocumentParser.text(chapter.blocks.flatMapIndexed { place, block -> listOf(block) + pictureText[chapter.number to place].orEmpty() })
        }.filter { it.second.isNotBlank() }.joinToString("\n\n") { (number, text) -> ReaderTextIndex.pageMarker(number) + "\n" + text }
        return ExtractionBody(text, pageCount = book.totalChapters, skippedPictures = picturesTooLarge(file),
            tableLayouts = TableLayouts.write(book.chapters.map { DocumentPage(it.number, it.blocks) }))
    }

    /** Chapters that hold nothing but pictures, as in a scanned book, take their text from the pictures. */
    private suspend fun extractBook(context: Context, file: File, onProgress: suspend (Int, Int) -> Unit): ExtractionBody {
        val book = readMainText("EPUB") { EpubDocumentParser.parse(file, "") }
        val pictures = book.chapters.filter { chapter -> chapter.blocks.isNotEmpty() && chapter.blocks.all { it is DocBlock.Image } }
            .flatMap { chapter -> chapter.blocks.mapIndexed { place, block -> Triple(chapter.number, place, (block as DocBlock.Image).path) } }
        val sources = book.chapters.flatMap { pageSources(book, it.number) }.associateBy { it.path }
        return withWordsOfPictures(context, file, pictures, { sources[it]?.load?.invoke() }, onProgress) { extractEpub(file, book, it) }
    }

    private fun convertHtmlTablesToMarkdown(html: String): String {
        val tableRegex = Regex("(?is)<table\\b[^>]*>(.*?)</table>")
        return tableRegex.replace(html) { tableMatch ->
            val tableContent = tableMatch.groupValues[1]
            val trRegex = Regex("(?is)<tr\\b[^>]*>(.*?)</tr>")
            val rows = mutableListOf<List<String>>()
            trRegex.findAll(tableContent).forEach { trMatch ->
                val trContent = trMatch.groupValues[1]
                val cellRegex = Regex("(?is)<(td|th)\\b[^>]*>(.*?)</\\1>")
                val cells = cellRegex.findAll(trContent).map { cellMatch ->
                    val rawCell = cellMatch.groupValues[2]
                        .replace(Regex("<[^>]+>"), " ")
                        .replace(Regex("\\s+"), " ")
                        .trim()
                    decodeHtmlEntities(rawCell)
                }.toList()
                if (cells.isNotEmpty() && cells.any { it.isNotBlank() }) {
                    rows.add(cells)
                }
            }
            if (rows.isEmpty()) ""
            else {
                val colCount = rows.maxOf { it.size }
                val header = "| " + rows.first().joinToString(" | ") + " |"
                val separator = "| " + List(colCount) { "---" }.joinToString(" | ") + " |"
                val body = rows.drop(1).map { row ->
                    val padded = if (row.size < colCount) row + List(colCount - row.size) { "" } else row
                    "| " + padded.joinToString(" | ") + " |"
                }
                "\n\n" + (listOf(header, separator) + body).joinToString("\n") + "\n\n"
            }
        }
    }

    private fun htmlishToText(html: String): String {
        val withTables = convertHtmlTablesToMarkdown(ImportTextCleanup.htmlBeforeTags(html))
        val withoutNoise = withTables
            .replace(Regex("(?is)<(script|style|svg|math)[^>]*>.*?</\\1>"), " ")
            .replace(Regex("(?i)<br\\s*/?>"), "\n")
            .replace(Regex("(?i)</(p|div|section|article|blockquote|li|h[1-6]|tr)>"), "\n\n")
            .replace(Regex("<[^>]+>"), " ")
        return decodeHtmlEntities(withoutNoise)
    }

    private fun decodeHtmlEntities(text: String): String {
        return runCatching {
            Html.fromHtml(text.replace("\n", "___NEWLINE___"), Html.FROM_HTML_MODE_LEGACY).toString()
                .replace("___NEWLINE___", "\n")
        }.getOrDefault(text)
    }

    /** Zip files are read from a copy on disk: the parts that hold no text, such as a video, are then never opened. */
    private inline fun <T> withCopy(context: Context, uri: Uri, read: (File) -> T): T {
        val copy = File.createTempFile("import_", ".zip", context.cacheDir)
        try {
            requireNotNull(context.contentResolver.openInputStream(uri)) { "The file could not be opened." }.use { input ->
                copy.outputStream().use { ResourceLimits.copy(input, it, ResourceLimits.DOCUMENT_INPUT_BYTES) }
            }
            return read(copy)
        } finally { copy.delete() }
    }

    private fun readAllBytes(context: Context, uri: Uri, limit: Long = ResourceLimits.DOCUMENT_INPUT_BYTES): ByteArray {
        context.contentResolver.openInputStream(uri).use { stream ->
            return stream?.let { ResourceLimits.read(it, limit) } ?: ByteArray(0)
        }
    }

    private const val OCR_RENDER_TARGET_WIDTH = 1600
    private val PICTURE_EXTENSIONS = setOf("png", "jpg", "jpeg", "gif", "webp", "bmp", "emf", "wmf", "tif", "tiff", "svg")
    private const val MAX_PDF_OCR_PAGES = 150 // Increased to support longer scanned documents
}

data class ExtractionBody(
    val text: String,
    val diagnostics: List<String> = emptyList(),
    val pageCount: Int = 0,
    val partial: Boolean = false,
    /** Pictures over the size limit; the text is complete without them. */
    val skippedPictures: Int = 0,
    /** Pages that are pictures of their text: how many were read, and the numbers of those that gave nothing. */
    val picturePages: Int = 0,
    val emptyPicturePages: List<Int> = emptyList(),
    /** How the document draws its tables, see [TableLayouts]. */
    val tableLayouts: String = ""
)

private val MULTI_SPACE_3_REGEX = Regex(" {3,}")
private val MULTI_NEWLINE_4_REGEX = Regex("\n{4,}")
private val MULTI_NEWLINE_3_REGEX = Regex("\n{3,}")
private val PDF_CHAPTER_OR_SECTION_REGEX = Regex("""^(CHAPTER|Chapter|PROLOGUE|Prologue|EPILOGUE|Epilogue|INTRODUCTION|Introduction|PREFACE|Preface|PART|Part|BOOK|Book|SECTION|Section|ACT|Act|SCENE|Scene)\b.*""", RegexOption.IGNORE_CASE)
private val PDF_NUMBERED_HEADING_REGEX = Regex("""^\d+(\.\d+)*\s+[A-Z0-9].*""")
private val EPOCH_PREFIX_REGEX = Regex("""^\d{6,}[_\-\s.]+""")
private val OCEAN_PDF_WRAPPED_REGEX = Regex("""(?i)[/_(\[]?OceanofPDF(\.com)?[/_\])]?""")
private val OCEAN_PDF_WORD_REGEX = Regex("""(?i)\bOceanofPDF(\.com)?\b""")
private val PDF_EPUB_BRACKET_REGEX = Regex("""(?i)\[(PDF|EPUB)\]""")
private val PDF_EPUB_PAREN_REGEX = Regex("""(?i)\((PDF|EPUB)\)""")
private val DOWNLOAD_WORD_REGEX = Regex("""(?i)\bDownload\b""")
private val COPY_COUNTER_REGEX = Regex("""\s*[_\-]?\(\d+\)$""")
private val COPY_DASH_REGEX = Regex("""\s*-\s*Copy$""", RegexOption.IGNORE_CASE)
private val MULTI_SPACE_2_REGEX = Regex("""\s{2,}""")

fun String.normalizeExtractedText(): String {
    return replace('\u00A0', ' ')
        .replace(SpeechPunctuation.spacedEllipsis, "…")
        .replace("\r\n", "\n")
        .replace('\r', '\n')
        .split('\n')
        .joinToString("\n") { line ->
            val expanded = line.replace("\t", "    ")
            val leadingSpaces = expanded.takeWhile { it == ' ' }.length.coerceAtMost(16)
            val leadingIndent = " ".repeat(leadingSpaces)
            val body = expanded
                .drop(leadingSpaces)
                // Code, stored between backticks, means its spaces.
                .let { if (it.startsWith('`')) it else it.replace(MULTI_SPACE_3_REGEX, "  ") }
                .trimEnd()
            if (body.isBlank()) {
                ""
            } else {
                "$leadingIndent${body.trimStart()}"
            }
        }
        .replace(MULTI_NEWLINE_4_REGEX, "\n\n\n")
        .trim()
}

fun String.smartFormatPdfContent(): String {
    val lines = this.split('\n')
    val formatted = mutableListOf<String>()

    lines.forEachIndexed { index, line ->
        val trimmed = line.trim()
        if (trimmed.isEmpty()) {
            if (formatted.isNotEmpty() && formatted.last().isNotBlank()) {
                formatted.add("")
            }
            return@forEachIndexed
        }

        if (trimmed.startsWith("[[VERITAS_") || trimmed.contains("VERITAS_PAGE", ignoreCase = true) || trimmed.contains("veritas page", ignoreCase = true)) {
            formatted.add(trimmed)
            return@forEachIndexed
        }

        val isExplicitHeader = trimmed.startsWith("#")
        val prevLine = lines.getOrNull(index - 1)?.trim().orEmpty()
        val nextLine = lines.getOrNull(index + 1)?.trim().orEmpty()

        val prevEndsTerminal = prevLine.isEmpty() ||
            prevLine.startsWith("#") ||
            PDF_CHAPTER_OR_SECTION_REGEX.matches(prevLine) ||
            prevLine.lastOrNull() in listOf('.', '!', '?', ':', '"', '”', '’', '\'')
        val nextStartsLower = nextLine.firstOrNull()?.isLowerCase() == true

        val isMiddleOfSentence = !prevEndsTerminal || nextStartsLower

        val isExplicitChapterOrSection = PDF_CHAPTER_OR_SECTION_REGEX.matches(trimmed) ||
            PDF_NUMBERED_HEADING_REGEX.matches(trimmed)

        // Only convert to heading if it is an explicit chapter/section label,
        // or an isolated all-caps header surrounded by blank lines. Never convert normal lines based on title-casing words.
        val isIsolatedHeader = !PdfTextCleaner.isLineToFillIn(trimmed) && prevLine.isEmpty() && nextLine.isEmpty() && trimmed.length in 4..45 &&
            trimmed.filter { it.isLetter() }.length >= 4 && trimmed.filter { it.isLetter() }.all { it.isUpperCase() } &&
            !trimmed.endsWith(".") && !trimmed.endsWith(",") && !trimmed.endsWith(";")

        // "2 In the second part of this study we measured …." is a sentence.
        val runsOn = trimmed.length > 90 || PdfTextCleaner.endsLikeSentence(trimmed)

        val isChapterOrTopic = !isMiddleOfSentence && !runsOn && (isExplicitChapterOrSection || isIsolatedHeader)

        if (isChapterOrTopic && !isExplicitHeader) {
            if (formatted.isNotEmpty() && formatted.last().isNotBlank()) {
                formatted.add("")
            }
            formatted.add("## $trimmed")
            formatted.add("")
        } else {
            formatted.add(line.trimEnd())
        }
    }

    return formatted.joinToString("\n")
        .replace(MULTI_NEWLINE_3_REGEX, "\n\n")
        .trim()
}

/**
 * Turns a raw file name into something worth showing as a title.
 *
 * Downloads and shares arrive as things like
 * "1741927936_Good_Vibes,_Good_Life_(Vex_King)_(1).pdf", and that string was
 * being used verbatim as the reading's title everywhere in the app.
 *
 * Drops the extension, a leading epoch/id prefix, a trailing copy counter, and
 * separator underscores/dots. Deliberately conservative: anything it cannot
 * confidently improve is returned unchanged, and it never returns blank.
 */
fun cleanDocumentTitle(fileName: String): String {
    val withoutExtension = fileName.trim().let { name ->
        val dot = name.lastIndexOf('.')
        // Only strip a plausible extension, not the dot in "Vol. 2".
        if (dot > 0 && name.length - dot in 2..6 && name.drop(dot + 1).all { it.isLetterOrDigit() }) {
            name.take(dot)
        } else {
            name
        }
    }

    var title = withoutExtension
        // "1741927936_Good_Vibes" / "20260802-notes" — a long digit run up front is
        // a timestamp or export id, never part of the title.
        .replace(EPOCH_PREFIX_REGEX, "")
        // OceanofPDF download prefixes/suffixes/tags with any wrapping slashes, brackets, or delimiters
        .replace(OCEAN_PDF_WRAPPED_REGEX, "")
        .replace(OCEAN_PDF_WORD_REGEX, "")
        .replace(PDF_EPUB_BRACKET_REGEX, "")
        .replace(PDF_EPUB_PAREN_REGEX, "")
        .replace(DOWNLOAD_WORD_REGEX, "")
        // "report (1)" / "report(2)" / "report - Copy" — download de-duplication.
        .replace(COPY_COUNTER_REGEX, "")
        .replace(COPY_DASH_REGEX, "")

    // Underscores are separators in file names but never in prose.
    if (title.contains('_')) title = title.replace('_', ' ')
    // Same for dot-separated names, but only when there are no spaces already.
    if (!title.contains(' ') && title.count { it == '.' } >= 2) title = title.replace('.', ' ')

    title = title.replace(MULTI_SPACE_2_REGEX, " ")
        .trim()
        .trim('-', '_', '.', ' ', '/', '\\', ':', '|', '•')

    if (title.equals("Fetching Resource", ignoreCase = true) ||
        title.equals("Fetching Resource...", ignoreCase = true) ||
        title.isBlank()) {
        return "Imported document"
    }

    return title
}

fun getDisplayName(context: Context, uri: Uri): String {
    val fallback = uri.lastPathSegment?.substringAfterLast('/') ?: "Imported text"
    return runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null).use { cursor ->
            if (cursor != null && cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                // Cursor.getString is a platform type and IS null for some share
                // providers (crash report 2026-07-05: NPE in prepareImport when a
                // file was shared into Veritas). Never let that null escape.
                if (index >= 0) cursor.getString(index) ?: fallback else fallback
            } else {
                fallback
            }
        }
    }.getOrDefault(fallback)
}
