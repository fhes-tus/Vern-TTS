package com.veritas.reader

/**
 * Repairs documents that were corrupted by pseudo-table formatting
 * (where ordinary words in paragraphs were wrapped with '|' pipe symbols).
 */
object DocumentTextRepairer {
    private val WHITESPACE_REGEX = Regex("""\s+""")

    private val TABLE_DIVIDER_REGEX = Regex("""^\|(?:\s*:?---+:?\s*\|)+$""")

    fun isTableDividerLine(line: String): Boolean = line.trim().matches(TABLE_DIVIDER_REGEX)

    private fun isPipeTableLine(line: String): Boolean {
        val trimmed = line.trim()
        return trimmed.startsWith("|") && trimmed.endsWith("|") && trimmed.length > 2 && !isTableDividerLine(trimmed)
    }

    private fun StringBuilder.lastNonWhitespaceChar(): Char? {
        for (i in length - 1 downTo 0) {
            val c = this[i]
            if (!c.isWhitespace()) return c
        }
        return null
    }

    fun isPseudoTableLine(line: String): Boolean {
        val trimmed = line.trim()
        if (!trimmed.contains("|") || isTableDividerLine(trimmed)) return false
        val segments = trimmed.split("|").map { it.trim() }.filter { it.isNotEmpty() }
        if (segments.isEmpty()) return false

        // In pseudo-tables, almost every cell is a single word of prose (e.g. "| me | to | a | larger |")
        if (segments.size >= 3) {
            val singleWordCount = segments.count { !it.contains(" ") }
            if (singleWordCount.toFloat() / segments.size >= 0.75f) {
                return true
            }
        }

        // Trailing/leading pipe on short 1-2 word fragments (e.g. "sidewalk | as |", "moments |", "the |")
        if (trimmed.startsWith("|") || trimmed.endsWith("|")) {
            if (segments.size in 1..2 && segments.all { !it.contains(" ") || it.split(WHITESPACE_REGEX).size <= 2 }) {
                return true
            }
        }
        return false
    }

    /** Which of [lines] belong to a real table: a run of table rows with a divider, or with the same number of cells in each row. */
    private fun realTableLines(lines: List<String>): BooleanArray {
        val real = BooleanArray(lines.size)
        var start = 0
        while (start < lines.size) {
            var end = start
            while (end < lines.size && (isPipeTableLine(lines[end]) || isTableDividerLine(lines[end]))) end++
            if (end == start) { start++; continue }
            val run = lines.subList(start, end)
            if (run.any(::isTableDividerLine) || run.size > 1 && run.map { row -> row.trim().count { it == '|' } }.distinct().size == 1)
                real.fill(true, start, end)
            start = end
        }
        return real
    }

    /** Mends the damaged paragraphs only. Every other line, and every real table, stays exactly as it was. */
    fun repairPseudoTables(rawText: String): String {
        if (!rawText.contains("|")) return rawText
        val lines = rawText.lines()
        val real = realTableLines(lines)
        val damaged = BooleanArray(lines.size) { !real[it] && isPseudoTableLine(lines[it]) }
        if (damaged.none { it }) return rawText

        fun inParagraph(index: Int) = index < lines.size && lines[index].isNotBlank() && !real[index]
        val output = mutableListOf<String>()
        var changed = false
        var start = 0
        while (start < lines.size) {
            if (!inParagraph(start)) { output += lines[start++]; continue }
            var end = start
            while (inParagraph(end)) end++
            // The damage always ran over several lines; one such line alone may be the writer's own.
            if ((start until end).count { damaged[it] } < 2) { output += lines.subList(start, end); start = end; continue }
            // The damage also cut a sentence in two with a blank line.
            val next = (end until lines.size).firstOrNull { lines[it].isNotBlank() }
            val last = lines[end - 1].trim().trimEnd('|', ' ').lastOrNull()
            if (next != null && inParagraph(next) && last !in listOf('.', '!', '?', ':', '"', '”') &&
                lines[next].trim().first().isLowerCase()) {
                end = next
                while (inParagraph(end)) end++
            }
            output += mergeWrappedLines((start until end).mapNotNull { index ->
                if (!damaged[index]) lines[index]
                else lines[index].split("|").map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" ").ifBlank { null }
            })
            changed = true
            start = end
        }
        return if (changed) output.joinToString("\n") else rawText
    }

    /** Joins lines that were broken in the middle of a sentence. */
    private fun mergeWrappedLines(lines: List<String>): String {
        val output = StringBuilder()
        var i = 0
        while (i < lines.size) {
            val line = lines[i].trim()
            if (line.isBlank()) {
                // If previous line did not finish a sentence, do not start a new paragraph
                val prevChar = output.lastNonWhitespaceChar()
                val isPrevTerminal = prevChar in listOf('.', '!', '?', ':', '"', '”')
                if (isPrevTerminal) {
                    if (output.isNotEmpty() && !output.endsWith("\n\n")) {
                        output.append("\n\n")
                    }
                }
                i++
                continue
            }

            // Keep structural lines (page markers, headings, real markdown tables) intact
            if (line.startsWith("[[VERITAS_PAGE:") || line.startsWith("#") || (line.startsWith("|") && line.endsWith("|"))) {
                if (output.isNotEmpty() && !output.endsWith("\n\n")) {
                    output.append("\n\n")
                }
                output.append(line).append("\n\n")
                i++
                continue
            }

            if (output.isEmpty() || output.endsWith("\n\n")) {
                output.append(line)
            } else {
                val prevChar = output.lastNonWhitespaceChar()
                val isPrevTerminal = prevChar in listOf('.', '!', '?', ':', '"', '”')

                if (isPrevTerminal) {
                    // Check if next line starts with lowercase (sentence wrapped after period/abbrev)
                    val nextStartsLower = line.firstOrNull()?.isLowerCase() == true
                    if (nextStartsLower) {
                        output.append(" ").append(line)
                    } else {
                        output.append("\n\n").append(line)
                    }
                } else {
                    // Line was wrapped in the middle of a running sentence
                    output.append(" ").append(line)
                }
            }
            i++
        }

        return output.toString().replace(Regex("""\n{3,}"""), "\n\n").trim()
    }
}
