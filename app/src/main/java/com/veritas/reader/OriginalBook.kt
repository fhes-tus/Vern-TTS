package com.veritas.reader

import android.content.Context
import android.net.Uri
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** A chapter of a book that is shown as the book designed it. */
internal class ChapterPlace(val title: String, val path: String)

/** An original made ready for its real pages. [cut]: only its first part is shown. */
internal class OriginalBook(val kind: RenderedKind, val files: BookFiles, val chapters: List<ChapterPlace> = emptyList(), val cut: Boolean = false, val slides: () -> PptxDeck? = { null }) {
    companion object {
        /** Null when the file has nothing the real pages could show. Call it off the main thread. */
        fun open(context: Context, document: SavedDocument, original: Uri, kind: OriginalKind, file: File, pageFont: Int?): OriginalBook? = when (kind) {
            OriginalKind.PRESENTATION -> {
                val old = PptLegacyExtractor.isPptFile(ByteArray(8).also { bytes -> file.inputStream().use { java.io.DataInputStream(it).readFully(bytes) } })
                OriginalBook(if (old) RenderedKind.OLD_SLIDES else RenderedKind.SLIDES,
                    if (old) StoredBookFiles(file) else SlideBookFiles(file, File(context.cacheDir, "original_view_slides"))) { runCatching { loadPresentationDeck(context, original, document) }.getOrNull() }
            }
            OriginalKind.DOCX -> OriginalBook(RenderedKind.WORD, StoredBookFiles(file))
            OriginalKind.EPUB -> EpubDocumentParser.parse(file, document.title).takeIf { it.readable && it.chapters.all { chapter -> chapter.path.isNotEmpty() } }
                ?.let { book -> OriginalBook(RenderedKind.CHAPTERS, StoredBookFiles(file), book.chapters.map { ChapterPlace(it.title, it.path) }) }
            OriginalKind.TEXT -> text(document, file, pageFont?.let { font -> { context.resources.openRawResource(font) } })
            else -> null
        }

        private const val FONT = "page-font"

        fun text(document: SavedDocument, file: File, font: (() -> InputStream)?): OriginalBook {
            val name = document.originalFileName
            val html = ImportFilePolicy.detect(name, document.originalMimeType) == ImportFormat.HTML
            val bytes = file.inputStream().use { ResourceLimits.read(it, ImportFilePolicy.byteLimit(ImportFormat.TEXT)) }
            val source = TextImportDecoder.decode(bytes, TextImportOptions(), isHtml = html).text
            var cut = false
            val page = if (html) source else {
                val rows = if (name.substringAfterLast('.').lowercase() in setOf("csv", "tsv")) PlainTextLayout.table(source)?.rows else null
                cut = if (rows != null) rows.size > PlainPageHtml.ROW_LIMIT else source.length > PlainPageHtml.TEXT_LIMIT
                if (rows != null) PlainPageHtml.table(rows.take(PlainPageHtml.ROW_LIMIT)) else PlainPageHtml.text(ImportTextCleanup.forFile(name, source.take(PlainPageHtml.TEXT_LIMIT)))
            }
            // The mark at the start wins over whatever the file says about its letters.
            val served = ("\uFEFF" + page).toByteArray()
            return OriginalBook(RenderedKind.CHAPTERS, object : BookFiles {
                override fun whole() = file.inputStream()
                override fun part(path: String): InputStream? = when (path) { "text.html" -> ByteArrayInputStream(served); FONT -> font?.invoke(); else -> null }
            }, listOf(ChapterPlace(document.title, "text.html")), cut)
        }
    }
}

/** A deck as its animations leave it: shapes that go away before the end are not drawn. The file itself is never changed. */
internal class SlideBookFiles(private val file: File, private val directory: File) : BookFiles {
    private val finished: File by lazy { runCatching { finished() }.getOrNull() ?: file }

    override fun whole(): InputStream = finished.inputStream()
    override fun part(path: String): InputStream? = null

    private fun finished(): File? = ZipFile(file).use { zip ->
        val changed = zip.entries().asSequence().filter { slide.matches(it.name.trimStart('/')) }.mapNotNull { entry ->
            val xml = zip.getInputStream(entry).use { String(OriginalArchiveEntries.readBounded(it, OriginalArchiveEntries.PART_BYTES)) }
            val gone = SlideFinalState.hiddenAtTheEnd(xml)
            if (gone.isEmpty()) null else entry.name to SlideFinalState.without(xml, gone).toByteArray()
        }.toMap()
        if (changed.isEmpty()) return null
        val copy = File(directory, "%08x-%x-%x.pptx".format(file.path.hashCode(), file.length(), file.lastModified()))
        if (copy.length() > 0) return copy
        directory.mkdirs()
        directory.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > DAY_MS }?.forEach { it.delete() }
        val part = File(directory, copy.name + ".part")
        try {
            ZipOutputStream(part.outputStream().buffered()).use { out ->
                out.setLevel(Deflater.BEST_SPEED)
                zip.entries().asSequence().filterNot { it.isDirectory }.forEach { entry ->
                    out.putNextEntry(ZipEntry(entry.name))
                    changed[entry.name]?.let(out::write) ?: zip.getInputStream(entry).use { it.copyTo(out) }
                    out.closeEntry()
                }
            }
            copy.takeIf { part.renameTo(it) }
        } finally { part.delete() }
    }

    private companion object {
        val slide = Regex("""ppt/slides/slide\d+\.xml""")
        const val DAY_MS = 24L * 60 * 60 * 1000
    }
}
