package com.veritas.reader

import com.tom_roush.pdfbox.pdmodel.PDDocument

/** What only the whole file shows: the lines that stand on many pages, the words written with a hyphen and the size of the text. */
internal data class PdfFileScan(val runningLines: Set<String>, val hyphenated: Set<String>, val bodySize: Float, val pages: IntRange = IntRange.EMPTY)

internal object PdfFileScanner {
    private const val MOST_PAGES = 40
    private val hyphenatedWord = Regex("(?<![\\p{L}\\p{N}-])\\p{L}{2,}(?:-\\p{L}+)+(?![\\p{L}\\p{N}-])")

    /** At most 40 pages spread evenly, and no longer than [millis], so that the first pages of a long book still open at once. */
    fun scan(document: PDDocument, pages: IntRange, millis: Long = 2_500): PdfFileScan {
        val until = System.currentTimeMillis() + millis
        return summarize(sample(pages).takeWhile { System.currentTimeMillis() < until }.mapNotNull { number ->
            // A damaged page is reported when its own turn comes.
            runCatching { PdfLayoutProbeStripper.extract(document, number) }.getOrNull()?.let { PdfPageText(it.plainText, PdfLineStyles.of(it.rows, null)) }
        }).copy(pages = pages)
    }

    /** The pages to look at, the far ones early, so that a scan cut short still knows the whole file. */
    fun sample(pages: IntRange): List<Int> {
        val count = pages.last - pages.first + 1
        val chosen = if (count <= MOST_PAGES) pages.toList() else (0 until MOST_PAGES).map { pages.first + (it * (count - 1L) / (MOST_PAGES - 1)).toInt() }
        return chosen.withIndex().sortedBy { it.index % 8 }.map { it.value }
    }

    fun summarize(pages: List<PdfPageText>): PdfFileScan {
        val read = pages.filter { it.text.isNotBlank() }
        val counts = read.flatMap { page ->
            val lines = page.text.lines()
            (lines.take(3) + lines.takeLast(3)).mapNotNull(PdfTextCleaner::runningLineKey).distinct()
        }.groupingBy { it }.eachCount()
        return PdfFileScan(counts.filterValues { it >= 4 && it >= read.size * .25f }.keys, hyphenated(read.map { it.text }), PdfLineStyles.bodySize(read.map { it.styles }))
    }

    fun hyphenated(texts: List<String>): Set<String> = texts.flatMapTo(mutableSetOf()) { text -> hyphenatedWord.findAll(text).map { it.value.lowercase() } }
}
