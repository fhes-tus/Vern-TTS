package com.veritas.reader

/** Two columns of text: what Anki, Quizlet and spreadsheets give when they are copied or saved. */
internal object DelimitedCards {
    private val headings = setOf("front", "back", "term", "definition", "question", "answer", "word", "meaning", "translation")

    fun read(text: String, separator: Char): List<Flashcard>? {
        val rows = rows(text.lineSequence().filterNot { it.startsWith("#") }.joinToString("\n"), separator).filter { row -> row.any { it.isNotBlank() } }
        // Two columns on nearly every row; a stray tab in ordinary writing is not a table.
        val pairs = rows.filter { it.size >= 2 && it[0].isNotBlank() && it[1].isNotBlank() }
        if (pairs.isEmpty() || pairs.size * 10 < rows.size * 8) return null
        return pairs.filterIndexed { i, row -> i > 0 || !(row[0].trim().lowercase() in headings && row[1].trim().lowercase() in headings) }
            .map { Flashcard(plain(it[0]), plain(it[1]), it.getOrNull(2)?.trim()?.removePrefix("p.")?.trim()?.toIntOrNull()?.takeIf { page -> page > 0 }) }
    }

    /** Commas are in ordinary sentences too, so a comma table must say so with a heading row or a file name. */
    fun hasHeading(text: String, separator: Char): Boolean =
        text.lineSequence().firstOrNull { it.isNotBlank() && !it.startsWith("#") }?.split(separator)?.map { it.trim().trim('"').lowercase() }
            ?.let { it.size >= 2 && it[0] in headings && it[1] in headings } == true

    private fun plain(cell: String): String = cell.replace(Regex("(?i)<br\\s*/?>|</(?:div|p|li)>"), "\n").replace(Regex("<[a-zA-Z/][^>]*>"), "")
        .replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&amp;", "&").trim()

    /** Cells in quotes may hold the separator, new lines and doubled quotes. */
    private fun rows(text: String, separator: Char): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        fun endCell() { row.add(cell.toString()); cell.setLength(0) }
        fun endRow() { endCell(); rows.add(row); row = mutableListOf() }
        while (i < text.length) {
            val c = text[i]
            when {
                quoted && c == '"' && text.getOrNull(i + 1) == '"' -> { cell.append('"'); i++ }
                quoted && c == '"' -> quoted = false
                quoted -> cell.append(c)
                c == '"' && cell.isBlank() -> { cell.setLength(0); quoted = true }
                c == separator -> endCell()
                c == '\n' -> endRow()
                c != '\r' -> cell.append(c)
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) endRow()
        return rows
    }
}

internal data class UnreadLine(val number: Int, val text: String)

/** What a pasted text or an opened file holds. */
internal data class StudyPaste(
    val cards: List<Flashcard> = emptyList(),
    val questions: List<QuizQuestion> = emptyList(),
    val unread: List<UnreadLine> = emptyList(),
    val repeated: Int = 0,
    /** The text is the request Vern wrote for an AI app, not its reply. */
    val ownRequest: Boolean = false
) {
    val isQuiz: Boolean get() = questions.isNotEmpty()

    companion object {
        const val LIMIT = 400_000

        /** [asQuiz] is the reader's own choice; without it Vern decides by what it finds. */
        fun read(raw: String, asQuiz: Boolean? = null, table: Boolean = false): StudyPaste {
            val text = raw.take(LIMIT).trim()
            if (text.startsWith(AI_PROMPT_OPENING)) return StudyPaste(ownRequest = true)
            val questions = if (asQuiz == false) emptyList() else AiResultParser.parseQuiz(text)
            val cards = when {
                questions.isNotEmpty() || asQuiz == true -> emptyList()
                else -> listOf(',', ';').firstNotNullOfOrNull { mark -> if (table || DelimitedCards.hasHeading(text, mark)) DelimitedCards.read(text, mark) else null }
                    ?: AiResultParser.parseFlashcards(text)
            }
            val freshCards = cards.distinctBy { it.front.lowercase() to it.back.lowercase() }
            val freshQuestions = questions.distinctBy { it.question.lowercase() }
            val found = cards.map { it.front + " " + it.back } + questions.map { q -> (listOf(q.question, q.explanation) + q.options).joinToString(" ") }
            return StudyPaste(freshCards, freshQuestions, unread(text, found), cards.size - freshCards.size + questions.size - freshQuestions.size)
        }

        private fun letters(text: String) = text.lowercase().filter { it.isLetterOrDigit() }
        private val label = Regex("""^\W*(?:q|a|front|back|question|answer|term|definition|concept|meaning|prompt|explanation|reason|why)?\s*\d*\W*[:.)]\s*""", RegexOption.IGNORE_CASE)
        private val answerOnly = Regex("""^\W*(?:(?:correct\s*)?answers?(?:\s*key)?|page|p\.)\b.*""", RegexOption.IGNORE_CASE)

        /**
         * Lines that look like part of a card and ended up in none. An AI's greeting is not worth a warning,
         * so a line counts only when it carries a mark: a label, a number, a table edge.
         * shortcut: works on lines, so an unread row inside JSON is not listed.
         */
        private fun unread(text: String, found: List<String>): List<UnreadLine> {
            if (found.isEmpty() || text.startsWith("[") || text.startsWith("{") || text.contains("```")) return emptyList()
            val known = letters(found.joinToString(" "))
            return text.lines().mapIndexedNotNull { i, line ->
                val marked = label.containsMatchIn(line) || line.trim().startsWith("|") || line.contains('\t')
                val body = letters(line.replace(label, ""))
                UnreadLine(i + 1, line.trim()).takeIf { marked && body.isNotEmpty() && letters(line) !in known && body !in known &&
                    !answerOnly.matches(line) && !line.trim().trimEnd(':').matches(Regex("(?i).*\\b(cards|flashcards|quiz|questions|concepts|table)")) &&
                    !line.contains("---") && line.split('|', '\t').any { cell -> letters(cell).let { it.isNotEmpty() && it !in known && it !in headingWords } } }
            }
        }
        private val headingWords = setOf("front", "back", "term", "definition", "question", "answer")

        /** What to send with a text to any AI app, so its reply can be read back here. */
        fun request(quiz: Boolean): String = AI_PROMPT_OPENING + "\n\n" + if (quiz) """
            Write a quiz of 10 questions from the text I give you. Use only what the text says. Write every question exactly like this, with an empty line between them:

            Q: the question
            A) first choice
            B) second choice
            C) third choice
            D) fourth choice
            Answer: the letter
            Explanation: one short sentence saying why
        """.trimIndent() else """
            Make 15 flash cards from the text I give you. Use only what the text says. Write every card exactly like this, with an empty line between them:

            Q: a short question
            A: the answer, as short as it can be
            Page: the page number, if the text shows it
        """.trimIndent()
    }
}

/** Cards on their way into the library: into a new deck, or an existing one when [setId] names it. */
data class CardImport(val name: String, val cards: List<Flashcard>, val documentId: String = "pasted", val setId: String? = null)
