package com.veritas.reader

import com.veritas.reader.ui.screens.ReaderTextSelection

/** A selection made by naming its first and last sentence, so it can run past the screen and over pages. */
internal object SentenceSpan {
    /** Above this a selection can only be copied: the other actions hand the text to a service or another app. */
    const val MAX_FOR_ACTIONS = 500

    private val pictureMark = Regex("""\[\[VERITAS_IMAGE:\d+]]""")

    /** How many sentences of [span] a reader sees: a picture's mark and a table's divider line are none. */
    fun readable(model: ReaderTextModel, span: ReaderTextSelection): Int = span.sentenceIndexes.count { isReadable(words(model.sentences[it])) }

    private fun words(sentence: ReaderSentence) = sentence.text.replace(pictureMark, "").trim()
    private fun isReadable(words: String) = words.isNotEmpty() && !SpeechSanitizer.isTableSeparatorLine(words)

    fun select(model: ReaderTextModel, first: Int, last: Int): ReaderTextSelection {
        val from = minOf(first, last).coerceIn(0, model.sentences.lastIndex)
        val to = maxOf(first, last).coerceIn(from, model.sentences.lastIndex)
        val blocks = mutableListOf<Pair<ReaderSentence, String>>()
        for (sentence in model.sentences.subList(from, to + 1)) {
            val words = words(sentence)
            if (!isReadable(words)) continue
            val open = blocks.lastOrNull()
            // A cell can hold two sentences: the pieces of one line are one row.
            if (open != null && '|' in open.second && isTablePiece(open.second) && '\n' !in sentence.separatorBefore &&
                open.first.pageNumber == sentence.pageNumber) blocks[blocks.lastIndex] = open.first to "${open.second} $words"
            else blocks += sentence to words
        }
        val text = buildString {
            blocks.forEachIndexed { index, (sentence, words) ->
                val row = isTablePiece(words)
                if (index > 0) {
                    val (before, wordsBefore) = blocks[index - 1]
                    append(when {
                        row && isTablePiece(wordsBefore) -> "\n"
                        row || isTablePiece(wordsBefore) -> "\n\n"
                        else -> ReaderTextIndex.displaySeparator(sentence.separatorBefore, before, sentence)
                    })
                }
                append(if (row) words.removeSurrounding("|").split('|').joinToString("\t") { ReadingTextCleanup.forDisplay(it) }
                    else ReadingTextCleanup.forDisplay(words))
            }
        }
        return ReaderTextSelection(model.partForSentence(from)?.index ?: 0, 0, text.length, text, (from..to).toList())
    }

    private fun isTablePiece(text: String) = SpeechSanitizer.isTableRow(text)
}
