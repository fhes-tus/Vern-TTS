package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentBlocksTest {
    @Test fun writesTheStoredFormat() {
        val text = DocumentTextWriter.write(listOf(DocumentPage(1, listOf(DocBlock.Heading(1, "Methods"), DocBlock.Paragraph("We tested it."),
            DocBlock.ListItem(0, "1.", "Weigh"), DocBlock.Table(listOf(listOf("A", "B|C"), listOf("1\n2")))))))
        assertEquals("[[VERITAS_PAGE:1]]\n# Methods\n\nWe tested it.\n\n1. Weigh\n\n| A | B/C |\n| --- | --- |\n| 1; 2 |  |", text)
    }

    @Test fun notesComeAtTheEndOfTheirPage() {
        val text = DocumentTextWriter.write(listOf(DocumentPage(2, listOf(DocBlock.Paragraph("One."), DocBlock.Note("1", "A source."), DocBlock.Paragraph("Two.")))))
        assertEquals("[[VERITAS_PAGE:2]]\nOne.\n\nTwo.\n\nNotes:\n\n1. A source.", text)
    }

    @Test fun symbolBulletsBecomeOneBullet() {
        for (marker in listOf("\uF0B7", "\uF0A7", "➤", "§", "o")) assertEquals("•", ListMarkers.clean(marker))
        assertEquals("a)", ListMarkers.clean("a)"))
        assertEquals("12.", ListMarkers.clean("12."))
    }

    @Test fun aPageWithoutTextIsLeftOut() {
        assertEquals("", DocumentTextWriter.write(listOf(DocumentPage(1, emptyList()))))
    }

    @Test fun picturesKeepTheirPlaceAndStartAgainOnEachPage() {
        val text = DocumentTextWriter.write(listOf(DocumentPage(1, listOf(DocBlock.Paragraph("One."), DocBlock.Image("a.png"), DocBlock.Image("b.emf"))),
            DocumentPage(2, listOf(DocBlock.Image("c.png")))))
        assertEquals("[[VERITAS_PAGE:1]]\nOne.\n\n[[VERITAS_IMAGE:0]]\n\n[[VERITAS_IMAGE:1]]\n\n[[VERITAS_PAGE:2]]\n[[VERITAS_IMAGE:0]]", text)
        assertFalse(ReaderTextIndex.hasText("[[VERITAS_PAGE:2]]\n[[VERITAS_IMAGE:0]]"))
        assertTrue(ReaderTextIndex.hasText(text))
    }

    @Test fun sentencesInACellAreNotJoinedWithASemicolon() = assertEquals("[[VERITAS_PAGE:1]]\n| Hold it. Then go; again |\n| --- |",
        DocumentTextWriter.write(listOf(DocumentPage(1, listOf(DocBlock.Table(listOf(listOf("Hold it.\nThen go\nagain"))))))))

    @Test fun codeLinesAreMarked() = assertEquals("[[VERITAS_PAGE:1]]\n`a = 1`\n`  b = 2`",
        DocumentTextWriter.write(listOf(DocumentPage(1, listOf(DocBlock.Code("a = 1\n  b = 2"))))))

    @Test fun slideLinesStandOneUnderTheOther() {
        val slide = DocumentPage(3, listOf(DocBlock.Title("Heat"), DocBlock.ListItem(0, "•", "Pump"), DocBlock.ListItem(1, "◦", "Fan"),
            DocBlock.Paragraph("Cold air.")), tight = true)
        assertEquals("[[VERITAS_PAGE:3]]\nHeat\n\n• Pump\n  ◦ Fan\nCold air.", DocumentTextWriter.write(listOf(slide)))
    }
}
