package com.veritas.reader

import android.content.Context
import android.net.Uri
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition

/**
 * The printed letters of a PDF's pages with their places, read with PDFBox for [PdfSentenceLocator]. The document is
 * opened once, on first use, and the last few pages are kept, so following the voice does not reread the file.
 * Call from a background thread; close when the viewer goes.
 */
internal class PdfPageChars(private val context: Context, private val uri: Uri) : java.io.Closeable {
    private var managed: DocumentExtractor.ManagedPdfDocument? = null
    private var failed = false
    private var closed = false
    private val pages = object : LinkedHashMap<Int, List<PdfPageChar>>(8, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, List<PdfPageChar>>?) = size > 8
    }

    private fun open(): DocumentExtractor.ManagedPdfDocument? = managed ?: if (failed || closed) null else
        runCatching { DocumentExtractor.openPdfDocument(context, uri) }.onFailure { failed = true }.getOrNull()?.also { managed = it }

    /** Where the pictures of a page are, for the dark tones. */
    @Synchronized
    fun pictures(pageIndex: Int): List<PictureBox> {
        val pdf = open() ?: return emptyList()
        if (pageIndex !in 0 until pdf.pageCount) return emptyList()
        return runCatching { PdfPicturePlaces.of(pdf.document.getPage(pageIndex)) }.getOrDefault(emptyList())
    }

    @Synchronized
    fun chars(pageIndex: Int): List<PdfPageChar> {
        pages[pageIndex]?.let { return it }
        val pdf = open() ?: return emptyList()
        if (pageIndex !in 0 until pdf.pageCount) return emptyList()
        val found = ArrayList<PdfPageChar>()
        val stripper = object : PDFTextStripper() {
            override fun processTextPosition(text: TextPosition) {
                val height = text.heightDir.takeIf { it > 0f } ?: (text.fontSizeInPt * .7f)
                val top = text.yDirAdj - height
                // A little below the baseline, so descenders sit inside the band.
                found.add(PdfPageChar(text.unicode.orEmpty(), text.xDirAdj, top, text.xDirAdj + text.widthDirAdj, text.yDirAdj + height * .28f))
            }
        }
        stripper.startPage = pageIndex + 1
        stripper.endPage = pageIndex + 1
        stripper.sortByPosition = false
        runCatching { stripper.getText(pdf.document) }
        return found.also { pages[pageIndex] = it }
    }

    @Synchronized
    override fun close() {
        closed = true
        runCatching { managed?.close() }
        managed = null
        pages.clear()
    }
}
