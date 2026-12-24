package com.veritas.reader

import java.io.ByteArrayInputStream
import java.util.Locale
import org.w3c.dom.Element

sealed class DocxBlock {
    data class Heading(val level: Int, val text: String, val sourceFormat: DocxSourceFormat? = null) : DocxBlock()
    data class Paragraph(val text: String, val sourceFormat: DocxSourceFormat? = null) : DocxBlock()
    data class Bullet(val level: Int, val text: String, val sourceFormat: DocxSourceFormat? = null) : DocxBlock()
    data class Table(val rows: List<List<String>>) : DocxBlock()
    class Image(private val loadBytes: () -> ByteArray, val description: String = "") : DocxBlock() {
        constructor(imageBytes: ByteArray, description: String = "") : this({ imageBytes }, description)
        val imageBytes: ByteArray get() = loadBytes()
    }
}

data class DocxPage(
    val pageNumber: Int,
    val blocks: List<DocxBlock>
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
    /** A content control, or text added while changes are tracked, can stand around whole paragraphs. */
    private val AROUND_BLOCKS = setOf("sdt", "sdtContent", "customXml", "ins", "moveTo")

    fun parse(file: java.io.File, defaultTitle: String, includeImages: Boolean = true, preserveSourceFormatting: Boolean = false): DocxDocument {
        val archive = OriginalArchiveEntries.open(file) ?: return parseContents(null, null, emptyMap(), defaultTitle, preserveSourceFormatting)
        val text = archive.textMap { it.endsWith("document.xml") || it.endsWith("document.xml.rels") || (preserveSourceFormatting && it == "word/styles.xml") }
        val media = if (includeImages) archive.imageMap { it.startsWith("word/media/") || it.startsWith("media/") } else emptyMap()
        return parseContents(text["word/document.xml"] ?: text["document.xml"], text["word/_rels/document.xml.rels"] ?: text["_rels/document.xml.rels"], media, defaultTitle, preserveSourceFormatting, text["word/styles.xml"].orEmpty())
    }

    private fun parseContents(documentXml: String?, relsXml: String?, mediaMap: Map<String, ByteArray>, defaultTitle: String, preserveSourceFormatting: Boolean, stylesXml: String = ""): DocxDocument {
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

        val relsMap = mutableMapOf<String, String>()
        if (relsXml != null) {
            val relRegex = Regex("""<Relationship\b[^>]*Id="([^"]+)"[^>]*Target="([^"]+)"[^>]*/?>""", RegexOption.IGNORE_CASE)
            relRegex.findAll(relsXml).forEach { match ->
                val id = match.groupValues[1]
                val target = match.groupValues[2].trimStart('/')
                val fullPath = if (target.startsWith("media/")) "word/$target" else if (target.contains("media/")) target else "word/$target"
                relsMap[id] = fullPath
            }
        }

        val allBlocks = parseXmlBlocks(documentXml, relsMap, mediaMap, preserveSourceFormatting, DocxStyleResolver(stylesXml))
        val pages = paginateBlocks(allBlocks)

        return DocxDocument(
            title = defaultTitle,
            pages = if (pages.isNotEmpty()) pages else listOf(DocxPage(1, listOf(DocxBlock.Paragraph("Empty document.")))),
            readable = pages.isNotEmpty()
        )
    }

    private fun parseXmlBlocks(
        xml: String,
        relsMap: Map<String, String> = emptyMap(),
        mediaMap: Map<String, ByteArray> = emptyMap(),
        preserveSourceFormatting: Boolean = false,
        styles: DocxStyleResolver = DocxStyleResolver()
    ): List<DocxBlock> {
        val blocks = mutableListOf<DocxBlock>()
        val factory = javax.xml.parsers.SAXParserFactory.newInstance()
        factory.isNamespaceAware = false
        runCatching { factory.setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        runCatching { factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        val domFactory = javax.xml.parsers.DocumentBuilderFactory.newInstance().apply { isNamespaceAware = false }
        runCatching { domFactory.setFeature("http://xml.org/sax/features/external-general-entities", false) }
        val builder = domFactory.newDocumentBuilder()
        builder.setEntityResolver { _, _ -> org.xml.sax.InputSource(java.io.StringReader("")) }
        val reader = DocxBlockReader(relsMap, mediaMap, preserveSourceFormatting, styles)
        val handler = object : org.xml.sax.helpers.DefaultHandler() {
            var depth = 0
            var bodyDepth = -1
            /** Depth of the element whose children are blocks: the body, or a content control around some of them. */
            var level = -1
            var captureDepth = -1
            val fragment = StringBuilder()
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
                if (captureDepth >= 0) {
                    fragment.append('<').append(qName)
                    for (i in 0 until attributes.length) fragment.append(' ').append(attributes.getQName(i)).append("=\"").append(escape(attributes.getValue(i))).append('"')
                    fragment.append('>')
                }
            }
            override fun characters(chars: CharArray, start: Int, length: Int) {
                if (captureDepth >= 0) {
                    require(fragment.length.toLong() + length <= 16L * 1024 * 1024) { "A Word block is too large to display." }
                    fragment.append(escape(String(chars, start, length)))
                }
            }
            override fun endElement(uri: String?, localName: String?, qName: String) {
                if (captureDepth >= 0) fragment.append("</").append(qName).append('>')
                if (depth == captureDepth) {
                    // Only one paragraph/table becomes a DOM tree at a time.
                    val doc = builder.parse(ByteArrayInputStream(("<root>" + fragment + "</root>").toByteArray(Charsets.UTF_8)))
                    val element = doc.documentElement.firstChild as org.w3c.dom.Element
                    blocks.addAll(reader.block(element))
                    captureDepth = -1; fragment.clear()
                } else if (captureDepth < 0 && level > 0 && depth == level) level = if (depth == bodyDepth) -1 else depth - 1
                if (depth == bodyDepth) bodyDepth = -1
                depth--
            }
        }
        factory.newSAXParser().parse(org.xml.sax.InputSource(java.io.StringReader(xml)), handler)
        return blocks
    }

    private fun paginateBlocks(blocks: List<DocxBlock>): List<DocxPage> {
        val pages = mutableListOf<DocxPage>()
        val currentPageBlocks = mutableListOf<DocxBlock>()
        var currentWeight = 0
        var pageNum = 1

        for (block in blocks) {
            val weight = when (block) {
                is DocxBlock.Heading -> 3
                is DocxBlock.Bullet -> 1
                is DocxBlock.Paragraph -> maxOf(1, block.text.length / 150)
                is DocxBlock.Table -> maxOf(3, block.rows.size * 2)
                is DocxBlock.Image -> 4
            }

            if (currentWeight + weight > 12 && currentPageBlocks.isNotEmpty()) {
                pages.add(DocxPage(pageNum, currentPageBlocks.toList()))
                pageNum++
                currentPageBlocks.clear()
                currentWeight = 0
            }

            currentPageBlocks.add(block)
            currentWeight += weight
        }

        if (currentPageBlocks.isNotEmpty()) {
            pages.add(DocxPage(pageNum, currentPageBlocks.toList()))
        }

        return pages
    }
}

/** Turns one paragraph or table of the body into blocks, with the text boxes and pictures anchored in it right after it. */
private class DocxBlockReader(
    private val relsMap: Map<String, String>,
    private val mediaMap: Map<String, ByteArray>,
    private val preserveSourceFormatting: Boolean,
    private val styles: DocxStyleResolver
) {
    private data class DocxRun(val text: String, val isBold: Boolean)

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
            "t" -> listOf(DocxRun(child.textContent.orEmpty(), bold))
            "tab", "ptab" -> listOf(DocxRun("\t", bold))
            "br", "cr" -> listOf(DocxRun("\n", bold))
            "noBreakHyphen" -> listOf(DocxRun("-", bold))
            "drawing", "pict", "object", "blip" -> { graphics.add(child); emptyList() }
            "AlternateContent" -> choice(child)?.let { runs(it, graphics, bold) }.orEmpty()
            else -> runs(child, graphics, bold)
        }
    }.fold(mutableListOf()) { all, run ->
        // Neighbours inside one run belong together: "A", a tab and "B" are one piece of text.
        if (element.local == "r" && all.isNotEmpty()) all[all.lastIndex] = DocxRun(all.last().text + run.text, bold) else if (run.text.isNotEmpty()) all.add(run)
        all
    }

    /** Word writes a drawing twice: as it is, and once more for old programs. */
    private fun choice(element: Element): Element? = element.children().let { parts ->
        parts.firstOrNull { it.local == "Choice" } ?: parts.firstOrNull { it.local == "Fallback" }
    }

    private fun graphic(element: Element): List<DocxBlock> = when (element.local) {
        "txbxContent" -> element.children().flatMap(::block)
        "AlternateContent" -> choice(element)?.let(::graphic).orEmpty()
        "blip", "imagedata" -> listOfNotNull(image(element)) + element.children().flatMap(::graphic)
        else -> element.children().flatMap(::graphic)
    }

    private fun image(element: Element): DocxBlock.Image? {
        val id = if (element.local == "blip") element.attribute("r:embed") else element.attribute("r:id")
        val path = relsMap[id]?.let { target ->
            listOf(target, "word/$target", target.substringAfterLast("word/")).firstOrNull { mediaMap.containsKey(it) }
        } ?: return null
        return DocxBlock.Image({ mediaMap[path] ?: ByteArray(0) })
    }

    private fun isBold(run: Element): Boolean = run.child("rPr")?.child("b")?.let { it.attribute("w:val") in listOf("", "true", "1", "on") } ?: false

    private fun paragraph(p: Element, runs: List<DocxRun>): List<DocxBlock> {
        var headingLevel: Int? = null
        var isToc = false
        var bulletLevel: Int? = null

        val properties = p.child("pPr")
        val styleVal = properties?.child("pStyle")?.attribute("w:val").orEmpty().lowercase(Locale.ROOT).replace(" ", "").replace("_", "").replace("-", "")
        when {
            styleVal.startsWith("heading1") || styleVal == "1" || styleVal == "title" -> headingLevel = 1
            styleVal.startsWith("heading2") || styleVal == "2" || styleVal == "subtitle" -> headingLevel = 2
            styleVal.startsWith("heading3") || styleVal == "3" -> headingLevel = 3
            styleVal.startsWith("heading4") || styleVal == "4" -> headingLevel = 4
            styleVal.startsWith("heading5") || styleVal == "5" -> headingLevel = 5
            styleVal.startsWith("toc") -> isToc = true
            styleVal.contains("list") || styleVal.contains("bullet") -> bulletLevel = 0
        }
        val numbering = properties?.child("numPr")
        if (numbering != null && headingLevel == null && !isToc) bulletLevel = numbering.child("ilvl")?.attribute("w:val")?.toIntOrNull() ?: 0

        val sourceFormat = if (preserveSourceFormatting) docxSourceFormat(p, styles) else null
        val written = (sourceFormat?.runs?.joinToString("") { it.text } ?: runs.joinToString("") { it.text }).trim()
        if (written.isBlank()) return emptyList()
        val fullText = written.replace('\t', ' ')

        if (headingLevel != null) {
            return listOf(DocxBlock.Heading(headingLevel, fullText, sourceFormat))
        }
        if (bulletLevel != null) {
            return listOf(DocxBlock.Bullet(bulletLevel, fullText, sourceFormat))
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
                    val remainingText = runs.drop(1).joinToString("") { it.text }.replace('\t', ' ').trim()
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
        val rows = rows(element, graphics).filter { row -> row.any { it.isNotBlank() } }
        return (if (rows.isEmpty()) emptyList() else listOf(DocxBlock.Table(rows))) + graphics.flatMap(::graphic)
    }

    private fun rows(table: Element, graphics: MutableList<Element>): List<List<String>> = table.children().flatMap { child ->
        when (child.local) {
            "tr" -> if (child.child("trPr")?.child("del") != null) emptyList() else listOf(cells(child, graphics))
            "sdt", "sdtContent", "customXml", "ins", "moveTo" -> rows(child, graphics)
            else -> emptyList()
        }
    }

    private fun cells(row: Element, graphics: MutableList<Element>): List<String> = row.children().flatMap { child ->
        when (child.local) {
            // A cell over several columns leaves the others empty, so the cells after it stay under their own heading.
            "tc" -> listOf(cellLines(child, graphics).joinToString("\n")) +
                List(((child.child("tcPr")?.child("gridSpan")?.attribute("w:val")?.toIntOrNull() ?: 1) - 1).coerceIn(0, 62)) { "" }
            "sdt", "sdtContent", "customXml" -> cells(child, graphics)
            else -> emptyList()
        }
    }

    private fun cellLines(cell: Element, graphics: MutableList<Element>): List<String> = cell.children().flatMap { child ->
        when (child.local) {
            "p" -> listOf(runs(child, graphics).joinToString("") { it.text }.replace('\t', ' ').trim()).filter { it.isNotEmpty() }
            "tbl" -> rows(child, graphics).map { row -> row.filter { it.isNotBlank() }.joinToString(", ") }.filter { it.isNotEmpty() }
            "sdt", "sdtContent", "customXml", "ins", "moveTo" -> cellLines(child, graphics)
            else -> emptyList()
        }
    }
}
