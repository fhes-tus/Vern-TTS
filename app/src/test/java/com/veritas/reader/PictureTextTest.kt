package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PictureTextTest {
    private fun line(text: String, left: Float, top: Float, width: Float = .4f, height: Float = .04f, sure: Float = .9f) =
        SeenLine(text, SlideBox(left, top, left + width, top + height), sure)
    private fun picture(left: Float, top: Float, width: Float, height: Float) = PlacedPicture("a", SlideBox(left, top, left + width, top + height))
    private fun merged(vararg seen: SeenLine, typed: List<PlacedText> = emptyList()) = PictureText.merge(typed, seen.toList())

    @Test fun aSlideInStripsIsWorthScanningAndALogoIsNot() {
        assertTrue(PictureText.worthScanning((0 until 12).map { picture(0f, it * .06f, 1f, .06f) }))
        assertFalse(PictureText.worthScanning(listOf(picture(.9f, .9f, .03f, .03f))))
    }

    @Test fun columnsAreReadOneAfterTheOther() {
        val left = listOf("Left one is here", "Left two is here", "Left three is here").mapIndexed { i, t -> line(t, .05f, .4f + i * .15f) }
        val right = listOf("Right one is here", "Right two is here", "Right three is here").mapIndexed { i, t -> line(t, .55f, .4f + i * .15f) }
        assertEquals((left + right).map { DocBlock.Paragraph(it.text) }, merged(*(left.zip(right).flatMap { (l, r) -> listOf(r, l) }).toTypedArray()))
    }

    @Test fun theLargestLineNearTheTopIsTheTitle() {
        val lines = arrayOf(line("Body text of the slide", .1f, .4f), line("Heat Pumps", .1f, .08f, height = .1f), line("and more of it", .1f, .7f))
        assertEquals(DocBlock.Title("Heat Pumps"), merged(*lines).first())
        val typed = listOf(PlacedText("title", SlideBox(0f, 0f, 1f, .1f), listOf(DocBlock.Title("Typed")), 0))
        assertEquals("a typed title stays the only one", listOf(DocBlock.Title("Typed")), merged(*lines, typed = typed).filterIsInstance<DocBlock.Title>())
    }

    @Test fun bulletsAndNumbersBecomeAList() = assertEquals(listOf(DocBlock.ListItem(0, "•", "Heat"), DocBlock.ListItem(0, "2.", "Pump")),
        merged(line("• Heat", .1f, .4f), line("2. Pump", .1f, .6f)))

    @Test fun aSentenceOverTwoLinesIsJoined() = assertEquals(listOf(DocBlock.Paragraph("The heat moves from the cold side to the warm side."), DocBlock.Paragraph("Next one")),
        merged(line("The heat moves from the cold", .1f, .40f, .8f), line("side to the warm side.", .1f, .45f, .5f), line("Next one", .1f, .50f, .2f)))

    @Test fun repeatedTypedTextIsDropped() {
        val typed = listOf(PlacedText("text", SlideBox(.1f, .1f, .5f, .2f), listOf(DocBlock.Paragraph("Heat  Pumps")), 0))
        assertEquals(listOf(DocBlock.Paragraph("Heat  Pumps"), DocBlock.Paragraph("New words here")),
            merged(line("HEAT PUMPS", .1f, .1f), line("New words here", .1f, .6f), typed = typed))
    }

    @Test fun aLogoOnMostSlidesIsReadOnce() {
        val slides = (1..5).map { n -> listOfNotNull(line("University of Ghana", .6f, .02f).takeIf { n != 4 }, line("Slide $n", .1f, .5f)) }
        assertEquals(listOf(2, 1, 1, 1, 1), PictureText.withoutRepeats(slides).map { it.size })
        assertEquals("three slides are too few to tell", slides.take(3), PictureText.withoutRepeats(slides.take(3)))
    }

    @Test fun anUnsureWordIsDropped() = assertEquals(listOf(DocBlock.Paragraph("A clear paragraph of text")),
        merged(line("SAMSNG", .8f, .8f, .1f, sure = .3f), line("A clear paragraph of text", .1f, .4f)))

    @Test fun whatWasSeenIsKeptForAStoppedImport() {
        val lines = listOf(line("Heat\tpumps", .1f, .2f), line("Cold", .3f, .4f, sure = .5f))
        assertEquals(listOf("Heat pumps", "Cold"), PictureText.read(PictureText.write(lines)).map { it.text })
        assertEquals(lines[1], PictureText.read(PictureText.write(lines))[1])
        assertEquals(emptyList<SeenLine>(), PictureText.read("not\tours"))
    }
}
