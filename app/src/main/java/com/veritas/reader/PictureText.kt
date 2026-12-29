package com.veritas.reader

/** One line the recogniser found on a picture. [box] is in fractions of the slide or picture. */
internal data class SeenLine(val text: String, val box: SlideBox, val confidence: Float)

/** Turns the lines found on a slide that is a picture of its text into the slide's text. */
internal object PictureText {
    // To be tuned against real picture decks.
    private const val SMALLEST_COVER = .05f
    private const val UNSURE = .4f
    private const val TITLE_WITHIN = .25f
    private const val LARGER = 1.2f
    private val listMark = Regex("""^([•●○◦·▪■□➢➤✓–—*-]|\(?\d{1,2}[.)]|\(?[a-zA-Z][.)])\s+(.+)$""")

    fun worthScanning(pictures: List<PlacedPicture>): Boolean = pictures.sumOf { (it.box.width * it.box.height).toDouble() } >= SMALLEST_COVER

    /** Text in the same place on most slides, such as the name of a school, is kept where it first appears. */
    fun withoutRepeats(slides: List<List<SeenLine>>): List<List<SeenLine>> {
        val kept = mutableListOf<SeenLine>()
        fun same(a: SeenLine, b: SeenLine) = letters(a.text) == letters(b.text) && a.box.isAt(b.box)
        return slides.map { lines -> lines.filter { line ->
            val on = slides.count { slide -> slide.any { same(it, line) } }
            if (on < 4 || on < slides.size * REPEATED) true else if (kept.any { same(it, line) }) false else kept.add(line)
        } }
    }

    /** [typed] and [seen] in reading order. Lines that repeat typed text or that the recogniser was unsure of are left out. */
    fun merge(typed: List<PlacedText>, seen: List<SeenLine>): List<DocBlock> {
        val typedLetters = letters(typed.flatMap { it.blocks }.joinToString(" ") { words(it) })
        val lines = seen.filter { line ->
            val own = letters(line.text)
            own.isNotEmpty() && own !in typedLetters && (line.confidence >= UNSURE || line.text.trim().split(Regex("\\s+")).size >= 3)
        }
        val title = if (typed.any { it.role == "title" }) emptyList() else title(lines)
        val body = columns(lines - title.toSet()).flatMap(::paragraphs)
        val (above, below) = PptxPlacements.inReadingOrder(typed).partition { text ->
            text.role == "title" || (text.box?.top ?: 0f) <= (lines.minOfOrNull { it.box.top } ?: 0f)
        }
        return listOfNotNull(title.takeIf { it.isNotEmpty() }?.let { DocBlock.Title(it.joinToString(" ") { line -> line.text.trim() }) }) +
            above.flatMap { it.blocks } + body + below.flatMap { it.blocks }
    }

    /** The largest line, and the ones of the same size right under it, when it stands near the top. */
    private fun title(lines: List<SeenLine>): List<SeenLine> {
        val first = lines.maxByOrNull { it.box.height } ?: return emptyList()
        val usual = lines.map { it.box.height }.sorted()[(lines.size - 1) / 2]
        if (first.box.top >= TITLE_WITHIN || lines.size > 1 && first.box.height < usual * LARGER || listMark.matches(first.text.trim())) return emptyList()
        val title = mutableListOf(first)
        for (line in lines.filter { it.box.top > first.box.top }.sortedBy { it.box.top }) {
            if (line.box.top - title.last().box.bottom > first.box.height || line.box.height < first.box.height / LARGER) break
            title += line
        }
        return title
    }

    /** The lines in reading order, split where the next one starts another column. */
    private fun columns(lines: List<SeenLine>): List<List<SeenLine>> {
        val down = lines.sortedWith(compareBy({ it.box.top }, { it.box.left }))
        val page = 1_000f
        val columns = PdfColumnDetector.detect(down.map {
            PositionedPdfSegment(it.box.left * page, it.box.right * page, it.box.bottom * page, it.box.height * page, letters(it.text).length, it.text)
        }, page, page) ?: return listOf(down)
        val split = columns.splitX / page
        val result = mutableListOf<List<SeenLine>>()
        val left = mutableListOf<SeenLine>(); val right = mutableListOf<SeenLine>(); val across = mutableListOf<SeenLine>()
        fun finish() { result += listOf(across.toList(), left.toList(), right.toList()).filter { it.isNotEmpty() }; across.clear(); left.clear(); right.clear() }
        for (line in down) {
            val inside = line.box.bottom * page in columns.columnTopY..columns.columnBottomY
            val side = when { !inside -> across; line.box.right <= split + .02f -> left; line.box.left >= split - .02f -> right; else -> across }
            if (side === across && (left.isNotEmpty() || right.isNotEmpty())) finish()
            side += line
        }
        finish()
        return result
    }

    private fun paragraphs(lines: List<SeenLine>): List<DocBlock> {
        val edge = lines.maxOfOrNull { it.box.right } ?: return emptyList()
        val blocks = mutableListOf<DocBlock>()
        var previous: SeenLine? = null
        for (line in lines) {
            val text = line.text.trim()
            val item = listMark.matchEntire(text)
            val before = previous
            previous = line
            // A line that reached the right edge without ending its sentence goes on in the next one.
            val goesOn = before != null && item == null && before.text.trim().last() !in ".!?:;" && line.box.top - before.box.bottom < line.box.height * .8f &&
                before.box.right >= edge - line.box.height * 4 && line.box.height in before.box.height / LARGER..before.box.height * LARGER
            val last = blocks.lastOrNull()
            when {
                goesOn && last is DocBlock.Paragraph -> blocks[blocks.lastIndex] = DocBlock.Paragraph(join(last.text, text))
                goesOn && last is DocBlock.ListItem -> blocks[blocks.lastIndex] = last.copy(text = join(last.text, text))
                item != null -> blocks += DocBlock.ListItem(0, ListMarkers.clean(item.groupValues[1]), item.groupValues[2])
                else -> blocks += DocBlock.Paragraph(text)
            }
        }
        return blocks
    }

    private fun join(first: String, second: String) =
        if (first.endsWith('-') && second.first().isLowerCase()) first.dropLast(1) + second else "$first $second"

    private fun letters(text: String): String = text.lowercase().filter { it.isLetterOrDigit() }

    private fun words(block: DocBlock): String = when (block) {
        is DocBlock.Title -> block.text; is DocBlock.Heading -> block.text; is DocBlock.Paragraph -> block.text; is DocBlock.ListItem -> block.text
        is DocBlock.Table -> block.rows.joinToString(" ") { it.joinToString(" ") }; is DocBlock.Note -> block.text; is DocBlock.Code -> block.text
        is DocBlock.Image -> ""
    }

    /** Whether the writer typed next to nothing here: the picture is the page. A slide number is not text. */
    fun isPicture(blocks: List<DocBlock>): Boolean = blocks.none { it is DocBlock.Title } && letters(blocks.joinToString(" ") { words(it) }).length <= 12

    fun write(lines: List<SeenLine>): String = lines.joinToString("\n") {
        listOf(it.box.left, it.box.top, it.box.right, it.box.bottom, it.confidence, it.text.replace(Regex("\\s"), " ")).joinToString("\t") }

    fun read(stored: String): List<SeenLine> = stored.lines().mapNotNull { line ->
        val parts = line.split('\t')
        val numbers = parts.take(5).mapNotNull { it.toFloatOrNull() }
        if (parts.size == 6 && numbers.size == 5) SeenLine(parts[5], SlideBox(numbers[0], numbers[1], numbers[2], numbers[3]), numbers[4]) else null
    }
}
