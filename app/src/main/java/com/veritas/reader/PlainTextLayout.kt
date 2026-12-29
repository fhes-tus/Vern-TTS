package com.veritas.reader

/** Which line breaks of a text file belong to it, and the rows of a file of values. */
internal object PlainTextLayout {
    /** Whether the lines were broken at a fixed width, as in older books: only those may be joined again. */
    fun isWrapped(text: String): Boolean = width(text) != null

    /** The usual length of a full line of a wrapped text, or null. */
    fun width(text: String): Int? {
        val lines = text.lines().map { it.trim() }
        val lengths = lines.map { it.length }.filter { it > 0 }.sorted()
        if (lengths.size < 8) return null
        val full = lengths[(lengths.size * 9 / 10).coerceAtMost(lengths.lastIndex)]
        val goesOn = lines.zipWithNext().filter { (line, next) -> line.isNotEmpty() && next.isNotEmpty() }.map { it.first.length }
        return full.takeIf { it in 50..100 && goesOn.isNotEmpty() && goesOn.count { length -> length >= full - 15 } >= goesOn.size * .7f }
    }

    /** The values of a CSV or TSV file, or null when it has a single column. */
    fun table(text: String): DocBlock.Table? = listOf(',', ';', '\t').map { separator -> rows(text, separator) }
        .maxByOrNull { rows -> rows.groupingBy { it.size }.eachCount().filterKeys { it > 1 }.values.maxOrNull() ?: 0 }
        ?.takeIf { rows -> rows.any { it.size > 1 } }?.let(DocBlock::Table)

    /** A long table over several pages, each beginning with the heading row. */
    fun pages(table: DocBlock.Table, rows: Int = 40): List<DocumentPage> {
        val heading = table.rows.take(1)
        return table.rows.drop(1).chunked(rows).ifEmpty { listOf(emptyList()) }
            .mapIndexed { index, part -> DocumentPage(index + 1, listOf(DocBlock.Table(heading + part))) }
    }

    private fun rows(text: String, separator: Char): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var index = 0
        fun endRow() {
            row.add(cell.toString().trim()); cell.clear()
            if (row.any { it.isNotEmpty() }) rows.add(row)
            row = mutableListOf()
        }
        while (index < text.length) {
            val char = text[index]
            when {
                quoted && char == '"' && text.getOrNull(index + 1) == '"' -> { cell.append('"'); index++ }
                quoted && char == '"' -> quoted = false
                quoted -> if (char != '\r') cell.append(char)
                char == '"' && cell.isBlank() -> { cell.clear(); quoted = true }
                char == separator -> { row.add(cell.toString().trim()); cell.clear() }
                char == '\n' || char == '\r' && text.getOrNull(index + 1) != '\n' -> endRow()
                char != '\r' -> cell.append(char)
            }
            index++
        }
        endRow()
        return rows
    }
}
