package com.veritas.reader

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/** The cell at [row] and [column] covers [down] rows and [across] columns. Rows are counted as the text keeps them. */
data class TableSpan(val row: Int, val column: Int, val down: Int, val across: Int)

/**
 * One line of a cell. [marker] is a list mark that Word or PowerPoint draws, so it is not in the text; [level] tells how far the line is set in.
 * Places count characters without white space: [bold] holds a start and an end for each bold part of the line, and [start]
 * is the place of the line in its cell. [joined]: a "; " that is only in the text stands before it.
 */
data class CellLine(val marker: String = "", val level: Int = 0, val bold: List<Int> = emptyList(), val start: Int = 0, val joined: Boolean = false)

/** How the document draws one cell. [fill] is its colour, 0 for none; [place] is where its words stand, one of 't', 'c' and 'b'. */
data class CellLook(val row: Int, val column: Int, val lines: List<CellLine> = emptyList(), val fill: Int = 0, val place: Char = 't') {
    val plain get() = fill == 0 && place == 't' && lines.size <= 1 && lines.all { it.marker.isEmpty() && it.level == 0 && it.bold.isEmpty() }
}

/**
 * How the document draws a table whose words are in the text. Nothing here is needed to read the table.
 * [looks] has the cells that are more than one plain line, and [grid] tells that there are lines between the cells.
 * [widths] are shares of a thousand. [align] has a line for each row and a letter for each cell, see [ALIGN_CENTER] and [ALIGN_END].
 */
data class TableLayout(val spans: List<TableSpan> = emptyList(), val widths: List<Int> = emptyList(), val align: List<String> = emptyList(),
    val looks: List<CellLook> = emptyList(), val grid: Boolean = false) {
    companion object {
        const val ALIGN_START = '.'
        const val ALIGN_CENTER = 'c'
        /** The right side, or the left one where lines run from right to left. */
        const val ALIGN_END = 'r'
        const val MAX_COLUMNS = 100
        const val MAX_SPANS = 5_000

        /** [rows] are those of the document, of which the writer leaves out the blank ones. Null when there is nothing to keep. */
        internal fun of(rows: List<List<String>>, spans: List<TableSpan>, widths: List<Double?>, align: List<String>,
            looks: List<CellLook> = emptyList(), grid: Boolean = false): TableLayout? {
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
            val drawn = looks.filter { !it.plain && it.row in rows.indices && before[it.row + 1] > before[it.row] && it.column < columns }.take(MAX_SPANS).map { it.copy(row = before[it.row]) }
            return TableLayout(kept, shares(widths, columns), if (lines.all { it.isEmpty() }) emptyList() else lines, drawn, grid)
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
            found.flatMapIndexed { index, layout -> parts[index].indices.map { layout?.align?.getOrNull(it).orEmpty() } },
            found.flatMapIndexed { index, layout -> layout?.looks.orEmpty().map { it.copy(row = it.row + firsts[index]) } },
            found.any { it?.grid == true }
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
                val rows = DocumentTextWriter.storedRows(table)
                val key = key(page.number, rows)
                if (!seen.add(key)) continue
                val looks = layout.looks.map { look -> look.copy(lines = CellLines.placed(look.lines, table.rows.getOrNull(look.row)?.getOrNull(look.column).orEmpty(), rows.getOrNull(look.row)?.getOrNull(look.column).orEmpty())) }
                val json = JSONObject().put("key", key).put("spans", JSONArray(layout.spans.flatMap { listOf(it.row, it.column, it.down, it.across) }))
                    .put("widths", JSONArray(layout.widths)).put("align", JSONArray(layout.align)).put("grid", layout.grid)
                JSONArray(looks.filterNot { it.plain }.map { look -> JSONArray(listOf(look.row, look.column, look.fill, look.place.toString()) +
                    look.lines.map { JSONArray(listOf(it.start, if (it.joined) 1 else 0, it.level, it.marker) + it.bold) }) })
                    // The looks are left out before a table loses its merged cells.
                    .takeIf { it.length() > 0 && it.toString().length < (room - json.toString().length) / 2 }?.let { json.put("looks", it) }
                room -= json.toString().length + 1
                if (room < 0) break
                tables.put(json)
            }
            if (tables.length() == 0) "" else JSONObject().put("version", VERSION).put("tables", tables).toString()
        }.getOrDefault("")

        private fun look(json: JSONArray) = CellLook(json.getInt(0), json.getInt(1), (4 until json.length()).map { at ->
            val line = json.getJSONArray(at)
            CellLine(line.getString(3), line.getInt(2).coerceIn(0, 8), (4 until line.length()).map(line::getInt), line.getInt(0), line.getInt(1) == 1)
        }, json.getInt(2), json.getString(3).firstOrNull() ?: 't')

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
                    List(align.length()) { align.getString(it) },
                    table.optJSONArray("looks")?.let { looks -> List(looks.length()) { look(looks.getJSONArray(it)) } }.orEmpty(),
                    table.optBoolean("grid")
                )
            })
        }.getOrDefault(NONE)
    }
}

/** Finds the lines of a cell again in its words, which the text keeps in one line. */
internal object CellLines {
    class Drawn(val text: String, val line: CellLine, /** Places in [text]. */ val bold: List<IntRange>)

    private fun solid(text: String) = text.filterNot { it.isWhitespace() }

    /** The [lines] of the cell [source] with their places in [shown], the same cell as the page has it; none when it says something else. */
    fun placed(lines: List<CellLine>, source: String, shown: String): List<CellLine> {
        val texts = source.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (texts.size != lines.size) return emptyList()
        val all = solid(shown)
        var at = 0
        return lines.mapIndexed { index, line ->
            // Cleaned as the whole text is, so that a changed fraction or power is found.
            val text = solid(ReaderTableRules.cells(MathText.beautify("| ${texts[index].replace('|', '/')} |".normalizeExtractedText())).first())
            val joined = index > 0 && !DocumentTextWriter.endsLine(texts[index - 1])
            if (joined) at++
            if (!all.startsWith(text, at)) return emptyList()
            val length = solid(texts[index]).length
            val bold = if (text.length == length) line.bold else if (line.bold == listOf(0, length)) listOf(0, text.length) else emptyList()
            line.copy(bold = bold, start = at, joined = joined).also { at += text.length }
        }.takeIf { at == all.length }.orEmpty()
    }

    /** The lines to draw for a cell that says [text]; null when the [lines] do not fit it. */
    fun drawn(text: String, lines: List<CellLine>): List<Drawn>? {
        val places = text.indices.filterNot { text[it].isWhitespace() }
        if (lines.isEmpty() || places.isEmpty()) return null
        return lines.mapIndexed { index, line ->
            val next = lines.getOrNull(index + 1)
            val end = (next?.let { it.start - if (it.joined) 1 else 0 } ?: places.size) - 1
            if (line.start !in 0..end || end > places.lastIndex) return null
            val from = places[line.start]
            Drawn(text.substring(from, places[end] + 1), line, line.bold.chunked(2).filter { it.size == 2 && it[0] in 0 until it[1] && line.start + it[1] - 1 <= end }
                .map { (first, last) -> places[line.start + first] - from..places[line.start + last - 1] - from })
        }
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
