package com.veritas.reader

import org.w3c.dom.Element

/** Fractions of the slide, 0..1. */
internal data class SlideBox(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    /** Within 3% of the slide on every side. */
    fun isAt(other: SlideBox): Boolean = listOf(left - other.left, top - other.top, right - other.right, bottom - other.bottom).all { kotlin.math.abs(it) <= .03f }
    companion object { val WHOLE = SlideBox(0f, 0f, 1f, 1f) }
}
/** Shapes grouped on the slide stay together. Groups can stand inside each other, the outermost first. */
internal data class SlideGroup(val order: Int, val box: SlideBox?)
internal interface OnSlide { val box: SlideBox?; val order: Int; val groups: List<SlideGroup> }
/** [crop] is the visible part of the picture. [inherited]: it comes from the layout, the master or the background. */
internal data class PlacedPicture(val path: String, override val box: SlideBox, val crop: SlideBox = SlideBox.WHOLE,
    override val order: Int = 0, override val groups: List<SlideGroup> = emptyList(), val inherited: Boolean = false, val description: String = "") : OnSlide
/** [role] is the kind of placeholder ("title", "body", …), or "text" for a free text box. [order] is the place in the file. */
internal data class PlacedText(val role: String, override val box: SlideBox?, val blocks: List<DocBlock>, override val order: Int,
    override val groups: List<SlideGroup> = emptyList()) : OnSlide
internal data class SlidePlacement(val texts: List<PlacedText>, val pictures: List<PlacedPicture>, val hidden: Boolean) {
    /** The pictures worth showing. Small ones, and those that stand in the same place on most of the [slides], are decoration. */
    fun readerPictures(slides: List<SlidePlacement>): List<PlacedPicture> = pictures.filter { picture ->
        fun part(from: Float, to: Float) = (to.coerceAtMost(1f) - from.coerceAtLeast(0f)).coerceAtLeast(0f)
        val box = picture.box
        !picture.inherited && part(box.left, box.right) * part(box.top, box.bottom) >= SMALLEST_PICTURE &&
            slides.count { slide -> slide.pictures.any { it.path == picture.path && it.box.isAt(box) } }.let { it < 4 || it < slides.size * REPEATED }
    }
}
private const val SMALLEST_PICTURE = .03f
/** Something in the same place on this part of the slides, and on at least 4, belongs to the design. */
internal const val REPEATED = .6f

/** Where the texts and pictures of a slide stand, with positions taken from its layout and master where it names none. */
internal object PptxPlacements {
    /** The slide holds no such shape in its own reading: they repeat on every slide. */
    private val SLIDE_FURNITURE = setOf("sldNum", "dt", "ftr", "hdr", "sldImg")

    /** [part] gives the XML of another part of the file, for charts and SmartArt. */
    fun read(slideXml: String, slideRels: String, layoutXml: String, layoutRels: String, masterXml: String, masterRels: String,
        presentationXml: String, part: (String) -> String? = { null }): SlidePlacement? {
        val slide = readXml(slideXml) ?: return null
        val (width, height) = size(presentationXml)
        val layout = readXml(layoutXml)
        val master = readXml(masterXml)
        val reader = Reader(width, height, layout, master, part)
        val furniture = mutableListOf<PlacedPicture>()
        if (slide.getAttribute("showMasterSp") != "0") {
            if (master != null && layout?.getAttribute("showMasterSp") != "0") furniture += reader.pictures(master, masterRels)
            if (layout != null) furniture += reader.pictures(layout, layoutRels)
        }
        val background = reader.background(slide, slideRels) ?: layout?.let { reader.background(it, layoutRels) } ?: master?.let { reader.background(it, masterRels) }
        reader.walk(slide, slideRels)
        return SlidePlacement(reader.texts, listOfNotNull(background) + furniture + reader.pictures, slide.getAttribute("show") in setOf("0", "false"))
    }

    /** Width and height of the slides, in the units the file measures with. */
    fun size(presentationXml: String): Pair<Float, Float> {
        val size = Regex("""<p:sldSz\b[^>]*>""").find(presentationXml)?.value.orEmpty()
        fun side(name: String, usual: Float) = Regex("""\b$name\s*=\s*["'](\d+)""").find(size)?.groupValues?.get(1)?.toFloatOrNull()?.takeIf { it > 0 } ?: usual
        return side("cx", 9_144_000f) to side("cy", 6_858_000f)
    }

    fun inReadingOrder(texts: List<PlacedText>): List<PlacedText> = ordered(texts)

    /** Titles first; then row by row from the top, and from left to right in a row. A group is read as one shape. */
    fun <T : OnSlide> ordered(items: List<T>): List<T> {
        val (titles, others) = items.partition { it is PlacedText && it.role == "title" }
        return titles.sortedWith(compareBy({ it.box?.top ?: 0f }, { it.order })) + place(others, 0)
    }

    private class Node<T>(val box: SlideBox?, val order: Int, val members: List<T>, val isGroup: Boolean)

    private fun <T : OnSlide> place(items: List<T>, depth: Int): List<T> {
        if (items.size < 2) return items
        val nodes = items.groupBy { it.groups.getOrNull(depth)?.order ?: (-1 - it.order) }.values.map { members ->
            val group = members.first().groups.getOrNull(depth)
            if (group == null) Node(members.first().box, members.first().order, members, false) else Node(group.box, group.order, members, true)
        }
        val (placed, unplaced) = nodes.partition { it.box != null }
        return (rows(placed) + unplaced.sortedBy { it.order }).flatMap { if (it.isGroup) place(it.members, depth + 1) else it.members }
    }

    /** Things that overlap by half the smaller one's [size] belong together; what is left starts the next lot. */
    private fun <T> lots(nodes: List<Node<T>>, start: (SlideBox) -> Float, end: (SlideBox) -> Float): List<List<Node<T>>> {
        val lots = mutableListOf<MutableList<Node<T>>>()
        for (node in nodes.sortedWith(compareBy({ start(it.box!!) }, { it.order }))) {
            val box = node.box!!
            val lot = lots.lastOrNull()?.takeIf { lot -> lot.any { other ->
                val shared = minOf(end(box), end(other.box!!)) - maxOf(start(box), start(other.box))
                shared > 0 && shared >= minOf(end(box) - start(box), end(other.box) - start(other.box)) / 2
            } }
            if (lot != null) lot.add(node) else lots.add(mutableListOf(node))
        }
        return lots
    }

    private fun <T> rows(nodes: List<Node<T>>): List<Node<T>> = lots(nodes, SlideBox::top, SlideBox::bottom).flatMap { row ->
        lots(row, SlideBox::left, SlideBox::right).flatMap { column ->
            // Beside a tall shape, the shapes stacked in one column are read from the top down.
            if (column.size == nodes.size) column.sortedWith(compareBy({ it.box!!.top }, { it.box!!.left }, { it.order })) else rows(column)
        }
    }

    /** The table style of PowerPoint without lines or colours. */
    private const val NO_LINES = "{2D5ABB26-0587-4C30-8999-92F81FD0307C}"

    private class Reader(val width: Float, val height: Float, val layout: Element?, val master: Element?, val part: (String) -> String?) {
        val texts = mutableListOf<PlacedText>()
        val pictures = mutableListOf<PlacedPicture>()
        private var order = 0

        /** From the coordinates used inside a group to those of the slide. */
        private class Scale(val x: Float = 1f, val y: Float = 1f, val dx: Float = 0f, val dy: Float = 0f)

        private fun box(transform: Element?, scale: Scale): SlideBox? {
            val offset = transform?.child("off") ?: return null
            val extent = transform.child("ext") ?: return null
            fun Element.number(name: String) = getAttribute(name).toFloatOrNull() ?: 0f
            val left = (offset.number("x") * scale.x + scale.dx) / width
            val top = (offset.number("y") * scale.y + scale.dy) / height
            return SlideBox(left, top, left + extent.number("cx") * scale.x / width, top + extent.number("cy") * scale.y / height)
        }

        fun walk(root: Element, rels: String) = shapes(root.first("spTree")?.children().orEmpty(), PptxSlideLayoutParser.targets(rels), Scale(), emptyList())

        fun background(root: Element, rels: String): PlacedPicture? = root.first("bg")?.first("blip")?.getAttribute("r:embed")
            ?.let { PptxSlideLayoutParser.targets(rels)[it] }?.let(::mediaPath)?.let { PlacedPicture(it, SlideBox.WHOLE, inherited = true, order = -1) }

        /** The pictures of a layout or master, which stand behind the slide's own things. */
        fun pictures(root: Element, rels: String): List<PlacedPicture> {
            val reader = Reader(width, height, null, null) { null }
            reader.walk(root, rels)
            return reader.pictures.map { it.copy(inherited = true) }
        }

        private fun shapes(elements: List<Element>, targets: Map<String, String>, scale: Scale, groups: List<SlideGroup>) {
            for (element in elements) when (element.local) {
                "sp" -> { text(element, scale, groups); picture(element, element.child("spPr")?.child("blipFill"), targets, scale, groups) }
                "pic" -> picture(element, element, targets, scale, groups)
                "graphicFrame" -> frame(element, targets, scale, groups)
                "grpSp" -> {
                    val transform = element.child("grpSpPr")?.child("xfrm")
                    fun number(tag: String, name: String) = transform?.child(tag)?.getAttribute(name)?.toFloatOrNull() ?: 0f
                    val innerWidth = number("chExt", "cx"); val innerHeight = number("chExt", "cy")
                    val x = if (innerWidth > 0) number("ext", "cx") / innerWidth else 1f
                    val y = if (innerHeight > 0) number("ext", "cy") / innerHeight else 1f
                    val inner = Scale(scale.x * x, scale.y * y,
                        scale.dx + scale.x * (number("off", "x") - number("chOff", "x") * x), scale.dy + scale.y * (number("off", "y") - number("chOff", "y") * y))
                    shapes(element.children(), targets, inner, groups + SlideGroup(order++, box(transform, scale)))
                }
                "AlternateContent" -> shapes((element.child("Choice") ?: element.child("Fallback"))?.children().orEmpty(), targets, scale, groups)
            }
        }

        private fun picture(shape: Element, source: Element?, targets: Map<String, String>, scale: Scale, groups: List<SlideGroup>) {
            val blip = source?.first("blip") ?: return
            val path = targets[blip.getAttribute("r:embed").ifEmpty { blip.getAttribute("r:link") }]?.let(::mediaPath) ?: return
            val cut = source.first("srcRect")
            fun edge(name: String) = (cut?.getAttribute(name)?.toFloatOrNull() ?: 0f) / 100_000f
            val crop = SlideBox(edge("l").coerceIn(0f, 1f), edge("t").coerceIn(0f, 1f), (1 - edge("r")).coerceIn(0f, 1f), (1 - edge("b")).coerceIn(0f, 1f))
            pictures += PlacedPicture(path, position(shape, scale) ?: SlideBox.WHOLE, if (crop.width > 0 && crop.height > 0) crop else SlideBox.WHOLE, order++, groups,
                description = shape.children().firstNotNullOfOrNull { it.child("cNvPr") }?.getAttribute("descr").orEmpty())
        }

        private fun mediaPath(target: String): String? = if ("media/" in target) "ppt/media/" + target.substringAfterLast("media/") else null

        private fun placeholder(shape: Element): Element? = shape.child("nvSpPr")?.child("nvPr")?.child("ph") ?: shape.child("nvPicPr")?.child("nvPr")?.child("ph")

        /** The same placeholder on the layout and the master, which say where it stands and how its lists look. */
        private fun ancestors(shape: Element): List<Element> {
            val own = placeholder(shape) ?: return emptyList()
            val type = own.getAttribute("type").ifEmpty { "body" }
            fun kind(name: String) = when (name) { "ctrTitle" -> "title"; "subTitle", "obj", "" -> "body"; else -> name }
            fun List<Element>.named(test: (Element) -> Boolean) = firstOrNull { shape -> placeholder(shape)?.let(test) == true }
            val inLayout = layout?.first("spTree")?.children()?.filter { it.local == "sp" || it.local == "pic" }?.let { shapes ->
                (if (own.getAttribute("idx").isEmpty()) null else shapes.named { it.getAttribute("idx") == own.getAttribute("idx") })
                    ?: shapes.named { it.getAttribute("type").ifEmpty { "body" } == type } ?: shapes.named { kind(it.getAttribute("type")) == kind(type) && kind(type) == "title" }
            }
            val inherited = kind(inLayout?.let(::placeholder)?.getAttribute("type")?.ifEmpty { null } ?: type)
            val inMaster = master?.first("spTree")?.children()?.filter { it.local == "sp" }?.named { kind(it.getAttribute("type")) == inherited }
            return listOfNotNull(inLayout, inMaster)
        }

        private fun position(shape: Element, scale: Scale): SlideBox? = box(shape.child("spPr")?.child("xfrm") ?: shape.child("xfrm"), scale)
            ?: ancestors(shape).firstNotNullOfOrNull { box(it.child("spPr")?.child("xfrm"), Scale()) }

        private fun text(shape: Element, scale: Scale, groups: List<SlideGroup>) {
            val own = placeholder(shape)
            val type = own?.getAttribute("type").orEmpty()
            if (own != null && type in SLIDE_FURNITURE) return
            val role = when { own == null -> "text"; type == "title" || type == "ctrTitle" -> "title"; type == "subTitle" -> "subtitle"; else -> "body" }
            val body = shape.child("txBody") ?: return
            val above = if (own == null) emptyList() else ancestors(shape)
            val styles = (listOf(body) + above.mapNotNull { it.child("txBody") }).mapNotNull { it.child("lstStyle") }
            val blocks = paragraphs(body, role, styles)
            if (blocks.isNotEmpty()) texts += PlacedText(role, position(shape, scale), blocks, order++, groups)
        }

        private fun paragraphs(body: Element, role: String, styles: List<Element>): List<DocBlock> {
            val counts = mutableMapOf<Int, Pair<String, Int>>()
            return body.children().filter { it.local == "p" }.mapNotNull { paragraph ->
                val words = words(paragraph).split('\n').map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")
                if (words.isEmpty()) return@mapNotNull null
                if (role == "title") return@mapNotNull DocBlock.Title(words)
                val properties = paragraph.child("pPr")
                val level = properties?.getAttribute("lvl")?.toIntOrNull()?.coerceIn(0, 8) ?: 0
                val look = (listOfNotNull(properties) + styles.mapNotNull { it.child("lvl${level + 1}pPr") })
                    .firstNotNullOfOrNull { source -> source.children().firstOrNull { it.local in setOf("buNone", "buChar", "buAutoNum", "buBlip") } }
                counts.keys.removeAll { it > level }
                if (look?.local == "buAutoNum") {
                    val kind = look.getAttribute("type")
                    val previous = counts[level]?.takeIf { it.first == kind }?.second
                    val number = previous?.plus(1) ?: look.getAttribute("startAt").toIntOrNull() ?: 1
                    counts[level] = kind to number
                    return@mapNotNull DocBlock.ListItem(level, numbered(number, kind), words)
                }
                counts.remove(level)
                val bulleted = when (look?.local) { "buNone" -> false; null -> role == "body"; else -> true }
                if (bulleted) DocBlock.ListItem(level.coerceAtMost(1), if (level == 0) "•" else "◦", words) else DocBlock.Paragraph(words)
            }
        }

        private fun numbered(number: Int, kind: String): String {
            val digits = WordNumbering.number(number, when {
                kind.startsWith("alphaLc") -> "lowerLetter"; kind.startsWith("alphaUc") -> "upperLetter"
                kind.startsWith("romanLc") -> "lowerRoman"; kind.startsWith("romanUc") -> "upperRoman"; else -> "decimal"
            })
            return when { kind.endsWith("ParenBoth") -> "($digits)"; kind.endsWith("ParenR") -> "$digits)"; else -> "$digits." }
        }

        private fun words(paragraph: Element): String = paragraph.children().joinToString("") { child ->
            when (child.local) {
                "r", "fld" -> {
                    val text = child.children().filter { it.local == "t" }.joinToString("") { it.textContent.orEmpty() }
                    val shift = child.child("rPr")?.getAttribute("baseline")?.toIntOrNull() ?: 0
                    (if (shift > 0) MathText.raised(text) else if (shift < 0) MathText.lowered(text) else null) ?: text.replace('\t', ' ')
                }
                "br" -> "\n"
                "AlternateContent" -> (child.child("Choice") ?: child.child("Fallback"))?.let(::words).orEmpty()
                "m" -> words(child)
                "oMath", "oMathPara" -> WordEquations.text(child)
                else -> ""
            }
        }

        /** The cells under a merged cell are in the file too, marked with hMerge or vMerge. */
        private fun layout(table: Element, cells: List<List<Element>>, texts: List<List<String>>): TableLayout? {
            val own = table.child("tblPr")
            val style = own?.child("tableStyleId")?.textContent.orEmpty().trim()
            val looks = cells.flatMapIndexed { row, line -> line.mapIndexed { column, cell -> look(row, column, cell, row == 0 && own?.getAttribute("firstRow") == "1" && style.isNotEmpty()) } }
            fun Element.isOn(name: String) = getAttribute(name).let { it == "1" || it == "true" }
            val spans = cells.flatMapIndexed { row, line -> line.mapIndexedNotNull { column, cell ->
                if (cell.isOn("hMerge") || cell.isOn("vMerge")) null
                else TableSpan(row, column, cell.getAttribute("rowSpan").toIntOrNull() ?: 1, cell.getAttribute("gridSpan").toIntOrNull() ?: 1)
            } }
            val align = cells.map { line -> line.joinToString("") { cell ->
                val style = cell.child("txBody")?.children().orEmpty().firstOrNull { it.local == "p" && it.first("t") != null }?.child("pPr")
                when (style?.getAttribute("algn")) {
                    "ctr" -> "c"
                    "r" -> if (style.isOn("rtl")) "." else "r"
                    "l" -> if (style.isOn("rtl")) "r" else "."
                    else -> "."
                }
            } }
            return TableLayout.of(texts, spans, table.child("tblGrid")?.children().orEmpty().filter { it.local == "gridCol" }.map { it.getAttribute("w").toDoubleOrNull() }, align, looks,
                style.isNotEmpty() && !style.equals(NO_LINES, ignoreCase = true) || cells.any { line -> line.any { cell -> cell.child("tcPr")?.children().orEmpty().any { it.local in setOf("lnL", "lnR", "lnT", "lnB") && it.child("noFill") == null && it.children().isNotEmpty() } } })
        }

        /** The lines of a cell with its bullets, and its colour when the slide names one itself. */
        private fun look(row: Int, column: Int, cell: Element, bold: Boolean): CellLook {
            val counts = mutableMapOf<Int, Int>()
            val lines = cell.child("txBody")?.children().orEmpty().filter { it.local == "p" }.flatMap { paragraph ->
                val lines = words(paragraph).trim().lines().map { it.trim() }.filter { it.isNotEmpty() }
                if (lines.isEmpty()) return@flatMap emptyList()
                val properties = paragraph.child("pPr")
                val level = properties?.getAttribute("lvl")?.toIntOrNull()?.coerceIn(0, 8) ?: 0
                val number = properties?.child("buAutoNum")
                counts.keys.removeAll { it > level }
                val marker = when {
                    number != null -> numbered(counts.merge(level, number.getAttribute("startAt").toIntOrNull() ?: 1) { before, _ -> before + 1 }!!, number.getAttribute("type"))
                    properties?.child("buChar") != null || properties?.child("buBlip") != null -> if (level == 0) "•" else "◦"
                    else -> ""
                }
                val runs = paragraph.children().filter { it.local == "r" && !it.child("t")?.textContent.isNullOrBlank() }
                val strong = runs.isNotEmpty() && runs.all { run -> run.child("rPr")?.getAttribute("b")?.takeIf { it.isNotEmpty() }?.let { it == "1" || it == "true" } ?: bold }
                lines.mapIndexed { index, line -> CellLine(marker.takeIf { index == 0 }.orEmpty(), level, if (strong) listOf(0, line.count { !it.isWhitespace() }) else emptyList()) }
            }
            val properties = cell.child("tcPr")
            return CellLook(row, column, lines, cellColour(properties?.child("solidFill")?.child("srgbClr")?.getAttribute("val").orEmpty()),
                when (properties?.getAttribute("anchor")) { "ctr" -> 'c'; "b" -> 'b'; else -> 't' })
        }

        private fun frame(element: Element, targets: Map<String, String>, scale: Scale, groups: List<SlideGroup>) {
            fun related(reference: Element?, name: String): String? = reference?.getAttribute(name)?.let(targets::get)
                ?.let { "ppt/" + it.removePrefix("/ppt/").removePrefix("../") }?.let(part)
            val table = element.first("tbl")
            val blocks = when {
                table != null -> {
                    val cells = table.children().filter { it.local == "tr" }.map { row -> row.children().filter { it.local == "tc" } }
                    val texts = cells.map { row -> row.map { cell ->
                        cell.child("txBody")?.children().orEmpty().filter { it.local == "p" }.map { words(it).trim() }.filter { it.isNotEmpty() }.joinToString("\n")
                    } }
                    listOf(DocBlock.Table(texts.filter { row -> row.any { it.isNotEmpty() } }).also { it.layout = layout(table, cells, texts) }).filter { it.rows.isNotEmpty() }
                }
                else -> related(element.first("relIds"), "r:dm")?.let(PptxGraphics::smartArt)
                    ?: related(element.first("chart"), "r:id")?.let(PptxGraphics::chart)
            }.orEmpty()
            if (blocks.isNotEmpty()) texts += PlacedText("graphic", position(element, scale), blocks, order++, groups)
        }
    }
}
