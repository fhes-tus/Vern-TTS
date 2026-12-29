package com.veritas.reader

/** What the page needs to know about a table before drawing it. */
internal object ReaderTableRules {
    private const val ROWS_LOOKED_AT = 20
    private const val LONGEST_HEADER = 60
    private val number = Regex("""^[(+\-−–±~<>≤≥]*\s*\p{Sc}?\s*\d[\d.,:/\s]*[^\d\s]{0,5}\)?$""")
    /** More rows than this are not drawn as one piece, however the document merges them. */
    private const val ROWS_TIED = 100
    private val year = Regex("""^(?:19|20)\d\d(?:[-–/]\d{2,4})?$""")

    /** The cells of a stored row, as the page shows them. */
    fun cells(line: String): List<String> = line.trim().removePrefix("|").removeSuffix("|").split('|')
        .map { cell -> ReadingTextCleanup.forDisplay(cell).ifEmpty { cell.trim() } }

    /**
     * The cells to draw in each row; those under a merged cell are left out. A merge that leaves the table, meets
     * another one or would hide words is not made.
     */
    fun grid(rows: List<List<String>>, spans: List<TableSpan>): List<List<TableSpan>> {
        val columns = rows.maxOfOrNull { it.size } ?: return emptyList()
        fun place(made: List<TableSpan>): List<List<TableSpan>> {
            val taken = Array(rows.size) { BooleanArray(columns) }
            val cells = List(rows.size) { mutableListOf<TableSpan>() }
            for (span in made) {
                if (span.row !in rows.indices || span.column !in 0 until columns || span.down !in 1..rows.size - span.row || span.across !in 1..columns - span.column) continue
                fun every(holds: (Int, Int) -> Boolean) = (span.row until span.row + span.down).all { row -> (span.column until span.column + span.across).all { holds(row, it) } }
                if (!every { row, column -> !taken[row][column] && (row == span.row && column == span.column || rows[row].getOrNull(column).isNullOrBlank()) }) continue
                every { row, column -> taken[row][column] = true; true }
                cells[span.row] += span
            }
            for (row in rows.indices) {
                for (column in 0 until columns) if (!taken[row][column]) cells[row] += TableSpan(row, column, 1, 1)
                cells[row].sortBy { it.column }
            }
            return cells
        }
        val grid = place(spans.map { if (it.down > ROWS_TIED) it.copy(down = 1) else it })
        val tooTall = runs(grid).filter { it.last - it.first >= ROWS_TIED }
        return if (tooTall.isEmpty()) grid else place(grid.flatten().map { cell -> if (tooTall.any { cell.row in it }) cell.copy(down = 1) else cell })
    }

    /** The rows that merged cells hold together; a row without any stands alone. */
    fun runs(grid: List<List<TableSpan>>): List<IntRange> {
        val runs = mutableListOf<IntRange>()
        var first = 0
        var last = 0
        grid.forEachIndexed { row, cells ->
            if (row > last) { runs += first..last; first = row; last = row }
            last = maxOf(last, cells.maxOfOrNull { it.row + it.down - 1 } ?: row)
        }
        return if (grid.isEmpty()) runs else runs + listOf(first..last)
    }

    /** The heights of the rows of a [run], given the height each cell needs. What a merged cell lacks goes to its last row; [line] is what stands between two rows. */
    fun rowHeights(run: IntRange, cells: List<Pair<TableSpan, Int>>, line: Int): IntArray {
        val heights = IntArray(run.last - run.first + 1)
        for ((cell, height) in cells.sortedBy { (cell, _) -> cell.row + cell.down }) {
            val last = cell.row + cell.down - 1 - run.first
            val others = (cell.row - run.first until last).sumOf { heights[it] + line }
            heights[last] = maxOf(heights[last], height - others)
        }
        return heights
    }

    /**
     * The first row is a header unless it looks like data. The stored text has no mark for it: extraction writes the
     * same line under the first row of every table.
     */
    fun hasHeader(rows: List<List<String>>): Boolean {
        val first = rows.firstOrNull() ?: return false
        val others = rows.drop(1).take(ROWS_LOOKED_AT)
        val columns = rows.take(ROWS_LOOKED_AT + 1).maxOf { it.size }
        if (others.isEmpty() || (1 until columns).any { first.getOrNull(it).isNullOrBlank() }) return false
        if (first.any { cell -> cell.count { it.isLetter() } > LONGEST_HEADER }) return false
        return first.indices.none { column ->
            val cell = first[column].trim()
            val below = others.mapNotNull { row -> row.getOrNull(column)?.trim()?.takeIf { it.isNotEmpty() } }
            number.matches(cell) && !year.matches(cell) && below.isNotEmpty() && below.all(number::matches)
        }
    }

    /**
     * One width a column, in the unit [measure] returns; stretched to [available] when the table is narrower. With the
     * [shares] of the document the same room is divided by them, but no column gets narrower than its longest word.
     */
    fun columnWidths(rows: List<List<String>>, available: Float, min: Float, max: Float, shares: List<Int> = emptyList(), measure: (String) -> Float): List<Float> {
        val widths = (0 until (rows.maxOfOrNull { it.size } ?: 0)).map { column ->
            rows.maxOf { row -> row.getOrNull(column)?.let(measure) ?: 0f }.coerceIn(min, max)
        }
        if (shares.isNotEmpty() && shares.size == widths.size && widths.isNotEmpty()) return shared(rows, widths.sum(), available, min, max, shares, measure)
        val total = widths.sum()
        return if (total <= 0f || total >= available) widths else widths.map { it * available / total }
    }

    /**
     * The widths of the document on a page [available] wide. Null when that is too narrow to read: a word that breaks, or a
     * column of long text less than [least] wide.
     */
    fun fitted(rows: List<List<String>>, available: Float, least: Float, shares: List<Int>, measure: (String) -> Float): List<Float>? {
        if (shares.isEmpty() || shares.size != rows.maxOfOrNull { it.size }) return null
        val words = longestWords(rows, shares.size, measure).map { it.coerceAtMost(least * 1.5f) }
        if (words.sum() > available) return null
        val widths = divided(available, shares, words)
        return widths.takeIf { it.indices.all { column -> it[column] >= minOf(least, rows.maxOf { row -> row.getOrNull(column)?.let(measure) ?: 0f } / 2) - .5f } }
    }

    private fun longestWords(rows: List<List<String>>, columns: Int, measure: (String) -> Float) = List(columns) { column ->
        rows.maxOf { row -> row.getOrNull(column)?.split(' ', '\n')?.maxByOrNull { it.length }?.takeIf { word -> word.none(::breaksAnywhere) }?.let(measure) ?: 0f }
    }

    /** [all] divided by the [shares], where no column gets less than its [least]. */
    private fun divided(all: Float, shares: List<Int>, least: List<Float>): List<Float> {
        val held = mutableSetOf<Int>()
        var widths: List<Float>
        do {
            val room = all - held.sumOf { least[it].toDouble() }.toFloat()
            val parts = shares.filterIndexed { column, _ -> column !in held }.sum().coerceAtLeast(1)
            widths = shares.mapIndexed { column, share -> if (column in held) least[column] else room * share / parts }
        } while (held.addAll(widths.indices.filter { widths[it] < least[it] }))
        return widths
    }

    private fun shared(rows: List<List<String>>, natural: Float, available: Float, min: Float, max: Float, shares: List<Int>, measure: (String) -> Float): List<Float> {
        var widths = divided(maxOf(available, natural), shares, longestWords(rows, shares.size, measure).map { it.coerceIn(min, max) })
        // Only a table that is moved sideways has a widest column: a page of its own would be too much.
        if (widths.sum() > available + 1f) widths = widths.map { it.coerceAtMost(max) }
        val total = widths.sum()
        return if (total >= available) widths else widths.map { it * available / total }
    }

    /** Scripts written without spaces: a line of them is not one long word. */
    private fun breaksAnywhere(letter: Char): Boolean = letter in '\u0E00'..'\u0EFF' || letter in '\u1000'..'\u109F' || letter in '\u1780'..'\u17FF' || letter in '\u2E80'..'\u9FFF' ||
        letter in '\uAC00'..'\uD7AF' || letter in '\uD800'..'\uDFFF' || letter in '\uF900'..'\uFAFF' || letter in '\uFF00'..'\uFFEF'
}
