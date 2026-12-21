package com.veritas.reader

import java.text.Normalizer

/** One printed letter on a PDF page: what it is and where, in page points from the top left. */
internal data class PdfPageChar(val text: String, val left: Float, val top: Float, val right: Float, val bottom: Float)

/** A highlight band over one printed line, in page points. */
internal data class PdfLineBox(val left: Float, val top: Float, val right: Float, val bottom: Float)

/**
 * Finds the whole spoken sentence among a PDF page's printed letters (owner, 21 December 2026: highlight PDFs as
 * reliably as Librera, but with Vern's whole-sentence highlight). The old way searched for the sentence's first words
 * and lit only those; it missed sentences broken by a line end, a hyphen, curly quotes or a ligature.
 *
 * Both texts are reduced to letters and digits only (fi ligatures opened, accents kept as letters, case folded), so
 * line ends, hyphens, spacing and punctuation cannot stop a match. The whole sentence is looked for first; failing
 * that, its first and last words are, with the run between them taken when it is about the sentence's length.
 * The letters found are then joined into one box per printed line.
 */
internal object PdfSentenceLocator {
    private const val ENDS = 24

    /** Letters and digits of [pieces], each with the index of the piece it came from. */
    internal fun fold(pieces: List<String>): Pair<String, IntArray> {
        val out = StringBuilder()
        val from = ArrayList<Int>()
        pieces.forEachIndexed { index, piece ->
            piece.forEach { c ->
                val opened = if (c.code < 128) c.toString() else Normalizer.normalize(c.toString(), Normalizer.Form.NFKC)
                opened.forEach { o -> if (o.isLetterOrDigit()) { out.append(o.lowercaseChar()); from.add(index) } }
            }
        }
        return out.toString() to from.toIntArray()
    }

    private fun fold(text: String) = fold(text.map { it.toString() })
    private fun fold(chars: List<PdfPageChar>) = fold(chars.map { it.text })

    /** The range of [chars] holding [sentence], or null when it is not on this page. */
    internal fun find(chars: List<PdfPageChar>, sentence: String): IntRange? {
        val (wanted, _) = fold(sentence)
        if (wanted.length < 4) return null
        val (page, from) = fold(chars)
        if (page.isEmpty()) return null
        val whole = page.indexOf(wanted)
        if (whole >= 0) return from[whole]..from[whole + wanted.length - 1]
        if (wanted.length < ENDS * 2) return null
        val head = page.indexOf(wanted.take(ENDS)).takeIf { it >= 0 } ?: return null
        val tail = page.indexOf(wanted.takeLast(ENDS), head + ENDS).takeIf { it >= 0 } ?: return null
        val span = tail + ENDS - head
        if (span > wanted.length * 1.6f || span < wanted.length * .6f) return null
        return from[head]..from[tail + ENDS - 1]
    }

    /** Where the sentence starts on a page that it runs off: from its first words to the page's last letter. */
    internal fun findStart(chars: List<PdfPageChar>, sentence: String): IntRange? {
        val (wanted, _) = fold(sentence)
        if (wanted.length < ENDS) return null
        val (page, from) = fold(chars)
        val head = page.indexOf(wanted.take(ENDS)).takeIf { it >= 0 } ?: return null
        // Only when the rest of the page is the sentence going on: the page ends before the sentence would.
        return if (page.length - head < wanted.length && wanted.startsWith(page.substring(head))) from[head]..chars.lastIndex else null
    }

    /** Where the sentence ends on the page it runs onto: from the page's first letter to its last words. */
    internal fun findEnd(chars: List<PdfPageChar>, sentence: String): IntRange? {
        val (wanted, _) = fold(sentence)
        if (wanted.length < ENDS) return null
        val (page, from) = fold(chars)
        val tailAt = page.indexOf(wanted.takeLast(ENDS)).takeIf { it >= 0 } ?: return null
        val end = tailAt + ENDS
        return if (end < wanted.length && wanted.endsWith(page.substring(0, end))) 0..from[end - 1] else null
    }

    /** One box per printed line for the letters in [range], a little taller than the letters so it reads as a band. */
    internal fun lineBoxes(chars: List<PdfPageChar>, range: IntRange): List<PdfLineBox> {
        val lines = ArrayList<FloatArray>()
        for (i in range) {
            val c = chars.getOrNull(i) ?: continue
            if (c.right <= c.left || c.bottom <= c.top || c.text.isBlank()) continue
            val height = c.bottom - c.top
            val line = lines.lastOrNull()?.takeIf { abs((it[1] + it[3]) / 2 - (c.top + c.bottom) / 2) < height * .6f && c.left >= it[0] - height }
            if (line == null) lines.add(floatArrayOf(c.left, c.top, c.right, c.bottom))
            else { line[0] = minOf(line[0], c.left); line[1] = minOf(line[1], c.top); line[2] = maxOf(line[2], c.right); line[3] = maxOf(line[3], c.bottom) }
        }
        return lines.map { PdfLineBox(it[0] - 1.5f, it[1] - 1.5f, it[2] + 1.5f, it[3] + 1.5f) }
    }

    private fun abs(value: Float) = kotlin.math.abs(value)
}
