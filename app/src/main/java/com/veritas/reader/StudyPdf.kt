package com.veritas.reader

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.SpannableString
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.annotation.StringRes
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.toColorInt
import androidx.core.graphics.withTranslation
import com.veritas.reader.ui.screens.applyMarkdownFormatting
import java.io.File
import java.text.NumberFormat

enum class StudyPdfPart(@StringRes val label: Int) {
    HIGHLIGHTS(R.string.ui_highlights), NOTES(R.string.study_pdf_notes), BOOKMARKS(R.string.ui_bookmarks),
    WORDS(R.string.study_pdf_words), CARDS(R.string.ui_flashcards), QUIZ(R.string.study_pdf_quiz)
}

enum class StudyPdfLayout(@StringRes val label: Int) {
    BOOK(R.string.study_pdf_book), PLAIN(R.string.study_pdf_plain), CUT(R.string.study_pdf_cut)
}

/** A line of the book the reader marked, with what they wrote about it. */
internal data class PdfMark(val text: String, val note: String, val page: Int, val chapter: String?, val colour: Int?)

/** Everything one book has to study from. The page the reader sees decides which of it goes in. */
internal class StudyPdfContent(
    val title: String, val author: String, val cover: Bitmap?, val bookNote: String,
    val highlights: List<PdfMark>, val notes: List<PdfMark>, val bookmarks: List<PdfMark>,
    val words: List<VocabularyEntry>, val cards: List<FlashcardProgress>, val questions: List<QuizQuestion>
) {
    fun count(part: StudyPdfPart): Int = when (part) {
        StudyPdfPart.HIGHLIGHTS -> highlights.size
        StudyPdfPart.NOTES -> notes.size + if (bookNote.isBlank()) 0 else 1
        StudyPdfPart.BOOKMARKS -> bookmarks.size
        StudyPdfPart.WORDS -> words.size
        StudyPdfPart.CARDS -> cards.size
        StudyPdfPart.QUIZ -> questions.size
    }

    companion object {
        fun load(context: Context, documentId: String, knownTitle: String): StudyPdfContent {
            val repository = DocumentRepository(context)
            val saved = repository.findDocument(documentId)
            // A deleted book keeps its notes: they are printed without the lines they were made on.
            val sentences = saved?.let { runCatching { ReaderTextModelCache.get(it.id, repository.readText(it), it.pageCount).sentences }.getOrNull() }.orEmpty()
            val details = loadQuoteBookDetails(context, documentId, saved?.title ?: knownTitle, null)
            val headings = sentences.filter { it.text.startsWith("#") }.map { it.index to it.text.trimStart('#', ' ') }
            // One passage marked in one go is kept as one mark for each sentence.
            val marks = repository.loadAnnotations(documentId).sortedBy { it.chunkIndex }
                .groupBy { it.type to (it.selectionGroupId?.takeIf(String::isNotBlank) ?: it.stableKey) }
            fun of(type: AnnotationType) = marks.filterKeys { it.first == type }.values.map { group ->
                PdfMark(
                    group.mapNotNull { sentences.getOrNull(it.chunkIndex)?.text?.trim() }.joinToString(" "),
                    group.map { it.note.trim() }.filter { it.isNotBlank() }.distinct().joinToString("\n"),
                    sentences.getOrNull(group.first().chunkIndex)?.pageNumber ?: 0,
                    headings.lastOrNull { it.first <= group.first().chunkIndex }?.second, colourOf(group.first().highlightColor))
            }.filter { it.text.isNotBlank() || it.note.isNotBlank() }
            return StudyPdfContent(
                details.title, details.author, details.cover, repository.loadDocumentNote(documentId).trim(),
                of(AnnotationType.HIGHLIGHT), of(AnnotationType.NOTE), of(AnnotationType.BOOKMARK),
                repository.loadGeneralNotes().filter { it.title == "__vocab__$documentId" }.flatMap { parseVocabularyNoteContent(it.content) },
                repository.loadAllFlashcards().filter { it.documentId == documentId },
                repository.loadAllQuizzes().filter { it.documentId == documentId && it.isPlayable }.flatMap { it.questions }.distinctBy { it.question })
        }

        private fun colourOf(name: String?): Int? = when (name?.lowercase()) {
            null, "" -> null
            "yellow", "#fff59d" -> "#E0B021".toColorInt()
            "green", "#c8e6c9" -> "#4F9D69".toColorInt()
            "blue", "#bbdefb" -> "#4A7FC1".toColorInt()
            "purple", "#e1bee7" -> "#8E5BA6".toColorInt()
            "orange", "#ffe0b2" -> "#D9822B".toColorInt()
            "pink", "#f8bbd0" -> "#C95B82".toColorInt()
            else -> runCatching { name.toColorInt() }.getOrNull()
        }
    }
}

/**
 * Makes every study PDF. Android lays the text out, so long titles wrap, and Arabic, Hindi and Chinese
 * join and break as they should.
 */
internal open class StudyPdfMaker(context: Context, private val content: StudyPdfContent, private val parts: Set<StudyPdfPart>, private val layout: StudyPdfLayout) {
    private val words = AppText.context(context)
    private val locale = words.resources.configuration.locales[0]
    private val numbers = NumberFormat.getIntegerInstance(locale).apply { isGroupingUsed = false }
    private fun say(@StringRes id: Int, vararg args: Any) = if (args.isEmpty()) words.getString(id) else words.getString(id, *args)
    private val face = runCatching { ResourcesCompat.getFont(context, R.font.literata) }.getOrNull() ?: Typeface.SERIF
    private val sans = runCatching { ResourcesCompat.getFont(context, R.font.outfit) }.getOrNull() ?: Typeface.DEFAULT
    private val plain = layout == StudyPdfLayout.PLAIN
    private val soft = if (plain) Color.BLACK else 0xFF5F5B55.toInt()

    private val pdf = PdfDocument()
    private var page: PdfDocument.Page? = null
    private var sheet: Canvas? = null
    private var number = 0
    private var y = 0f
    private val left = if (plain) 48f else 62f
    private val wide = (WIDTH - left * 2).toInt()
    private val top = if (plain) 62f else 84f
    private val bottom = HEIGHT - 58f

    private fun paint(size: Float, weight: Int = 400, colour: Int = Color.BLACK, font: Typeface = face) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size; color = colour; typeface = font; fontVariationSettings = "'wght' $weight"; textLocale = locale
    }
    private val body = paint(if (plain) 10.5f else 11.5f)
    private val small = paint(8.5f, colour = soft, font = sans)
    private val strong = paint(if (plain) 10.5f else 11.5f, 600)

    private fun lay(text: CharSequence, paint: TextPaint, width: Int, lines: Int = Int.MAX_VALUE, middle: Boolean = false): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, width).setLineSpacing(0f, if (paint.typeface === face) 1.02f else 1.15f).setIncludePad(false)
            .setAlignment(if (middle) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL)
            .setMaxLines(lines).apply { if (lines != Int.MAX_VALUE) setEllipsize(TextUtils.TruncateAt.END) }.build()

    /** The next empty page to draw on. */
    protected open fun begin(number: Int): Canvas {
        page?.let(pdf::finishPage)
        return pdf.startPage(PdfDocument.PageInfo.Builder(WIDTH, HEIGHT, number).create()).also { page = it }.canvas
    }

    private fun newPage(head: Boolean = true) {
        number++
        sheet = begin(number)
        y = top
        if (head) {
            val folio = numbers.format(number)
            val at = top - 32f
            canvas.withTranslation(left, at) { lay(content.title, small, wide - 60, 1).draw(this) }
            canvas.drawText(folio, WIDTH - left - small.measureText(folio), at - small.ascent(), small)
        }
    }
    private val canvas: Canvas get() = sheet!!

    /** Writes [text], going on to the next page line by line. A [bar] runs beside it on every page it touches. */
    private fun write(text: CharSequence, paint: TextPaint, indent: Float = 0f, bar: Int? = null, after: Float = 4f) {
        if (text.isBlank()) return
        val block = lay(text, paint, (wide - indent).toInt())
        var line = 0
        while (line < block.lineCount) {
            if (y + block.getLineBottom(line) - block.getLineTop(line) > bottom) newPage()
            val from = block.getLineTop(line)
            var last = line
            while (last + 1 < block.lineCount && y + block.getLineBottom(last + 1) - from <= bottom) last++
            val height = (block.getLineBottom(last) - from).toFloat()
            canvas.withTranslation(left + indent, y - from) {
                clipRect(-4f, from.toFloat(), wide + 4f, from + height)
                block.draw(this)
            }
            if (bar != null) canvas.drawRect(left, y, left + 3f, y + height, Paint().apply { color = bar })
            y += height
            line = last + 1
        }
        y += after
    }

    /** Keeps a heading with the first lines under it. */
    private fun room(needed: Float) { if (sheet == null || y + needed > bottom) newPage() }

    private fun section(title: String) {
        if (sheet == null || (!plain && y > top)) newPage() else if (y > top) y += 14f
        room(90f)
        write(title, paint(if (plain) 15f else 22f, 600), after = if (plain) 6f else 14f)
    }

    private fun marks(title: Int, marks: List<PdfMark>, first: String = "") {
        if (marks.isEmpty() && first.isBlank()) return
        section(say(title))
        if (first.isNotBlank()) write(formatted(first), body, after = 16f)
        var chapter: String? = null
        marks.forEach { mark ->
            if (mark.chapter != null && mark.chapter != chapter) { room(70f); write(mark.chapter, paint(10f, 600, soft, sans), after = 6f) }
            chapter = mark.chapter
            room(44f)
            val bar = if (plain) Color.LTGRAY else mark.colour ?: 0xFFB8B2A7.toInt()
            write(formatted(mark.text), body, 14f, bar.takeIf { mark.text.isNotBlank() }, after = 2f)
            write(formatted(mark.note), if (mark.text.isBlank()) body else paint(body.textSize - 1f, 400, soft, sans), if (mark.text.isBlank()) 0f else 14f, after = 2f)
            if (mark.page > 0) write(say(R.string.study_with_page, numbers.format(mark.page)), small, if (mark.text.isBlank()) 0f else 14f)
            y += 9f
        }
    }

    private fun formatted(text: String): CharSequence = SpannableString(text).also { applyMarkdownFormatting(it, text) }

    private fun coverPage() {
        newPage(head = false)
        y = 120f
        content.cover?.let { cover ->
            val high = 230f
            val across = high * cover.width / cover.height.coerceAtLeast(1)
            canvas.drawBitmap(cover, null, RectF(left, y, left + across, y + high), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
            y += high + 36f
        }
        write(content.title, paint(30f, 600), after = 8f)
        write(content.author, paint(14f, colour = soft), after = 36f)
        parts.filter { content.count(it) > 0 }.sorted().forEach { part ->
            val count = numbers.format(content.count(part))
            canvas.drawText(count, left, y - body.ascent(), paint(11.5f, 600, font = sans))
            write(say(part.label), paint(11.5f, font = sans), 34f, after = 5f)
        }
    }

    /** Questions on the left and answers on the right: fold down the middle, then cut along the lines. */
    private fun cutPages() {
        val rows = 4
        val edge = 36f
        val cellWide = (WIDTH - edge * 2) / 2
        val cellHigh = (HEIGHT - edge * 2) / rows
        val cut = Paint().apply { style = Paint.Style.STROKE; color = Color.GRAY; strokeWidth = .7f; pathEffect = DashPathEffect(floatArrayOf(4f, 4f), 0f) }
        content.cards.chunked(rows).forEach { batch ->
            newPage(head = false)
            batch.forEachIndexed { row, card ->
                listOf(card.front, card.back).forEachIndexed { side, text ->
                    val box = RectF(edge + side * cellWide, edge + row * cellHigh, edge + (side + 1) * cellWide, edge + (row + 1) * cellHigh)
                    canvas.drawRect(box, cut)
                    var size = if (side == 0) 15f else 13f
                    var block = lay(text, paint(size, if (side == 0) 600 else 400), (cellWide - 32).toInt(), middle = true)
                    while (block.height > cellHigh - 28 && size > 6f) { size -= .5f; block = lay(text, paint(size, if (side == 0) 600 else 400), (cellWide - 32).toInt(), middle = true) }
                    canvas.withTranslation(box.left + 16, box.centerY() - block.height / 2f) { block.draw(this) }
                }
            }
        }
    }

    fun make(file: File): File {
        try {
            if (layout == StudyPdfLayout.CUT) cutPages() else {
                if (layout == StudyPdfLayout.BOOK) coverPage() else { newPage(head = false); write(content.title, paint(20f, 600), after = 2f); write(content.author, small, after = 10f) }
                if (StudyPdfPart.HIGHLIGHTS in parts) marks(R.string.ui_highlights, content.highlights)
                if (StudyPdfPart.NOTES in parts) marks(R.string.study_pdf_notes, content.notes, content.bookNote)
                if (StudyPdfPart.BOOKMARKS in parts) marks(R.string.ui_bookmarks, content.bookmarks)
                if (StudyPdfPart.WORDS in parts && content.words.isNotEmpty()) {
                    section(say(R.string.study_pdf_words))
                    content.words.sortedBy { it.word.lowercase(locale) }.forEach { word ->
                        room(40f)
                        write(listOfNotNull(word.word, word.pronunciation).filter { it.isNotBlank() }.joinToString("  "), strong, after = 1f)
                        write(word.explanation, body, after = 1f)
                        write(word.contextSentence.orEmpty(), paint(body.textSize - 1f, 400, soft), after = 10f)
                    }
                }
                if (StudyPdfPart.CARDS in parts && content.cards.isNotEmpty()) {
                    section(say(R.string.ui_flashcards))
                    content.cards.forEach { room(44f); write(it.front, strong, after = 1f); write(it.back, body, after = 11f) }
                }
                if (StudyPdfPart.QUIZ in parts && content.questions.isNotEmpty()) quiz()
            }
            page?.let(pdf::finishPage)
            page = null
            file.outputStream().use(pdf::writeTo)
            return file
        } finally { pdf.close() }
    }

    private fun quiz() {
        section(say(R.string.study_with_quiz))
        content.questions.forEachIndexed { i, q ->
            room(40f + q.options.size * 16f)
            write("${numbers.format(i + 1)}.  ${q.question}", strong, after = 3f)
            q.options.forEachIndexed { at, option -> write("${'A' + at}   $option", body, 20f, after = 2f) }
            y += 10f
        }
        // On a page of their own, so they can be kept apart from the questions.
        if (y > top) newPage()
        section(say(R.string.study_pdf_answers))
        content.questions.forEachIndexed { i, q ->
            room(30f)
            write("${numbers.format(i + 1)}.  ${'A' + q.options.indexOf(q.answer)}   ${q.answer}", strong, after = 1f)
            write(q.explanation, paint(body.textSize - 1f, 400, soft), 20f, after = 7f)
        }
    }

    companion object {
        private const val WIDTH = 595 // A4 at 72 dots an inch
        private const val HEIGHT = 842

        fun file(context: Context, title: String): File {
            val folder = File(context.cacheDir, "study_guides").apply { mkdirs() }
            folder.listFiles()?.filter { it.lastModified() < System.currentTimeMillis() - 24 * 3600_000L }?.forEach { it.delete() }
            return File(folder, title.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ").trim().take(60).ifBlank { "Vern" } + ".pdf")
        }
    }
}
