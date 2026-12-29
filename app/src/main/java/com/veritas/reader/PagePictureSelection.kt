package com.veritas.reader

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/** Selected words of a page, by their place in its list of words. */
internal data class WordSpan(val first: Int, val last: Int)

/** Selecting words on a picture of a page. Words keep the order the renderer drew them in, so columns do not mix. */
internal object PagePictureSelection {
    /** The word at a point, or the nearest one within half a line of it. */
    fun wordAt(words: List<PdfPageChar>, x: Float, y: Float): Int? = words.indices.map { it to distance(words[it], x, y) }
        .filter { (index, away) -> away <= (words[index].bottom - words[index].top) / 2 }.minByOrNull { it.second }?.first

    /** One end of the selection moved to the word [to]; the ends may pass each other. */
    fun move(span: WordSpan, startHandle: Boolean, to: Int): WordSpan {
        val stays = if (startHandle) span.last else span.first
        return WordSpan(minOf(stays, to), maxOf(stays, to))
    }

    fun text(words: List<PdfPageChar>, span: WordSpan): String = buildString {
        for (index in span.first..span.last.coerceAtMost(words.lastIndex)) {
            val word = words[index]
            if (index > span.first) {
                val before = words[index - 1]
                val height = max(word.bottom - word.top, before.bottom - before.top)
                val gap = max(word.left - before.right, before.left - word.right)
                if (abs((word.top + word.bottom) - (before.top + before.bottom)) / 2 > height * .6f) append('\n')
                // One word in two styles comes in two pieces without a gap.
                else if (gap > height * .1f) append(' ')
            }
            append(word.text)
        }
    }

    private fun distance(word: PdfPageChar, x: Float, y: Float) =
        hypot(max(max(word.left - x, x - word.right), 0f), max(max(word.top - y, y - word.bottom), 0f))
}

/** The words that were read off a picture of a page, each with a share of its line by its letters. */
internal fun seenWords(lines: List<SeenLine>, pageWidth: Float, pageHeight: Float): List<PdfPageChar> = lines.flatMap { line ->
    val left = line.box.left * pageWidth
    val letter = (line.box.right * pageWidth - left) / line.text.length.coerceAtLeast(1)
    Regex("\\S+").findAll(line.text).map { word ->
        PdfPageChar(word.value, left + word.range.first * letter, line.box.top * pageHeight, left + (word.range.last + 1) * letter, line.box.bottom * pageHeight)
    }
}
