package com.veritas.reader

import java.text.Normalizer

/** Where an old sentence stands in the new text. Not [sure]: only the nearest place is known. */
internal data class PlacedSentence(val index: Int, val sure: Boolean)

/** Finds the sentences of a book again after its text was read anew. Only letters and digits are compared. */
internal object SentenceMatch {
    private const val TELLING = 12
    private const val ENDS = 24
    /** Letters on either side of the expected place that are searched. */
    private const val AROUND = 20_000
    private const val WHOLE_BOOK_SEARCHES = 400
    private val marker = Regex("\\[\\[VERITAS_[A-Z]+:[^]]*]]")

    fun place(old: List<String>, new: List<String>): List<PlacedSentence> {
        if (new.isEmpty()) return old.map { PlacedSentence(0, false) }
        val before = old.map(::letters)
        val after = new.map(::letters)
        val text = after.joinToString("")
        val starts = starts(after)
        val oldStarts = starts(before)
        fun at(position: Int): Int = starts.binarySearch(position).let { found ->
            // Sentences without letters share their place with the one after them, which is meant.
            if (found < 0) -found - 2 else { var last = found; while (last + 1 < starts.size && starts[last + 1] == position) last++; last }
        }.coerceIn(0, new.lastIndex)

        val placed = arrayOfNulls<PlacedSentence>(old.size)
        val uniqueOld = unique(before); val uniqueNew = unique(after)
        for ((words, index) in uniqueOld) uniqueNew[words]?.let { placed[index] = PlacedSentence(it, true) }

        // The fixed points in rising order say where the rest is to be expected.
        val fixed = rising(placed.indices.mapNotNull { index -> placed[index]?.let { index to it.index } })
        var next = 0
        var wholeBook = WHOLE_BOOK_SEARCHES
        for (index in old.indices) {
            while (next < fixed.size && fixed[next].first < index) next++
            if (placed[index] != null) continue
            val (oldFrom, newFrom) = fixed.getOrNull(next - 1)?.let { oldStarts[it.first] to starts[it.second] } ?: (0 to 0)
            val (oldTo, newTo) = fixed.getOrNull(next)?.let { oldStarts[it.first] to starts[it.second] } ?: ((oldStarts.last() + before.last().length) to text.length)
            val expected = if (oldTo <= oldFrom) newFrom else newFrom + ((oldStarts[index] - oldFrom).toLong() * (newTo - newFrom) / (oldTo - oldFrom)).toInt()
            val words = before[index]
            fun nearest(key: String): Int? = nearest(text, key, maxOf(0, expected - AROUND), minOf(text.length, expected + AROUND), expected)
            fun anywhere(key: String): Int? = if (wholeBook-- <= 0) null else text.indexOf(key).takeIf { it >= 0 && text.indexOf(key, it + 1) < 0 }

            val found = if (words.length >= TELLING) {
                val head = words.take(ENDS); val tail = words.takeLast(ENDS)
                val hit = nearest(words) ?: (if (words.length > ENDS) nearest(head) ?: nearest(tail) else null)
                    ?: anywhere(words) ?: if (words.length > ENDS) anywhere(head) ?: anywhere(tail) else null
                hit?.let { PlacedSentence(at(it), true) }
            } else if (words.isEmpty()) null else {
                val middle = at(expected)
                val same = (maxOf(0, middle - 500)..minOf(new.lastIndex, middle + 500)).filter { after[it] == words }
                fun beside(at: Int, step: Int): Boolean = before.getOrNull(index + step).let { it != null && it.isNotEmpty() && it == after.getOrNull(at + step) }
                val sure = same.filter { beside(it, -1) || beside(it, 1) }
                (sure.ifEmpty { same }).minByOrNull { kotlin.math.abs(starts[it] - expected) }?.let { PlacedSentence(it, sure.isNotEmpty()) }
            }
            placed[index] = found ?: PlacedSentence(at(expected), false)
        }
        return placed.map { it!! }
    }

    /** Only [from]..[to] is searched, or every sentence that is gone would cost a walk through the whole book. */
    private fun nearest(text: String, key: String, from: Int, to: Int, expected: Int): Int? {
        val part = text.substring(from, minOf(text.length, to + key.length))
        return generateSequence(part.indexOf(key)) { part.indexOf(key, it + 1) }.takeWhile { it >= 0 }.map { it + from }.minByOrNull { kotlin.math.abs(it - expected) }
    }

    private fun starts(sentences: List<String>): IntArray { var sum = 0; return IntArray(sentences.size) { index -> sum.also { sum += sentences[index].length } } }

    private fun unique(sentences: List<String>): Map<String, Int> {
        val places = HashMap<String, Int>()
        sentences.forEachIndexed { index, words -> if (words.length >= TELLING) places[words] = if (words in places) -1 else index }
        return places.filterValues { it >= 0 }
    }

    /** The longest run of pairs whose second number rises too. */
    private fun rising(pairs: List<Pair<Int, Int>>): List<Pair<Int, Int>> {
        val ends = mutableListOf<Int>()
        val previous = IntArray(pairs.size) { -1 }
        for (index in pairs.indices) {
            val at = ends.binarySearch { pairs[it].second.compareTo(pairs[index].second) }.let { if (it < 0) -it - 1 else it }
            if (at > 0) previous[index] = ends[at - 1]
            if (at == ends.size) ends.add(index) else ends[at] = index
        }
        return generateSequence(ends.lastOrNull()) { previous[it].takeIf { last -> last >= 0 } }.map { pairs[it] }.toList().asReversed()
    }

    private fun letters(sentence: String): String {
        val words = if ("[[VERITAS_" in sentence) sentence.replace(marker, "") else sentence
        val plain = if (words.all { it.code < 128 }) words else Normalizer.normalize(words, Normalizer.Form.NFKC)
        return buildString(plain.length) { for (char in plain) if (char.isLetterOrDigit()) append(char.lowercaseChar()) }
    }
}
