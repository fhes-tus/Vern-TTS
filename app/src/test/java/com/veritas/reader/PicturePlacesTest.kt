package com.veritas.reader

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PicturePlacesTest {
    private val marker = Regex("""\[\[VERITAS_IMAGE:(\d+)]]""")
    private fun bytes(name: String) = name.toByteArray()

    // ── Word ─────────────────────────────────────────────────────────────────

    private fun paragraph(inner: String) = "<w:p>$inner</w:p>"
    private fun words(text: String) = "<w:r><w:t>$text</w:t></w:r>"
    private fun drawing(id: String) = """<w:r><w:drawing><wp:inline><wp:docPr id="1" descr="About $id"/><a:blip r:embed="$id"/></wp:inline></w:drawing></w:r>"""
    private fun word(body: String): java.io.File = fileOf(zipOfBytes(
        "word/document.xml" to """<w:document xmlns:w="w" xmlns:a="a" xmlns:r="r" xmlns:wp="wp" xmlns:v="v"><w:body>$body</w:body></w:document>""".toByteArray(),
        // Word writes the parts of a relationship in any order.
        "word/_rels/document.xml.rels" to """<Relationships><Relationship Target="media/1.png" Id="r1"/><Relationship Id="r2" Type="t" Target="media/2.emf"/>
            <Relationship Target="/word/media/3.png" Type="t" Id="r3"/></Relationships>""".toByteArray(),
        "word/media/1.png" to bytes("one"), "word/media/2.emf" to bytes("two"), "word/media/3.png" to bytes("three")))
    private fun textOf(file: java.io.File) = DocumentExtractor.extractDocx(file).text.substringAfter('\n')

    @Test fun aWordPictureStaysBetweenItsParagraphs() {
        assertEquals("Before\n\n[[VERITAS_IMAGE:0]]\n\nAfter", textOf(word(paragraph(words("Before")) + paragraph(drawing("r1")) + paragraph(words("After")))))
    }

    @Test fun aPictureInsideAParagraphACellOrABoxFollowsIt() {
        val text = textOf(word(paragraph(words("Text ") + drawing("r1") + words("goes on")) +
            "<w:tbl><w:tr><w:tc>${paragraph(words("Cell") + drawing("r2"))}</w:tc><w:tc>${paragraph(words("B"))}</w:tc></w:tr></w:tbl>"))
        assertEquals("Text goes on\n\n[[VERITAS_IMAGE:0]]\n\n| Cell | B |\n| --- | --- |\n\n[[VERITAS_IMAGE:1]]", text)
        val box = textOf(word(paragraph("<w:r><w:pict><v:shape><v:textbox><w:txbxContent>${paragraph(words("In a box"))}${paragraph(drawing("r3"))}</w:txbxContent></v:textbox></v:shape></w:pict></w:r>") + paragraph(words("End"))))
        assertEquals("In a box\n\n[[VERITAS_IMAGE:0]]\n\nEnd", box)
    }

    @Test fun everyWordPictureKeepsItsNumber() {
        val file = word(listOf("r1", "r2", "r3").joinToString("") { paragraph(drawing(it)) })
        assertEquals(3, marker.findAll(textOf(file)).count())
        val sources = pageSources(DocxDocumentParser.parse(file, ""), 1)
        assertEquals(listOf("word/media/1.png", "word/media/2.emf", "word/media/3.png"), sources.map { it.path })
        assertEquals("About r2", sources[1].description)
        assertArrayEquals(bytes("three"), sources[2].load())
    }

    // ── Slides ───────────────────────────────────────────────────────────────

    private fun xfrm(x: Int, y: Int, w: Int, h: Int) = """<a:xfrm><a:off x="$x" y="$y"/><a:ext cx="$w" cy="$h"/></a:xfrm>"""
    private fun box(text: String, x: Int, y: Int) = """<p:sp><p:spPr>${xfrm(x, y, 800, 100)}</p:spPr><p:txBody><a:p><a:r><a:t>$text</a:t></a:r></a:p></p:txBody></p:sp>"""
    private fun picture(id: String, x: Int, y: Int, w: Int = 300, h: Int = 300) = """<p:pic><p:blipFill><a:blip r:embed="$id"/></p:blipFill><p:spPr>${xfrm(x, y, w, h)}</p:spPr></p:pic>"""
    private fun slide(body: String, attributes: String = "", background: String = "") =
        """<p:sld xmlns:p="p" xmlns:a="a" xmlns:r="r" $attributes><p:cSld>$background<p:spTree>$body</p:spTree></p:cSld></p:sld>"""
    private fun deck(vararg slides: String): PptxDeck {
        val rels = "<Relationships>" + "abcdef".map { """<Relationship Id="$it" Target="../media/$it.png"/>""" }.joinToString("") + "</Relationships>"
        val parts = slides.flatMapIndexed { index, xml -> listOf("ppt/slides/slide${index + 1}.xml" to xml.toByteArray(), "ppt/slides/_rels/slide${index + 1}.xml.rels" to rels.toByteArray()) }
        return PptxExtractor.parseDeck(zipOfBytes("ppt/presentation.xml" to """<p:presentation><p:sldSz cx="1000" cy="1000"/></p:presentation>""".toByteArray(),
            *parts.toTypedArray(), *"abcdef".map { "ppt/media/$it.png" to bytes("$it") }.toTypedArray()), true)
    }
    private fun names(deck: PptxDeck, page: Int) = pageSources(deck, page).map { it.path.substringAfterLast('/').substringBefore('.') }

    @Test fun aSlidePictureStandsBetweenTheTextsAroundIt() {
        val deck = deck(slide(box("Below", 100, 800) + picture("a", 100, 300) + box("Above", 100, 100)))
        assertEquals("[[VERITAS_PAGE:1]]\nAbove\n\n[[VERITAS_IMAGE:0]]\n\nBelow", PptxExtractor.renderDeckText(deck))
        assertEquals("the simple Original View draws its own pictures", listOf("Above", "Below"), deck.slides[0].contentLines.filter { it.isNotEmpty() })
        assertArrayEquals(bytes("a"), pageSources(deck, 1).single().load())
    }

    @Test fun picturesAreNumberedFromLeftToRight() = assertEquals(listOf("b", "a"), names(deck(slide(picture("a", 600, 300) + picture("b", 100, 300))), 1))

    @Test fun aHiddenSlideDoesNotShiftThePictures() {
        val deck = deck(slide(picture("a", 0, 0)), slide(picture("b", 0, 0), """show="0""""), slide(picture("c", 0, 0)), slide(picture("d", 0, 0)))
        assertEquals(listOf("d"), names(deck, 4))
    }

    @Test fun decorationGetsNoMarker() {
        val small = picture("b", 900, 900, 140, 140)
        val slides = (1..5).map { slide(box("Slide $it says something of its own", 100, 100) + picture("f", 900, 0, 200, 200).takeIf { _ -> it != 3 }.orEmpty() + small,
            background = """<p:bg><p:bgPr><a:blipFill><a:blip r:embed="e"/></a:blipFill></p:bgPr></p:bg>""") }
        val deck = deck(*slides.toTypedArray())
        assertEquals(emptyList<String>(), (1..5).flatMap { names(deck, it) })
        assertTrue(!PptxExtractor.renderDeckText(deck).contains("VERITAS_IMAGE"))
    }

    @Test fun aPictureOfOneSlideThatBuildsUpIsNotDecoration() {
        val steps = (1..4).map { n -> slide(picture("a", 0, 0) + (1..n).joinToString("") { box("Step $it", 100, 300 + it * 120) }) }
        assertEquals(listOf("a"), names(deck(*steps.toTypedArray(), slide(box("Other", 0, 0))), 4))
    }

    @Test fun everyPageHasAsManyPicturesAsMarkers() {
        val deck = deck(slide(picture("a", 0, 0) + picture("b", 500, 0)), slide(box("None", 0, 0)), slide(picture("c", 0, 0) + picture("c", 500, 500)))
        val pages = PptxExtractor.renderDeckText(deck).split("[[VERITAS_PAGE:").drop(1).associate { it.substringBefore(']').toInt() to marker.findAll(it).count() }
        assertEquals(mapOf(1 to 2, 2 to 0, 3 to 2), pages)
        pages.forEach { (page, count) -> assertEquals(count, pageSources(deck, page).size) }
        val epub = EpubDocumentParser.parse(fileOf(zipOfBytes("a.xhtml" to """<p>One</p><img src="1.png"/><p>Two</p><img src="2.png"/>""".toByteArray(), "1.png" to bytes("1"), "2.png" to bytes("2"))), "")
        assertEquals(2, marker.findAll(epub.chapters[0].paragraphs.joinToString()).count())
        assertArrayEquals(bytes("2"), pageSources(epub, 1)[1].load())
    }
}
