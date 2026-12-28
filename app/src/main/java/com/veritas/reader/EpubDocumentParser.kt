package com.veritas.reader

import java.util.Locale
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser

data class EpubChapter internal constructor(
    val number: Int,
    val title: String,
    /** The chapter without its title, for the simple Original View. */
    val paragraphs: List<String>,
    val images: List<ByteArray> = emptyList(),
    /** The chapter as it is stored for reading. */
    internal val text: String = "",
    internal val blocks: List<DocBlock> = emptyList(),
    /** The chapter's file inside the book. */
    internal val path: String = ""
)

data class EpubBook(
    val title: String,
    val chapters: List<EpubChapter>,
    val totalChapters: Int = chapters.size,
    /** False when no chapter could be read and [chapters] holds only a sentence that says so. */
    val readable: Boolean = true,
    /** The file has neither a contents file nor any chapter. */
    val damaged: Boolean = false
)

object EpubDocumentParser {
    private val HEADINGS = setOf("h1", "h2", "h3", "h4", "h5", "h6")
    private val CONTAINERS = setOf("html", "body", "div", "section", "article", "main", "header", "blockquote")
    private val PICTURES = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "svg")

    fun parse(file: java.io.File, defaultTitle: String): EpubBook {
        val archive = OriginalArchiveEntries.open(file) ?: return book(emptyMap(), emptyMap(), defaultTitle)
        val entries = archive.textMap { isHtmlish(it) || it.substringAfterLast('.').lowercase(Locale.ROOT) in setOf("xml", "opf", "ncx") }
        return book(entries, archive.imageMap { it.substringAfterLast('.').lowercase(Locale.ROOT) in PICTURES }, defaultTitle)
    }

    /** [spine]: the files in reading order. [aside]: files the book keeps out of it, often its notes. [names]: what the contents list calls each file and the places in it. */
    private class Contents(val title: String?, val spine: List<String>, val aside: Set<String>, val names: Map<String, List<ContentsName>>)

    /** One line of the contents list. An empty [id] is the top of the file, [level] 0 is the outermost. */
    private class ContentsName(val id: String, val text: String, val level: Int)

    private fun book(entries: Map<String, String>, pictures: Map<String, ByteArray>, defaultTitle: String): EpubBook {
        // One damaged part leaves the others readable.
        fun source(path: String): String? = try {
            entries[path] ?: entries.keys.firstOrNull { it.equals(path, ignoreCase = true) }?.let { entries[it] }
        } catch (_: java.io.IOException) { null }
        val packagePath = source("META-INF/container.xml")?.let { xml(it).select("rootfile").attr("full-path").trimStart('/').ifEmpty { null } }
        val contents = packagePath?.let { path -> source(path)?.let { contents(path, xml(it), ::source) } }
        val paths = contents?.spine ?: entries.keys.filter { isHtmlish(it) }.sorted()
        val asides = mutableMapOf<String, Document?>()
        fun note(path: String, id: String): String? = if (path !in contents?.aside.orEmpty()) null else
            asides.getOrPut(path) { source(path)?.let(EpubChapterReader::parse) }?.let { EpubChapterReader.noteText(it, id, path) }

        val byName by lazy { pictures.keys.groupBy { it.substringAfterLast('/').lowercase(Locale.ROOT) } }
        fun picture(image: DocBlock.Image): DocBlock.Image? =
            // Some books point at a wrong folder.
            if (image.path in pictures) image else byName[image.path.substringAfterLast('/').lowercase(Locale.ROOT)]?.singleOrNull()?.let { image.copy(path = it) }

        val chapters = mutableListOf<EpubChapter>()
        for (path in paths) {
            val document = source(path)?.let(EpubChapterReader::parse) ?: continue
            val listed = contents?.names?.get(path).orEmpty()
            if (listed.size > 1) listed.forEach { giveHeading(document, it, listed.map { other -> other.id } - it.id) }
            val blocks = EpubChapterReader.read(document, path, ::note).mapNotNull { if (it is DocBlock.Image) picture(it) else it }
            if (blocks.isEmpty()) continue
            val name = listed.firstOrNull()?.text
            val named = if (name == null) blocks else withName(name, blocks)
            val number = chapters.size + 1
            val title = named.filterIsInstance<DocBlock.Heading>().firstOrNull()?.text ?: name
                ?: document.select("title").first()?.text()?.trim()?.takeIf { it.isNotEmpty() && it.length < 80 } ?: "Chapter $number"
            val text = text(named)
            chapters += EpubChapter(number, title, text.split("\n\n").map { it.trimStart('#').trim() }.filter { it.isNotEmpty() && it != title },
                named.filterIsInstance<DocBlock.Image>().map { it.path }.let { images -> object : AbstractList<ByteArray>() {
                    override val size = images.size
                    override fun get(index: Int): ByteArray = pictures[images[index]] ?: ByteArray(0)
                } }, text, named, path)
        }

        val title = contents?.title ?: defaultTitle
        val readable = chapters.isNotEmpty()
        if (!readable) chapters += EpubChapter(1, title, listOf("No readable chapters could be parsed from this EPUB archive."))
        return EpubBook(title, chapters, readable = readable, damaged = !readable && contents == null && paths.isEmpty())
    }

    /** What is stored for [blocks], where a heading that the page says twice stands once. */
    internal fun text(blocks: List<DocBlock>): String =
        EpubHeadings.withoutRepeats("", DocumentTextWriter.write(listOf(DocumentPage(1, blocks))).substringAfter('\n', "").split("\n\n")).joinToString("\n\n")

    /** A chapter without a heading gets the [name] the contents list gives it, so that Contents in the reader lists it too. */
    private fun withName(name: String, blocks: List<DocBlock>): List<DocBlock> {
        if (blocks.any { it is DocBlock.Heading } || blocks.all { it is DocBlock.Image }) return blocks
        val lines = blocks.take(4)
        val said = lines.indexOfFirst { it is DocBlock.Paragraph && EpubHeadings.same(it.text, name) }
        if (said >= 0) return blocks.toMutableList().also { it[said] = DocBlock.Heading(1, (lines[said] as DocBlock.Paragraph).text.replace('\n', ' ')) }
        if (EpubHeadings.says(name, lines.filterIsInstance<DocBlock.Paragraph>().map { it.text })) return blocks
        return listOf(DocBlock.Heading(1, name)) + blocks
    }

    /** Several chapters can share one file, with nothing in the page but bold words to show where each begins. */
    private fun giveHeading(document: Document, name: ContentsName, others: List<String>) {
        val body = document.select("body").firstOrNull() ?: return
        val start = if (name.id.isEmpty()) body.children().firstOrNull() else document.getElementById(name.id)
        if (start == null || start.closest("h1, h2, h3, h4, h5, h6, table, ul, ol, dl, aside, pre") != null) return
        if (document.select("h1, h2, h3, h4, h5, h6").any { EpubHeadings.same(it.text(), name.text) }) return
        val tag = "h${(name.level + 1).coerceAtMost(4)}"
        var place: Element = start
        while (place.normalName() !in CONTAINERS && place.parent()?.normalName()?.let { it !in CONTAINERS } == true) place = place.parent()!!
        val all = document.getAllElements()
        var words = 0
        for (element in all.drop(all.indexOf(place))) {
            if (element.normalName() in HEADINGS) return
            if (element.id().isNotEmpty() && element.id() in others) break
            if (EpubHeadings.same(element.text(), name.text)) { element.tagName(tag); return }
            words += element.ownText().length
            if (words > 120) break
        }
        if (place !== body) place.before(Element(tag).text(name.text))
    }

    private fun contents(path: String, opf: Document, source: (String) -> String?): Contents {
        class Item(val path: String, val kind: String, val properties: List<String>)
        val items = opf.select("manifest > item").filter { it.attr("href").isNotBlank() }
            .associate { it.id() to Item(EpubChapterReader.path(path, it.attr("href")), it.attr("media-type").lowercase(Locale.ROOT), it.attr("properties").split(' ')) }
        fun readable(item: Item) = "html" in item.kind || isHtmlish(item.path)
        val nav = items.values.firstOrNull { "nav" in it.properties }
        val order = opf.select("spine > itemref").mapNotNull { ref -> items[ref.attr("idref")]?.takeIf(::readable)?.let { it.path to (ref.attr("linear") != "no") } }
            .ifEmpty { items.values.filter(::readable).map { it.path to true } }.filter { it.first != nav?.path }
        val shown = order.filter { it.second }.ifEmpty { order }.map { it.first }.distinct()
        val names = linkedMapOf<String, MutableList<ContentsName>>()
        // "0~@~Title page": the mark of a converter that numbers its entries.
        fun name(file: String, href: String, text: String, level: Int) {
            val said = text.substringAfterLast("~@~").trim()
            if (said.isNotEmpty()) names.getOrPut(EpubChapterReader.path(file, href)) { mutableListOf() } += ContentsName(href.substringAfter('#', ""), said, level)
        }
        nav?.let { item -> source(item.path)?.let(EpubChapterReader::parse)?.let { document ->
            val lists = document.select("nav")
            (lists.firstOrNull { "toc" in it.attr("epub:type") } ?: lists.firstOrNull())?.select("a[href]")?.forEach { name(item.path, it.attr("href"), it.text(), it.parents().count { list -> list.normalName() == "ol" } - 1) }
        } }
        if (names.isEmpty()) items.values.firstOrNull { "dtbncx" in it.kind || it.path.endsWith(".ncx", true) }?.let { item ->
            source(item.path)?.let(::xml)?.select("navPoint")?.forEach { point ->
                name(item.path, point.children().firstOrNull { it.normalName() == "content" }?.attr("src").orEmpty(), point.children().firstOrNull { it.normalName() == "navlabel" }?.text().orEmpty(),
                    point.parents().count { it.normalName() == "navpoint" })
            }
        }
        val title = opf.select("metadata > *").firstOrNull { it.normalName().substringAfterLast(':') == "title" }?.text()?.trim()?.ifEmpty { null }
        return Contents(title, shown, order.map { it.first }.toSet() - shown.toSet(), names)
    }

    private fun xml(source: String): Document = Jsoup.parse(source.trimStart('\uFEFF'), "", Parser.xmlParser())

    private fun isHtmlish(path: String): Boolean = path.substringAfterLast('.').lowercase(Locale.ROOT) in setOf("xhtml", "html", "htm")
}
