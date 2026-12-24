package com.veritas.reader

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/** The cell at [row] and [column] covers [down] rows and [across] columns. Rows are counted as the text keeps them. */
data class TableSpan(val row: Int, val column: Int, val down: Int, val across: Int)

/**
 * How the document draws a table whose words are in the text. Nothing here is needed to read the table.
 * [widths] are shares of a thousand. [align] has a line for each row and a letter for each cell, see [ALIGN_CENTER] and [ALIGN_END].
 */
data class TableLayout(val spans: List<TableSpan> = emptyList(), val widths: List<Int> = emptyList(), val align: List<String> = emptyList()) {
    companion object {
        const val ALIGN_START = '.'
        const val ALIGN_CENTER = 'c'
        /** The right side, or the left one where lines run from right to left. */
        const val ALIGN_END = 'r'
        const val MAX_COLUMNS = 100
        const val MAX_SPANS = 5_000

        /** [rows] are those of the document, of which the writer leaves out the blank ones. Null when there is nothing to keep. */
        internal fun of(rows: List<List<String>>, spans: List<TableSpan>, widths: List<Double?>, align: List<String>): TableLayout? {
            val columns = rows.maxOfOrNull { it.size } ?: return null
            if (columns > MAX_COLUMNS) return null
            /** How many rows of the text come before each row of the document. */
            val before = IntArray(rows.size + 1)
            rows.forEachIndexed { index, row -> before[index + 1] = before[index] + if (row.any { it.isNotBlank() }) 1 else 0 }
            fun blank(row: Int, cells: IntRange) = cells.all { rows[row].getOrNull(it).isNullOrBlank() }
            val kept = spans.filter { (it.down > 1 || it.across > 1) && it.row in rows.indices && it.column in 0 until columns && it.down > 0 && it.across > 0 }
                .take(MAX_SPANS).mapNotNull { span ->
                    // A merge ends where it would hide words.
                    val last = (span.column + 1 until minOf(columns.toLong(), span.column.toLong() + span.across).toInt()).takeWhile { blank(span.row, it..it) }.lastOrNull() ?: span.column
                    val end = (span.row + 1 until minOf(rows.size.toLong(), span.row.toLong() + span.down).toInt()).takeWhile { blank(it, span.column..last) }.lastOrNull() ?: span.row
                    TableSpan(before[span.row], span.column, before[end + 1] - before[span.row], last - span.column + 1).takeIf { it.down > 1 || it.across > 1 && it.down > 0 }
                }
            val lines = align.filterIndexed { index, _ -> index < rows.size && before[index + 1] > before[index] }.map { it.trimEnd(ALIGN_START) }
            return TableLayout(kept, shares(widths, columns), if (lines.all { it.isEmpty() }) emptyList() else lines)
                .takeIf { it != TableLayout() }
        }

        private fun shares(widths: List<Double?>, columns: Int): List<Int> {
            val known = widths.filterNotNull().filter { it > 0 && it.isFinite() }
            if (known.size != columns || widths.size != columns) return emptyList()
            return known.map { (it * 1000 / known.sum()).toInt().coerceIn(1, 1000) }
        }
    }
}

/** The layouts of one book. Each belongs to a page and to the words of its table, so a table whose words were changed has none. */
data class TableLayouts(private val tables: Map<String, TableLayout>) {
    /** [starts]: the first row of every table of the text that the page shows as one. */
    fun find(page: Int, rows: List<List<String>>, starts: List<Int> = emptyList()): TableLayout? {
        if (tables.isEmpty()) return null
        val firsts = (listOf(0) + starts).distinct().filter { it in rows.indices }.sorted()
        val parts = firsts.mapIndexed { index, first -> rows.subList(first, firsts.getOrElse(index + 1) { rows.size }) }
        val found = parts.map { tables[key(page, it)] }
        if (found.all { it == null }) return null
        if (found.size == 1) return found[0]
        val oneWidth = parts.map { part -> part.maxOf { it.size } }.distinct().size == 1
        return TableLayout(
            found.flatMapIndexed { index, layout -> layout?.spans.orEmpty().map { it.copy(row = it.row + firsts[index]) } },
            found[0]?.widths?.takeIf { oneWidth }.orEmpty(),
            found.flatMapIndexed { index, layout -> parts[index].indices.map { layout?.align?.getOrNull(it).orEmpty() } }
        )
    }

    companion object {
        val NONE = TableLayouts(emptyMap())
        /** A book over this keeps the layouts of its first tables. */
        const val MAX_CHARS = 512 * 1024
        private const val VERSION = 1

        /** White space is left out: the text and the page do not keep all of it. */
        private fun key(page: Int, rows: List<List<String>>): String {
            val digest = MessageDigest.getInstance("SHA-256")
            for (row in rows) digest.update((row.joinToString("|") { cell -> cell.filterNot { it.isWhitespace() } } + "\n").toByteArray())
            return "$page:" + digest.digest().take(12).joinToString("") { "%02x".format(it) }
        }

        /** What is kept of [pages], or nothing. A layout is never worth losing a text for, so no fault leaves this function. */
        internal fun write(pages: List<DocumentPage>): String = runCatching {
            val tables = JSONArray()
            val seen = HashSet<String>()
            var room = MAX_CHARS - 100
            for (page in pages) for (table in page.blocks.filterIsInstance<DocBlock.Table>()) {
                val layout = table.layout ?: continue
                val key = key(page.number, DocumentTextWriter.storedRows(table))
                if (!seen.add(key)) continue
                val json = JSONObject().put("key", key).put("spans", JSONArray(layout.spans.flatMap { listOf(it.row, it.column, it.down, it.across) }))
                    .put("widths", JSONArray(layout.widths)).put("align", JSONArray(layout.align))
                room -= json.toString().length + 1
                if (room < 0) break
                tables.put(json)
            }
            if (tables.length() == 0) "" else JSONObject().put("version", VERSION).put("tables", tables).toString()
        }.getOrDefault("")

        /** A file that is broken, too large or of another version gives no layouts. */
        fun read(json: String): TableLayouts = if (json.isBlank() || json.length > MAX_CHARS) NONE else runCatching {
            val root = JSONObject(json)
            if (root.getInt("version") != VERSION) return NONE
            fun ints(array: JSONArray) = List(array.length()) { array.getInt(it) }
            val tables = root.getJSONArray("tables")
            TableLayouts(List(tables.length()) { tables.getJSONObject(it) }.associate { table ->
                val align = table.getJSONArray("align")
                table.getString("key") to TableLayout(
                    ints(table.getJSONArray("spans")).chunked(4).take(TableLayout.MAX_SPANS).map { (row, column, down, across) -> TableSpan(row, column, down, across) },
                    ints(table.getJSONArray("widths")).takeIf { widths -> widths.size <= TableLayout.MAX_COLUMNS && widths.all { it in 1..1000 } }.orEmpty(),
                    List(align.length()) { align.getString(it) }
                )
            })
        }.getOrDefault(NONE)
    }
}

/**
 * The layouts stand beside the text file [text] under the same name. The row of a book names its text file, so a change of
 * the text that takes a new file takes new layouts with it.
 */
internal object TableLayoutFile {
    fun of(text: File) = File(text.parentFile, text.name.removeSuffix(".txt") + ".tables.json")

    fun read(text: File): String = runCatching { of(text).takeIf { it.isFile && it.length() <= TableLayouts.MAX_CHARS }?.readText() }.getOrNull().orEmpty()

    fun write(text: File, layouts: String) {
        runCatching { if (layouts.isBlank()) of(text).delete() else of(text).writeText(layouts) }.onFailure { runCatching { of(text).delete() } }
    }

    fun deleteBoth(text: File) {
        runCatching { text.delete() }
        runCatching { of(text).delete() }
    }
}
