package com.veritas.reader

/** The parts every reader (Word, slides, EPUB, CSV) turns a document into, before one writer stores them. */
internal sealed interface DocBlock {
    /** The title of a slide: a plain line. */
    data class Title(val text: String) : DocBlock
    data class Heading(val level: Int, val text: String) : DocBlock
    /** May hold line breaks, as poems do. */
    data class Paragraph(val text: String) : DocBlock
    /** [marker] is what stands before the text: "•", "◦", "3.", "a)". */
    data class ListItem(val level: Int, val marker: String, val text: String) : DocBlock
    data class Table(val rows: List<List<String>>) : DocBlock {
        /** How the document draws it. Not in the constructor: tables with the same words are the same block. */
        var layout: TableLayout? = null
    }
    data class Note(val label: String, val text: String) : DocBlock
    /** Written as [[VERITAS_IMAGE:n]], with n counted from 0 on each page. */
    data class Image(val path: String, val description: String = "") : DocBlock
    data class Code(val text: String) : DocBlock
}

/** [tight]: the lines of a slide, which stand one under the other. */
internal data class DocumentPage(val number: Int, val blocks: List<DocBlock>, val tight: Boolean = false)

internal object DocumentTextWriter {
    fun write(pages: List<DocumentPage>): String = pages.mapNotNull { page ->
        body(page).takeIf { it.isNotBlank() }?.let { ReaderTextIndex.pageMarker(page.number) + "\n" + it }
    }.joinToString("\n\n")

    private fun body(page: DocumentPage): String {
        val output = StringBuilder()
        var images = 0
        var previous: DocBlock? = null
        fun add(block: DocBlock, text: String) {
            if (text.isBlank()) return
            if (output.isNotEmpty()) output.append(if (page.tight && isLine(block) && previous?.let(::isLine) == true) "\n" else "\n\n")
            output.append(text)
            previous = block
        }
        for (block in page.blocks) when (block) {
            is DocBlock.Title -> add(block, block.text.trim())
            is DocBlock.Heading -> if (block.text.isNotBlank()) add(block, "#".repeat(block.level.coerceIn(1, 4)) + " " + block.text)
            is DocBlock.Paragraph -> add(block, block.text)
            is DocBlock.ListItem -> if (block.text.isNotBlank())
                add(block, "  ".repeat(block.level.coerceIn(0, 6)) + block.marker + " " + if (page.tight) block.text.replace("\n", "\n  ") else block.text)
            is DocBlock.Table -> add(block, table(block.rows))
            is DocBlock.Image -> add(block, "[[VERITAS_IMAGE:${images++}]]")
            is DocBlock.Code -> add(block, code(block.text))
            is DocBlock.Note -> Unit
        }
        val notes = page.blocks.filterIsInstance<DocBlock.Note>().filter { it.text.isNotBlank() }
        if (notes.isNotEmpty()) output.append(if (output.isEmpty()) "" else "\n\n").append("Notes:")
            .append(notes.joinToString("") { "\n\n${it.label}. ${it.text}" })
        return output.toString()
    }

    /** Each line of code between backticks, as the reader shows it. */
    fun code(text: String): String = text.lines().joinToString("\n") { if (it.isBlank() || '`' in it) it else "`$it`" }

    /** The cells of [table] as the page finds them in the finished text of a book. */
    fun storedRows(table: DocBlock.Table): List<List<String>> = MathText.beautify(table(table.rows).normalizeExtractedText()).lines()
        .filterIndexed { index, _ -> index != 1 }.map(ReaderTableRules::cells)

    private fun isLine(block: DocBlock) = block is DocBlock.ListItem || block is DocBlock.Paragraph

    /** Whether another line of a cell can follow [text] without a mark between them. */
    fun endsLine(text: String) = text.last() in ".!?:;,"

    /** Rows of one width. A line break or a bar inside a cell would break the stored row. */
    private fun table(source: List<List<String>>): String {
        val rows = source.filter { row -> row.any { it.isNotBlank() } }
        if (rows.isEmpty()) return ""
        val width = rows.maxOf { it.size }
        val lines = rows.map { row ->
            List(width) { column ->
                row.getOrElse(column) { "" }.lines().map { it.trim() }.filter { it.isNotEmpty() }
                    .reduceOrNull { all, line -> all + (if (endsLine(all)) " " else "; ") + line }.orEmpty().replace('|', '/')
            }.joinToString(" | ", "| ", " |")
        }
        return (listOf(lines.first(), List(width) { "---" }.joinToString(" | ", "| ", " |")) + lines.drop(1)).joinToString("\n")
    }
}

internal object ListMarkers {
    /** Bullets from symbol fonts come as private-use characters or odd letters; they all mean "a bullet". */
    fun clean(marker: String): String {
        val shown = marker.trim()
        return when {
            shown == "◦" -> shown
            shown.length > 1 && shown.any { it.isLetterOrDigit() } -> shown
            shown.singleOrNull()?.isDigit() == true -> shown
            else -> "•"
        }
    }
}
