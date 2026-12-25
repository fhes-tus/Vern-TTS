package com.veritas.reader

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import org.jsoup.parser.Parser

/** Turns one chapter file of an EPUB into blocks. */
internal object EpubChapterReader {
    private val BLOCKS = setOf("p", "div", "section", "article", "blockquote", "body", "html", "header", "footer", "main", "figure", "figcaption", "aside", "address",
        "center", "dl", "dt", "dd", "caption", "form", "fieldset", "details", "summary", "hgroup", "tr", "td", "th")
    private val SILENT = setOf("script", "style", "head", "title", "template", "rt", "rp", "nav", "noscript", "object")
    private val NOTE_KINDS = setOf("footnote", "endnote", "rearnote", "note", "doc-footnote", "doc-endnote")
    private val TYPED_MARKER = Regex("""^(\(?(?:\d{1,3}|[a-zA-Z])[.)])\s+(?=\S)""")

    private val WIDTH = Regex("""(\d{1,6}(?:\.\d{1,6})?)\s*(%|[a-zA-Z]{0,3})""")

    /** [note] gives the text of a note that stands in a file the book does not show by itself, by path and id. */
    fun read(html: String, chapterPath: String, note: (String, String) -> String? = { _, _ -> null }): List<DocBlock> = read(parse(html), chapterPath, note)

    fun read(document: Document, chapterPath: String, note: (String, String) -> String?): List<DocBlock> {
        val chapter = Chapter(document, chapterPath, note)
        return Reader(chapter).read(document) + chapter.notes
    }

    /** XHTML closes tags that HTML does not, such as `<a id="x"/>`; read as HTML they would swallow what follows. */
    fun parse(html: String): Document = html.trimStart('\uFEFF').let { source ->
        val opening = source.take(600)
        if (opening.startsWith("<?xml") || "http://www.w3.org/1999/xhtml" in opening) Jsoup.parse(source, "", Parser.xmlParser()) else Jsoup.parse(source)
    }

    /** The file a link in [from] points to, by its name in the archive. */
    fun path(from: String, href: String): String {
        val target = href.substringBefore('#').let { runCatching { java.net.URLDecoder.decode(it.replace("+", "%2B"), "UTF-8") }.getOrDefault(it) }
        if (target.isEmpty()) return from
        val parts = if (target.startsWith('/')) mutableListOf() else from.substringBeforeLast('/', "").split('/').filter { it.isNotEmpty() }.toMutableList()
        for (part in target.split('/')) when (part) { "", "." -> Unit; ".." -> parts.removeLastOrNull(); else -> parts += part }
        return parts.joinToString("/")
    }

    /** The text of the note with this [id], without its number and the arrow back. */
    fun noteText(document: Document, id: String, path: String): String? {
        var element: Element? = document.getElementById(id)
        // The id can stand on an empty anchor inside the note.
        while (element != null && element.name() !in BLOCKS && element.name() != "li") element = element.parent()
        return element?.let { Chapter(document, path) { _, _ -> null }.noteText(it) }?.takeIf { it.isNotBlank() }
    }

    private fun Element.name() = normalName().substringAfterLast(':')
    private fun Element.kinds() = (attr("epub:type") + " " + attr("role")).split(' ')

    private class Chapter(document: Document, val path: String, val fetch: (String, String) -> String?) {
        val notes = mutableListOf<DocBlock.Note>()
        /** The number by which each note of this file is called, by the note's id. */
        val labels: Map<String, String> = document.select("a[href^=#]").filter { isMark(it) }.mapNotNull { mark -> number(mark)?.let { mark.attr("href").drop(1) to it } }
            .asReversed().toMap()

        fun isMark(link: Element): Boolean = link.kinds().any { it == "noteref" || it == "doc-noteref" } || '#' in link.attr("href") &&
            (link.parent()?.name() == "sup" || link.childrenSize() == 1 && link.child(0).name() == "sup" && link.ownText().isBlank())

        fun number(mark: Element): String? = Regex("""^\W*(\d{1,4})\W*$""").matchEntire(mark.text())?.groupValues?.get(1)

        fun isNote(element: Element) = element.kinds().any { it in NOTE_KINDS }

        fun noteText(element: Element): String {
            val text = Reader(this).read(element).mapNotNull(::words).joinToString(" ").replace(Regex("\\s+"), " ")
            return text.replace(Regex("""^[\[(]?(?:\d{1,4}|[⁰¹²³⁴-⁹]+|[*†‡§])[\])]?[.:]?\s+"""), "").trim { it.isWhitespace() || it in "↩↵⏎↑←\uFE0E" }
        }

        fun add(element: Element) {
            val label = labels[element.id()] ?: Regex("""\d+$""").find(element.id())?.value ?: "${notes.size + 1}"
            noteText(element).takeIf { it.isNotBlank() }?.let { notes += DocBlock.Note(label, it) }
        }

        private fun words(block: DocBlock): String? = when (block) {
            is DocBlock.Paragraph -> block.text; is DocBlock.Heading -> block.text; is DocBlock.ListItem -> block.text; is DocBlock.Code -> block.text
            is DocBlock.Table -> block.rows.joinToString("; ") { row -> row.filter { it.isNotBlank() }.joinToString(", ") }
            else -> null
        }
    }

    private class Reader(private val chapter: Chapter, private var level: Int = -1) {
        private val blocks = mutableListOf<DocBlock>()
        private val text = StringBuilder()
        /** Pictures met after the words of a paragraph began: they follow it. */
        private val waiting = mutableListOf<DocBlock.Image>()
        private var shape: (String) -> DocBlock = { DocBlock.Paragraph(it) }
        private var heading = false

        fun read(element: Element): List<DocBlock> { element.childNodes().forEach(::walk); flush(); return blocks }

        private fun flush() {
            val words = text.toString().trim()
            text.clear()
            if (words.isNotEmpty()) { blocks += shape(words); shape = { DocBlock.Paragraph(it) } }
            blocks += waiting
            waiting.clear()
        }

        private fun append(words: String) {
            for (char in words) when {
                char == '\u00AD' -> Unit
                char == '\u00A0' -> text.append(char)
                char.isWhitespace() -> if (text.isNotEmpty() && !text.last().isWhitespace()) text.append(' ')
                else -> text.append(char)
            }
        }

        private fun walk(node: Node) {
            when (node) { is TextNode -> append(node.wholeText); is Element -> element(node); else -> Unit }
        }

        private fun inside(element: Element) = element.childNodes().forEach(::walk)

        private fun element(element: Element) {
            val name = element.name()
            if (chapter.isNote(element)) { chapter.add(element); return }
            if (name in SILENT || element.hasAttr("hidden") || Regex("""display\s*:\s*none""").containsMatchIn(element.attr("style"))) return
            if (element.kinds().any { it == "pagebreak" || it == "doc-pagebreak" || it == "backlink" || it == "doc-backlink" }) return
            when (name) {
                "br" -> { lineBreak(); inside(element) }
                "hr" -> flush()
                "h1", "h2", "h3", "h4", "h5", "h6" -> {
                    flush()
                    heading = true
                    shape = { DocBlock.Heading(name[1].digitToInt().coerceAtMost(4), it) }
                    inside(element)
                    flush()
                    heading = false
                    shape = { DocBlock.Paragraph(it) }
                }
                "pre" -> { flush(); element.wholeText().trim('\n', '\r').takeIf { it.isNotBlank() }?.let { blocks += DocBlock.Code(it) } }
                "ul", "ol" -> list(element, name == "ol")
                "li" -> item(element, "•")
                "table" -> { flush(); table(element) }
                "img", "image" -> { picture(element); inside(element) }
                "svg" -> element.select("*").filter { it.name() == "image" }.forEach(::picture)
                "math" -> append(math(element))
                "a" -> if (chapter.isMark(element)) mark(element) else inside(element)
                "sup", "sub" -> script(element, name == "sup")
                in BLOCKS -> { flush(); inside(element); flush() }
                else -> inside(element)
            }
        }

        private fun lineBreak() {
            while (text.isNotEmpty() && text.last() == ' ') text.setLength(text.length - 1)
            when { text.isEmpty() -> Unit; heading -> text.append(' '); text.last() == '\n' -> flush(); else -> text.append('\n') }
        }

        private fun mark(link: Element) {
            val label = chapter.number(link)
            // 1990² would be read as a power.
            if (label != null && text.lastOrNull()?.isDigit() != true) text.append(MathText.raised(label))
            val path = path(chapter.path, link.attr("href"))
            if (path != chapter.path) chapter.fetch(path, link.attr("href").substringAfter('#', ""))?.let { chapter.notes += DocBlock.Note(label ?: "${chapter.notes.size + 1}", it) }
        }

        private fun script(element: Element, up: Boolean) {
            val words = element.text().trim()
            val variable = text.lastOrNull()?.isLetter() == true && text.getOrNull(text.length - 2)?.isLetter() != true
            val script = when {
                text.isEmpty() || element.select("a").any { chapter.isMark(it) } -> null
                up && variable && words == "n" -> "ⁿ"
                up -> MathText.raised(words)
                else -> MathText.lowered(words)
            }
            if (script != null) text.append(script) else inside(element)
        }

        private fun list(list: Element, numbered: Boolean) {
            flush()
            level++
            var number = list.attr("start").toIntOrNull() ?: 1
            val format = when (list.attr("type")) { "a" -> "lowerLetter"; "A" -> "upperLetter"; "i" -> "lowerRoman"; "I" -> "upperRoman"; else -> "decimal" }
            for (child in list.childNodes()) if (child is Element && child.name() == "li") {
                number = child.attr("value").toIntOrNull() ?: number
                if (chapter.isNote(child)) chapter.add(child) else item(child, if (numbered) WordNumbering.number(number, format) + "." else "•")
                number++
            } else walk(child)
            flush()
            level--
        }

        private fun item(element: Element, marker: String) {
            flush()
            val depth = level.coerceAtLeast(0)
            // Some books type the number themselves.
            shape = { words -> TYPED_MARKER.find(words)?.let { DocBlock.ListItem(depth, it.groupValues[1], words.substring(it.range.last + 1)) } ?: DocBlock.ListItem(depth, marker, words) }
            inside(element)
            flush()
            shape = { DocBlock.Paragraph(it) }
        }

        private fun picture(element: Element) {
            val source = element.attr("src").ifEmpty { element.attr("xlink:href") }.ifEmpty { element.attr("href") }.trim()
            val said = element.attr("alt").trim()
            // A decorated first letter is a picture in many books.
            if (said.length == 1 && said[0].isLetter() && element.parent()?.text()?.trim()?.firstOrNull()?.isLowerCase() == true && text.isBlank()) { text.append(said); return }
            if (source.isEmpty() || source.startsWith("data:") || "://" in source) return
            val picture = DocBlock.Image(path(chapter.path, source), said)
            if (text.isBlank()) blocks += picture else waiting += picture
        }

        private fun rows(table: Element): List<Element> = table.children().flatMap { child ->
            when (child.name()) { "tr" -> listOf(child); "thead", "tbody", "tfoot" -> rows(child); else -> emptyList() }
        }

        private fun table(table: Element) {
            table.children().filter { it.name() == "caption" }.forEach(::element)
            val rows = rows(table).map { row -> row.children().filter { it.name() == "td" || it.name() == "th" } }
            // One column is a frame around its content, not a table.
            if (rows.all { it.size <= 1 }) { rows.flatten().forEach { blocks += Reader(chapter, level).read(it) }; return }
            val pictures = mutableListOf<DocBlock.Image>()
            /** Rows that a cell above still covers, by column. */
            val covered = mutableMapOf<Int, Int>()
            val spans = mutableListOf<TableSpan>()
            val align = mutableListOf<String>()
            val looks = mutableListOf<CellLook>()
            val all = rows.mapIndexed { index, row ->
                val line = mutableListOf<String>()
                val sides = StringBuilder()
                fun skipCovered() { while ((covered[line.size] ?: 0) > 0) { covered[line.size] = covered.getValue(line.size) - 1; line += "" } }
                for (cell in row) {
                    skipCovered()
                    val inside = Reader(chapter, level).read(cell)
                    pictures += inside.filterIsInstance<DocBlock.Image>()
                    val down = (cell.attr("rowspan").toIntOrNull() ?: 1).coerceIn(1, 1_000)
                    val columns = (cell.attr("colspan").toIntOrNull() ?: 1).coerceIn(1, 63)
                    spans += TableSpan(index, line.size, down, columns)
                    looks += look(index, line.size, cell, inside)
                    sides.append(".".repeat(line.size - sides.length)).append(side(cell, table))
                    repeat(columns) { across ->
                        if (down > 1) covered[line.size] = down - 1
                        line += if (across == 0) inside.mapNotNull(::cellText).joinToString("\n") else ""
                    }
                }
                skipCovered()
                align += sides.toString()
                line.toList()
            }
            val cells = all.filter { row -> row.any { it.isNotBlank() } }
            if (cells.isNotEmpty()) blocks += DocBlock.Table(cells).also { it.layout = TableLayout.of(all, spans, widths(table, rows), align, looks, (table.attr("border").toIntOrNull() ?: 0) > 0) }
            blocks += pictures
        }

        /** Where the words of a cell stand, as the page itself says it. shortcut: style sheets are not read, add them when books turn out to need it. */
        private fun side(cell: Element, table: Element): Char {
            val inside = cell.children().singleOrNull()
            val said = (listOfNotNull(inside, cell) + cell.parents().takeWhile { it != table } + listOf(table)).firstNotNullOfOrNull { element ->
                style(element, "text-align").ifEmpty { if (element === table) "" else element.attr("align") }.trim().lowercase().takeIf { it.isNotEmpty() }
            }
            val fromTheRight = cell.closest("[dir]")?.attr("dir").equals("rtl", ignoreCase = true)
            return when (said) {
                "center" -> TableLayout.ALIGN_CENTER
                "end" -> TableLayout.ALIGN_END
                "right" -> if (fromTheRight) TableLayout.ALIGN_START else TableLayout.ALIGN_END
                "left" -> if (fromTheRight) TableLayout.ALIGN_END else TableLayout.ALIGN_START
                else -> TableLayout.ALIGN_START
            }
        }

        private fun style(element: Element, name: String): String = element.attr("style").split(';')
            .firstOrNull { it.substringBefore(':').trim().equals(name, ignoreCase = true) }?.substringAfter(':', "")?.substringBefore('!')?.trim().orEmpty()

        /** The widths of the columns when all are given in one unit: on their own elements, or on the first row that names every column. */
        private fun widths(table: Element, rows: List<List<Element>>): List<Double?> {
            val columns = table.children().flatMap { child -> if (child.name() == "colgroup" && child.children().isNotEmpty()) child.children() else listOf(child) }
                .filter { it.name() == "col" || it.name() == "colgroup" }
                .flatMap { column -> List((column.attr("span").toIntOrNull() ?: 1).coerceIn(1, 63)) { column } }
            val named = columns.ifEmpty { rows.firstOrNull { row -> row.isNotEmpty() && row.none { it.hasAttr("colspan") } }.orEmpty() }
                .map { WIDTH.matchEntire(style(it, "width").ifEmpty { it.attr("width").trim() }) }
            return if (named.mapNotNull { it?.groupValues?.get(2)?.lowercase()?.ifEmpty { "px" } }.distinct().size > 1) emptyList()
                else named.map { it?.groupValues?.get(1)?.toDoubleOrNull() }
        }

        /** The lines of a cell. shortcut: bold inside a line is not kept, only a whole bold cell. */
        private fun look(row: Int, column: Int, cell: Element, inside: List<DocBlock>): CellLook {
            val strong = cell.name() == "th" || cell.select("b, strong").text().let { it.isNotBlank() && it.trim() == cell.text().trim() }
            val lines = inside.flatMap { block ->
                val item = block as? DocBlock.ListItem
                cellText(block).orEmpty().lines().filter { it.isNotBlank() }.mapIndexed { index, line ->
                    CellLine(if (index == 0 && item?.marker == "•") "•" else "", item?.level?.coerceIn(0, 8) ?: 0, if (strong) listOf(0, line.count { !it.isWhitespace() }) else emptyList())
                }
            }
            return CellLook(row, column, lines, cellColour(style(cell, "background-color").ifEmpty { cell.attr("bgcolor") }.removePrefix("#")))
        }

        private fun cellText(block: DocBlock): String? = when (block) {
            is DocBlock.Paragraph -> block.text; is DocBlock.Heading -> block.text; is DocBlock.Code -> block.text
            is DocBlock.ListItem -> if (block.marker == "•") block.text else "${block.marker} ${block.text}"
            is DocBlock.Table -> block.rows.joinToString("\n") { row -> row.filter { it.isNotBlank() }.joinToString(", ") }
            else -> null
        }

        private fun math(element: Element): String {
            val parts = element.children().filter { !it.name().startsWith("annotation") }
            fun part(index: Int) = parts.getOrNull(index)?.let(::math).orEmpty().trim()
            fun grouped(words: String) = if (words.all { it.isLetterOrDigit() || it == '.' }) words else "($words)"
            fun up(words: String) = MathText.raised(words) ?: "^${grouped(words)}"
            fun down(words: String) = MathText.lowered(words) ?: "_${grouped(words)}"
            return when (element.name()) {
                "mfrac" -> grouped(part(0)) + "/" + grouped(part(1))
                "msup" -> grouped(part(0)) + up(part(1))
                "msub" -> part(0) + down(part(1))
                "msubsup" -> part(0) + down(part(1)) + up(part(2))
                "msqrt" -> "√" + grouped(parts.joinToString("") { math(it) }.trim())
                "mo" -> element.text().trim().let { if (it in setOf("=", "+", "−", "×", "÷", "<", ">", "≤", "≥", "≈", "≠", "→")) " $it " else it }
                else -> if (parts.isEmpty()) element.text() else parts.joinToString("") { math(it) }
            }
        }
    }
}
