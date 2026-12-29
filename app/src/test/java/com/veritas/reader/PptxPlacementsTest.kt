package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PptxPlacementsTest {
    private val presentation = """<p:presentation><p:sldSz cx="1000" cy="1000"/></p:presentation>"""
    private fun slide(body: String, attributes: String = "", background: String = "") =
        """<p:sld xmlns:p="p" xmlns:a="a" xmlns:r="r" $attributes><p:cSld>$background<p:spTree>$body</p:spTree></p:cSld></p:sld>"""
    private fun rels(vararg pairs: Pair<String, String>) = "<Relationships>" + pairs.joinToString("") { (id, target) -> """<Relationship Id="$id" Target="$target"/>""" } + "</Relationships>"
    private fun xfrm(x: Int, y: Int, w: Int, h: Int) = """<a:xfrm><a:off x="$x" y="$y"/><a:ext cx="$w" cy="$h"/></a:xfrm>"""
    private fun box(text: String, x: Int, y: Int, w: Int = 200, h: Int = 100, ph: String = "") =
        """<p:sp><p:nvSpPr><p:nvPr>$ph</p:nvPr></p:nvSpPr><p:spPr>${if (w == 0) "" else xfrm(x, y, w, h)}</p:spPr><p:txBody><a:p><a:r><a:t>$text</a:t></a:r></a:p></p:txBody></p:sp>"""
    private fun picture(id: String, x: Int, y: Int, w: Int, h: Int, crop: String = "") =
        """<p:pic><p:blipFill><a:blip r:embed="$id"/>$crop</p:blipFill><p:spPr>${xfrm(x, y, w, h)}</p:spPr></p:pic>"""
    private fun group(x: Int, y: Int, w: Int, h: Int, inner: Pair<Int, Int>, body: String) =
        """<p:grpSp><p:grpSpPr><a:xfrm><a:off x="$x" y="$y"/><a:ext cx="$w" cy="$h"/><a:chOff x="0" y="0"/><a:chExt cx="${inner.first}" cy="${inner.second}"/></a:xfrm></p:grpSpPr>$body</p:grpSp>"""
    private fun read(slide: String, rels: String = "", layout: String = "", layoutRels: String = "", master: String = "") =
        PptxPlacements.read(slide, rels, layout, layoutRels, master, "", presentation)!!
    private fun order(slide: String, layout: String = "", master: String = "") =
        PptxPlacements.inReadingOrder(read(slide, layout = layout, master = master).texts).flatMap { it.blocks }.map { when (it) {
            is DocBlock.Paragraph -> it.text; is DocBlock.Title -> it.text; is DocBlock.ListItem -> it.text; else -> "" } }
    private fun assertBox(expected: SlideBox, actual: SlideBox) {
        for ((e, a) in listOf(expected.left to actual.left, expected.top to actual.top, expected.right to actual.right, expected.bottom to actual.bottom)) assertEquals(e, a, .001f)
    }

    @Test fun picturesInAScaledGroupStandWhereTheyAreSeen() {
        val placed = read(slide(group(100, 100, 400, 400, 800 to 800, picture("p", 200, 400, 400, 200, """<a:srcRect l="25000"/>"""))), rels("p" to "../media/a.png")).pictures.single()
        assertEquals("ppt/media/a.png", placed.path)
        assertBox(SlideBox(.2f, .3f, .4f, .4f), placed.box)
        assertBox(SlideBox(.25f, 0f, 1f, 1f), placed.crop)
    }

    @Test fun placeholdersTakeThePlaceTheirLayoutOrMasterGives() {
        val ph = """<p:ph type="body" idx="7"/>"""
        val own = slide(box("Body", 0, 0, 0, ph = ph))
        val layout = slide(box("", 300, 400, 100, 100, ph = ph))
        val master = slide(box("", 500, 600, 100, 100, ph = """<p:ph type="body"/>"""))
        assertBox(SlideBox(.3f, .4f, .4f, .5f), read(own, layout = layout, master = master).texts.single().box!!)
        assertBox(SlideBox(.5f, .6f, .6f, .7f), read(own, layout = slide(box("", 0, 0, 0, ph = ph)), master = master).texts.single().box!!)
    }

    @Test fun aBackgroundPictureOfTheLayoutComesFirst() {
        val layout = slide("", background = """<p:bg><p:bgPr><a:blipFill><a:blip r:embed="bg"/></a:blipFill></p:bgPr></p:bg>""")
        val pictures = read(slide(picture("p", 0, 0, 10, 10)), rels("p" to "../media/a.png"), layout, rels("bg" to "../media/back.png")).pictures
        assertEquals(listOf("ppt/media/back.png", "ppt/media/a.png"), pictures.map { it.path })
        assertTrue(pictures[0].inherited)
        assertBox(SlideBox.WHOLE, pictures[0].box)
    }

    @Test fun textsAreReadTheWayTheyStand() {
        assertEquals(listOf("Left", "Right"), order(slide(box("Right", 600, 110) + box("Left", 100, 100))))
        assertEquals(listOf("Upper", "Lower"), order(slide(box("Lower", 100, 700) + box("Upper", 500, 100))))
        assertEquals("a tall text beside two short ones", listOf("Tall", "One", "Two"),
            order(slide(box("Two", 610, 500) + box("One", 600, 150) + box("Tall", 100, 100, 300, 700))))
        assertEquals(listOf("Title", "Above"), order(slide(box("Above", 0, 0) + box("Title", 0, 300, ph = """<p:ph type="title"/>"""))))
        assertEquals("no position: the order of the file, at the end", listOf("Placed", "First", "Second"),
            order(slide(box("First", 0, 0, 0) + box("Second", 0, 0, 0) + box("Placed", 0, 900))))
    }

    @Test fun aGroupedCaptionStaysWithItsGroup() {
        val left = group(100, 100, 300, 600, 300 to 600, box("Caption A", 0, 500) + box("Picture A", 0, 0))
        val right = group(600, 100, 300, 600, 300 to 600, box("Picture B", 0, 0) + box("Caption B", 0, 500))
        assertEquals(listOf("Picture A", "Caption A", "Picture B", "Caption B"), order(slide(right + left)))
    }

    @Test fun aHiddenSlideSaysSo() {
        assertTrue(read(slide("", """show="0"""")).hidden)
        assertTrue(!read(slide("")).hidden)
    }
}
