package com.veritas.reader

import org.w3c.dom.Element

data class DocxTextRun(val text: String, val bold: Boolean = false, val italic: Boolean = false,
    val underline: Boolean = false, val sizePoints: Float? = null, val color: Long? = null)
data class DocxSourceFormat(val runs: List<DocxTextRun>, val alignment: String = "left",
    val beforePoints: Float = 0f, val afterPoints: Float = 0f, val indentPoints: Float = 0f)

internal fun Element.children(): List<Element> = (0 until childNodes.length).mapNotNull { childNodes.item(it) as? Element }
internal val Element.local: String get() = tagName.substringAfter(':')
internal fun Element.child(tag: String): Element? = children().firstOrNull { it.local == tag }
/** Every element of this name below this one, in reading order. */
internal fun Element.all(tag: String): List<Element> = children().flatMap { (if (it.local == tag) listOf(it) else emptyList()) + it.all(tag) }
internal fun Element.first(tag: String): Element? = children().firstNotNullOfOrNull { if (it.local == tag) it else it.first(tag) }
/** The attribute under its usual prefix, or without one as some writers leave it. */
internal fun Element.attribute(name: String): String = getAttribute(name).ifEmpty { getAttribute(name.substringAfter(':')) }
private fun Element.value(tag: String) = child(tag)?.getAttribute("w:val").orEmpty()

/** One small part of the file as a tree, or null when it is missing or broken. Nothing outside the file is ever read. */
internal fun readXml(xml: String): Element? = if (xml.isBlank()) null else runCatching {
    require(!xml.contains("<!DOCTYPE", ignoreCase = true))
    val factory = javax.xml.parsers.DocumentBuilderFactory.newInstance()
    runCatching { factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
    runCatching { factory.setFeature("http://xml.org/sax/features/external-general-entities", false) }
    factory.newDocumentBuilder().apply {
        setEntityResolver { _, _ -> org.xml.sax.InputSource(java.io.StringReader("")) }
    }.parse(java.io.ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8))).documentElement
}.getOrNull()

/** Resolve styles per document, never in shared mutable parser state. */
internal class DocxStyleResolver(xml: String = "") {
    private val root = readXml(xml)
    private val styles = root?.getElementsByTagName("w:style")?.let { nodes ->
        (0 until nodes.length).mapNotNull { nodes.item(it) as? Element }.associateBy { it.getAttribute("w:styleId") }
    }.orEmpty()
    private val defaultParagraph = styles.values.firstOrNull { it.getAttribute("w:type") == "paragraph" && it.getAttribute("w:default") == "1" }

    private fun chain(id: String): List<Element> {
        val result = mutableListOf<Element>()
        val seen = mutableSetOf<String>()
        var next = id
        while (next.isNotBlank() && seen.add(next) && result.size < 32) {
            val style = styles[next] ?: break
            result.add(style)
            next = style.value("basedOn")
        }
        return result.asReversed()
    }

    /** Whether the file describes this style; without that only the style's id can say what it is for. */
    fun knows(styleId: String): Boolean = styleId in styles

    fun name(styleId: String): String = styles[styleId]?.value("name").orEmpty()

    /** From the outline level of the style or one it is based on, else from a style name such as "heading 2" or "Title". */
    fun headingLevel(styleId: String?): Int? {
        val chain = chain(styleId.orEmpty()).asReversed()
        chain.firstNotNullOfOrNull { it.child("pPr")?.child("outlineLvl")?.attribute("w:val")?.toIntOrNull() }?.let { return outlineHeading(it) }
        return chain.firstNotNullOfOrNull { headingName(it.value("name")) }
    }

    /** The list a style belongs to: its number and, when stated, its level. */
    fun numbering(styleId: String?): Pair<String, Int?>? = chain(styleId.orEmpty()).asReversed()
        .firstNotNullOfOrNull { it.child("pPr")?.child("numPr")?.takeIf { list -> list.child("numId") != null } }
        ?.let { it.child("numId")!!.attribute("w:val") to it.child("ilvl")?.attribute("w:val")?.toIntOrNull() }

    /** Whether the style of a paragraph is bold; null when it does not say. */
    fun bold(p: Element): Boolean? = chain(p.child("pPr")?.value("pStyle").orEmpty().ifBlank { defaultParagraph?.getAttribute("w:styleId").orEmpty() })
        .mapNotNull { it.child("rPr")?.child("b") }.lastOrNull()?.isOn()

    /** A table style and those it is based on, the nearest first. */
    fun table(table: Element): List<Element> = chain(table.child("tblPr")?.value("tblStyle").orEmpty()).asReversed()

    fun properties(p: Element, kind: String, run: Element? = null): List<Element> {
        val paragraph = p.child("pPr")
        val id = paragraph?.value("pStyle").orEmpty().ifBlank { defaultParagraph?.getAttribute("w:styleId").orEmpty() }
        return buildList {
            root?.child("docDefaults")?.child("${kind}Default")?.child(kind)?.let(::add)
            chain(id).mapNotNullTo(this) { it.child(kind) }
            if (kind == "rPr") {
                paragraph?.child("rPr")?.let(::add)
                chain(run?.child("rPr")?.value("rStyle").orEmpty()).mapNotNullTo(this) { it.child(kind) }
                run?.child(kind)?.let(::add)
            } else paragraph?.let(::add)
        }
    }
}

/** A switch such as <w:b/>, which is on unless it says otherwise. */
internal fun Element.isOn(): Boolean = attribute("w:val") in listOf("", "true", "1", "on")

/** What a table and its style say about the look of its cells. */
internal class DocxTableLook(table: Element, styles: DocxStyleResolver, private val rows: Int, private val columns: Int) {
    private val chain = styles.table(table)
    private val own = table.child("tblPr")
    private val look = own?.child("tblLook")
    private val bits = look?.attribute("w:val")?.toIntOrNull(16) ?: 0
    private fun on(name: String, bit: Int) = look?.attribute("w:$name")?.takeIf { it.isNotEmpty() }?.let { it == "1" || it == "true" } ?: (bits and bit != 0)
    private val firstRow = on("firstRow", 0x20); private val lastRow = on("lastRow", 0x40)
    private val firstColumn = on("firstColumn", 0x80); private val lastColumn = on("lastColumn", 0x100); private val bands = !on("noHBand", 0x200)

    /** Lines between the cells. */
    val grid: Boolean = ((listOfNotNull(own) + chain.mapNotNull { it.child("tblPr") }).firstNotNullOfOrNull { it.child("tblBorders") }?.children().orEmpty() +
        table.all("tcBorders").take(200).flatMap { it.children() }).any { it.local in INSIDE && it.attribute("w:val") !in listOf("", "nil", "none") }

    /** The parts of the style that hold for a cell, the strongest first. */
    private fun parts(row: Int, column: Int): List<Element> {
        val names = listOfNotNull("firstRow".takeIf { firstRow && row == 0 }, "lastRow".takeIf { lastRow && row == rows - 1 },
            "firstCol".takeIf { firstColumn && column == 0 }, "lastCol".takeIf { lastColumn && column == columns - 1 },
            (if ((row - if (firstRow) 1 else 0) % 2 == 0) "band1Horz" else "band2Horz").takeIf { bands && !(firstRow && row == 0) })
        return names.flatMap { name -> chain.flatMap { style -> style.children().filter { it.local == "tblStylePr" && it.attribute("w:type") == name } } } + chain
    }

    fun bold(row: Int, column: Int): Boolean = parts(row, column).firstNotNullOfOrNull { it.child("rPr")?.child("b") }?.isOn() == true

    fun fill(cell: Element, row: Int, column: Int): Int =
        (listOfNotNull(cell.child("tcPr")) + parts(row, column).mapNotNull { it.child("tcPr") }).firstNotNullOfOrNull { it.child("shd") }
            ?.let { cellColour(it.attribute("w:fill")) } ?: 0

    private companion object { val INSIDE = setOf("insideH", "insideV", "top", "bottom", "left", "right", "start", "end") }
}

/** A colour such as "D9E2F3", or 0 for none. White is the paper, which has a tone of its own. */
internal fun cellColour(hex: String): Int = hex.takeIf { it.length == 6 }?.toIntOrNull(16)?.takeIf { it != 0xFFFFFF }?.let { it or (0xFF shl 24) } ?: 0

/** Outline levels count from 0; 9 means body text. */
internal fun outlineHeading(level: Int): Int? = (level + 1).takeIf { level in 0..8 }

private val HEADING_NAME = Regex("^heading ?([1-9])$", RegexOption.IGNORE_CASE)
internal fun headingName(name: String): Int? =
    if (name.equals("title", ignoreCase = true)) 1 else HEADING_NAME.matchEntire(name.trim())?.groupValues?.get(1)?.toInt()

/** Raised and lowered whole numbers, as in 10⁸ and H₂O. Letters such as the "th" of 26th stay as they are. */
internal fun Element.shifted(text: String): String = when (child("rPr")?.child("vertAlign")?.attribute("w:val")) {
    "superscript" -> MathText.raised(text)
    "subscript" -> MathText.lowered(text)
    else -> null
} ?: text

internal fun docxSourceFormat(p: Element, styles: DocxStyleResolver = DocxStyleResolver()): DocxSourceFormat {
    fun List<Element>.attribute(tag: String, attribute: String = "val"): String? = asReversed()
        .firstNotNullOfOrNull { it.child(tag)?.takeIf { child -> child.hasAttribute("w:$attribute") }?.getAttribute("w:$attribute") }
    fun List<Element>.flag(tag: String): Boolean = asReversed().firstNotNullOfOrNull { it.child(tag) }
        ?.let { it.getAttribute("w:val") !in listOf("0", "false", "off", "none") } ?: false
    val properties = styles.properties(p, "pPr")
    val runNodes = p.getElementsByTagName("w:r")
    val runs = (0 until runNodes.length).mapNotNull { i ->
        val run = runNodes.item(i) as Element
        var ancestor = run.parentNode
        while (ancestor != null && ancestor != p) {
            if ((ancestor as? Element)?.tagName in listOf("w:del", "w:moveFrom", "w:txbxContent", "mc:Fallback")) return@mapNotNull null
            ancestor = ancestor.parentNode
        }
        val style = styles.properties(p, "rPr", run)
        val text = buildString {
            for (n in 0 until run.childNodes.length) {
                val node = run.childNodes.item(n) as? Element ?: continue
                when (node.tagName.substringAfter(':')) { "t" -> append(node.textContent); "tab" -> append('\t'); "br", "cr" -> append('\n'); "noBreakHyphen" -> append('-') }
            }
        }
        DocxTextRun(run.shifted(text), style.flag("b"), style.flag("i"), style.flag("u"),
            style.attribute("sz")?.toFloatOrNull()?.div(2)?.coerceIn(6f, 96f),
            style.attribute("color")?.takeIf { it.matches(Regex("[0-9a-fA-F]{6}")) }?.toLongOrNull(16)?.let { 0xff000000 or it })
    }
    fun spacing(attribute: String) = properties.attribute("spacing", attribute)?.toFloatOrNull()?.div(20f)?.coerceIn(0f, 72f) ?: 0f
    return DocxSourceFormat(runs, properties.attribute("jc") ?: "left", spacing("before"), spacing("after"),
        (properties.attribute("ind", "start") ?: properties.attribute("ind", "left"))?.toFloatOrNull()?.div(20f)?.coerceIn(0f, 96f) ?: 0f)
}
