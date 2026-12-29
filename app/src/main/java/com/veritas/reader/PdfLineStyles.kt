package com.veritas.reader

import com.tom_roush.pdfbox.text.TextPosition
import kotlin.math.abs

/**
 * How one line of a PDF page looks. [gapBefore] is the distance to the line above it in the same column, 0 when there is none,
 * and [indent] the distance from the column's left edge, both in units of [size]. [fill] is the part of the column's width it reaches.
 */
internal data class PdfLineStyle(val text: String, val size: Float, val bold: Boolean, val gapBefore: Float, val indent: Float, val fill: Float = 1f)
internal data class PdfPageText(val text: String, val styles: List<PdfLineStyle>)
/**
 * What is known about the pages beside their text. [bodySize] is the size most of the text is set in, 0 to find it from [styles].
 * [before] and [after] are the pages next to a batch: a sentence between two batches is moved by the one and left out by the other.
 */
internal data class PdfPageContext(val styles: List<List<PdfLineStyle>> = emptyList(), val bodySize: Float = 0f,
    val scan: PdfFileScan? = null, val before: PdfPageText? = null, val after: PdfPageText? = null)

private const val RAISED = "⁰¹²³⁴⁵⁶⁷⁸⁹"
/** A raised digit as the PDF itself holds it. */
internal fun plainDigit(char: Char): Char = RAISED.indexOf(char).let { if (it >= 0) '0' + it else char }

/** [text] with its small digits above the line written as ⁸. [baselines] grow upwards. */
internal fun raisedDigits(text: String, sizes: FloatArray, baselines: FloatArray): String {
    if (text.length != sizes.size || text.none { it.isDigit() } || sizes.none { it <= sizes.max() * .75f }) return text
    val output = StringBuilder(text)
    var index = 0
    while (index < text.length) {
        if (text[index] !in '0'..'9') { index++; continue }
        var end = index
        while (end < text.length && text[end] in '0'..'9' && abs(sizes[end] - sizes[index]) < .1f) end++
        fun larger(other: Int) = sizes[index] <= sizes[other] * .75f
        // Alone before a full stop they are a year set in small figures, not the mark of a note.
        val beside = (index - 1 downTo 0).firstOrNull(::larger) ?: end.takeIf { it < text.length && text[it].isLetter() && larger(it) }
        if (beside != null && end - index <= 3 && baselines[index] - baselines[beside] >= sizes[beside] * .2f) for (i in index until end) output[i] = RAISED[text[i] - '0']
        index = end
    }
    return output.toString()
}

internal fun raisedDigits(text: String, glyphs: List<TextPosition>): String {
    if (text.none { it.isDigit() } || glyphs.sumOf { it.unicode.length } != text.length) return text
    val each = glyphs.flatMap { glyph -> List(glyph.unicode.length) { glyph } }
    return raisedDigits(text, FloatArray(each.size) { each[it].fontSizeInPt }, FloatArray(each.size) { -each[it].yDirAdj })
}

/** One line, or the part of it in one column. */
internal class PdfStyledLine(val text: String, val size: Float, val bold: Boolean, val left: Float, val right: Float, val y: Float)

internal object PdfLineStyles {
    private val BOLD = Regex("bold|black|heavy|demi", RegexOption.IGNORE_CASE)

    fun line(text: String, glyphs: List<TextPosition>, y: Float): PdfStyledLine? {
        val seen = glyphs.filter { it.unicode.isNotBlank() }
        if (seen.isEmpty()) return null
        val heavy = seen.map { it.font }.distinct().filter { font ->
            font != null && (BOLD.containsMatchIn(font.name.orEmpty()) || font.fontDescriptor?.let { it.isForceBold || it.fontWeight >= 600 } == true)
        }
        return PdfStyledLine(text, seen.map { it.fontSizeInPt }.sorted()[seen.size / 2], seen.count { it.font in heavy } >= seen.size * .8f,
            seen.minOf { it.x }, seen.maxOf { it.x + it.width }, y)
    }

    /** The lines of [rows], those of two columns taken apart as [layout] has them. */
    fun of(rows: List<List<TextPosition>>, layout: PdfColumnLayout?): List<PdfLineStyle> = of(rows.flatMap { row ->
        val y = row.map { it.y.toDouble() }.average().toFloat()
        val split = layout?.splitX?.takeIf { x ->
            y in layout.columnTopY..layout.columnBottomY && layout.rowBreaks.none { y in it.first..it.second } &&
                row.none { it.unicode.isNotBlank() && it.x < x - 1f && it.x + it.width > x + 1f }
        }
        val parts = if (split == null) listOf(row) else row.partition { it.x + it.width / 2 < split }.toList()
        parts.mapNotNull { part -> line(part.joinToString("") { it.unicode }.trim(), part, y) }
    })

    /** [lines] from the top of the page down. */
    fun of(lines: List<PdfStyledLine>): List<PdfLineStyle> = lines.mapIndexed { index, line ->
        fun beside(other: PdfStyledLine) = minOf(line.right, other.right) - maxOf(line.left, other.left) >= minOf(line.right - line.left, other.right - other.left) * .5f
        val above = (index - 1 downTo 0).firstOrNull { lines[it].y < line.y - 1f && beside(lines[it]) }?.let(lines::get)
        // The column: the lines close above and below that stand over or under this one.
        val column = lines.subList((index - 12).coerceAtLeast(0), (index + 13).coerceAtMost(lines.size)).filter { beside(it) && abs(it.size - line.size) <= line.size * .1f }
        val left = column.minOfOrNull { it.left } ?: line.left
        val right = column.maxOfOrNull { it.right } ?: line.right
        val unit = line.size.coerceAtLeast(1f)
        PdfLineStyle(line.text, line.size, line.bold, above?.let { (line.y - it.y) / unit } ?: 0f, (line.left - left) / unit,
            if (right > left) (line.right - left) / (right - left) else 1f)
    }

    /** The size most letters are set in. */
    fun bodySize(pages: List<List<PdfLineStyle>>): Float = pages.flatten().groupBy { (it.size * 2).toInt() }
        .maxByOrNull { (_, lines) -> lines.sumOf { it.text.length } }?.value?.map { it.size }?.sorted()?.let { it[it.size / 2] } ?: 0f

    /** The styles of the lines of one page's text, null for a line that was not found, such as a row of a table. */
    fun match(lines: List<String>, styles: List<PdfLineStyle>): List<PdfLineStyle?> {
        val waiting = styles.groupByTo(mutableMapOf()) { key(it.text) }
        return lines.map { line -> key(line).takeIf { it.isNotEmpty() }?.let(waiting::get)?.let { if (it.size > 1) it.removeAt(0) else it.firstOrNull() } }
    }

    private val markup = Regex("</?u>|^\\s*#{1,4} ")
    private fun key(text: String): String = buildString { for (char in text.replace(markup, "")) if (char.isLetterOrDigit() || char in RAISED) append(plainDigit(char).lowercaseChar()) }
}
