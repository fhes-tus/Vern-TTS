package com.veritas.reader

/** What the page needs to know about a table before drawing it. */
internal object ReaderTableRules {
    private const val ROWS_LOOKED_AT = 20
    private const val LONGEST_HEADER = 60
    private val number = Regex("""^[(+\-−–±~<>≤≥]*\s*\p{Sc}?\s*\d[\d.,:/\s]*[^\d\s]{0,5}\)?$""")
    private val year = Regex("""^(?:19|20)\d\d(?:[-–/]\d{2,4})?$""")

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

    /** One width a column, in the unit [measure] returns; stretched to [available] when the table is narrower. */
    fun columnWidths(rows: List<List<String>>, available: Float, min: Float, max: Float, measure: (String) -> Float): List<Float> {
        val widths = (0 until (rows.maxOfOrNull { it.size } ?: 0)).map { column ->
            rows.maxOf { row -> row.getOrNull(column)?.let(measure) ?: 0f }.coerceIn(min, max)
        }
        val total = widths.sum()
        return if (total <= 0f || total >= available) widths else widths.map { it * available / total }
    }
}
