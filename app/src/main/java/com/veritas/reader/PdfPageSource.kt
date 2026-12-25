package com.veritas.reader

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.LruCache
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.Closeable

/**
 * One open PDF for the original view (15 December 2026). Before, every page drawn reopened the file and built a new
 * renderer, rendered at a fixed 1,500 px whatever the screen, and kept nothing, so zoomed text was a stretched picture.
 * Now the file is opened once, pages are rendered at the width they are shown (and again, sharper, when zoomed in),
 * and recent pages are kept within a memory budget. [PdfRenderer] allows one page at a time, so rendering is serialised.
 */
internal class PdfPageSource(private val context: Context, private val uri: Uri) : Closeable {
    private val lock = Mutex()
    private var descriptor: ParcelFileDescriptor? = null
    private var renderer: PdfRenderer? = null
    @Volatile private var closed = false
    private val cache = object : LruCache<String, Bitmap>(cacheBytes()) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    private fun open(): PdfRenderer {
        renderer?.let { return it }
        check(!closed) { "This PDF is closed." }
        val fd = checkNotNull(context.contentResolver.openFileDescriptor(uri, "r")) { "Could not open the PDF." }
        descriptor = fd
        return PdfRenderer(fd).also { renderer = it }
    }

    /** Width to height of the page drawn last. */
    var lastRatio: Float? = null

    suspend fun pageCount(): Int = lock.withLock { open().pageCount }

    /** The page at [widthPx] wide (see [PdfRenderWidth]); from memory when it was drawn at that width before. */
    suspend fun render(page: Int, widthPx: Int): Bitmap = lock.withLock {
        val key = "$page@$widthPx"
        cache.get(key)?.let { return@withLock it }
        val pdf = open()
        val safePage = page.coerceIn(0, (pdf.pageCount - 1).coerceAtLeast(0))
        pdf.openPage(safePage).use { p ->
            val scale = widthPx.toFloat() / p.width.coerceAtLeast(1)
            val width = widthPx.coerceAtLeast(1)
            val height = (p.height * scale).toInt().coerceIn(1, PdfRenderWidth.MAX_EDGE)
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            Canvas(bitmap).drawColor(Color.WHITE)
            p.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            cache.put(key, bitmap)
            bitmap
        }
    }

    override fun close() {
        closed = true
        // A render in progress finishes first; nothing new starts once closed.
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch { lock.withLock { release() } }
    }

    private fun release() {
        runCatching { renderer?.close() }
        runCatching { descriptor?.close() }
        renderer = null; descriptor = null
        cache.evictAll()
    }

    private companion object {
        /** An eighth of the app's memory, at most 64 MB: about four screen-width pages and a zoomed one. */
        fun cacheBytes(): Int = (Runtime.getRuntime().maxMemory() / 8).coerceAtMost(64L * 1024 * 1024).toInt()
    }
}

/** How wide to draw a PDF page: the width it fills on screen, times the zoom, in steps so a pinch does not redraw every frame. */
internal object PdfRenderWidth {
    const val MAX_EDGE = 4096

    fun forView(viewportWidthPx: Int, zoom: Float = 1f): Int {
        val step = when {
            zoom <= 1.05f -> 1f
            zoom <= 1.6f -> 1.5f
            zoom <= 2.4f -> 2f
            else -> 3f
        }
        return (viewportWidthPx.coerceAtLeast(320) * step).toInt().coerceAtMost(MAX_EDGE)
    }
}
