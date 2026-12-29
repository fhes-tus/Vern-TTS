package com.veritas.reader

import java.io.ByteArrayInputStream
import java.util.Locale
import org.w3c.dom.Element

sealed class DocxBlock {
    data class Heading(val level: Int, val text: String, val sourceFormat: DocxSourceFormat? = null) : DocxBlock()
    data class Paragraph(val text: String, val sourceFormat: DocxSourceFormat? = null) : DocxBlock()
    data class Bullet(val level: Int, val text: String, val sourceFormat: DocxSourceFormat? = null, val marker: String = "•") : DocxBlock()
    data class Table(val rows: List<List<String>>) : DocxBlock() {
        internal var layout: TableLayout? = null
    }
    class Image(private val loadBytes: () -> ByteArray, val description: String = "", val path: String = "") : DocxBlock() {
        constructor(imageBytes: ByteArray, description: String = "") : this({ imageBytes }, description)
        val imageBytes: ByteArray get() = loadBytes()
    }
}

data class DocxPage(
    val pageNumber: Int,
    val blocks: List<DocxBlock>,
    /** Footnotes and endnotes whose mark is on this page: the mark and the text. */
    val notes: List<Pair<String, String>> = emptyList()
)

data class DocxDocument(
    val title: String,
    val pages: List<DocxPage>,
    val totalPages: Int = pages.size,
    /** False when there is no text or picture to show and [pages] holds only a sentence that says so. */
    val readable: Boolean = true,
    /** The part that holds the text is missing. */
    val damaged: Boolean = false
)

object DocxDocumentParser {
    private const val MAX_PAGE_CHARS = 8_000
    /** A content control, or text added while changes are tracked, can stand around whole paragraphs. */
    private val AROUND_BLOCKS = setOf("sdt", "sdtContent", "customXml", "ins", "moveTo")

    fun parse(file: java.io.File, defaultTitle: String, preserveSourceFormatting: Boolean = false): DocxDocument {
        val archive = OriginalArchiveEntries.open(file) ?: return parseContents(null, null, emptyMap(), defaultTitle, preserveSourceFormatting)
        val parts = archive.textMap { it.endsWith(".xml") || it.endsWith(".rels") }
        val media = archive.imageMap { it.startsWith("word/media/") || it.startsWith("media/") }
        // Only the text itself is worth stopping for; without its styles or notes a document can still be read.
        fun part(name: String) = try { parts["word/$name"] ?: parts[name] } catch (_: java.io.IOException) { null }.orEmpty()
        return parseContents(parts["word/document.xml"] ?: parts["document.xml"], part("_rels/document.xml.rels"), media, defaultTitle, preserveSourceFormatting,
            part("styles.xml"), WordParts(part("numbering.xml"), part("footnotes.xml"), part("endnotes.xml"), part("settings.xml"), part("docProps/app.xml")))
    }

    private class WordParts(val numbering: String = "", val footnotes: String = "", val endnotes: String = "", val settings: String = "", val properties: String = "")

    private fun parseContents(documentXml: String?, relsXml: String?, mediaMap: Map<String, ByteArray>, defaultTitle: String, preserveSourceFormatting: Boolean,
        stylesXml: String = "", parts: WordParts = WordParts()): DocxDocument {
        if (documentXml == null) {
            return DocxDocument(
                title = defaultTitle,
                pages = listOf(
                    DocxPage(
                        pageNumber = 1,
                        blocks = listOf(DocxBlock.Paragraph("Could not read Word document content."))
                    )
                ),
                readable = false,
                damaged = true
            )
        }

        val relsMap = PptxSlideLayoutParser.targets(relsXml.orEmpty()).mapValues { it.value.trimStart('/') }

        val lettered = !Regex("""<w:endnotePr>.*?<w:numFmt w:val="decimal"""", RegexOption.DOT_MATCHES_ALL).let { it.containsMatchIn(parts.settings) || it.containsMatchIn(documentXml) }
        val reader = DocxBlockReader(relsMap, mediaMap, preserveSourceFormatting, DocxStyleResolver(stylesXml), WordNumbering(parts.numbering),
            WordNotes(parts.footnotes), WordNotes(parts.endnotes), if (lettered) "lowerRoman" else "decimal")
        val body = readBody(documentXml, reader)
        val counted = Regex("<Pages>(\\d+)</Pages>").find(parts.properties)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val pages = printedPages(body, counted) ?: paginateBlocks(body.parts)

        return DocxDocument(
            title = defaultTitle,
            pages = if (pages.isNotEmpty()) pages else listOf(DocxPage(1, listOf(DocxBlock.Paragraph("Empty document.")))),
            readable = pages.isNotEmpty()
        )
    }

    /** One paragraph or table of the body. [rendered] and [marked] are the page breaks before its first word, counted in two ways. */
    private class BodyPart(val blocks: List<DocxBlock>, val notes: List<Pair<String, String>>, val rendered: Int, val marked: Int)
    /** [rendered]: breaks Word noted when it last laid the pages out. [marked]: those and the ones the writer put in. */
    private class Body(val parts: List<BodyPart>, val rendered: Int, val marked: Int)

    private fun readBody(xml: String, reader: DocxBlockReader): Body {
        val parts = mutableListOf<BodyPart>()
        val factory = javax.xml.parsers.SAXParserFactory.newInstance()
        factory.isNamespaceAware = false
        runCatching { factory.setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        runCatching { factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        val domFactory = javax.xml.parsers.DocumentBuilderFactory.newInstance().apply { isNamespaceAware = false }
        runCatching { domFactory.setFeature("http://xml.org/sax/features/external-general-entities", false) }
        val builder = domFactory.newDocumentBuilder()
        builder.setEntityResolver { _, _ -> org.xml.sax.InputSource(java.io.StringReader("")) }
        val handler = object : org.xml.sax.helpers.DefaultHandler() {
            var depth = 0
            var bodyDepth = -1
            /** Depth of the element whose children are blocks: the body, or a content control around some of them. */
            var level = -1
            var captureDepth = -1
            val fragment = StringBuilder()
            var rendered = 0
            var marked = 0
            /** Word notes the page that follows a break the writer put in; both are the same break when no word stands between. */
            var afterBreak = false
            var start: Pair<Int, Int>? = null
            fun escape(value: String): String = value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
            override fun resolveEntity(publicId: String?, systemId: String?): org.xml.sax.InputSource = org.xml.sax.InputSource(java.io.StringReader(""))
            override fun startElement(uri: String?, localName: String?, qName: String, attributes: org.xml.sax.Attributes) {
                depth++
                val tag = qName.substringAfter(':')
                if (tag == "body") { bodyDepth = depth; level = depth }
                if (captureDepth < 0 && level > 0 && depth == level + 1) {
                    if (tag == "p" || tag == "tbl") { captureDepth = depth; fragment.clear() }
                    else if (tag in AROUND_BLOCKS) level = depth
                }
                if (level > 0) {
                    val written = tag == "br" && (0 until attributes.length).any { attributes.getQName(it).endsWith("type") && attributes.getValue(it) == "page" }
                    if (tag == "lastRenderedPageBreak") rendered++
                    if (written || tag == "lastRenderedPageBreak") { if (!afterBreak) marked++; afterBreak = true }
                }
                if (captureDepth >= 0) {
                    fragment.append('<').append(qName)
                    for (i in 0 until attributes.length) fragment.append(' ').append(attributes.getQName(i)).append("=\"").append(escape(attributes.getValue(i))).append('"')
                    fragment.append('>')
                }
            }
            override fun characters(chars: CharArray, offset: Int, length: Int) {
                if (captureDepth >= 0) {
                    require(fragment.length.toLong() + length <= 16L * 1024 * 1024) { "A Word block is too large to display." }
                    fragment.append(escape(String(chars, offset, length)))
                    if (!String(chars, offset, length).isBlank()) { afterBreak = false; if (start == null) start = rendered to marked }
                }
            }
            override fun endElement(uri: String?, localName: String?, qName: String) {
                if (captureDepth >= 0) fragment.append("</").append(qName).append('>')
                if (depth == captureDepth) {
                    // Only one paragraph/table becomes a DOM tree at a time.
                    val doc = builder.parse(ByteArrayInputStream(("<root>" + fragment + "</root>").toByteArray(Charsets.UTF_8)))
                    val element = doc.documentElement.firstChild as org.w3c.dom.Element
                    val blocks = reader.block(element)
                    val (renderedBefore, markedBefore) = start ?: (rendered to marked)
                    if (blocks.isNotEmpty()) parts.add(BodyPart(blocks, reader.takeNotes(), renderedBefore, markedBefore))
                    start = null
                    captureDepth = -1; fragment.clear()
                } else if (captureDepth < 0 && level > 0 && depth == level) level = if (depth == bodyDepth) -1 else depth - 1
                if (depth == bodyDepth) bodyDepth = -1
                depth--
            }
        }
        factory.newSAXParser().parse(org.xml.sax.InputSource(java.io.StringReader(xml)), handler)
        return Body(parts, handler.rendered, handler.marked)
    }

    /** The pages Word printed, when its own count confirms the breaks found in the text. */
    private fun printedPages(body: Body, counted: Int): List<DocxPage>? {
        if (body.parts.isEmpty() || counted < 1) return null
        val pageOf: (BodyPart) -> Int = when (counted - 1) {
            body.rendered -> { part -> part.rendered + 1 }
            body.marked -> { part -> part.marked + 1 }
            else -> return null
        }
        // Programs that never lay out pages still write a count, often 1; then a page would be endless.
        val chars = body.parts.sumOf { part -> part.blocks.sumOf(::length) }
        if (chars / counted > MAX_PAGE_CHARS) return null
        val pages = body.parts.groupBy(pageOf)
        return (1..counted).map { number -> pages[number].orEmpty().let { parts -> DocxPage(number, parts.flatMap { it.blocks }, parts.flatMap { it.notes }) } }
    }

    private fun length(block: DocxBlock): Int = when (block) {
        is DocxBlock.Heading -> block.text.length
        is DocxBlock.Bullet -> block.text.length
        is DocxBlock.Paragraph -> block.text.length
        is DocxBlock.Table -> block.rows.sumOf { row -> row.sumOf { it.length } }
        is DocxBlock.Image -> 0
    }

    private fun paginateBlocks(parts: List<BodyPart>): List<DocxPage> {
        val pages = mutableListOf<DocxPage>()
        val currentPageBlocks = mutableListOf<DocxBlock>()
        val notes = mutableListOf<Pair<String, String>>()
        var currentWeight = 0

        fun finish() {
            pages.add(DocxPage(pages.size + 1, currentPageBlocks.toList(), notes.toList()))
            currentPageBlocks.clear()
            notes.clear()
            currentWeight = 0
        }
        for (part in parts) {
            for (block in part.blocks) {
                val weight = when (block) {
                    is DocxBlock.Heading -> 3
                    is DocxBlock.Bullet -> 1
                    is DocxBlock.Paragraph -> maxOf(1, block.text.length / 150)
                    is DocxBlock.Table -> maxOf(3, block.rows.size * 2)
                    is DocxBlock.Image -> 4
                }
                if (currentWeight + weight > 12 && currentPageBlocks.isNotEmpty()) finish()
                currentPageBlocks.add(block)
                currentWeight += weight
            }
            notes.addAll(part.notes)
        }
        if (currentPageBlocks.isNotEmpty()) finish()
        return pages
    }
}

/** Turns one paragraph or table of the body into blocks, with the text boxes and pictures anchored in it right after it. */
private class DocxBlockReader(
    private val relsMap: Map<String, String>,
    private val mediaMap: Map<String, ByteArray>,
    private val preserveSourceFormatting: Boolean,
    private val styles: DocxStyleResolver,
    private val numbering: WordNumbering,
    private val footnotes: WordNotes,
    private val endnotes: WordNotes,
    private val endnoteFormat: String
) {
    private val found = mutableListOf<Pair<String, String>>()

    /** The notes marked in the blocks read since the last call. */
    fun takeNotes(): List<Pair<String, String>> = found.toList().also { found.clear() }

    private data class DocxRun(val text: String, val isBold: Boolean, val isNote: Boolean = false)

    private companion object { const val MAX_HEADING_CHARS = 200 }

    fun block(element: Element): List<DocxBlock> = when (element.local) {
        "p" -> { val graphics = mutableListOf<Element>(); paragraph(element, runs(element, graphics)) + graphics.flatMap(::graphic) }
        "tbl" -> table(element)
        "sdt", "sdtContent", "customXml", "ins", "moveTo" -> element.children().flatMap(::block)
        else -> emptyList()
    }

    /** The text of a paragraph, run by run. Drawings are put aside in [graphics]: their words are not part of the sentence. */
    private fun runs(element: Element, graphics: MutableList<Element>, bold: Boolean = false): List<DocxRun> = element.children().flatMap { child ->
        when (child.local) {
            "pPr", "rPr", "sdtPr", "sdtEndPr", "del", "moveFrom", "instrText", "delText", "delInstrText" -> emptyList()
            "r" -> runs(child, graphics, isBold(child))
            "t" -> listOf(DocxRun(element.shifted(child.textContent.orEmpty()), bold))
            "oMath", "oMathPara" -> listOf(DocxRun(WordEquations.text(child), bold))
            "footnoteReference" -> note(footnotes, child, "decimal")
            "endnoteReference" -> note(endnotes, child, endnoteFormat)
            "tab", "ptab" -> listOf(DocxRun("\t", bold))
            "br", "cr" -> listOf(DocxRun("\n", bold))
            "noBreakHyphen" -> listOf(DocxRun("-", bold))
            "drawing", "pict", "object", "blip" -> { graphics.add(child); emptyList() }
            "AlternateContent" -> choice(child)?.let { runs(it, graphics, bold) }.orEmpty()
            else -> runs(child, graphics, bold)
        }
    }.fold(mutableListOf()) { all, run ->
        // Neighbours inside one run belong together: "A", a tab and "B" are one piece of text.
        if (element.local == "r" && all.isNotEmpty() && !run.isNote) all[all.lastIndex] = DocxRun(all.last().text + run.text, bold) else if (run.text.isNotEmpty()) all.add(run)
        all
    }

    private fun note(notes: WordNotes, mark: Element, format: String): List<DocxRun> {
        val (number, text) = notes.take(mark.attribute("w:id")) ?: return emptyList()
        val label = WordNumbering.number(number, format)
        if (text.isNotBlank()) found.add(label to text)
        return listOf(DocxRun(MathText.raised(label).orEmpty(), false, isNote = true))
    }

    /** A paragraph's text. A note's mark right after a digit is left out, because 1990² would be read as a power. */
    private fun join(runs: List<DocxRun>): String = kept(runs).joinToString("") { it.text }

    private fun kept(runs: List<DocxRun>): List<DocxRun> {
        var last: Char? = null
        return runs.filter { run -> (!run.isNote || last?.let { it.isLetter() || it in ".,;:!?)]”’\"'" } == true).also { if (it) last = run.text.lastOrNull() ?: last } }
    }

    /** Word writes a drawing twice: as it is, and once more for old programs. */
    private fun choice(element: Element): Element? = element.children().let { parts ->
        parts.firstOrNull { it.local == "Choice" } ?: parts.firstOrNull { it.local == "Fallback" }
    }

    private fun graphic(element: Element): List<DocxBlock> = graphic(element, "")

    /** [description]: what the writer said the picture shows. */
    private fun graphic(element: Element, description: String): List<DocxBlock> {
        val said = (element.child("docPr")?.attribute("descr") ?: element.attribute("alt")).ifEmpty { description }
        return when (element.local) {
            "txbxContent" -> element.children().flatMap(::block)
            "AlternateContent" -> choice(element)?.let { graphic(it, said) }.orEmpty()
            "blip", "imagedata" -> listOfNotNull(image(element, said)) + element.children().flatMap { graphic(it, said) }
            else -> element.children().flatMap { graphic(it, said) }
        }
    }

    private fun image(element: Element, description: String): DocxBlock.Image? {
        val id = if (element.local == "blip") element.attribute("r:embed") else element.attribute("r:id")
        val path = relsMap[id]?.let { target ->
            listOf(target, "word/$target", target.substringAfterLast("word/")).firstOrNull { mediaMap.containsKey(it) }
        } ?: return null
        return DocxBlock.Image({ mediaMap[path] ?: ByteArray(0) }, description, path)
    }

    /** Inside a table the style of the cell or the paragraph counts too. Elsewhere bold only tells headings, which name their style. */
    private var boldCell = false

    private fun isBold(run: Element): Boolean = run.child("rPr")?.child("b")?.isOn() ?: boldCell

    /** The list a paragraph belongs to, and its level in it. */
    private fun listOf(properties: Element?, styleId: String): Pair<String, Int>? {
        val direct = properties?.child("numPr")
        val fromStyle = styles.numbering(styleId)
        val list = (direct?.child("numId")?.attribute("w:val") ?: fromStyle?.first)?.takeIf { it.isNotEmpty() && it != "0" } ?: return null
        return list to (direct?.child("ilvl")?.attribute("w:val")?.toIntOrNull() ?: fromStyle?.second ?: numbering.levelOf(list, styleId) ?: 0)
    }

    private fun paragraph(p: Element, runs: List<DocxRun>): List<DocxBlock> {
        var headingLevel: Int? = null
        var isToc = false
        var bulletLevel: Int? = null

        val properties = p.child("pPr")
        val styleId = properties?.child("pStyle")?.attribute("w:val").orEmpty()
        // A file without a styles part leaves only the id to go by.
        val named = (if (styles.knows(styleId)) styles.name(styleId) else styleId).lowercase(Locale.ROOT).replace(Regex("[ _-]"), "")
        val sourceFormat = if (preserveSourceFormatting) docxSourceFormat(p, styles) else null
        val written = join(runs).trim()
        val outline = properties?.child("outlineLvl")?.attribute("w:val")?.toIntOrNull()
        if (named.startsWith("toc")) isToc = true
        else if (written.length <= MAX_HEADING_CHARS) headingLevel = if (outline != null) outlineHeading(outline)
            else if (styles.knows(styleId)) styles.headingLevel(styleId) else headingName(named)
        val list = listOf(properties, styleId)
        var marker = "•"
        if (list != null && written.isNotBlank()) {
            marker = numbering.next(list.first, list.second)
            if (!isToc) bulletLevel = list.second
        } else if (!styles.knows(styleId) && (named.contains("list") || named.contains("bullet"))) bulletLevel = 0

        if (written.isBlank()) return emptyList()
        val fullText = written.replace('\t', ' ')

        if (headingLevel != null) {
            return listOf(DocxBlock.Heading(headingLevel, if (marker == "•") fullText else "$marker $fullText", sourceFormat))
        }
        if (bulletLevel != null) {
            // Some writers type the number as well as asking Word for one.
            return listOf(DocxBlock.Bullet(bulletLevel, fullText.removePrefix("$marker "), sourceFormat, marker))
        }

        // Check if paragraph is a TOC entry (either by style or by trailing tab/dot-leaders + page number)
        val tocMatch = Regex("""^(.{3,140}?)(?:(?:\s*[\.\-_·•…]\s*){2,}|\s{3,}|\t+)\s*(\d{1,5})$""").matchEntire(written)
        if (isToc || tocMatch != null) {
            val formatted = if (tocMatch != null) {
                val title = tocMatch.groupValues[1].trim()
                val page = tocMatch.groupValues[2].trim()
                "$title ...... $page"
            } else {
                fullText
            }
            return listOf(DocxBlock.Paragraph(formatted))
        }

        // Original view keeps source run emphasis instead of promoting bold phrases to headings.
        if (sourceFormat != null) return listOf(DocxBlock.Paragraph(fullText, sourceFormat))
        // Check for run-in subheadings (e.g. bold heading at start of paragraph followed by prose)
        if (runs.size >= 2) {
            val firstRun = runs.first()
            val firstRunTrimmed = firstRun.text.trim()
            if (firstRun.isBold && firstRunTrimmed.length in 3..70) {
                val isDottedHeading = Regex("""^\d+(\.\d+){1,4}\s+[A-Za-z].*""").matches(firstRunTrimmed)
                val isTitleCaseHeading = isDottedHeading || (firstRunTrimmed.length in 4..50 && !firstRunTrimmed.endsWith('.') && runs.drop(1).none { it.isBold })
                if (isTitleCaseHeading) {
                    val dotCount = if (isDottedHeading) firstRunTrimmed.substringBefore(' ').count { it == '.' } else 1
                    val level = (dotCount + 1).coerceIn(1, 4)
                    val remainingText = join(runs.drop(1)).replace('\t', ' ').trim()
                    if (remainingText.isNotBlank()) {
                        return listOf(
                            DocxBlock.Heading(level, firstRunTrimmed),
                            DocxBlock.Paragraph(remainingText)
                        )
                    } else {
                        return listOf(DocxBlock.Heading(level, firstRunTrimmed))
                    }
                }
            }
        }

        // Fallback check for plain-text run-in numbered headings: e.g. "1.2.1 General Objectives The primary..."
        val plainRunIn = Regex("""^(\d+(?:\.\d+){1,4}\s+[A-Z][A-Za-z0-9\s,\-'\"]{2,60}?)(?:(?:\.|\:)\s+|\s{2,}|\t|\n)(.*)$""", RegexOption.DOT_MATCHES_ALL).matchEntire(written)
        if (plainRunIn != null) {
            val headingPart = plainRunIn.groupValues[1].trim()
            val bodyPart = plainRunIn.groupValues[2].trim()
            val dotCount = headingPart.substringBefore(' ').count { it == '.' }
            val level = (dotCount + 1).coerceIn(1, 4)
            if (bodyPart.isNotBlank()) {
                return listOf(
                    DocxBlock.Heading(level, headingPart),
                    DocxBlock.Paragraph(bodyPart)
                )
            } else {
                return listOf(DocxBlock.Heading(level, headingPart))
            }
        }

        return listOf(DocxBlock.Paragraph(fullText))
    }

    private fun table(element: Element): List<DocxBlock> {
        // One column with tables inside it is a frame around them, not a table to read cell by cell.
        val cells = element.children().filter { it.local == "tr" }.map { row -> row.children().filter { it.local == "tc" } }
        if (cells.all { it.size == 1 } && cells.any { it[0].child("tbl") != null }) return cells.flatMap { it[0].children().flatMap(::block) }
        val graphics = mutableListOf<Element>()
        val source = tableRows(element)
        val look = DocxTableLook(element, styles, source.size, element.child("tblGrid")?.children()?.count { it.local == "gridCol" } ?: 0)
        val looks = mutableListOf<CellLook>()
        val all = source.mapIndexed { index, row -> cells(row, graphics, index, look, looks) }
        val rows = all.filter { row -> row.any { it.isNotBlank() } }
        return (if (rows.isEmpty()) emptyList() else listOf(DocxBlock.Table(rows).also { it.layout = layout(element, source, all, looks, look.grid) })) + graphics.flatMap(::graphic)
    }

    private fun tableRows(table: Element): List<Element> = table.children().flatMap { child ->
        when (child.local) {
            "tr" -> if (child.child("trPr")?.child("del") != null) emptyList() else listOf(child)
            "sdt", "sdtContent", "customXml", "ins", "moveTo" -> tableRows(child)
            else -> emptyList()
        }
    }

    private fun rowCells(row: Element): List<Element> = row.children().flatMap { child ->
        when (child.local) {
            "tc" -> listOf(child)
            "sdt", "sdtContent", "customXml" -> rowCells(child)
            else -> emptyList()
        }
    }

    private fun across(cell: Element): Int = (cell.child("tcPr")?.child("gridSpan")?.attribute("w:val")?.toIntOrNull() ?: 1).coerceIn(1, 63)

    // A cell over several columns leaves the others empty, so the cells after it stay under their own heading.
    private fun cells(row: Element, graphics: MutableList<Element>, index: Int, look: DocxTableLook, looks: MutableList<CellLook>): List<String> {
        var column = 0
        return rowCells(row).flatMap { cell ->
            val lines = cellLines(cell, graphics, look.bold(index, column))
            val place = when (cell.child("tcPr")?.child("vAlign")?.attribute("w:val")) { "center" -> 'c'; "bottom" -> 'b'; else -> 't' }
            looks += CellLook(index, column, lines.map { it.second }, look.fill(cell, index, column), place)
            column += across(cell)
            listOf(lines.joinToString("\n") { it.first }) + List(across(cell) - 1) { "" }
        }
    }

    /** [texts] holds the words of every one of the [rows], the blank ones too. */
    private fun layout(table: Element, rows: List<Element>, texts: List<List<String>>, looks: List<CellLook>, grid: Boolean): TableLayout? {
        val spans = mutableListOf<TableSpan>()
        /** The cells of the row above that may go on, by their place on Word's grid: a row can begin further in. */
        var open = emptyMap<Int, Int>()
        val align = rows.mapIndexed { index, row ->
            val next = mutableMapOf<Int, Int>()
            val before = row.child("trPr")?.child("gridBefore")?.attribute("w:val")?.toIntOrNull() ?: 0
            var column = 0
            rowCells(row).joinToString("") { cell ->
                val across = across(cell)
                val merge = cell.child("tcPr")?.child("vMerge")
                val above = open[before + column].takeIf { merge != null && merge.attribute("w:val") != "restart" }
                if (above != null && spans[above].column == column && spans[above].across == across) {
                    spans[above] = spans[above].run { copy(down = down + 1) }
                    next[before + column] = above
                } else {
                    spans += TableSpan(index, column, 1, across)
                    if (merge != null) next[before + column] = spans.lastIndex
                }
                column += across
                alignment(cell) + ".".repeat(across - 1)
            }.also { open = next }
        }
        val widths = table.child("tblGrid")?.children().orEmpty().filter { it.local == "gridCol" }.map { it.attribute("w:w").toDoubleOrNull() }
        return TableLayout.of(texts, spans, widths, align, looks, grid)
    }

    private fun alignment(cell: Element): String {
        val words = cell.children().firstOrNull { it.local == "p" && it.first("t") != null } ?: return "."
        return when (styles.properties(words, "pPr").mapNotNull { it.child("jc")?.attribute("w:val") }.lastOrNull()) {
            "center" -> "c"
            // Word means the end of the line, which is the left side of a paragraph that runs from right to left.
            "right", "end" -> "r"
            else -> "."
        }
    }

    private fun cellLines(cell: Element, graphics: MutableList<Element>, bold: Boolean): List<Pair<String, CellLine>> = cell.children().flatMap { child ->
        when (child.local) {
            "p" -> cellParagraph(child, graphics, bold)
            "tbl" -> tableRows(child).map { row -> rowCells(row).map { inner -> cellLines(inner, graphics, false).joinToString("\n") { it.first } }.filter { it.isNotBlank() }.joinToString(", ") }
                .flatMap { it.lines() }.filter { it.isNotBlank() }.map { it.trim() to CellLine() }
            "sdt", "sdtContent", "customXml", "ins", "moveTo" -> cellLines(child, graphics, bold)
            else -> emptyList()
        }
    }

    /** The lines of a paragraph in a cell. The mark of a list is only told, not written: the text of a table does not have it. */
    private fun cellParagraph(p: Element, graphics: MutableList<Element>, bold: Boolean): List<Pair<String, CellLine>> {
        boldCell = styles.bold(p) ?: bold
        val runs = try { kept(runs(p, graphics)) } finally { boldCell = false }
        val lines = mutableListOf<Pair<StringBuilder, MutableList<Boolean>>>(StringBuilder() to mutableListOf())
        for (run in runs) for (letter in run.text) {
            if (letter == '\n') { lines += StringBuilder() to mutableListOf(); continue }
            lines.last().first.append(if (letter == '\t') ' ' else letter)
            if (!letter.isWhitespace()) lines.last().second += run.isBold
        }
        val written = lines.filter { it.first.isNotBlank() }
        if (written.isEmpty()) return emptyList()
        val properties = p.child("pPr")
        val list = listOf(properties, properties?.child("pStyle")?.attribute("w:val").orEmpty())
        val marker = list?.let { numbering.next(it.first, it.second) }.orEmpty()
        val level = list?.second ?: ((properties?.child("ind")?.let { it.attribute("w:left").ifEmpty { it.attribute("w:start") } }?.toDoubleOrNull() ?: 0.0) / 720).toInt().coerceIn(0, 3)
        return written.mapIndexed { index, (text, flags) ->
            val ends = flags.indices.filter { flags[it] && (it == 0 || !flags[it - 1]) }.flatMap { from -> listOf(from, (from until flags.size).firstOrNull { !flags[it] } ?: flags.size) }
            text.toString().trim() to CellLine(marker.takeIf { index == 0 }.orEmpty(), level, ends)
        }
    }
}

/** The notes of one part of the file. They are numbered in the order their marks are met. */
private class WordNotes(xml: String) {
    private val texts = readXml(xml)?.children().orEmpty().filter { it.attribute("w:type").isEmpty() || it.attribute("w:type") == "normal" }
        .associate { note -> note.attribute("w:id") to words(note).replace(Regex("\\s+"), " ").trim() }
    private var number = 0

    fun take(id: String): Pair<Int, String>? = texts[id]?.let { ++number to it }

    private fun words(element: Element): String = element.children().joinToString("") { child ->
        when (child.local) {
            "t" -> element.shifted(child.textContent.orEmpty())
            "tab", "br", "cr" -> " "
            "noBreakHyphen" -> "-"
            "del", "moveFrom", "instrText", "pPr", "rPr", "Fallback" -> ""
            "oMath" -> WordEquations.text(child)
            "p" -> words(child) + " "
            else -> words(child)
        }
    }
}
