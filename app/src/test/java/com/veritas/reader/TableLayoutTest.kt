package com.veritas.reader

import com.veritas.reader.ui.screens.PageContentSegment
import com.veritas.reader.ui.screens.parsePageContentSegments
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** The text of a table never changes for its layout, and the layout finds its table only while the words are the same. */
class TableLayoutTest {
    // Word

    private fun p(text: String, properties: String = "") = "<w:p><w:pPr>$properties</w:pPr><w:r><w:t>$text</w:t></w:r></w:p>"
    private fun tc(text: String, cell: String = "", paragraph: String = "") = "<w:tc><w:tcPr>$cell</w:tcPr>${p(text, paragraph)}</w:tc>"
    private fun word(body: String, styles: String = "") = DocumentExtractor.extractDocx(fileOf(zipOf(
        "word/document.xml" to """<w:document xmlns:w="w"><w:body>$body</w:body></w:document>""", "word/styles.xml" to """<w:styles xmlns:w="w">$styles</w:styles>""")))
    private fun grid(vararg widths: Int) = "<w:tblGrid>${widths.joinToString("") { "<w:gridCol w:w='$it'/>" }}</w:tblGrid>"
    private val across = "<w:gridSpan w:val='2'/>"
    private val down = "<w:vMerge w:val='restart'/>"
    private val goesOn = "<w:vMerge/>"

    private val wordTable = p("Before") + "<w:tbl>" + grid(1000, 3000, 1000) +
        "<w:tr>${tc("A", across)}${tc("B")}</w:tr>" +
        "<w:tr>${tc("")}${tc("")}${tc("")}</w:tr>" +
        "<w:tr>${tc("C", down, "<w:jc w:val='center'/>")}${tc("D")}${tc("5|1", paragraph = "<w:jc w:val='right'/>")}</w:tr>" +
        "<w:tr>${tc("", goesOn)}${tc("F")}${tc("G")}</w:tr>" +
        "<w:tr>${tc("H")}</w:tr></w:tbl>" + p("After")

    @Test fun theTextOfAWordTableIsWhatItWas() = assertEquals(
        "[[VERITAS_PAGE:1]]\nBefore\n\n| A |  | B |\n| --- | --- | --- |\n| C | D | 5/1 |\n|  | F | G |\n| H |  |  |\n\nAfter", word(wordTable).text)

    @Test fun aWordTableKeepsItsLayout() = assertEquals(
        TableLayout(listOf(TableSpan(0, 0, 1, 2), TableSpan(1, 0, 2, 1)), listOf(200, 600, 200), listOf("", "c.r", "", "")), word(wordTable).onlyLayout())

    @Test fun aWordCellMayCoverRowsAndColumns() {
        val body = word("<w:tbl><w:tr>${tc("A", across + down)}${tc("B")}</w:tr><w:tr>${tc("", across + goesOn)}${tc("C")}</w:tr><w:tr>${tc("D")}${tc("E")}${tc("F")}</w:tr></w:tbl>")
        assertEquals("[[VERITAS_PAGE:1]]\n| A |  | B |\n| --- | --- | --- |\n|  |  | C |\n| D | E | F |", body.text)
        assertEquals(listOf(TableSpan(0, 0, 2, 2)), body.onlyLayout()?.spans)
    }

    @Test fun wordsUnderAMergeAreNotHidden() {
        val body = word("<w:tbl><w:tr>${tc("A", down)}${tc("B")}</w:tr><w:tr>${tc("kept", goesOn)}${tc("C")}</w:tr></w:tbl>")
        assertTrue("| kept | C |" in body.text)
        assertNull(body.onlyLayout())
    }

    @Test fun absurdWordNumbersAreHarmless() {
        val body = word("<w:tbl>${grid(-5, 0, 7)}<w:tr>${tc("A", "<w:gridSpan w:val='99999999'/>")}${tc("B")}</w:tr>" +
            "<w:tr>${tc("C", "<w:gridSpan w:val='-3'/><w:vMerge w:val='continue'/>")}${tc("D", "<w:gridSpan w:val='x'/>")}</w:tr></w:tbl>")
        assertEquals(listOf(TableSpan(0, 0, 1, 63)), body.onlyLayout()?.spans)
        assertEquals(emptyList<Int>(), body.onlyLayout()?.widths)
    }

    @Test fun anAlignmentMayComeFromTheStyle() = assertEquals(listOf("r", ""), word(
        "<w:tbl><w:tr>${tc("1", paragraph = "<w:pStyle w:val='Num'/>")}${tc("a")}</w:tr><w:tr>${tc("b")}${tc("c")}</w:tr></w:tbl>",
        "<w:style w:type='paragraph' w:styleId='Num'><w:pPr><w:jc w:val='end'/></w:pPr></w:style>").onlyLayout()?.align)

    @Test fun aPlainTableHasNoLayout() = assertEquals("", word("<w:tbl><w:tr>${tc("A")}${tc("B")}</w:tr></w:tbl>").tableLayouts)

    // How a cell looks

    private fun r(text: String, bold: Boolean = false) = "<w:r><w:rPr>${if (bold) "<w:b/>" else ""}</w:rPr><w:t xml:space='preserve'>$text</w:t></w:r>"
    private val borders = "<w:tblPr><w:tblBorders><w:insideV w:val='single'/></w:tblBorders></w:tblPr>"
    private val targets = "<w:tbl>$borders${grid(569, 6446, 1060)}<w:tr><w:tc><w:tcPr><w:gridSpan w:val='3'/></w:tcPr><w:p>${r("PLAN; GHANA", true)}</w:p></w:tc></w:tr>" +
        "<w:tr>${tc("NO.")}${tc("TARGETS")}${tc("MARKS", "<w:shd w:val='clear' w:fill='D9E2F3'/><w:vAlign w:val='center'/>")}</w:tr>" +
        "<w:tr>${tc("1")}<w:tc><w:p>${r("Training: ", true)}${r("go to")}</w:p><w:p>${r("• Evidence of all")}</w:p><w:p/><w:p><w:pPr><w:numPr><w:ilvl w:val='1'/><w:numId w:val='4'/></w:numPr></w:pPr>${r("Half 1/2 day.")}</w:p><w:p>${r("2. Letter")}</w:p></w:tc>${tc("5")}</w:tr></w:tbl>"

    @Test fun aCellKeepsItsLinesBulletsAndBoldWords() {
        val (table, layout) = word(targets).shown().single()
        val cell = table.rows[2][1]
        assertEquals("Training: go to; • Evidence of all; Half 1/2 day. 2. Letter", cell.replace("½", "1/2"))
        val drawn = CellLines.drawn(cell, layout!!.looks.single { it.row == 2 }.lines)!!
        assertEquals(listOf("Training: go to", "• Evidence of all", "Half 1/2 day.", "2. Letter"), drawn.map { it.text.replace("½", "1/2") })
        assertEquals(listOf("", "", "•", ""), drawn.map { it.line.marker })
        assertEquals(listOf(0, 0, 1, 0), drawn.map { it.line.level })
        assertEquals(listOf("Training:"), drawn[0].bold.map { drawn[0].text.substring(it) })
        assertEquals("PLAN; GHANA", CellLines.drawn(table.rows[0][0], layout.looks.first { it.row == 0 }.lines)!!.single().text)
        assertTrue(layout.grid)
        assertEquals(0xFFD9E2F3.toInt() to 'c', layout.looks.single { it.row == 1 }.let { it.fill to it.place })
    }

    @Test fun theStyleOfAWordTableColoursItsRows() {
        fun part(type: String, fill: String, run: String = "") = "<w:tblStylePr w:type='$type'>$run<w:tcPr><w:shd w:val='clear' w:fill='$fill'/></w:tcPr></w:tblStylePr>"
        val layout = word("<w:tbl><w:tblPr><w:tblStyle w:val='Bands'/><w:tblLook w:val='0420'/></w:tblPr>" + "ABC".map { "<w:tr>${tc("$it")}${tc("x")}</w:tr>" }.joinToString("") + "</w:tbl>",
            "<w:style w:type='table' w:styleId='Bands'>${part("firstRow", "4472C4", "<w:rPr><w:b/></w:rPr>")}${part("band1Horz", "D9E2F3")}${part("firstCol", "FF0000")}</w:style>").onlyLayout()!!
        assertEquals(listOf(0xFF4472C4.toInt(), 0xFFD9E2F3.toInt()), listOf(0, 1).map { row -> layout.looks.single { it.row == row && it.column == 0 }.fill })
        assertEquals(listOf(0, 1), layout.looks.first().lines.single().bold)
        assertTrue(layout.looks.none { it.row == 2 })
        assertFalse(layout.grid)
    }

    @Test fun linesThatDoNotFitTheirWordsAreNotDrawn() {
        assertNull(CellLines.drawn("ab cd", listOf(CellLine(), CellLine(start = 9))))
        assertNull(CellLines.drawn("", listOf(CellLine())))
        assertEquals(emptyList<CellLine>(), CellLines.placed(listOf(CellLine(), CellLine()), "a\nb", "a; c"))
    }

    // PowerPoint

    @Test fun aSlideCellKeepsItsBulletsAndItsColour() {
        val deck = slide("<a:tblPr firstRow='1'><a:tableStyleId>{5C22544A}</a:tableStyleId></a:tblPr><a:tr>${cell("A")}${cell("B")}</a:tr><a:tr><a:tc><a:txBody>" +
            "<a:p><a:pPr><a:buChar char='•'/></a:pPr><a:r><a:t>One</a:t></a:r></a:p><a:p><a:pPr><a:buAutoNum type='arabicPeriod'/></a:pPr><a:r><a:t>Two</a:t></a:r></a:p>" +
            "</a:txBody><a:tcPr anchor='b'><a:solidFill><a:srgbClr val='00FF00'/></a:solidFill></a:tcPr></a:tc>${cell("C")}</a:tr>")
        val layout = ExtractionBody(PptxExtractor.renderDeckText(deck), tableLayouts = PptxExtractor.tableLayouts(deck)).onlyLayout()!!
        assertTrue(layout.grid)
        assertEquals(listOf(0, 1), layout.looks.first().lines.single().bold)
        assertEquals(CellLook(1, 0, listOf(CellLine("•"), CellLine("1.", start = 4, joined = true)), 0xFF00FF00.toInt(), 'b'), layout.looks.last())
    }

    private fun slide(table: String): PptxDeck = PptxExtractor.parseDeck(zipOf("ppt/presentation.xml" to "<p:presentation/>", "ppt/slides/slide1.xml" to
        """<p:sld xmlns:a="a" xmlns:p="p"><p:cSld><p:spTree><p:graphicFrame><a:tbl>$table</a:tbl></p:graphicFrame></p:spTree></p:cSld></p:sld>"""), true)
    private fun cell(text: String, attributes: String = "", paragraph: String = "") =
        "<a:tc $attributes><a:txBody><a:p><a:pPr $paragraph/><a:r><a:t>$text</a:t></a:r></a:p></a:txBody></a:tc>"

    @Test fun aSlideTableKeepsItsLayoutAndItsText() {
        val deck = slide("<a:tblGrid><a:gridCol w='914400'/><a:gridCol w='914400'/><a:gridCol w='1828800'/></a:tblGrid>" +
            "<a:tr>${cell("A", "gridSpan='2' rowSpan='2'")}${cell("", "hMerge='1' rowSpan='2'")}${cell("B", paragraph = "algn='ctr'")}</a:tr>" +
            "<a:tr>${cell("", "vMerge='1' gridSpan='2'")}${cell("", "vMerge='1' hMerge='1'")}${cell("C", paragraph = "algn='r'")}</a:tr>" +
            "<a:tr>${cell("D")}${cell("E")}${cell("F")}</a:tr>")
        val body = ExtractionBody(PptxExtractor.renderDeckText(deck), tableLayouts = PptxExtractor.tableLayouts(deck))
        assertEquals("[[VERITAS_PAGE:1]]\n| A |  | B |\n| --- | --- | --- |\n|  |  | C |\n| D | E | F |", body.text)
        assertEquals(TableLayout(listOf(TableSpan(0, 0, 2, 2)), listOf(250, 250, 500), listOf("..c", "..r", "")), body.onlyLayout())
    }

    @Test fun absurdSlideSpansAreCut() {
        val deck = slide("<a:tr>${cell("A", "gridSpan='2147483647' rowSpan='2147483647'")}${cell("", "hMerge='1'")}</a:tr><a:tr>${cell("", "vMerge='1'")}${cell("", "vMerge='1'")}</a:tr><a:tr>${cell("B")}${cell("C")}</a:tr>")
        // The second row has no words at all, so the text leaves it out.
        assertEquals(listOf(TableSpan(0, 0, 1, 2)), ExtractionBody(PptxExtractor.renderDeckText(deck), tableLayouts = PptxExtractor.tableLayouts(deck)).onlyLayout()?.spans)
    }

    // EPUB

    private fun epub(html: String): ExtractionBody {
        val blocks = EpubChapterReader.read(html, "OEBPS/ch1.xhtml")
        val pages = listOf(DocumentPage(1, blocks))
        return ExtractionBody(DocumentTextWriter.write(pages), tableLayouts = TableLayouts.write(pages))
    }

    @Test fun aBookTableKeepsItsLayoutAndItsText() {
        val body = epub("""<table><colgroup><col width="20%"/><col style="width: 60%" span="1"/><col width="20%"/></colgroup>
            <tr><th rowspan="3">A</th><th colspan="2" style="text-align:center">B</th></tr><tr><td></td><td> </td></tr>
            <tr align="right"><td>1</td><td align="left">2</td></tr><tr><td>D</td><td><p style="color:red; TEXT-ALIGN: Right">E</p></td><td>F</td></tr></table>""")
        assertEquals("[[VERITAS_PAGE:1]]\n| A | B |  |\n| --- | --- | --- |\n|  | 1 | 2 |\n| D | E | F |", body.text)
        assertEquals(TableLayout(listOf(TableSpan(0, 0, 2, 1), TableSpan(0, 1, 1, 2)), listOf(200, 600, 200), listOf(".c", ".r", ".r"),
            listOf(CellLook(0, 0, listOf(CellLine(bold = listOf(0, 1)))), CellLook(0, 1, listOf(CellLine(bold = listOf(0, 1)))))), body.onlyLayout())
    }

    @Test fun absurdBookSpansAndMixedWidthsAreHarmless() {
        val body = epub("""<table><tr><td rowspan="999999999" width="50">A</td><td colspan="-4" width="50%">B</td></tr><tr><td colspan="500">C</td></tr></table>""")
        assertEquals(listOf(TableSpan(0, 0, 2, 1), TableSpan(1, 1, 1, 63)), body.onlyLayout()?.spans)
        assertEquals(emptyList<Int>(), body.onlyLayout()?.widths)
    }

    // Which table a layout belongs to

    /** The tables of the page as the reader meets them, and what is kept for them. */
    private fun ExtractionBody.shown(edit: (String) -> String = { it }): List<Pair<PageContentSegment.Table, TableLayout?>> {
        val layouts = TableLayouts.read(tableLayouts)
        val stored = edit(MathText.beautify(text.normalizeExtractedText()))
        return ReaderTextIndex.build(stored, pageCount).sentences.groupBy { it.pageNumber }.flatMap { (page, sentences) ->
            val text = StringBuilder()
            val ranges = sentences.mapIndexed { index, sentence ->
                if (index > 0) text.append(ReaderTextIndex.displaySeparator(sentence.separatorBefore, sentences[index - 1], sentence))
                val start = text.length
                text.append(sentence.text)
                ReaderPartSentenceRange(sentence.index, start, text.length)
            }
            val part = ReaderPart(0, ReaderPageRange(0, page, page), sentences.first().index, sentences.last().index + 1, text.toString(), ranges)
            parsePageContentSegments(part, emptyList()).filterIsInstance<PageContentSegment.Table>().map { it to layouts.find(page, it.rows, it.tableStarts) }
        }
    }
    private fun ExtractionBody.onlyLayout(): TableLayout? = shown().single().second

    @Test fun aChangedTableIsDrawnAsBefore() {
        val body = word(wordTable)
        assertNull(body.shown { it.replace("| H |", "| Hh |") }.single().second)
        assertNull(body.copy(tableLayouts = "").onlyLayout())
        assertTrue("words around it may change", body.shown { it.replace("Before", "Long before.") }.single().second != null)
    }

    @Test fun powersAndDoubleSpacesDoNotPartATableFromItsLayout() =
        assertTrue(word("<w:tbl><w:tr>${tc("x^2    and   *y*", across)}</w:tr><w:tr>${tc("a")}${tc("b")}</w:tr></w:tbl>").onlyLayout() != null)

    @Test fun twoTablesShownAsOneKeepBothLayouts() {
        val first = "<w:tbl>${grid(1, 3)}<w:tr>${tc("A", across)}</w:tr><w:tr>${tc("B")}${tc("C")}</w:tr></w:tbl>"
        val second = "<w:tbl><w:tr>${tc("D")}${tc("E", paragraph = "<w:jc w:val='center'/>")}</w:tr><w:tr>${tc("F", across)}</w:tr></w:tbl>"
        val (table, layout) = word(first + second).shown().single()
        assertEquals(listOf(listOf("A", ""), listOf("B", "C"), listOf("D", "E"), listOf("F", "")), table.rows)
        assertEquals(TableLayout(listOf(TableSpan(0, 0, 1, 2), TableSpan(3, 0, 1, 2)), listOf(250, 750), listOf("", "", ".c", "")), layout)
    }

    // The file

    private val folder: File = Files.createTempDirectory("layouts").toFile().apply { deleteOnExit() }

    @Test fun aLayoutComesBackFromItsFileAndGoesWithTheText() {
        val text = File(folder, "book.txt").apply { writeText("words") }
        val layouts = word(wordTable).tableLayouts
        TableLayoutFile.write(text, layouts)
        assertEquals(listOf("book.tables.json", "book.txt"), folder.list()!!.sorted())
        assertEquals(layouts, TableLayoutFile.read(text))
        TableLayoutFile.write(text, "")
        assertEquals("", TableLayoutFile.read(text))
        TableLayoutFile.write(text, layouts)
        TableLayoutFile.deleteBoth(text)
        assertEquals(0, folder.list()!!.size)
    }

    @Test fun aBrokenFileGivesNoLayouts() {
        val good = word(wordTable).tableLayouts
        for (bad in listOf("", "{", "[]", "null", good.dropLast(9), good.replace("\"version\":1", "\"version\":2"), good.replace("[0,0,1,2", "[0,0,1"),
            good.replace("\"align\":[", "\"align\":7,\"x\":["), "[".repeat(200_000), " ".repeat(TableLayouts.MAX_CHARS) + good))
            assertEquals(bad.take(40), TableLayouts.NONE, TableLayouts.read(bad))
        val wide = TableLayouts.read(good.replace("[200,600,200]", "[0,-1,99999999]"))
        assertFalse(wide == TableLayouts.NONE)
    }

    @Test fun theLayoutsOfABookAreLimited() {
        val rows = List(400) { row -> List(60) { "$row $it" } }
        val pages = List(60) { page -> DocumentPage(page + 1, listOf(DocBlock.Table(rows).apply { layout = TableLayout(align = rows.map { "c".repeat(60) }) })) }
        val kept = TableLayouts.write(pages)
        assertTrue(kept.length in 1..TableLayouts.MAX_CHARS)
        assertTrue(TableLayouts.read(kept).find(1, rows) != null)
        assertNull(TableLayouts.read(kept).find(60, rows))
    }

    @Test fun theNewTextOfARefreshWaitsWithItsLayouts() {
        val waiting = WaitingText(File(folder, "refresh/book.txt"))
        val layouts = word(wordTable).tableLayouts
        waiting.write("One.\nTwo.", 7, layouts)
        assertEquals(RefreshedText("One.\nTwo.", 7, layouts), waiting.read())
        waiting.discard()
        assertNull(waiting.read())
        waiting.write("One.", 0, "")
        assertEquals(RefreshedText("One.", 0, ""), waiting.read())
        File(folder, "refresh/book.txt").writeText("12\nFrom the version before.")
        assertEquals(RefreshedText("From the version before.", 12, ""), waiting.read())
    }
}
