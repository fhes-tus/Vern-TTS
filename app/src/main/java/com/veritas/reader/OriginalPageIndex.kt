package com.veritas.reader

/**
 * Which sentence of Vern's text stands on which real page. Real pages count from 0. Word files have other page numbers in
 * Vern's text than on paper, so a sentence is looked for by its letters.
 */
internal class OriginalPageIndex(private val sentences: List<ReaderSentence>) {
    private val pages = java.util.concurrent.ConcurrentHashMap<Int, String>()
    private val folded = arrayOfNulls<String>(sentences.size)

    private fun letters(sentence: Int): String? = sentences.getOrNull(sentence)?.let { folded[sentence] ?: PdfSentenceLocator.fold(it.text).first.also { text -> folded[sentence] = text } }

    fun set(page: Int, words: List<PdfPageChar>) { pages[page] = PdfSentenceLocator.fold(words.map { it.text }).first }
    fun clear() = pages.clear()
    fun has(page: Int) = pages.containsKey(page)

    /** The page where [sentence] starts, the nearest to [near] when it is on several; null when it is on none that is known. */
    fun pageOf(sentence: Int, near: Int): Int? {
        val wanted = letters(sentence)?.takeIf { it.length >= SHORTEST } ?: return null
        val order = pages.keys.sortedWith(compareBy({ kotlin.math.abs(it - near) }, { -it }))
        order.firstOrNull { wanted in pages.getValue(it) }?.let { return it }
        if (wanted.length < ENDS) return null
        return order.firstOrNull { startsAtTheEnd(pages.getValue(it), pages[it + 1].orEmpty(), wanted) }
            ?: order.firstOrNull { wanted.length >= ENDS * 2 && mostly(pages.getValue(it), wanted) }
    }

    /** As [pageOf]; a sentence that is not found is where its neighbours are. */
    fun pageAround(sentence: Int, near: Int): Int? = NEIGHBOURS.firstNotNullOfOrNull { pageOf(sentence + it, near) }

    /** The first sentence of [page]; for a page without text of its own, the last one before it. Null while nothing is known of it. */
    fun firstSentenceOn(page: Int): Int? {
        if (!has(page)) return null
        run(page)?.let { return it.first }
        return (page - 1 downTo 0).firstNotNullOfOrNull(::run)?.last ?: 0
    }

    /** The page number Vern's text uses for this real page. */
    fun storedPageFor(page: Int): Int = firstSentenceOn(page)?.let { sentences.getOrNull(it)?.pageNumber } ?: (page + 1)

    private val whole: Pair<String, IntArray> by lazy {
        val starts = IntArray(sentences.size)
        buildString { sentences.indices.forEach { starts[it] = length; append(letters(it)) } } to starts
    }

    /** The sentence that says [text], which may begin inside it and run on into the next; the nearest to sentence [near]. */
    fun sentenceSaying(text: String, near: Int): Int? {
        val wanted = PdfSentenceLocator.fold(text).first.take(ENDS * 2)
        val (all, starts) = whole
        if (wanted.isEmpty() || starts.isEmpty()) return null
        fun sentenceAt(offset: Int) = starts.binarySearch(offset).let { if (it >= 0) it else -it - 2 }
        for (length in listOf(wanted.length, ENDS, ENDS / 2).filter { it <= wanted.length }.distinct()) {
            val part = wanted.take(length)
            generateSequence(all.indexOf(part)) { all.indexOf(part, it + 1) }.takeWhile { it >= 0 }.map(::sentenceAt).minByOrNull { kotlin.math.abs(it - near) }?.let { return it }
        }
        return null
    }

    /** The sentences on [page]. Words that also stand elsewhere, such as a running title, do not belong to the run. */
    private fun run(page: Int): IntRange? {
        val text = pages[page]?.takeIf { it.isNotEmpty() } ?: return null
        val found = sentences.indices.filter { index -> letters(index)!!.let { it.length >= SHORTEST && it in text } }
        if (found.isEmpty()) return null
        // "Thank you all." said twice in the document must not pull the run to its other place: it only joins one that is there.
        val often = found.groupingBy { letters(it)!! }.eachCount()
        val runs = mutableListOf<IntRange>()
        for (index in found.filter { often[letters(it)!!] == 1 }.ifEmpty { found }) {
            val last = runs.lastOrNull()
            if (last != null && index - last.last <= GAP) runs[runs.lastIndex] = last.first..index else runs.add(index..index)
        }
        val best = runs.maxBy { run -> run.sumOf { letters(it)!!.length } }
        val here = found.toHashSet()
        return generateSequence(best.first) { it - 1 }.takeWhile { it in here || it == best.first }.last()..generateSequence(best.last) { it + 1 }.takeWhile { it in here || it == best.last }.last()
    }

    private fun startsAtTheEnd(page: String, next: String, wanted: String): Boolean {
        val head = page.lastIndexOf(wanted.take(HEAD))
        if (head < 0 || page.length - head > wanted.length + BETWEEN) return false
        var length = 0
        while (length < wanted.length && head + length < page.length && page[head + length] == wanted[length]) length++
        // A longer start at the end of the page is enough by itself: the rest may stand after a picture or a note.
        return length >= ENDS || next.indexOf(wanted.substring(length)) in 0..BETWEEN
    }

    /** The first and the last words are there, about as far apart as the sentence is long. */
    private fun mostly(page: String, wanted: String): Boolean {
        val head = page.indexOf(wanted.take(ENDS))
        val tail = if (head < 0) -1 else page.indexOf(wanted.takeLast(ENDS), head + ENDS)
        return tail >= 0 && (tail + ENDS - head) in (wanted.length * .6f).toInt()..(wanted.length * 1.6f).toInt()
    }

    private companion object {
        const val SHORTEST = 4
        const val ENDS = 24
        const val HEAD = 8
        const val BETWEEN = 400
        const val GAP = 3
        val NEIGHBOURS = listOf(0, 1, -1, 2, -2, 3, -3)
    }
}

/** When the real pages turn by themselves: only when the voice reaches another page than the one it was on. */
internal class OriginalFollowing(private val index: OriginalPageIndex) {
    private var voice: Int? = null

    /** The page to turn to now that [sentence] is read, or null to stay. */
    fun onSentence(sentence: Int, shownPage: Int): Int? {
        val page = index.pageAround(sentence, voice ?: shownPage) ?: return null
        if (page == voice) return null
        voice = page
        return page.takeIf { it != shownPage }
    }

    /** The reader turned to [page]. While nothing is read aloud the reading place comes along: its new sentence is returned. */
    fun onTurnedByHand(page: Int, playing: Boolean): Int? {
        if (playing) return null
        val sentence = index.firstSentenceOn(page) ?: return null
        voice = index.pageAround(sentence, page)
        return sentence
    }

    /** Page ends have moved: the next sentence is looked for again. */
    fun again() { voice = null }
}
