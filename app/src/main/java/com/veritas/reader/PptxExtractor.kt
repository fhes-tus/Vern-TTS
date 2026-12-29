package com.veritas.reader


data class PptxImportOptions(
    val includeSpeakerNotes: Boolean = true,
    val autoPunctuate: Boolean = false,
    val ocrSlideImages: Boolean = true
)

data class PptxSlideContent internal constructor(
    val number: Int,
    // Title paragraphs, plain (always rendered first, followed by a blank line).
    val titleLines: List<String>,
    // Body/table/text-box lines in slide order, already bullet-prefixed where
    // the source paragraph came from a list placeholder.
    val contentLines: List<String>,
    val notesLines: List<String>,
    // Zip paths of images referenced by this slide (for optional OCR).
    val mediaPaths: List<String>,
    val layout: PptxSlideLayout? = null,
    internal val placement: SlidePlacement? = null,
    /** The pictures a reader sees, in reading order. */
    internal val pictures: List<PlacedPicture> = emptyList(),
    /** The texts and [pictures], in reading order. */
    internal val blocks: List<DocBlock> = emptyList()
)

data class PptxDeck(
    val slides: List<PptxSlideContent>,
    val slideCount: Int,
    /** The file is not a whole zip, or holds no presentation. */
    val damaged: Boolean = false,
    internal val media: Map<String, ByteArray> = emptyMap(),
    /** Width over height. */
    internal val aspectRatio: Float = 4f / 3
)

/**
 * Lightweight .pptx (OOXML presentation) text extractor. Parses slide XML with a
 * simple tag scanner — no Apache POI, no Android XML APIs — so it runs identically
 * in unit tests and on device. Bullet glyphs added here are display-only: the
 * speech sanitizer silences them before TTS.
 */
object PptxExtractor {

    private val slidePathRegex = Regex("""^ppt/slides/slide(\d+)\.xml$""")
    private val notesPathRegex = Regex("""^ppt/notesSlides/notesSlide(\d+)\.xml$""")
    private val relsPathRegex = Regex("""^ppt/slides/_rels/slide(\d+)\.xml\.rels$""")
    private val terminalPunctuation = setOf('.', '!', '?', ':', ';', ',')

    fun isPptxEntryName(name: String): Boolean = name == "ppt/presentation.xml"

    fun parseDeck(file: java.io.File, includeSpeakerNotes: Boolean): PptxDeck {
        val archive = OriginalArchiveEntries.open(file) ?: return PptxDeck(emptyList(), 0, damaged = true)
        val entries = archive.textMap { it.endsWith(".xml") || it.endsWith(".rels") }
        fun byPattern(pattern: Regex): Map<Int, String> = entries.keys.mapNotNull { path ->
            // A damaged slide keeps its number and stays empty, so the others can still be read.
            pattern.matchEntire(path)?.let { it.groupValues[1].toInt() to (try { entries.getValue(path) } catch (_: java.io.IOException) { "" }) }
        }.toMap()
        val deck = parseEntries(byPattern(slidePathRegex), if (includeSpeakerNotes) byPattern(notesPathRegex) else emptyMap(), byPattern(relsPathRegex),
            entries["ppt/presentation.xml"].orEmpty(), entries["ppt/_rels/presentation.xml.rels"].orEmpty(), entries)
            .copy(media = archive.imageMap { it.startsWith("ppt/media/") }, aspectRatio = PptxPlacements.size(entries["ppt/presentation.xml"].orEmpty()).let { (width, height) -> width / height })
        return if (deck.slides.isEmpty() && "ppt/presentation.xml" !in entries) deck.copy(damaged = true) else deck
    }

    private fun parseEntries(slideXml: Map<Int, String>, notesXml: Map<Int, String>, relsXml: Map<Int, String>, presentationXml: String, presentationRels: String,
        sourceStyles: Map<String, String> = emptyMap()): PptxDeck {
        val orderedNumbers = PptxSlideLayoutParser.slideOrder(presentationXml, presentationRels).filter { it in slideXml.keys }
            .takeIf { it.isNotEmpty() } ?: slideXml.keys.sorted()
        val slides = orderedNumbers.mapIndexed { index, sourceNumber ->
            val number = index + 1
            val xml = slideXml.getValue(sourceNumber)
            val slidePath = "ppt/slides/slide$sourceNumber.xml"
            // PowerPoint pairs notesSlideN with slideN by number.
            val notesNumber = PptxSlideLayoutParser.relatedNumber(relsXml[sourceNumber].orEmpty(), "notesSlides/notesSlide") ?: sourceNumber
            val notes = notesXml[notesNumber]?.let { parseNotesBody(it) }.orEmpty()
            val media = resolveMediaPaths(xml, relsXml[sourceNumber])
            fun relationshipXml(part: String?): String = part?.let {
                sourceStyles[it.substringBeforeLast('/') + "/_rels/" + it.substringAfterLast('/') + ".rels"]
            }.orEmpty()
            val layoutPath = PptxSlideLayoutParser.relatedPart(slidePath, relsXml[sourceNumber].orEmpty(), "slideLayout")
            val masterPath = layoutPath?.let { PptxSlideLayoutParser.relatedPart(it, relationshipXml(it), "slideMaster") }
            val themePath = masterPath?.let { PptxSlideLayoutParser.relatedPart(it, relationshipXml(it), "theme") }
            fun source(path: String?) = sourceStyles[path].orEmpty()
            val placement = PptxPlacements.read(xml, relsXml[sourceNumber].orEmpty(), source(layoutPath), relationshipXml(layoutPath),
                source(masterPath), relationshipXml(masterPath), presentationXml) { path -> try { sourceStyles[path] } catch (_: java.io.IOException) { null } }
            val blocks = placement?.let { PptxPlacements.inReadingOrder(it.texts) }.orEmpty().flatMap { it.blocks }
            PptxSlideContent(
                number = number,
                titleLines = blocks.filterIsInstance<DocBlock.Title>().flatMap { it.text.lines() },
                contentLines = lines(blocks.filterNot { it is DocBlock.Title }),
                notesLines = notes,
                mediaPaths = media,
                layout = PptxSlideLayoutParser.parse(xml, relsXml[sourceNumber].orEmpty(), presentationXml,
                    sourceStyles[themePath].orEmpty(), sourceStyles[masterPath].orEmpty(), sourceStyles[layoutPath].orEmpty()),
                placement = placement
            )
        }
        val designs = shownSlides(slides).mapNotNull { it.last().placement }
        return PptxDeck(slides = slides.map { slide ->
            val pictures = slide.placement?.readerPictures(designs).orEmpty()
            val inOrder = PptxPlacements.ordered<OnSlide>(slide.placement?.texts.orEmpty() + pictures)
            slide.copy(pictures = inOrder.filterIsInstance<PlacedPicture>(),
                blocks = inOrder.flatMap { if (it is PlacedText) it.blocks else listOf(DocBlock.Image((it as PlacedPicture).path)) })
        }, slideCount = slides.size)
    }

    /**
     * The slides a reader meets. One that was saved several times while it built up comes as one list, whose last slide
     * holds everything; only the notes of the others differ.
     */
    private fun shownSlides(slides: List<PptxSlideContent>): List<List<PptxSlideContent>> {
        val shown = slides.filter { it.placement?.hidden != true }
        return SlideBuildUps.runs(shown.map(::parts)).map { shown.slice(it) }
    }

    /** Runs of slide numbers that a reader meets as one slide. A hidden slide stands alone. */
    internal fun steps(deck: PptxDeck): List<IntRange> {
        val shown = shownSlides(deck.slides).flatMap { run ->
            // A hidden slide in the middle of a run cuts it.
            run.map { it.number }.fold(mutableListOf<IntRange>()) { parts, number ->
                val last = parts.lastOrNull()
                if (last != null && last.last == number - 1) parts[parts.lastIndex] = last.first..number else parts.add(number..number)
                parts
            }
        }
        return (shown + deck.slides.filter { it.placement?.hidden == true }.map { it.number..it.number }).sortedBy { it.first }
    }

    /** The slides whose text is a picture. A slide with typed text keeps its pictures apart from its text. */
    internal fun pictureSlides(deck: PptxDeck): List<PptxSlideContent> = shownSlides(deck.slides).map { it.last() }.filter { slide ->
        PictureText.isPicture(slide.blocks) && PictureText.worthScanning(slide.placement?.pictures.orEmpty())
    }

    internal fun withPictureText(deck: PptxDeck, seen: Map<Int, List<SeenLine>>): PptxDeck = deck.copy(slides = deck.slides.map { slide ->
        val lines = seen[slide.number].orEmpty()
        if (lines.isEmpty()) slide else {
            val (title, body) = PictureText.merge(slide.placement?.texts.orEmpty(), lines).partition { it is DocBlock.Title }
            slide.copy(blocks = title + slide.blocks.filterIsInstance<DocBlock.Image>() + body)
        }
    })

    /**
     * Renders the stored document text: one [[VERITAS_PAGE:n]] marker per slide so
     * every sentence maps to its exact slide, title set off with a blank line,
     * bullets/tables/notes beneath it in reading order.
     */
    fun renderDeckText(
        deck: PptxDeck,
        autoPunctuate: Boolean = false
    ): String {
        val output = StringBuilder()
        for (run in shownSlides(deck.slides)) {
            val slide = run.last()
            val notes = run.flatMap { it.notesLines }.distinct()
            val lines = buildList {
                addAll(lines(slide.blocks))
                if (notes.isNotEmpty()) {
                    add("")
                    notes.forEachIndexed { index, line ->
                        add(if (index == 0) "Notes: $line" else line)
                    }
                }
            }
            val rendered = lines
                .map { line -> if (autoPunctuate) autoPunctuateLine(line) else line }
                .joinToString("\n")
                .trim()
            if (rendered.isNotBlank()) {
                if (output.isNotBlank()) output.append("\n\n")
                output.append(ReaderTextIndex.pageMarker(slide.number)).append('\n')
                output.append(rendered)
            }
        }
        return output.toString()
    }

    internal fun tableLayouts(deck: PptxDeck): String = TableLayouts.write(deck.slides.map { DocumentPage(it.number, it.blocks) })

    /**
     * Gentle terminal punctuation: appends a period only to lines that end with no
     * punctuation at all; existing . ! ? : ; , endings are respected untouched.
     */
    fun autoPunctuateLine(line: String): String {
        val trimmed = line.trimEnd()
        if (trimmed.isBlank()) return line
        val lastLetterOrDigit = trimmed.last().isLetterOrDigit() || trimmed.last() in ")%\"'”’"
        if (!lastLetterOrDigit) return line
        if (trimmed.last() in terminalPunctuation) return line
        return "$trimmed."
    }

    private fun lines(blocks: List<DocBlock>): List<String> =
        DocumentTextWriter.write(listOf(DocumentPage(1, blocks, tight = true))).lines().drop(1)

    /** What stands on a slide, one part for each paragraph, so a list that grows line by line is seen as growing. */
    private fun parts(slide: PptxSlideContent): List<SlidePart> = slide.placement?.let { placement ->
        placement.texts.flatMap { text -> text.blocks.map { SlidePart(text.box ?: SlideBox.WHOLE, it.toString()) } } +
            placement.pictures.filterNot { it.inherited }.map { SlidePart(it.box, it.path) }
    }.orEmpty()

    /** Only the body placeholder of a notes page holds the presenter's notes. */
    private fun parseNotesBody(xml: String): List<String> =
        PptxPlacements.read(xml, "", "", "", "", "", "")?.texts.orEmpty().filter { it.role != "title" }.flatMap { it.blocks }
            .flatMap { block -> when (block) { is DocBlock.ListItem -> block.text.lines(); is DocBlock.Paragraph -> block.text.lines(); else -> emptyList() } }
            .filter { line -> line.isNotBlank() && !line.all { it.isDigit() } }

    private fun resolveMediaPaths(slideXml: String, relsXml: String?): List<String> {
        return PptxSlideLayoutParser.embeddedMediaPaths(slideXml, relsXml.orEmpty())
    }
}
