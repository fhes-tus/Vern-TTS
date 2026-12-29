package com.veritas.reader

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * On-demand image provider for reader pages.
 * Retrieves inline illustrations and diagrams corresponding to a specific page
 * from the original document storage (EPUB chapters, DOCX pages, PPTX slides)
 * and caches decoded bitmaps in memory.
 */
internal data class DocumentPageMedia(val pictures: List<PagePicture>, val followingTexts: List<String?> = emptyList())

internal enum class PictureProblem { NOT_DRAWABLE, DAMAGED }

/** A picture at the size a page shows it. [width] and [height] are its own, [description] is what the file says it shows. */
internal data class PagePicture(val bitmap: Bitmap?, val width: Int, val height: Int, val description: String, val problem: PictureProblem? = null)

/** Read every [sample]th pixel, then bring the result to [width] by [height]. */
internal data class DecodeSize(val sample: Int, val width: Int, val height: Int) {
    companion object {
        fun toFit(width: Int, height: Int, maxWidth: Int, maxHeight: Int): DecodeSize {
            val scale = minOf(1f, maxWidth.toFloat() / width, maxHeight.toFloat() / height)
            var sample = 1
            while (1f / (sample * 2) >= scale) sample *= 2
            return DecodeSize(sample, Math.round(width * scale).coerceAtLeast(1), Math.round(height * scale).coerceAtLeast(1))
        }
        fun within(width: Int, height: Int, maxPixels: Long): DecodeSize {
            var sample = 1
            while (width.toLong() * height / (sample.toLong() * sample) > maxPixels) sample *= 2
            return DecodeSize(sample, width / sample, height / sample)
        }
    }
}

internal object DocumentPageImageLoader {

    private val loaderMutex = Mutex()
    private val clearParsedPdf = java.util.concurrent.atomic.AtomicBoolean(false)
    // One parsed source avoids reopening a large PDF for each new reader page.
    // All access and eviction run under loaderMutex, including closing PDFBox.
    private val parsedPdfCache = object : LruCache<String, com.tom_roush.pdfbox.pdmodel.PDDocument>(1) {
        override fun entryRemoved(evicted: Boolean, key: String, oldValue: com.tom_roush.pdfbox.pdmodel.PDDocument, newValue: com.tom_roush.pdfbox.pdmodel.PDDocument?) {
            if (oldValue !== newValue) runCatching { oldValue.close() }
        }
    }
    private val maxCacheSize = (Runtime.getRuntime().maxMemory() / 20).toInt().coerceIn(4 * 1024 * 1024, 20 * 1024 * 1024)

    private val bitmapCache = object : LruCache<String, DocumentPageMedia>(maxCacheSize) {
        override fun sizeOf(key: String, value: DocumentPageMedia): Int {
            // Empty pages also consume cache space. Keep geometry and pixels under
            // one eviction policy so cached images never lose their anchors.
            return 256 + value.pictures.sumOf { it.bitmap?.byteCount ?: 0 } +
                value.followingTexts.sumOf { (it?.length ?: 0) * 2 }
        }
    }

    private val epubBookCache = object : LruCache<String, EpubBook>(4) {}
    private val docxDocCache = object : LruCache<String, DocxDocument>(4) {}
    private val pptxDeckCache = object : LruCache<String, PptxDeck>(4) {}

    private data class CachedDocInfo(
        val savedDoc: SavedDocument,
        val originalFile: java.io.File?,
        val originalUri: android.net.Uri,
        val isPdf: Boolean,
        val isImage: Boolean,
        val isPresentation: Boolean,
        val isEpub: Boolean,
        val isDocx: Boolean
    )
    private val docInfoCache = object : LruCache<String, CachedDocInfo>(8) {}

    fun getCachedPageMedia(documentId: String, pageNumber: Int): DocumentPageMedia? =
        bitmapCache.get(cacheKey(documentId, pageNumber))

    suspend fun loadPageMedia(
        context: Context,
        repository: DocumentRepository,
        documentId: String,
        pageNumber: Int
    ): DocumentPageMedia = withContext(Dispatchers.IO) {
        runCatching {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
        }
        val key = cacheKey(documentId, pageNumber)
        bitmapCache.get(key)?.let { return@withContext it }

        loaderMutex.withLock {
            bitmapCache.get(key)?.let { return@withLock it }
            val screen = context.resources.displayMetrics
            val across = minOf(screen.widthPixels, screen.heightPixels).coerceAtMost(if (AppMemory.lowRam) 720 else 1440)
            val media = withPictures(context, repository, documentId, pageNumber,
                files = { sources -> DocumentPageMedia(sources.map { source -> picture(source) { width, height -> DecodeSize.toFit(width, height, across, maxOf(screen.widthPixels, screen.heightPixels) * 2 / 3) } }) },
                pdf = { document, page, uri -> PdfIllustrationExtractor.extract(document, page, across) { cutOut(context, uri, page, it, across) }.let { found ->
                    DocumentPageMedia(found.map { PagePicture(it.bitmap, it.width, it.height, "") }, found.map { it.followingText })
                } }) ?: DocumentPageMedia(emptyList())
            media.also { bitmapCache.put(key, it) }
        }
    }

    /** Picture [index] of a page as large as [maxPixels] allows, for looking at it alone. Not kept in memory here. */
    suspend fun loadFullPicture(context: Context, repository: DocumentRepository, documentId: String, pageNumber: Int, index: Int,
        maxPixels: Long = if (AppMemory.lowRam) 4_000_000 else 8_000_000): Bitmap? = withContext(Dispatchers.IO) {
        loaderMutex.withLock {
            withPictures(context, repository, documentId, pageNumber,
                files = { sources -> sources.getOrNull(index)?.let { source -> picture(source) { width, height -> DecodeSize.within(width, height, maxPixels) }.bitmap } },
                pdf = { document, page, uri -> 
                    val longest = kotlin.math.sqrt(maxPixels.toDouble()).toInt().coerceAtMost(2_000)
                    PdfIllustrationExtractor.extract(document, page, longest, only = index) { cutOut(context, uri, page, it, longest) }.firstOrNull()?.bitmap
                })
        }
    }

    /** The pictures of a page: from an opened PDF with [pdf], from any other file with [files]. Null when the file cannot be read. Call it under [loaderMutex]. */
    private suspend fun <T> withPictures(context: Context, repository: DocumentRepository, documentId: String, pageNumber: Int,
        files: (List<PageSource>) -> T, pdf: suspend (com.tom_roush.pdfbox.pdmodel.PDDocument, Int, android.net.Uri) -> T): T? {
            if (clearParsedPdf.getAndSet(false)) parsedPdfCache.evictAll()
            val docInfo = docInfoCache.get(documentId) ?: run {
                val savedDoc = repository.findDocument(documentId) ?: return null
                val originalFile = repository.originalFile(savedDoc)
                val originalUri = repository.originalUri(savedDoc) ?: originalFile?.let { android.net.Uri.fromFile(it) } ?: return null

                val isPdf = detectIsPdf(savedDoc, repository, context)
                val isImage = detectIsImage(savedDoc, repository, context, isPdf)
                val isPresentation = detectIsPresentation(savedDoc, isPdf, isImage)
                val isEpub = detectIsEpub(savedDoc, isPdf, isImage, isPresentation)
                val isDocx = detectIsDocx(savedDoc, isPdf, isImage, isPresentation, isEpub)

                CachedDocInfo(savedDoc, originalFile, originalUri, isPdf, isImage, isPresentation, isEpub, isDocx).also {
                    docInfoCache.put(documentId, it)
                }
            }

            val savedDoc = docInfo.savedDoc
            val originalFile = docInfo.originalFile
            val originalUri = docInfo.originalUri
            val isPdf = docInfo.isPdf
            val isPresentation = docInfo.isPresentation
            val isEpub = docInfo.isEpub
            val isDocx = docInfo.isDocx

        try {
            return when {
                isEpub -> {
                    val book = epubBookCache.get(documentId) ?: runCatching {
                        loadEpubBook(context, originalUri, savedDoc.title).also {
                            epubBookCache.put(documentId, it)
                        }
                    }.getOrNull()

                    book?.let { files(pageSources(it, pageNumber)) }
                }
                isDocx -> {
                    val doc = docxDocCache.get(documentId) ?: runCatching {
                        loadDocxDocument(context, originalUri, savedDoc.title).also {
                            docxDocCache.put(documentId, it)
                        }
                    }.getOrNull()

                    doc?.let { files(pageSources(it, pageNumber)) }
                }
                isPdf -> {
                    if (!com.tom_roush.pdfbox.android.PDFBoxResourceLoader.isReady()) {
                        com.tom_roush.pdfbox.android.PDFBoxResourceLoader.init(context)
                    }
                    val memorySetting = com.tom_roush.pdfbox.io.MemoryUsageSetting.setupMixed(10L * 1024 * 1024).apply {
                        setTempDir(java.io.File(context.cacheDir, "pdfbox_temp").apply { mkdirs() })
                    }
                    val sourceKey = "$documentId:${originalFile?.length()}:${originalFile?.lastModified()}:$originalUri"
                    val doc = parsedPdfCache.get(sourceKey) ?: run {
                        val loaded = if (originalFile != null && originalFile.exists()) {
                            com.tom_roush.pdfbox.pdmodel.PDDocument.load(originalFile, memorySetting)
                        } else {
                            context.contentResolver.openInputStream(originalUri)?.use { stream ->
                                com.tom_roush.pdfbox.pdmodel.PDDocument.load(stream, memorySetting)
                            }
                        }
                        loaded?.also { parsedPdfCache.put(sourceKey, it) }
                    }
                    doc?.let { pdDoc ->
                        val pageIdx = (pageNumber - 1).coerceIn(0, pdDoc.numberOfPages - 1)
                        pdf(pdDoc, pageIdx + 1, originalUri)
                    }
                }
                isPresentation -> {
                    val deck = pptxDeckCache.get(documentId) ?: runCatching {
                        loadPresentationDeck(context, originalUri, savedDoc).also {
                            pptxDeckCache.put(documentId, it)
                        }
                    }.getOrNull()

                    deck?.let { files(pageSources(it, pageNumber)) }
                }
                else -> null
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Gracefully ignore corrupt or missing media entries
            return null
        }
    }

    /** The part [box] of a PDF page, drawn [longest] pixels long. */
    private fun cutOut(context: Context, uri: android.net.Uri, page: Int, figure: PdfLineBox, longest: Int): Bitmap? = runCatching {
        // The boxes of letters are a little smaller than the letters.
        val box = PdfLineBox(figure.left - 4f, figure.top - 4f, figure.right + 4f, figure.bottom + 4f)
        context.contentResolver.openFileDescriptor(uri, "r")!!.use { file ->
            android.graphics.pdf.PdfRenderer(file).use { renderer -> renderer.openPage(page - 1).use { source ->
                val scale = longest / maxOf(box.right - box.left, box.bottom - box.top)
                val bitmap = Bitmap.createBitmap(((box.right - box.left) * scale).toInt().coerceAtLeast(1), ((box.bottom - box.top) * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(android.graphics.Color.WHITE)
                source.render(bitmap, null, android.graphics.Matrix().apply { setTranslate(-box.left, -box.top); postScale(scale, scale) }, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bitmap.setHasAlpha(false)
                bitmap
            } }
        }
    }.getOrNull()

    private val drawings = setOf("emf", "wmf", "emz", "wmz", "svg", "svgz")

    /** A picture that cannot be read keeps its place in the list, so the ones after it keep their numbers. */
    private fun picture(source: PageSource, size: (Int, Int) -> DecodeSize): PagePicture {
        fun without(problem: PictureProblem) = PagePicture(null, 0, 0, source.description, problem)
        if (source.path.substringAfterLast('.').lowercase() in drawings) return without(PictureProblem.NOT_DRAWABLE)
        return try {
            val bytes = source.load()
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return without(PictureProblem.DAMAGED)
            val crop = source.crop ?: SlideBox.WHOLE
            val width = (crop.width * bounds.outWidth).toInt().coerceAtLeast(1); val height = (crop.height * bounds.outHeight).toInt().coerceAtLeast(1)
            val wanted = size(width, height)
            val whole = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = wanted.sample; inPreferredConfig = Bitmap.Config.RGB_565 })
                ?: return without(PictureProblem.DAMAGED)
            val left = (crop.left * whole.width).toInt().coerceIn(0, whole.width - 1); val top = (crop.top * whole.height).toInt().coerceIn(0, whole.height - 1)
            val part = if (source.crop == null) whole else Bitmap.createBitmap(whole, left, top, (crop.width * whole.width).toInt().coerceIn(1, whole.width - left),
                (crop.height * whole.height).toInt().coerceIn(1, whole.height - top))
            val shown = if (part.width > wanted.width) Bitmap.createScaledBitmap(part, wanted.width, wanted.height, true) else part
            if (part !== whole) whole.recycle()
            if (shown !== part) part.recycle()
            PagePicture(shown, width, height, source.description)
        } catch (_: Exception) { without(PictureProblem.DAMAGED) } catch (_: OutOfMemoryError) { without(PictureProblem.DAMAGED) }
    }

    private fun cacheKey(documentId: String, pageNumber: Int) = "${documentId}_p_$pageNumber"

    fun clear() {
        if (loaderMutex.tryLock()) {
            try { parsedPdfCache.evictAll() } finally { loaderMutex.unlock() }
        } else clearParsedPdf.set(true)
        bitmapCache.evictAll()
        epubBookCache.evictAll()
        docxDocCache.evictAll()
        pptxDeckCache.evictAll()
        docInfoCache.evictAll()
    }
}
