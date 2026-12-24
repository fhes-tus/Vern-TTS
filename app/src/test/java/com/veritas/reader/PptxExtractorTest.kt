package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class PptxExtractorTest {

    private fun buildPptx(entries: Map<String, String>): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            (entries + ("ppt/presentation.xml" to "<p:presentation/>")).forEach { (name, content) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
        return output.toByteArray()
    }

    private fun slideXml(body: String): String =
        """<?xml version="1.0"?><p:sld xmlns:a="a" xmlns:p="p"><p:cSld><p:spTree>$body</p:spTree></p:cSld></p:sld>"""

    private fun titleShape(vararg lines: String): String =
        """<p:sp><p:nvSpPr><p:nvPr><p:ph type="title"/></p:nvPr></p:nvSpPr><p:txBody>""" +
            lines.joinToString("") { "<a:p><a:r><a:t>$it</a:t></a:r></a:p>" } +
            "</p:txBody></p:sp>"

    private fun bodyShape(vararg paragraphs: Pair<Int, String>): String =
        """<p:sp><p:nvSpPr><p:nvPr><p:ph type="body" idx="1"/></p:nvPr></p:nvSpPr><p:txBody>""" +
            paragraphs.joinToString("") { (level, text) ->
                """<a:p><a:pPr lvl="$level"/><a:r><a:t>$text</a:t></a:r></a:p>"""
            } +
            "</p:txBody></p:sp>"

    private fun plainTextBox(text: String): String =
        """<p:sp><p:nvSpPr><p:nvPr/></p:nvSpPr><p:txBody><a:p><a:r><a:t>$text</a:t></a:r></a:p></p:txBody></p:sp>"""

    // ── Structure ────────────────────────────────────────────────────────────

    @Test
    fun `title first then bullets with level prefixes`() {
        val bytes = buildPptx(
            mapOf(
                "ppt/slides/slide1.xml" to slideXml(
                    bodyShape(0 to "First point", 1 to "Sub point") + titleShape("Big Title")
                )
            )
        )
        val deck = PptxExtractor.parseDeck(bytes, includeSpeakerNotes = true)
        val text = PptxExtractor.renderDeckText(deck)

        val lines = text.lines()
        assertEquals(ReaderTextIndex.pageMarker(1), lines[0])
        assertEquals("Big Title", lines[1])
        assertEquals("", lines[2]) // blank line after title
        assertEquals("• First point", lines[3])
        assertEquals("  ◦ Sub point", lines[4])
    }

    @Test
    fun `each slide gets its own page marker and slide numbers survive empty slides`() {
        val bytes = buildPptx(
            mapOf(
                "ppt/slides/slide1.xml" to slideXml(titleShape("One")),
                "ppt/slides/slide2.xml" to slideXml(""), // image-only slide: no text
                "ppt/slides/slide3.xml" to slideXml(titleShape("Three"))
            )
        )
        val deck = PptxExtractor.parseDeck(bytes, includeSpeakerNotes = true)
        assertEquals(3, deck.slideCount)
        val text = PptxExtractor.renderDeckText(deck)
        assertTrue(text.contains(ReaderTextIndex.pageMarker(1)))
        assertFalse(text.contains(ReaderTextIndex.pageMarker(2))) // blank slide skipped
        assertTrue(text.contains(ReaderTextIndex.pageMarker(3))) // numbering stays true

        // The reader model maps sentences to their real slide numbers.
        val model = ReaderTextIndex.build(text, deck.slideCount)
        assertEquals(1, model.sentences.first { it.text == "One" }.pageNumber)
        assertEquals(3, model.sentences.first { it.text == "Three" }.pageNumber)
    }

    @Test
    fun `plain text boxes get no bullet prefix`() {
        val bytes = buildPptx(
            mapOf("ppt/slides/slide1.xml" to slideXml(plainTextBox("A caption line")))
        )
        val text = PptxExtractor.renderDeckText(PptxExtractor.parseDeck(bytes, true))
        assertTrue(text.contains("A caption line"))
        assertFalse(text.contains("• A caption line"))
    }

    @Test
    fun `tables read row by row with pipe-joined cells`() {
        val table = """<p:graphicFrame><a:tbl><a:tr>""" +
            """<a:tc><a:txBody><a:p><a:r><a:t>Region</a:t></a:r></a:p></a:txBody></a:tc>""" +
            """<a:tc><a:txBody><a:p><a:r><a:t>Growth</a:t></a:r></a:p></a:txBody></a:tc>""" +
            """</a:tr></a:tbl></p:graphicFrame>"""
        val bytes = buildPptx(mapOf("ppt/slides/slide1.xml" to slideXml(table)))
        val text = PptxExtractor.renderDeckText(PptxExtractor.parseDeck(bytes, true))
        assertTrue(text.contains("| Region | Growth |"))
    }

    @Test
    fun `xml entities are decoded`() {
        val bytes = buildPptx(
            mapOf("ppt/slides/slide1.xml" to slideXml(titleShape("Q&amp;A &lt;live&gt;")))
        )
        val text = PptxExtractor.renderDeckText(PptxExtractor.parseDeck(bytes, true))
        assertTrue(text.contains("Q&A <live>"))
    }

    // ── Speaker notes ────────────────────────────────────────────────────────

    @Test
    fun `speaker notes included with prefix and excluded when off`() {
        val entries = mapOf(
            "ppt/slides/slide1.xml" to slideXml(titleShape("Topic")),
            "ppt/notesSlides/notesSlide1.xml" to slideXml(
                bodyShape(0 to "Remember to mention the demo.")
            )
        )
        val withNotes = PptxExtractor.renderDeckText(
            PptxExtractor.parseDeck(buildPptx(entries), includeSpeakerNotes = true)
        )
        assertTrue(withNotes.contains("Notes: Remember to mention the demo."))

        val withoutNotes = PptxExtractor.renderDeckText(
            PptxExtractor.parseDeck(buildPptx(entries), includeSpeakerNotes = false)
        )
        assertFalse(withoutNotes.contains("Remember to mention"))
    }

    // ── Auto-punctuate ───────────────────────────────────────────────────────

    @Test
    fun `autoPunctuate appends periods only to unpunctuated lines`() {
        assertEquals("Faster onboarding.", PptxExtractor.autoPunctuateLine("Faster onboarding"))
        assertEquals("Really?", PptxExtractor.autoPunctuateLine("Really?"))
        assertEquals("We deliver:", PptxExtractor.autoPunctuateLine("We deliver:"))
        assertEquals("Up 12%.", PptxExtractor.autoPunctuateLine("Up 12%"))
        assertEquals("", PptxExtractor.autoPunctuateLine(""))
    }

    @Test
    fun `renderDeckText leaves text untouched when autoPunctuate off`() {
        val bytes = buildPptx(
            mapOf("ppt/slides/slide1.xml" to slideXml(bodyShape(0 to "no punctuation here")))
        )
        val deck = PptxExtractor.parseDeck(bytes, true)
        assertTrue(PptxExtractor.renderDeckText(deck, autoPunctuate = false).contains("no punctuation here\n").not() &&
            PptxExtractor.renderDeckText(deck, autoPunctuate = false).contains("• no punctuation here"))
        assertTrue(PptxExtractor.renderDeckText(deck, autoPunctuate = true).contains("• no punctuation here."))
    }

    // ── Media mapping ────────────────────────────────────────────────────────

    @Test
    fun `slide images resolve through rels to media paths`() {
        val bytes = buildPptx(
            mapOf(
                "ppt/slides/slide1.xml" to slideXml(
                    titleShape("Pics") + """<p:pic><a:blip r:embed="rId2"/></p:pic>"""
                ),
                "ppt/slides/_rels/slide1.xml.rels" to
                    """<Relationships><Relationship Id="rId2" Type="image" Target="../media/image7.png"/></Relationships>"""
            )
        )
        val deck = PptxExtractor.parseDeck(bytes, true)
        assertEquals(listOf("ppt/media/image7.png"), deck.slides.first().mediaPaths)
    }

    @Test
    fun `only a slide that is a picture takes its text from the picture`() {
        val picture = """<p:pic><a:blip r:embed="rId2"/></p:pic>"""
        val rels = """<Relationships><Relationship Id="rId2" Target="../media/image7.png"/></Relationships>"""
        val deck = PptxExtractor.parseDeck(buildPptx(mapOf("ppt/slides/slide1.xml" to slideXml(picture), "ppt/slides/_rels/slide1.xml.rels" to rels,
            "ppt/slides/slide2.xml" to slideXml(titleShape("Typed") + picture), "ppt/slides/_rels/slide2.xml.rels" to rels.replace("image7", "image8"))), true)
        assertEquals(listOf(1), PptxExtractor.pictureSlides(deck).map { it.number })
        val seen = listOf(SeenLine("Heat Pumps", SlideBox(.1f, .1f, .6f, .2f), .9f), SeenLine("Moves heat", SlideBox(.1f, .5f, .4f, .55f), .9f))
        assertEquals("[[VERITAS_PAGE:1]]\nHeat Pumps\n\n[[VERITAS_IMAGE:0]]\n\nMoves heat\n\n[[VERITAS_PAGE:2]]\nTyped\n\n[[VERITAS_IMAGE:0]]",
            PptxExtractor.renderDeckText(PptxExtractor.withPictureText(deck, mapOf(1 to seen))))
    }

    // ── What a slide holds ───────────────────────────────────────────────────

    private fun textOf(vararg entries: Pair<String, String>): String =
        PptxExtractor.renderDeckText(PptxExtractor.parseDeck(buildPptx(mapOf(*entries)), true))
    private fun shape(paragraphs: String, ph: String = "") =
        """<p:sp><p:nvSpPr><p:nvPr>$ph</p:nvPr></p:nvSpPr><p:txBody>$paragraphs</p:txBody></p:sp>"""
    private fun run(text: String, properties: String = "") = "<a:r>$properties<a:t>$text</a:t></a:r>"

    @Test
    fun `slide numbers dates and footers are left out`() {
        val furniture = listOf("sldNum" to "4", "dt" to "12 May", "ftr" to "Unit 3").joinToString("") { (type, text) ->
            shape("<a:p>${run(text)}</a:p>", """<p:ph type="$type"/>""") }
        assertEquals("[[VERITAS_PAGE:1]]\nHeat", textOf("ppt/slides/slide1.xml" to slideXml(titleShape("Heat") + furniture)))
    }

    @Test
    fun `a hidden slide is not read and the others keep their numbers`() {
        val deck = PptxExtractor.parseDeck(buildPptx(mapOf("ppt/slides/slide1.xml" to slideXml(titleShape("One")),
            "ppt/slides/slide2.xml" to slideXml(titleShape("Two")).replace("<p:sld ", """<p:sld show="0" """),
            "ppt/slides/slide3.xml" to slideXml(titleShape("Three")))), true)
        assertEquals("[[VERITAS_PAGE:1]]\nOne\n\n[[VERITAS_PAGE:3]]\nThree", PptxExtractor.renderDeckText(deck))
        assertEquals(3, deck.slideCount)
    }

    @Test
    fun `a slide that builds up is read once with all its notes`() {
        val entries = (1..3).associate { n -> "ppt/slides/slide$n.xml" to slideXml(titleShape("Pump") + (1..n).joinToString("") { plainTextBox("Step $it") }) } +
            mapOf("ppt/notesSlides/notesSlide1.xml" to slideXml(bodyShape(0 to "Say this.")), "ppt/notesSlides/notesSlide3.xml" to slideXml(bodyShape(0 to "Then that.")))
        val deck = PptxExtractor.parseDeck(buildPptx(entries), true)
        assertEquals("[[VERITAS_PAGE:3]]\nPump\n\nStep 1\nStep 2\nStep 3\n\nNotes: Say this.\nThen that.", PptxExtractor.renderDeckText(deck))
        assertEquals(3, deck.slideCount)
    }

    @Test
    fun `cells powers and automatic numbers keep their meaning`() {
        val table = "<p:graphicFrame><a:tbl><a:tr><a:tc><a:txBody><a:p>${run("2026")}</a:p><a:p>${run("DATE")}</a:p></a:txBody></a:tc></a:tr></a:tbl></p:graphicFrame>"
        val power = shape("<a:p>${run("10")}${run("8", """<a:rPr baseline="30000"/>""")}</a:p>")
        val numbered = shape(listOf("Weigh", "Heat").joinToString("") { """<a:p><a:pPr><a:buAutoNum type="arabicPeriod"/></a:pPr>${run(it)}</a:p>""" })
        val text = textOf("ppt/slides/slide1.xml" to slideXml(table + power + numbered))
        assertTrue(text, text.contains("| 2026; DATE |") && text.contains("10⁸") && text.contains("1. Weigh\n2. Heat"))
    }

    @Test
    fun `the words of SmartArt are read as a list`() {
        val data = """<dgm:dataModel xmlns:dgm="d" xmlns:a="a"><dgm:ptLst><dgm:pt modelId="0" type="doc"/>
            <dgm:pt modelId="1"><dgm:t><a:p>${run("Plan")}</a:p></dgm:t></dgm:pt><dgm:pt modelId="2"><dgm:t><a:p>${run("Build")}</a:p></dgm:t></dgm:pt>
            <dgm:pt modelId="9" type="sibTrans"><dgm:t><a:p>${run("arrow")}</a:p></dgm:t></dgm:pt></dgm:ptLst>
            <dgm:cxnLst><dgm:cxn srcId="0" destId="2" srcOrd="1"/><dgm:cxn srcId="0" destId="1" srcOrd="0"/></dgm:cxnLst></dgm:dataModel>"""
        val text = textOf("ppt/slides/slide1.xml" to slideXml("""<p:graphicFrame><a:graphic><dgm:relIds r:dm="rId3"/></a:graphic></p:graphicFrame>""")
            .replace("xmlns:p", "xmlns:dgm=\"d\" xmlns:r=\"r\" xmlns:p"),
            "ppt/slides/_rels/slide1.xml.rels" to """<Relationships><Relationship Id="rId3" Target="../diagrams/data1.xml"/></Relationships>""",
            "ppt/diagrams/data1.xml" to data)
        assertEquals("[[VERITAS_PAGE:1]]\n• Plan\n• Build", text)
    }

    @Test
    fun `a chart is read as its title and its values`() {
        fun points(tag: String, vararg values: String) = "<c:$tag><c:strRef><c:strCache>" + values.mapIndexed { i, v -> """<c:pt idx="$i"><c:v>$v</c:v></c:pt>""" }.joinToString("") + "</c:strCache></c:strRef></c:$tag>"
        fun title(text: String) = "<c:title><c:tx><c:rich><a:p>${run(text)}</a:p></c:rich></c:tx></c:title>"
        val chart = """<c:chartSpace xmlns:c="c" xmlns:a="a"><c:chart>${title("Yield")}<c:plotArea><c:barChart><c:ser>${points("tx", "2025")}${points("cat", "May", "June")}${points("val", "3.5", "0.30000000000000004")}</c:ser></c:barChart>
            <c:catAx>${title("Month")}</c:catAx></c:plotArea></c:chart></c:chartSpace>"""
        val text = textOf("ppt/slides/slide1.xml" to slideXml("""<p:graphicFrame><a:graphic><c:chart r:id="rId3"/></a:graphic></p:graphicFrame>""").replace("xmlns:p", "xmlns:c=\"c\" xmlns:p"),
            "ppt/slides/_rels/slide1.xml.rels" to """<Relationships><Relationship Id="rId3" Target="../charts/chart1.xml"/></Relationships>""",
            "ppt/charts/chart1.xml" to chart)
        assertEquals("[[VERITAS_PAGE:1]]\nYield\n\n| Month | 2025 |\n| --- | --- |\n| May | 3.5 |\n| June | 0.3 |", text)
    }
}
