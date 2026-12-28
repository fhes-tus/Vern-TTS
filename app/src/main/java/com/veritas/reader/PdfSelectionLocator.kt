package com.veritas.reader

internal data class PdfSelectionMatch(
    val chunkIndex: Int,
    val charOffset: Int
)

internal data class PdfSelectionRange(val start: PdfSelectionMatch, val endChunkIndex: Int)

/** The letters printed before and after a selection on its page: they tell two places with the same words apart. */
internal data class PdfSelectionContext(val before: String, val after: String)

internal object PdfSelectionLocator {
    /** Enough of the surroundings to tell repeated words apart. */
    private const val AROUND = 60
    /** The most letters looked for at each end of a selection that has a page number or a note in its middle. */
    private const val ENDS = 24

    /**
     * The selection as one contiguous place in the reading text. Only letters and digits are compared, so line ends,
     * hyphens and quotes cannot stop a match, and part of a word stands for the whole word. When the words are there more
     * than once [around] is asked for what is printed beside them; without an answer the place stays unknown.
     */
    fun findExactRange(
        selectedText: String,
        model: ReaderTextModel,
        currentPage: Int?,
        allowAdjacentPages: Boolean = true,
        around: () -> PdfSelectionContext? = { null }
    ): PdfSelectionRange? {
        val query = letters(selectedText)
        if (query.isEmpty()) return null
        val page = currentPage?.takeIf { it >= 1 }
        val pages = when {
            page == null -> 1..Int.MAX_VALUE
            allowAdjacentPages -> (page - 1).coerceAtLeast(1)..page + 1
            else -> page..page
        }
        // A match may start on the selection page and end on a later one.
        val text = pageLetters(model, pages, query.length)
        val whole = text.placesOf(query)
        if (whole.isNotEmpty()) return choose(whole, text, around)?.let { text.range(it, it + query.length - 1) }
        val ends = minOf(ENDS, query.length / 2)
        if (ends < 8) return null
        val head = choose(text.placesOf(query.take(ends)), text, around) ?: return null
        val tail = text.letters.indexOf(query.takeLast(ends), head + ends).takeIf { it >= 0 } ?: return null
        val span = tail + ends - head
        return if (span > query.length * 1.4f || span < query.length * .7f) null else text.range(head, tail + ends - 1)
    }

    /** Where to start reading for a selection: its own place, else the nearest place on its page that the reading text has. */
    fun findNearest(selectedText: String, model: ReaderTextModel, page: Int, around: () -> PdfSelectionContext?): PdfSelectionMatch? {
        val context by lazy(LazyThreadSafetyMode.NONE, around)
        findExactRange(selectedText, model, page, allowAdjacentPages = false) { context }?.let { return it.start }
        val text = pageLetters(model, page..page, 0)
        context?.let { beside ->
            val printed = beside.before + beside.after
            val at = beside.before.length
            for (step in 0..40) for (from in listOf(at + step * 8, at - step * 8).distinct()) {
                if (from < 0 || from + 16 > printed.length) continue
                val found = text.letters.indexOf(printed.substring(from, from + 16))
                if (found >= 0) return text.start(found)
            }
        }
        return findMatch(selectedText, model, page) ?: model.sentences.firstOrNull { it.pageNumber == page }?.let { PdfSelectionMatch(it.index, 0) }
    }

    /** What is printed beside a selection that begins at [left], [top] on a page with these letters. */
    fun contextOf(chars: List<PdfPageChar>, selectedText: String, left: Float, top: Float): PdfSelectionContext? {
        val (printed, from) = PdfSentenceLocator.fold(chars.map { letters(it.text) })
        if (printed.isEmpty()) return null
        fun away(place: Int) = chars[from[place]].let { char ->
            val line = (char.top + char.bottom) / 2
            // The line counts far more than the place in it.
            kotlin.math.abs(line - top - (char.bottom - char.top) / 2) * 20 + kotlin.math.abs(char.left - left)
        }
        val head = letters(selectedText).take(AROUND)
        var best = -1
        var next = printed.indexOf(head)
        while (next >= 0) {
            if (best < 0 || away(next) < away(best)) best = next
            next = printed.indexOf(head, next + 1)
        }
        if (best < 0) best = printed.indices.minByOrNull(::away) ?: return null
        return PdfSelectionContext(printed.take(best), printed.drop(best))
    }

    private fun choose(places: List<Int>, text: PageLetters, around: () -> PdfSelectionContext?): Int? {
        if (places.size < 2) return places.firstOrNull()
        around()?.let { context ->
            val scores = places.map { place ->
                text.letters.substring(maxOf(0, place - AROUND), place).commonSuffixWith(context.before).length +
                    text.letters.substring(place, minOf(text.letters.length, place + AROUND * 2)).commonPrefixWith(context.after).length
            }
            val best = scores.max()
            if (scores.count { it == best } == 1) return places[scores.indexOf(best)]
        }
        // No surroundings to go by: the one place where these are whole words.
        return places.filter { text.wholeWords(it, text.askedLength) }.singleOrNull()
    }

    private fun letters(text: String): String = buildString { text.forEach { if (it.isLetterOrDigit()) append(foldChar(it)) } }

    /** Pages of the reading text as letters only, each knowing its sentence and its place in it. */
    private class PageLetters(val letters: String, private val sentence: IntArray, private val offset: IntArray, private val wordStart: IntArray, private val last: Int) {
        var askedLength = 0
        fun placesOf(query: String): List<Int> {
            askedLength = query.length
            return generateSequence(letters.indexOf(query)) { letters.indexOf(query, it + 1) }.takeWhile { it in 0 until last }.toList()
        }
        fun wholeWords(from: Int, length: Int) = wordStart[from] == from && (from + length >= letters.length || wordStart[from + length] == from + length)
        fun start(at: Int) = wordStart[at].let { PdfSelectionMatch(sentence[it], offset[it]) }
        fun range(first: Int, last: Int) = PdfSelectionRange(start(first), sentence[last])
    }

    /** Letters of [pages], and [more] letters of the pages after them for a selection that runs on. */
    private fun pageLetters(model: ReaderTextModel, pages: IntRange, more: Int): PageLetters {
        val letters = StringBuilder()
        val sentence = ArrayList<Int>(); val offset = ArrayList<Int>(); val wordStart = ArrayList<Int>()
        var last = 0
        for (own in model.sentences) {
            if (own.pageNumber < pages.first) continue
            if (own.pageNumber > pages.last && letters.length - last >= more) break
            var start = -1
            val marks = mark.findAll(own.text).map { it.range }.toList()
            own.text.forEachIndexed { index, char ->
                if (marks.any { index in it }) Unit
                else if (char.isLetterOrDigit()) foldChar(char).forEach { folded ->
                    if (start < 0) start = letters.length
                    letters.append(folded); sentence.add(own.index); offset.add(index); wordStart.add(start)
                } else if (isWordEnd(char)) start = -1
            }
            if (own.pageNumber <= pages.last) last = letters.length
        }
        return PageLetters(letters.toString(), sentence.toIntArray(), offset.toIntArray(), wordStart.toIntArray(), last)
    }

    /** Vern's own marks in the reading text. */
    private val mark = Regex("</?u>|\\[\\[VERITAS_[A-Z]+:[^\\]]*]]")

    private fun isWordEnd(char: Char) = char.isWhitespace() || char == '/' || char == '\\' || char == '_' || char == '|' || char == '—' || char == '–'

    fun findMatch(
        selectedText: String,
        model: ReaderTextModel,
        currentPage: Int?,
        preferredSentenceIndex: Int = 0
    ): PdfSelectionMatch? {
        val query = normalize(selectedText)
        if (query.isBlank()) return null
        val candidates = searchCandidates(query)
        if (candidates.isEmpty()) return null

        val safePage = currentPage?.coerceAtLeast(1)
        val broadFallbackAllowed = query.length >= 24 || query.split(' ').count { it.isNotBlank() } >= 4
        val pageWindows = buildList {
            if (safePage != null) {
                add(safePage..safePage)
                add((safePage - 1).coerceAtLeast(1)..(safePage + 1).coerceAtMost(model.pageCount.coerceAtLeast(safePage)))
            }
            if (safePage == null || broadFallbackAllowed) {
                add(1..model.pageCount.coerceAtLeast(1))
            }
        }
        val normalizedSentences = model.sentences.map { sentence ->
            SentenceCandidate(sentence.index, sentence.pageNumber, normalizeWithOffsets(sentence.text))
        }
        // Prefer an exact selection on an adjacent page over a shortened prefix on this one.
        val windows = pageWindows.map { pageWindow ->
            val pageSentences = normalizedSentences
                .filter { it.pageNumber in pageWindow }
                .sortedBy { kotlin.math.abs(it.index - preferredSentenceIndex) }
            pageSentences
        }
        windows.forEach { findInSentences(listOf(query), it)?.let { match -> return match } }
        windows.forEach { findInSentences(candidates.drop(1), it)?.let { match -> return match } }
        return null
    }

    fun findMatch(selectedText: String, chunks: List<String>): PdfSelectionMatch? {
        val query = normalize(selectedText)
        if (query.isBlank()) return null
        val candidates = searchCandidates(query)
        if (candidates.isEmpty()) return null

        val normalizedChunks = chunks.map(::normalizeWithOffsets)
        for (candidate in candidates) {
            normalizedChunks.forEachIndexed { index, chunk ->
                val normalizedOffset = candidateOffset(chunk.text, candidate)
                if (normalizedOffset >= 0) {
                    val originalOffset = chunk.offsets.getOrElse(normalizedOffset) { 0 }
                    return PdfSelectionMatch(index, originalOffset)
                }
            }
        }
        return null
    }

    private fun findInSentences(candidates: List<String>, sentences: List<SentenceCandidate>): PdfSelectionMatch? {
        for (candidate in candidates) {
            sentences.forEach { sentence ->
                val normalizedOffset = candidateOffset(sentence.normalized.text, candidate)
                if (normalizedOffset >= 0) {
                    val originalOffset = sentence.normalized.offsets.getOrElse(normalizedOffset) { 0 }
                    return PdfSelectionMatch(sentence.index, originalOffset)
                }
            }
        }
        return null
    }

    private fun searchCandidates(query: String): List<String> {
        val words = query.split(' ').filter { it.isNotBlank() }
        if (words.size < 4) return listOf(query)
        val prefixCandidates = listOf(120, 80, 60, 40, 25, 15)
            .mapNotNull { limit -> query.takeIf { it.length > limit }?.take(limit)?.substringBeforeLast(' ', "")?.takeIf { it.split(' ').size >= 3 } }
        val wordCandidates = listOf(16, 12, 8, 5, 3)
            .mapNotNull { count ->
                words.takeIf { it.size >= count }
                    ?.take(count)
                    ?.joinToString(" ")
                    ?.trim()
            }
        return (listOf(query) + prefixCandidates + wordCandidates)
            .filter { it.length >= MIN_CANDIDATE_LENGTH || it == query }
            .distinct()
    }

    private fun candidateOffset(text: String, candidate: String): Int {
        var offset = text.indexOf(candidate, ignoreCase = true)
        while (offset >= 0) {
            val before = text.getOrNull(offset - 1)
            val after = text.getOrNull(offset + candidate.length)
            if ((before == null || before == ' ') && (after == null || after == ' ')) return offset
            offset = text.indexOf(candidate, offset + 1, ignoreCase = true)
        }
        return -1
    }

    private fun normalize(value: String): String {
        val normalized = StringBuilder()
        var pendingSpace = false
        value.forEach { char ->
            if (char.isLetterOrDigit()) {
                if (pendingSpace) {
                    if (normalized.isNotEmpty()) {
                        normalized.append(' ')
                    }
                    pendingSpace = false
                }
                normalized.append(foldChar(char))
            } else if (char.isWhitespace() || char == '/' || char == '\\' || char == '_' || char == '|') {
                pendingSpace = true
            }
        }
        return normalized.toString().trim()
    }

    private fun normalizeWithOffsets(value: String): NormalizedChunk {
        val normalized = StringBuilder()
        val offsets = mutableListOf<Int>()
        var pendingSpaceOffset: Int? = null

        value.forEachIndexed { index, char ->
            if (char.isLetterOrDigit()) {
                pendingSpaceOffset?.let { offset ->
                    normalized.append(' ')
                    offsets.add(offset)
                    pendingSpaceOffset = null
                }
                // A folded char may expand (ligature "ﬁ" -> "fi"); every emitted char
                // maps back to the same original index so offsets stay valid.
                foldChar(char).forEach { folded ->
                    normalized.append(folded)
                    offsets.add(index)
                }
            } else if (char.isWhitespace() || char == '/' || char == '\\' || char == '_' || char == '|') {
                if (normalized.isNotEmpty() && pendingSpaceOffset == null) {
                    pendingSpaceOffset = index
                }
            }
        }

        return NormalizedChunk(normalized.toString(), offsets.toIntArray())
    }

    // Fold accents and ligatures so a PDF selection matches extracted text regardless of
    // Unicode form: "é" == "e" + combining accent, "ﬁ" == "fi".
    private fun foldChar(char: Char): String {
        if (char.code < 128) return char.lowercaseChar().toString()
        val decomposed = java.text.Normalizer.normalize(char.toString(), java.text.Normalizer.Form.NFKD)
        val folded = StringBuilder()
        decomposed.forEach { c ->
            if (Character.getType(c) != Character.NON_SPACING_MARK.toInt()) {
                folded.append(c.lowercaseChar())
            }
        }
        return if (folded.isEmpty()) char.lowercaseChar().toString() else folded.toString()
    }

    private data class NormalizedChunk(
        val text: String,
        val offsets: IntArray
    )

    private data class SentenceCandidate(
        val index: Int,
        val pageNumber: Int,
        val normalized: NormalizedChunk
    )

    private const val MIN_CANDIDATE_LENGTH = 8
}
