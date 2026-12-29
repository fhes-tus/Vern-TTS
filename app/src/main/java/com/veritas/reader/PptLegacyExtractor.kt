package com.veritas.reader

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Reads PowerPoint 97-2003 (.ppt) presentations by the file's own list of slides, in the order they are shown. */
object PptLegacyExtractor {
    private const val DOCUMENT = 0x03E8
    private const val SLIDE = 0x03EE
    private const val SLIDE_ATOM = 0x03EF
    private const val NOTES = 0x03F0
    private const val SLIDE_PERSIST = 0x03F3
    private const val SLIDE_SHOW = 0x03F9
    private const val DRAWING = 0x040C
    private const val PLACEHOLDER = 0x0BC3
    private const val SLIDE_LIST = 0x0FF0
    private const val OUTLINE_TEXT = 0x0F9E
    private const val TEXT_HEADER = 0x0F9F
    private const val TEXT_CHARS = 0x0FA0
    private const val TEXT_STYLE = 0x0FA1
    private const val TEXT_BYTES = 0x0FA8
    private const val USER_EDIT = 0x0FF5
    private const val PERSIST_DIRECTORY = 0x1772
    /** A slide number, a date, a header or a footer set inside a text; the text holds a "*" in its place. */
    private val FIELDS = setOf(0x0FD8, 0x0FF7, 0x0FF8, 0x0FF9, 0x0FFA, 0x1015)
    private const val GROUP = 0xF003
    private const val SHAPE = 0xF004
    private const val GROUP_BOX = 0xF009
    private const val TEXT_BOX = 0xF00D
    private const val CHILD_ANCHOR = 0xF00F
    private const val ANCHOR = 0xF010
    private const val MORE_OPTIONS = 0xF122
    private const val TABLE_OPTION = 0x039F
    /** Date, slide number, footer and header. */
    private val FURNITURE = 7..10
    private const val ENCRYPTED = 0xF3D1C4DF.toInt()

    fun isPptFile(bytes: ByteArray): Boolean = OleCompoundFile.isCompound(bytes)

    fun extract(bytes: ByteArray): ExtractionBody {
        val slides = slides(bytes)
        return ExtractionBody(DocumentTextWriter.write(slides), pageCount = slides.lastOrNull()?.number ?: 0)
    }

    /** The slides that are shown, each with its place in the presentation. */
    internal fun slides(bytes: ByteArray): List<DocumentPage> = try {
        val file = OleCompoundFile(bytes)
        // A protected .pptx is kept in the same container.
        if (file.stream("EncryptedPackage") != null) protectedFile()
        val presentation = file.stream("PowerPoint Document") ?: throw DamagedDocumentException.mainText("PowerPoint")
        Presentation(presentation, file.stream("Current User")).pages()
    } catch (_: IndexOutOfBoundsException) {
        throw DamagedDocumentException.mainText("PowerPoint")
    }

    private fun protectedFile(): Nothing = throw IllegalArgumentException("This presentation is password-protected. Remove the password, then import it again.")

    private class Record(val type: Int, val instance: Int, val start: Int, val end: Int, val isContainer: Boolean)
    private class ListedSlide(val persist: Int, val id: Int, val texts: List<RawText>)
    private class RawText(val kind: Int, val text: String, val looks: List<Look>)
    /** The look of a paragraph: how deep it is set and whether its bullet was switched on or off. */
    private class Look(val length: Int, val level: Int, val bullet: Boolean?)

    private class Presentation(val bytes: ByteArray, val currentUser: ByteArray?) {
        val data: ByteBuffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        fun short(at: Int): Int = data.getShort(at).toInt() and 0xFFFF
        fun int(at: Int): Int = data.getInt(at)

        fun record(at: Int, limit: Int = bytes.size): Record? {
            if (at < 0 || at + 8 > limit) return null
            val head = short(at)
            val length = int(at + 4)
            if (length < 0 || at + 8L + length > limit) return null
            return Record(short(at + 2), head shr 4, at + 8, at + 8 + length, head and 0xF == 0xF)
        }

        fun children(start: Int, end: Int): List<Record> = generateSequence(record(start, end)) { record(it.end, end) }.toList()
        fun Record.children(): List<Record> = children(start, end)
        fun Record.child(type: Int): Record? = children().firstOrNull { it.type == type }

        fun pages(): List<DocumentPage> {
            val objects = objects()
            val top by lazy { children(0, bytes.size) }
            val document = objects[documentId]?.let(::record)?.takeIf { it.type == DOCUMENT } ?: top.lastOrNull { it.type == DOCUMENT }
                ?: throw DamagedDocumentException.mainText("PowerPoint")
            val lists = document.children().filter { it.type == SLIDE_LIST }.associateBy { it.instance }
            val listed = lists[0]?.let(::listedSlides).orEmpty()
            val notes = lists[2]?.let(::listedSlides).orEmpty().associateBy { it.id }
            val inFileOrder = if (listed.any { objects[it.persist] != null }) emptyList() else top.filter { it.type == SLIDE }
            val size = document.child(0x03E9)?.let { int(it.start).toFloat() to int(it.start + 4).toFloat() }?.takeIf { it.first > 0 && it.second > 0 } ?: (5760f to 4320f)

            val slides = (if (listed.isEmpty()) inFileOrder.map { null } else listed).mapIndexedNotNull { index, entry ->
                val slide = (entry?.let { objects[it.persist] }?.let(::record) ?: inFileOrder.getOrNull(index))?.takeIf { it.type == SLIDE } ?: return@mapIndexedNotNull null
                if (slide.child(SLIDE_SHOW)?.let { it.end - it.start >= 12 && short(it.start + 10) and 4 != 0 } == true) return@mapIndexedNotNull null
                val texts = PptxPlacements.ordered(Drawing(entry?.texts.orEmpty(), size).texts(slide))
                val notesId = slide.child(SLIDE_ATOM)?.takeIf { it.end - it.start >= 20 }?.let { int(it.start + 16) } ?: 0
                val said = notes[notesId]?.let { objects[it.persist] }?.let(::record)?.takeIf { it.type == NOTES && notesId != 0 }?.let(::notesOf).orEmpty()
                Triple(index + 1, texts, said)
            }
            val parts = slides.map { (_, texts, _) -> texts.flatMap { text -> text.blocks.map { SlidePart(text.box ?: SlideBox.WHOLE, it.toString()) } } }
            return SlideBuildUps.runs(parts).map { run ->
                val (number, texts, _) = slides[run.last]
                val said = run.flatMap { slides[it].third }.distinct()
                DocumentPage(number, texts.flatMap { it.blocks } + said.mapIndexed { index, line -> DocBlock.Paragraph(if (index == 0) "Notes: $line" else line) }, tight = true)
            }
        }

        private var documentId = -1

        /** Where each object of the file stands: every save adds a list, and the newest one counts. */
        private fun objects(): Map<Int, Int> {
            val objects = mutableMapOf<Int, Int>()
            val user = currentUser?.takeIf { it.size >= 20 }?.let { ByteBuffer.wrap(it).order(ByteOrder.LITTLE_ENDIAN) } ?: return objects
            if (user.getInt(12) == ENCRYPTED) protectedFile()
            var at = user.getInt(16)
            val seen = mutableSetOf<Int>()
            while (seen.add(at)) {
                val edit = record(at)?.takeIf { it.type == USER_EDIT && it.end - it.start >= 20 } ?: break
                if (edit.end - edit.start >= 32 && int(edit.start + 28) != 0) protectedFile()
                if (documentId < 0) documentId = int(edit.start + 16)
                record(int(edit.start + 12))?.takeIf { it.type == PERSIST_DIRECTORY }?.let { directory ->
                    var entry = directory.start
                    while (entry + 4 <= directory.end) {
                        val head = int(entry)
                        val count = head ushr 20
                        for (index in 0 until count) if (entry + 8 + index * 4 <= directory.end) objects.getOrPut((head and 0xFFFFF) + index) { int(entry + 4 + index * 4) }
                        entry += 4 + count * 4
                    }
                }
                at = int(edit.start + 8)
                if (at == 0) break
            }
            return objects
        }

        private fun listedSlides(list: Record): List<ListedSlide> {
            val records = list.children()
            val starts = records.indices.filter { records[it].type == SLIDE_PERSIST }
            return starts.mapIndexed { index, start ->
                val entry = records[start]
                ListedSlide(int(entry.start), if (entry.end - entry.start >= 16) int(entry.start + 12) else 0,
                    texts(records.subList(start + 1, starts.getOrElse(index + 1) { records.size })))
            }
        }

        /** Every text begins with its header; its look and the fields in it follow. */
        fun texts(records: List<Record>): List<RawText> {
            val texts = mutableListOf<RawText>()
            var kind = 4
            var text: String? = null
            var looks = emptyList<Look>()
            fun flush() { text?.let { texts += RawText(kind, it, looks) }; text = null; looks = emptyList() }
            for (record in records) when (record.type) {
                TEXT_HEADER -> { flush(); kind = int(record.start); text = "" }
                TEXT_CHARS -> text = String(bytes, record.start, record.end - record.start, Charsets.UTF_16LE)
                TEXT_BYTES -> text = String(bytes, record.start, record.end - record.start, Charsets.ISO_8859_1)
                TEXT_STYLE -> looks = runCatching { looks(record, text.orEmpty().length + 1) }.getOrDefault(emptyList())
                in FIELDS -> text?.let { all -> int(record.start).takeIf { all.getOrNull(it) == '*' }?.let { text = all.replaceRange(it, it + 1, FIELD) } }
            }
            flush()
            return texts
        }

        private fun looks(style: Record, letters: Int): List<Look> {
            val looks = mutableListOf<Look>()
            var at = style.start
            var read = 0
            while (read < letters && at + 10 <= style.end) {
                val length = int(at)
                val level = short(at + 4)
                val mask = int(at + 6)
                at += 10
                fun has(vararg bits: Int) = bits.any { mask shr it and 1 == 1 }
                var bullet: Boolean? = null
                if (has(0, 1, 2, 3)) { if (has(0)) bullet = short(at) and 1 == 1; at += 2 }
                for (bit in intArrayOf(7, 4, 6)) if (has(bit)) at += 2
                if (has(5)) at += 4
                for (bit in intArrayOf(11, 12, 13, 14, 8, 10, 15)) if (has(bit)) at += 2
                if (has(20)) at += 2 + short(at) * 4
                if (has(16)) at += 2
                if (has(17, 18, 19)) at += 2
                if (has(21)) at += 2
                if (length <= 0) break
                looks += Look(length, level, bullet)
                read += length
            }
            return looks
        }

        private fun notesOf(notes: Record): List<String> = Drawing(emptyList(), 1f to 1f).raw(notes).filter { it.kind == 2 }.flatMap { lines(it).map { (line, _) -> line } }

        private inner class Drawing(val outline: List<RawText>, val size: Pair<Float, Float>) {
            private val texts = mutableListOf<PlacedText>()
            private var order = 0

            fun texts(slide: Record): List<PlacedText> {
                slide.child(DRAWING)?.children()?.forEach { drawing -> drawing.children().filter { it.type == GROUP }.forEach { group ->
                    group.children().forEach { shape(it, { box -> box }, emptyList()) }
                } }
                return texts
            }

            fun raw(root: Record): List<RawText> = root.children().flatMap { if (it.type == TEXT_BOX) textsOf(it) else if (it.isContainer) raw(it) else emptyList() }

            private fun textsOf(box: Record): List<RawText> {
                val records = box.children()
                val referred = records.firstOrNull { it.type == OUTLINE_TEXT }?.let { outline.getOrNull(int(it.start)) }
                return if (referred != null) listOf(referred) else texts(records)
            }

            private fun shape(record: Record, scale: (SlideBox) -> SlideBox, groups: List<SlideGroup>) {
                if (record.type == GROUP) return group(record, scale, groups)
                if (record.type != SHAPE) return
                val kind = descendants(record).firstOrNull { it.type == PLACEHOLDER }?.let { bytes[it.start + 4].toInt() }
                if (kind != null && kind in FURNITURE) return
                val box = anchor(record)?.let(scale)
                for (text in textsOf(record.child(TEXT_BOX) ?: return)) {
                    val role = when (text.kind) { 0, 6 -> "title"; 1, 7, 8 -> "body"; else -> "text" }
                    val blocks = lines(text).map { (line, look) -> when {
                        role == "title" -> DocBlock.Title(line)
                        look?.bullet ?: (role == "body") -> (look?.level ?: 0).coerceIn(0, 1).let { DocBlock.ListItem(it, if (it == 0) "•" else "◦", line) }
                        else -> DocBlock.Paragraph(line)
                    } }
                    if (blocks.isNotEmpty()) texts += PlacedText(role, box, blocks, order++, groups)
                }
            }

            private fun group(record: Record, scale: (SlideBox) -> SlideBox, groups: List<SlideGroup>) {
                val members = record.children()
                val head = members.firstOrNull { it.type == SHAPE } ?: return
                val outer = anchor(head)?.let(scale)
                val inner = head.child(GROUP_BOX)?.takeIf { it.end - it.start >= 16 }?.let { SlideBox(int(it.start).toFloat(), int(it.start + 4).toFloat(), int(it.start + 8).toFloat(), int(it.start + 12).toFloat()) }
                val within: (SlideBox) -> SlideBox = if (outer == null || inner == null || inner.width <= 0 || inner.height <= 0) scale else { box ->
                    val x = outer.width / inner.width; val y = outer.height / inner.height
                    SlideBox(outer.left + (box.left - inner.left) * x, outer.top + (box.top - inner.top) * y, outer.left + (box.right - inner.left) * x, outer.top + (box.bottom - inner.top) * y)
                }
                val isTable = head.child(MORE_OPTIONS)?.let { options -> (0 until options.instance).any { index ->
                    val at = options.start + index * 6
                    at + 6 <= options.end && short(at) and 0x3FFF == TABLE_OPTION && int(at + 2) and 1 == 1
                } } == true
                if (!isTable || !table(members.drop(1), outer, groups)) {
                    val inside = groups + SlideGroup(order++, outer)
                    members.drop(1).forEach { shape(it, within, inside) }
                }
            }

            /** A table is a group of cells; their places give its rows and columns. */
            private fun table(cells: List<Record>, box: SlideBox?, groups: List<SlideGroup>): Boolean {
                val filled = cells.mapNotNull { cell -> anchorInGroup(cell)?.let { place -> cell.child(TEXT_BOX)?.let { place to textsOf(it).flatMap(::lines).joinToString("\n") { line -> line.first } } } }
                val rows = filled.map { it.first.top }.distinct().sorted()
                val columns = filled.map { it.first.left }.distinct().sorted()
                if (rows.size < 2 || columns.size < 2 || rows.size > 500 || columns.size > 60) return false
                val table = List(rows.size) { MutableList(columns.size) { "" } }
                for ((place, words) in filled) table[rows.indexOf(place.top)][columns.indexOf(place.left)] = words
                texts += PlacedText("graphic", box, listOf(DocBlock.Table(table)), order++, groups)
                return true
            }

            private fun descendants(record: Record): Sequence<Record> = record.children().asSequence().flatMap { sequenceOf(it) + if (it.isContainer) descendants(it) else emptySequence() }

            private fun anchorInGroup(shape: Record): SlideBox? = shape.child(CHILD_ANCHOR)?.takeIf { it.end - it.start >= 16 }
                ?.let { SlideBox(int(it.start).toFloat(), int(it.start + 4).toFloat(), int(it.start + 8).toFloat(), int(it.start + 12).toFloat()) }

            /** In parts of the slide, or in the group's own measure for a shape inside one. */
            private fun anchor(shape: Record): SlideBox? = anchorInGroup(shape) ?: shape.child(ANCHOR)?.let {
                val (top, left, right, bottom) = if (it.end - it.start >= 16) List(4) { index -> int(it.start + index * 4) }
                    else if (it.end - it.start >= 8) List(4) { index -> data.getShort(it.start + index * 2).toInt() } else return null
                SlideBox(left / size.first, top / size.second, right / size.first, bottom / size.second)
            }
        }

        /** The paragraphs of a text with their look; 0x0B is a line break inside one. */
        private fun lines(source: RawText): List<Pair<String, Look?>> {
            var at = 0
            return source.text.split('\r').mapNotNull { paragraph ->
                var end = 0
                val look = source.looks.firstOrNull { end += it.length; at < end }
                at += paragraph.length + 1
                val words = paragraph.split('\u000B', '\n').map { it.replace(FIELD, "").replace(CONTROL, " ").trim() }.filter { it.isNotEmpty() }.joinToString("\n")
                if (words.isEmpty()) null else words to look
            }
        }
    }

    /** Stands where a field was, so that the places of the letters after it stay right. */
    private const val FIELD = "\u0000"
    private val CONTROL = Regex("[\\u0001-\\u001F\\s]+")
}
