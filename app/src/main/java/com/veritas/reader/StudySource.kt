package com.veritas.reader

private const val EXCERPT_NOTE = "Excerpts from across the whole text, in order:\n\n"
private const val EXCERPT_GAP = "\n\n[...]\n\n"
private const val EXCERPT_PARTS = 12
private val pageMarker = Regex("""\[Page (\d+)]""")

/**
 * Text longer than [limit] is sampled evenly from start to end instead of being cut off after
 * the opening, so a whole book is represented. Excerpts begin and end on sentence boundaries.
 */
internal fun studyExcerpts(text: String, limit: Int = AI_STUDY_EXCERPT_LIMIT, parts: Int = EXCERPT_PARTS): String {
    if (text.length <= limit) return text
    val window = (limit - EXCERPT_NOTE.length - EXCERPT_GAP.length * (parts - 1)) / parts
    require(window > 0) { "The limit is too small for $parts excerpts." }
    val sentenceEnds = charArrayOf('.', '!', '?', '\n', '。', '！', '？', '؟', '।')
    return (0 until parts).joinToString(EXCERPT_GAP, prefix = EXCERPT_NOTE) { part ->
        val start = (part.toLong() * (text.length - window) / (parts - 1)).toInt()
        val excerpt = text.substring(start, start + window)
        val first = if (part == 0) 0 else excerpt.indexOfAny(sentenceEnds) + 1
        val last = if (part == parts - 1) excerpt.length else excerpt.lastIndexOfAny(sentenceEnds) + 1
        // No usable boundary: keep the raw excerpt, without splitting a surrogate pair.
        (if (last > first) excerpt.substring(first, last)
            else excerpt.dropWhile { it.isLowSurrogate() }.dropLastWhile { it.isHighSurrogate() }).trim()
    }
}

/**
 * Book text with a [Page N] line wherever the page changes, so answers can say where they came
 * from. Past [limit] it samples whole sentences evenly across the selection.
 */
internal fun studySource(sentences: List<ReaderSentence>, limit: Int = AI_STUDY_EXCERPT_LIMIT): String {
    val readable = sentences.filter { it.text.isNotBlank() }
    if (readable.isEmpty()) return ""
    val everything = markPages(readable)
    if (everything.length <= limit) return everything

    val window = (limit - EXCERPT_NOTE.length - EXCERPT_GAP.length * (EXCERPT_PARTS - 1)) / EXCERPT_PARTS
    val starts = IntArray(readable.size)
    for (i in 1 until readable.size) starts[i] = starts[i - 1] + readable[i - 1].text.length + 1
    val total = starts.last() + readable.last().text.length
    val excerpts = mutableListOf<String>()
    var next = 0
    for (part in 0 until EXCERPT_PARTS) {
        if (next > readable.lastIndex) break
        val target = (part.toLong() * (total - window).coerceAtLeast(0) / (EXCERPT_PARTS - 1)).toInt()
        val from = starts.binarySearch(target).let { if (it >= 0) it else -it - 1 }.coerceIn(next, readable.lastIndex)
        var end = from + 1
        // A little room is kept for the page lines.
        while (end < readable.size && starts[end] + readable[end].text.length - starts[from] <= window - 60) end++
        val excerpt = markPages(readable.subList(from, end))
        excerpts += if (excerpt.length <= window) excerpt else excerpt.take(window).dropLastWhile { it.isHighSurrogate() }
        next = end
    }
    return excerpts.joinToString(EXCERPT_GAP, prefix = EXCERPT_NOTE)
}

private fun markPages(sentences: List<ReaderSentence>): String = buildString {
    var page = -1
    sentences.forEach { sentence ->
        val sentencePage = sentence.pageNumber.coerceAtLeast(1)
        if (sentencePage != page) {
            if (isNotEmpty()) append("\n\n")
            append("[Page ").append(sentencePage).append("]\n")
            page = sentencePage
        } else {
            append(if (sentence.separatorBefore.count { it == '\n' } >= 2) "\n\n" else " ")
        }
        append(sentence.text.trim())
    }
}

/** Pages an answer is allowed to cite. Anything else the AI names is invented. */
internal fun pagesInSource(source: String): Set<Int> =
    pageMarker.findAll(source).mapNotNull { it.groupValues[1].toIntOrNull() }.toSet()
