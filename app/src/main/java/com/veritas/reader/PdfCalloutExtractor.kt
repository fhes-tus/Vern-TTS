package com.veritas.reader

import android.graphics.RectF
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.text.PDFTextStripperByArea
import com.tom_roush.pdfbox.text.TextPosition
import java.io.IOException
import java.text.BreakIterator
import java.util.Locale
import kotlin.math.abs

internal data class PdfCalloutBox(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    fun contains(position: TextPosition): Boolean =
        position.x + position.width / 2 in left..right && position.y in top..bottom
}

/** Identifies closed side boxes where prose visibly wraps beside the box and resumes across its lane. */
internal object PdfCalloutExtractor {
    private const val EDGE = 1.5f
    private val paragraphBreak = Regex("\n(?:[ \\t]*\n)+")
    private val sentenceTail = Regex("[.!?…。！？][’'”\"»）)\\]]*\\s*\\d{0,3}$")
    private val abbreviation = Regex("(?:\\b(?:Mr|Mrs|Ms|Dr|Prof|St|vs|etc)|\\b\\p{Lu})\\.$", RegexOption.IGNORE_CASE)

    fun detect(probe: PdfPageProbe, rules: PdfRuledTableExtractor.Rules, pageWidth: Float, pageHeight: Float): List<PdfCalloutBox> {
        val boxes = mutableListOf<PdfCalloutBox>()
        for (top in rules.horizontal) {
            val width = top.end - top.start
            if (width !in 40f..(pageWidth * .53f)) continue
            val left = rules.vertical.firstOrNull { abs(it.axis - top.start) <= EDGE && abs(it.start - top.axis) <= EDGE } ?: continue
            val height = left.end - left.start
            if (height !in 16f..(pageHeight * .48f)) continue
            if (rules.vertical.none { abs(it.axis - top.end) <= EDGE && abs(it.start - top.axis) <= EDGE && abs(it.end - left.end) <= EDGE }) continue
            if (rules.horizontal.none { abs(it.axis - left.end) <= EDGE && abs(it.start - top.start) <= EDGE && abs(it.end - top.end) <= EDGE }) continue
            val box = PdfCalloutBox(top.start, top.axis, top.end, left.end)
            if (rules.horizontal.any { it.axis > box.top + EDGE && it.axis < box.bottom - EDGE &&
                    it.start <= box.left + EDGE && it.end >= box.right - EDGE } ||
                rules.vertical.any { it.axis > box.left + EDGE && it.axis < box.right - EDGE &&
                    it.start <= box.top + EDGE && it.end >= box.bottom - EDGE }) continue
            val band = probe.lines.filter { it.y in box.top..box.bottom }
            if (band.count { line -> line.segments.any { it.minX >= box.left - EDGE && it.maxX <= box.right + EDGE && it.glyphCount >= 3 } } < 2) continue
            val proseOnLeft = band.count { line -> line.segments.any { it.maxX <= box.left + EDGE && it.glyphCount >= 14 } } >= 2
            val proseOnRight = band.count { line -> line.segments.any { it.minX >= box.right - EDGE && it.glyphCount >= 14 } } >= 2
            if (proseOnLeft == proseOnRight) continue
            val bodySpansBoxEdge = probe.lines.any { line ->
                val edge = if (proseOnLeft) box.left else box.right
                line.y !in box.top..box.bottom && minOf(abs(line.y - box.top), abs(line.y - box.bottom)) < pageHeight * .22f &&
                    line.segments.any { it.minX < edge - 14f && it.maxX > edge + 14f && it.glyphCount >= 25 }
            }
            if (bodySpansBoxEdge && boxes.none { box.left < it.right && it.left < box.right && box.top < it.bottom && it.top < box.bottom }) {
                boxes.add(box)
            }
        }
        return boxes.sortedBy { it.top }
    }

    /**
     * Words under a picture that the text runs beside: on the page they share lines with the text, so read straight across they
     * land in the middle of a sentence. Found only where at least three lines above them leave that side empty for the picture.
     */
    fun captions(probe: PdfPageProbe, splitX: Float?): List<PdfCalloutBox> {
        fun columnOf(segment: PositionedPdfSegment) = if (splitX == null || segment.centerX < splitX) 0 else 1
        val found = mutableListOf<PositionedPdfSegment>()
        for (column in 0..if (splitX == null) 0 else 1) {
            val rows = probe.lines.map { line -> line.segments.filter { columnOf(it) == column && it.text.isNotBlank() } }.filter { it.isNotEmpty() }
            val left = rows.minOfOrNull { it.first().minX } ?: continue
            val right = rows.maxOf { it.last().maxX }
            for ((index, row) in rows.withIndex()) {
                // The caption shares a line with the text, or stands between two of its lines.
                val pairs = if (row.size == 2) listOf(row[1] to row[0], row[0] to row[1])
                    else if (row.size == 1 && index > 0 && rows[index - 1].size == 1) listOf(row[0] to rows[index - 1][0]) else continue
                for ((caption, text) in pairs) {
                    val atRight = caption.minX > text.maxX - 1f
                    if (!atRight && caption.maxX > text.minX + 1f || caption.glyphCount !in 3..70 || text.glyphCount < 12 || caption.text.trimEnd().endsWith(",")) continue
                    fun wrapsLike(other: List<PositionedPdfSegment>) = other.size == 1 && other[0].glyphCount >= 12 &&
                        if (atRight) abs(other[0].maxX - text.maxX) <= 7f else abs(other[0].minX - text.minX) <= 3f
                    if (rows.subList(maxOf(0, index - 5), index).count(::wrapsLike) < 3) continue
                    // Below the picture the text takes back the whole width.
                    val full = rows.subList(index + 1, minOf(rows.size, index + 5)).any { other ->
                        other.size == 1 && if (atRight) other[0].maxX >= caption.maxX - 14f && other[0].minX <= text.minX + 14f
                        else other[0].minX <= caption.minX + 14f && other[0].maxX >= text.maxX - 14f
                    }
                    if (full && (if (atRight) right - caption.maxX else caption.minX - left) < (right - left) * .3f) { found += caption; break }
                }
            }
        }
        return found.map { PdfCalloutBox(it.minX - 1f, it.y - 2f, it.maxX + 1f, it.y + 2f) }
    }

    fun read(page: PDPage, boxes: List<PdfCalloutBox>): List<String>? = try {
        val stripper = PDFTextStripperByArea().apply { sortByPosition = true }
        boxes.forEachIndexed { index, box ->
            stripper.addRegion(index.toString(), RectF(box.left, box.top, box.right, box.bottom))
        }
        stripper.extractRegions(page)
        boxes.indices.map { stripper.getTextForRegion(it.toString()).trim() }.takeIf { texts -> texts.none { it.isBlank() } }
    } catch (_: IOException) {
        null
    }

    fun place(body: String, callouts: List<Pair<String, String>>): String {
        val paragraphs = body.split(paragraphBreak).toMutableList()
        for ((anchor, text) in callouts.asReversed()) {
            val key = anchor.key()
            val anchorIndex = paragraphs.indexOfFirst { key.isNotBlank() && it.key().contains(key) }.coerceAtLeast(0)
            val following = (anchorIndex until paragraphs.size).firstOrNull { endsSentence(paragraphs[it]) }
            val previous = (anchorIndex - 1 downTo 0).firstOrNull { endsSentence(paragraphs[it]) }
            val paragraph = following ?: previous
            if (paragraph != null) {
                paragraphs.add(paragraph + 1, text)
                continue
            }
            // Some pages have no explicit paragraph breaks. Look for a complete sentence within the prose.
            val prose = paragraphs[anchorIndex]
            val sentences = BreakIterator.getSentenceInstance(Locale.ROOT).apply { setText(prose) }
            val boundaries = generateSequence(sentences.next().takeUnless { it == BreakIterator.DONE }) {
                sentences.next().takeUnless { it == BreakIterator.DONE }
            }
            val boundary = boundaries.lastOrNull { endsSentence(prose.substring(0, it)) }
            if (boundary != null) {
                paragraphs[anchorIndex] = prose.substring(0, boundary).trimEnd()
                paragraphs.addAll(anchorIndex + 1, listOf(text, prose.substring(boundary).trimStart()).filter { it.isNotBlank() })
            } else {
                paragraphs.add(0, text)
            }
        }
        return paragraphs.joinToString("\n\n")
    }

    private fun endsSentence(text: String): Boolean {
        val end = text.trimEnd().removeSuffix("</u>")
        return sentenceTail.containsMatchIn(end) && !abbreviation.containsMatchIn(end)
    }

    private fun String.key(): String = replace("<u>", "").replace("</u>", "").filter { it.isLetterOrDigit() }
}
