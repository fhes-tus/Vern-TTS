package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Test

class PdfLineStylesTest {
    private fun raised(text: String, small: Int, up: Float = 4f) = raisedDigits(text,
        FloatArray(text.length) { if (it >= text.length - small) 6f else 10f }, FloatArray(text.length) { if (it >= text.length - small) up else 0f })

    @Test fun smallDigitsAboveTheLineAreRaised() {
        assertEquals("10⁸", raised("108", 1))
        assertEquals("word¹", raised("word1", 1))
        assertEquals("word¹²", raised("word12", 2))
        assertEquals("letters stay", "19th", raised("19th", 2))
        assertEquals("H2 stands below the line", "H2", raised("H2", 1, up = -2f))
        assertEquals("108", raisedDigits("108", floatArrayOf(10f, 10f, 10f), FloatArray(3)))
        assertEquals("a year in small figures", "2003.", raisedDigits("2003.", FloatArray(5) { if (it < 4) 6f else 10f }, FloatArray(5) { if (it < 4) 4f else 0f }))
        assertEquals("a mark before a word", "¹Department", raisedDigits("1Department", FloatArray(11) { if (it == 0) 6f else 10f }, FloatArray(11) { if (it == 0) 4f else 0f }))
    }

    @Test fun linesAreMeasuredWithinTheirColumn() {
        fun line(text: String, left: Float, y: Float, right: Float = left + 200f, size: Float = 10f) = PdfStyledLine(text, size, false, left, right, y)
        val styles = PdfLineStyles.of(listOf(line("a", 50f, 100f), line("b", 300f, 100f), line("c", 50f, 112f), line("d", 315f, 124f, 400f), line("e", 300f, 136f)))
        assertEquals(listOf(0f, 0f, 1.2f, 2.4f, 1.2f), styles.map { it.gapBefore })
        assertEquals(listOf(0f, 0f, 0f, 1.5f, 0f), styles.map { it.indent })
        assertEquals(.5f, styles[3].fill, .01f)
    }

    @Test fun theBodySizeIsThatOfMostLetters() {
        fun style(text: String, size: Float) = PdfLineStyle(text, size, false, 1.2f, 0f)
        assertEquals(10f, PdfLineStyles.bodySize(listOf(listOf(style("A title", 18f), style("A long line of the body text", 10f)), listOf(style("Another", 18f), style("More of the body", 10f)))), 0f)
    }

    @Test fun aLineIsFoundWithoutItsMarkup() {
        val style = PdfLineStyle("Rain fall 2", 10f, false, 1f, 0f)
        assertEquals(listOf(style, null), PdfLineStyles.match(listOf("## <u>Rainfall²</u>", "| a | b |"), listOf(style)))
    }
}
