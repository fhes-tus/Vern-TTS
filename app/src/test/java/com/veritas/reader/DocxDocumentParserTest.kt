package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class DocxDocumentParserTest {

    @Test
    fun parse_extractsHeadingsParagraphsAndTables_fromDocumentXml() {
        val documentXml = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
              <w:body>
                <w:p>
                  <w:pPr><w:pStyle w:val="Heading1"/></w:pPr>
                  <w:r><w:t>Project Architecture</w:t></w:r>
                </w:p>
                <w:p>
                  <w:r><w:t>Veritas Reader is built using modern Jetpack Compose and Material 3.</w:t></w:r>
                </w:p>
                <w:tbl>
                  <w:tr>
                    <w:tc><w:p><w:r><w:t>Module</w:t></w:r></w:p></w:tc>
                    <w:tc><w:p><w:r><w:t>Role</w:t></w:r></w:p></w:tc>
                  </w:tr>
                  <w:tr>
                    <w:tc><w:p><w:r><w:t>ActualDocView</w:t></w:r></w:p></w:tc>
                    <w:tc><w:p><w:r><w:t>Native Visual Canvas</w:t></w:r></w:p></w:tc>
                  </w:tr>
                </w:tbl>
              </w:body>
            </w:document>
        """.trimIndent()

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zip ->
            zip.putNextEntry(ZipEntry("word/document.xml"))
            zip.write(documentXml.toByteArray())
            zip.closeEntry()
        }

        val doc = DocxDocumentParser.parse(baos.toByteArray(), "Architecture Spec")

        assertEquals("Architecture Spec", doc.title)
        assertTrue(doc.totalPages >= 1)
        val firstPage = doc.pages[0]
        val headings = firstPage.blocks.filterIsInstance<DocxBlock.Heading>()
        val paragraphs = firstPage.blocks.filterIsInstance<DocxBlock.Paragraph>()
        val tables = firstPage.blocks.filterIsInstance<DocxBlock.Table>()

        assertEquals(1, headings.size)
        assertEquals("Project Architecture", headings[0].text)
        assertTrue(paragraphs.any { it.text.contains("Veritas Reader is built") })
        assertEquals(1, tables.size)
        assertEquals(2, tables[0].rows.size)
    }

    @Test
    fun parse_handlesEmptyBytes() {
        val doc = DocxDocumentParser.parse(ByteArray(0), "Empty")
        assertNotNull(doc)
        assertEquals("Empty", doc.title)
    }

    @Test
    fun parse_skipsMediaWhenIncludeImagesIsFalse() {
        val documentXml = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
              <w:body>
                <w:p>
                  <w:r><w:t>Image Caption</w:t></w:r>
                  <w:drawing>
                    <w:inline>
                      <a:graphic xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
                        <a:graphicData>
                          <pic:pic xmlns:pic="http://schemas.openxmlformats.org/drawingml/2006/picture">
                            <pic:blipFill>
                              <a:blip r:embed="rId1"/>
                            </pic:blipFill>
                          </pic:pic>
                        </a:graphicData>
                      </a:graphic>
                    </w:inline>
                  </w:drawing>
                </w:p>
              </w:body>
            </w:document>
        """.trimIndent()

        val relsXml = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
              <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="media/image1.png"/>
            </Relationships>
        """.trimIndent()

        val fakeImage = ByteArray(2048) { 0x55 }

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zip ->
            zip.putNextEntry(ZipEntry("word/document.xml"))
            zip.write(documentXml.toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("word/_rels/document.xml.rels"))
            zip.write(relsXml.toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("word/media/image1.png"))
            zip.write(fakeImage)
            zip.closeEntry()
        }

        val docWithoutImages = DocxDocumentParser.parse(baos.toByteArray(), "Doc", includeImages = false)
        val imagesWithout = docWithoutImages.pages.flatMap { it.blocks }.filterIsInstance<DocxBlock.Image>()
        assertTrue(imagesWithout.isEmpty())

        val docWithImages = DocxDocumentParser.parse(baos.toByteArray(), "Doc", includeImages = true)
        val imagesWith = docWithImages.pages.flatMap { it.blocks }.filterIsInstance<DocxBlock.Image>()
        assertEquals(1, imagesWith.size)
        assertEquals(2048, imagesWith[0].imageBytes.size)
    }

    @Test
    fun parse_handlesSpacedHeadingStylesAndTabsInTOC() {
        val documentXml = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
              <w:body>
                <w:p>
                  <w:pPr><w:pStyle w:val="Heading 1"/></w:pPr>
                  <w:r><w:t>Chapter One</w:t></w:r>
                </w:p>
                <w:p>
                  <w:pPr><w:pStyle w:val="TOC 1"/></w:pPr>
                  <w:r><w:t>2.1.2 The Immune System</w:t><w:tab/><w:t>11</w:t></w:r>
                </w:p>
              </w:body>
            </w:document>
        """.trimIndent()

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zip ->
            zip.putNextEntry(ZipEntry("word/document.xml"))
            zip.write(documentXml.toByteArray())
            zip.closeEntry()
        }

        val doc = DocxDocumentParser.parse(baos.toByteArray(), "Thesis")
        val blocks = doc.pages.flatMap { it.blocks }
        val heading = blocks.filterIsInstance<DocxBlock.Heading>().firstOrNull()
        val paragraph = blocks.filterIsInstance<DocxBlock.Paragraph>().firstOrNull()

        assertNotNull("Should recognize Heading 1 with space", heading)
        assertEquals("Chapter One", heading?.text)
        assertEquals(1, heading?.level)

        assertNotNull("Should format TOC entry with dot leaders", paragraph)
        assertTrue("TOC should separate title from page without fusing", paragraph?.text?.contains("2.1.2 The Immune System ...... 11") == true)
    }

    @Test
    fun parse_splitsRunInSubheadingsFromParagraphBody() {
        val documentXml = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
              <w:body>
                <w:p>
                  <w:r>
                    <w:rPr><w:b/></w:rPr>
                    <w:t>1.2.1 General Objectives</w:t>
                  </w:r>
                  <w:r>
                    <w:t> The primary objective of this study is to analyze milk storage.</w:t>
                  </w:r>
                </w:p>
              </w:body>
            </w:document>
        """.trimIndent()

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zip ->
            zip.putNextEntry(ZipEntry("word/document.xml"))
            zip.write(documentXml.toByteArray())
            zip.closeEntry()
        }

        val doc = DocxDocumentParser.parse(baos.toByteArray(), "Thesis")
        val blocks = doc.pages.flatMap { it.blocks }
        val heading = blocks.filterIsInstance<DocxBlock.Heading>().firstOrNull()
        val paragraph = blocks.filterIsInstance<DocxBlock.Paragraph>().firstOrNull()

        assertNotNull("Should extract run-in subheading as DocxBlock.Heading", heading)
        assertEquals("1.2.1 General Objectives", heading?.text)
        assertEquals(3, heading?.level) // 1.2.1 has 2 dots -> level 3

        assertNotNull("Should extract body text as DocxBlock.Paragraph", paragraph)
        assertEquals("The primary objective of this study is to analyze milk storage.", paragraph?.text)
    }

    private fun blocks(body: String, vararg parts: Pair<String, String>): List<DocxBlock> =
        DocxDocumentParser.parse(zipOf("word/document.xml" to "<w:document xmlns:w='word' xmlns:mc='mc' xmlns:wps='wps' xmlns:v='v' xmlns:m='m' xmlns:r='r' xmlns:a='a'><w:body>$body</w:body></w:document>", *parts), "Doc")
            .pages.flatMap { it.blocks }
    private fun texts(body: String, vararg parts: Pair<String, String>): List<String> = blocks(body, *parts).flatMap { block ->
        when (block) {
            is DocxBlock.Heading -> listOf(block.text)
            is DocxBlock.Paragraph -> listOf(block.text)
            is DocxBlock.Bullet -> listOf(block.text)
            is DocxBlock.Table -> block.rows.flatten()
            is DocxBlock.Image -> emptyList()
        }
    }
    private fun p(text: String) = "<w:p><w:r><w:t>$text</w:t></w:r></w:p>"

    @Test fun textBoxesAreReadWhereTheyAreAnchored() {
        val box = "<w:txbxContent>${p("Boxed")}</w:txbxContent>"
        assertEquals(listOf("Before", "Boxed", "After"), texts(p("Before") +
            "<w:p><w:r><mc:AlternateContent><mc:Choice><w:drawing><wps:txbx>$box</wps:txbx></w:drawing></mc:Choice>" +
            "<mc:Fallback><w:pict><v:textbox>$box</v:textbox></w:pict></mc:Fallback></mc:AlternateContent></w:r></w:p>" + p("After")))
        assertEquals(listOf("Old box"), texts("<w:p><w:r><w:pict><v:shape><v:textbox><w:txbxContent>${p("Old box")}</w:txbxContent></v:textbox></v:shape></w:pict></w:r></w:p>"))
    }

    @Test fun contentControlsAreRead() {
        assertEquals(listOf("Block control.", "An inline control."), texts("<w:sdt><w:sdtPr/><w:sdtContent>${p("Block control.")}</w:sdtContent></w:sdt>" +
            "<w:p><w:r><w:t xml:space='preserve'>An </w:t></w:r><w:sdt><w:sdtContent><w:r><w:t>inline</w:t></w:r></w:sdtContent></w:sdt><w:r><w:t> control.</w:t></w:r></w:p>"))
    }

    @Test fun cellParagraphsStayApart() {
        assertEquals(listOf("2026\nDATE\nPROGRAMME"), texts("<w:tbl><w:tr><w:tc>${p("2026")}${p("DATE")}${p("PROGRAMME")}</w:tc></w:tr></w:tbl>"))
    }

    @Test fun nestedTablesAreReadOnce() {
        val all = texts("<w:tbl><w:tr><w:tc>${p("Outer")}<w:tbl><w:tr><w:tc>${p("Inner")}</w:tc></w:tr></w:tbl><w:p/></w:tc><w:tc>${p("Next")}</w:tc></w:tr></w:tbl>").joinToString("|")
        assertEquals("Outer\nInner|Next", all)
    }

    @Test fun aFrameAroundTablesIsNoTable() {
        val inner = "<w:tbl><w:tr><w:tc>${p("4TH")}</w:tc><w:tc>${p("SUNDAY")}</w:tc></w:tr></w:tbl>"
        val all = blocks("<w:tbl><w:tr><w:tc>${p("JANUARY")}</w:tc></w:tr><w:tr><w:tc>$inner<w:p/></w:tc></w:tr></w:tbl>")
        assertEquals(listOf("JANUARY"), all.filterIsInstance<DocxBlock.Paragraph>().map { it.text })
        assertEquals(listOf(listOf("4TH", "SUNDAY")), (all.last() as DocxBlock.Table).rows)
    }

    @Test fun deletedAndMovedTextIsLeftOut() {
        assertEquals(listOf("New."), texts("<w:p><w:del><w:r><w:delText>Old.</w:delText></w:r></w:del><w:moveFrom><w:r><w:t>Moved.</w:t></w:r></w:moveFrom><w:ins><w:r><w:t>New.</w:t></w:r></w:ins></w:p>"))
    }

    @Test fun tabsAndBreaksSeparateWords() {
        assertEquals(listOf("A B", "A\nB", "A-B"), listOf("tab", "br", "noBreakHyphen").flatMap { texts("<w:p><w:r><w:t>A</w:t><w:$it/><w:t>B</w:t></w:r></w:p>") })
    }

    @Test fun aCellAcrossTwoColumnsKeepsTheNextOnesInPlace() {
        val table = blocks("<w:tbl><w:tr><w:tc><w:tcPr><w:gridSpan w:val='2'/></w:tcPr>${p("Wide")}</w:tc><w:tc>${p("C")}</w:tc></w:tr>" +
            "<w:tr><w:tc>${p("1")}</w:tc><w:tc>${p("2")}</w:tc><w:tc>${p("3")}</w:tc></w:tr></w:tbl>").single() as DocxBlock.Table
        assertEquals(listOf(listOf("Wide", "", "C"), listOf("1", "2", "3")), table.rows)
    }

    private val styles = "word/styles.xml" to """<w:styles xmlns:w='word'>
        <w:style w:type='paragraph' w:styleId='1'><w:name w:val='Normal Indent'/></w:style>
        <w:style w:type='paragraph' w:styleId='Titre2'><w:name w:val='heading 2'/></w:style>
        <w:style w:type='paragraph' w:styleId='Mine'><w:name w:val='My chapters'/><w:pPr><w:numPr><w:numId w:val='7'/></w:numPr><w:outlineLvl w:val='0'/></w:pPr></w:style>
        <w:style w:type='paragraph' w:styleId='ListParagraph'><w:name w:val='List Paragraph'/></w:style></w:styles>"""
    private fun styled(properties: String, text: String) = "<w:p><w:pPr>$properties</w:pPr><w:r><w:t>$text</w:t></w:r></w:p>"

    @Test fun headingsComeFromTheOutlineOrTheNameOfTheStyle() {
        val numbering = "word/numbering.xml" to """<w:numbering xmlns:w='word'><w:abstractNum w:abstractNumId='0'><w:lvl w:ilvl='0'><w:start w:val='1'/>
            <w:numFmt w:val='decimal'/><w:lvlText w:val='%1.'/></w:lvl></w:abstractNum><w:num w:numId='7'><w:abstractNumId w:val='0'/></w:num></w:numbering>"""
        val all = blocks(styled("<w:pStyle w:val='1'/>", "Body") + styled("<w:pStyle w:val='Titre2'/>", "Two") +
            styled("<w:outlineLvl w:val='0'/>", "One") + styled("<w:pStyle w:val='Mine'/>", "Numbered") +
            styled("<w:pStyle w:val='ListParagraph'/>", "Indented") + styled("<w:pStyle w:val='ListParagraph'/><w:numPr><w:ilvl w:val='0'/><w:numId w:val='0'/></w:numPr>", "No list") +
            styled("<w:pStyle w:val='ListParagraph'/><w:numPr><w:ilvl w:val='0'/><w:numId w:val='7'/></w:numPr>", "Item"), styles, numbering)
        assertEquals(DocxBlock.Paragraph("Body"), all[0])
        assertEquals(DocxBlock.Heading(2, "Two"), all[1])
        assertEquals(DocxBlock.Heading(1, "One"), all[2])
        assertEquals(DocxBlock.Heading(1, "1. Numbered"), all[3])
        assertEquals(DocxBlock.Paragraph("Indented"), all[4])
        assertEquals(DocxBlock.Paragraph("No list"), all[5])
        assertEquals(DocxBlock.Bullet(0, "Item", marker = "2."), all[6])
        assertEquals(DocxBlock.Bullet(0, "Typed", marker = "1."),
            blocks(styled("<w:numPr><w:ilvl w:val='0'/><w:numId w:val='7'/></w:numPr>", "1. Typed"), styles, numbering).single())
    }

    private fun raised(text: String, align: String = "superscript") = "<w:r><w:rPr><w:vertAlign w:val='$align'/></w:rPr><w:t>$text</w:t></w:r>"
    private fun run(text: String) = "<w:r><w:t>$text</w:t></w:r>"

    @Test fun raisedAndLoweredDigitsKeepTheirMeaning() {
        assertEquals(listOf("10⁸", "26TH", "H₂O"), texts("<w:p>${run("10")}${raised("8")}</w:p><w:p>${run("26")}${raised("TH")}</w:p>" +
            "<w:p>${run("H")}${raised("2", "subscript")}${run("O")}</w:p>"))
    }

    @Test fun notesAreKeptWithTheirMarks() {
        val notes = "word/footnotes.xml" to "<w:footnotes xmlns:w='word'><w:footnote w:type='separator' w:id='0'>${p("---")}</w:footnote>" +
            "<w:footnote w:id='1'>${p("First.")}</w:footnote><w:footnote w:id='2'><w:p><w:r><w:footnoteRef/></w:r><w:r><w:t> A source.</w:t></w:r></w:p></w:footnote></w:footnotes>"
        fun mark(id: Int) = "<w:r><w:footnoteReference w:id='$id'/></w:r>"
        val xml = "<w:document xmlns:w='word'><w:body><w:p>${run("Born in 1990")}${mark(1)}</w:p><w:p>${run("The word")}${mark(2)}${run(" ends.")}</w:p></w:body></w:document>"
        val page = DocxDocumentParser.parse(zipOf("word/document.xml" to xml, notes), "Doc").pages.single()
        assertEquals(listOf("Born in 1990", "The word² ends."), page.blocks.map { (it as DocxBlock.Paragraph).text })
        assertEquals(listOf("1" to "First.", "2" to "A source."), page.notes)
        assertTrue(DocumentExtractor.extractDocx(fileOf(zipOf("word/document.xml" to xml, notes))).text.endsWith("Notes:\n\n1. First.\n\n2. A source."))
    }

    @Test fun simpleEquationsAreWrittenOut() {
        fun r(text: String) = "<m:r><m:t>$text</m:t></m:r>"
        val fraction = "<m:f><m:num>${r("a")}</m:num><m:den>${r("b")}</m:den></m:f>"
        fun line(math: String) = "<w:p><m:oMath>$math</m:oMath></w:p>"
        assertEquals(listOf("(a)/(b)²", "x = √(y)", "E = (m + 1)c²", "[equation]", "[equation]"), texts(
            line("<m:sSup><m:e>$fraction</m:e><m:sup>${r("2")}</m:sup></m:sSup>") +
            line(r("x = ") + "<m:rad><m:radPr/><m:deg/><m:e>${r("y")}</m:e></m:rad>") +
            line(r("E = ") + "<m:d><m:e>${r("m + 1")}</m:e></m:d><m:sSup><m:e>${r("c")}</m:e><m:sup>${r("2")}</m:sup></m:sSup>") +
            line("<m:m><m:mr><m:e>${r("1")}</m:e></m:mr></m:m>") + line(r("x".repeat(81)))))
    }

    @Test fun pagesAreThoseWordCountedWhenItSaysSo() {
        val rendered = "<w:r><w:lastRenderedPageBreak/></w:r>"
        val body = p("One.") + "<w:p>$rendered${run("Two.")}</w:p>" + "<w:p>${run("Still two,")}$rendered${run(" then three.")}</w:p>" + p("Three.")
        fun pages(count: Int) = DocxDocumentParser.parse(zipOf("word/document.xml" to "<w:document xmlns:w='word'><w:body>$body</w:body></w:document>",
            "docProps/app.xml" to "<Properties><Pages>$count</Pages></Properties>"), "Doc").pages.map { it.blocks.size }
        assertEquals(listOf(1, 2, 1), pages(3))
        assertEquals(listOf(4), pages(9))
        val manual = "<w:r><w:br w:type='page'/></w:r>"
        val both = p("One.") + "<w:p>$manual</w:p><w:p>$rendered${run("Two.")}</w:p>"
        val doc = DocxDocumentParser.parse(zipOf("word/document.xml" to "<w:document xmlns:w='word'><w:body>$both</w:body></w:document>",
            "docProps/app.xml" to "<Properties><Pages>2</Pages></Properties>"), "Doc")
        assertEquals(listOf(1, 1), doc.pages.map { it.blocks.size })
    }
}
