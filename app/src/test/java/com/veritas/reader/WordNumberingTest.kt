package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Test

class WordNumberingTest {
    private fun level(number: Int, format: String, text: String, extra: String = "") =
        "<w:lvl w:ilvl='$number'>$extra<w:start w:val='1'/><w:numFmt w:val='$format'/><w:lvlText w:val='$text'/></w:lvl>"
    private val numberingXml = """<w:numbering xmlns:w='w'>
        <w:abstractNum w:abstractNumId='0'>${level(0, "decimal", "%1.")}${level(1, "lowerLetter", "%2)")}${level(2, "bullet", "\uF0A7")}</w:abstractNum>
        <w:abstractNum w:abstractNumId='1'>${level(0, "decimal", "%1.")}${level(1, "decimal", "%1.%2", "<w:pStyle w:val='Heading2'/>")}</w:abstractNum>
        <w:abstractNum w:abstractNumId='2'>${level(0, "upperRoman", "(%1)")}${level(1, "none", "")}</w:abstractNum>
        <w:num w:numId='1'><w:abstractNumId w:val='0'/></w:num>
        <w:num w:numId='2'><w:abstractNumId w:val='0'/><w:lvlOverride w:ilvl='0'><w:startOverride w:val='1'/></w:lvlOverride></w:num>
        <w:num w:numId='3'><w:abstractNumId w:val='1'/></w:num>
        <w:num w:numId='4'><w:abstractNumId w:val='2'/></w:num>
        </w:numbering>"""

    @Test fun numbersFollowTheRulesOfTheFile() {
        val list = WordNumbering(numberingXml)
        assertEquals(listOf("1.", "a)", "b)", "2.", "a)"), listOf(0, 1, 1, 0, 1).map { list.next("1", it) })
        assertEquals("1.", list.next("2", 0))
        assertEquals("3.", list.next("1", 0))
        assertEquals("•", list.next("missing", 0))
        assertEquals("•", list.next("1", 2))
    }

    @Test fun deeperNumbersShowTheLevelsAboveThem() {
        val list = WordNumbering(numberingXml)
        assertEquals(listOf("1.", "1.1", "1.2", "2.", "2.1"), listOf(0, 1, 1, 0, 1).map { list.next("3", it) })
        assertEquals(1, list.levelOf("3", "Heading2"))
        assertEquals(listOf("(I)", "(II)", "(III)", "(IV)", "•"), listOf(0, 0, 0, 0, 1).map { list.next("4", it) })
        assertEquals("1.1", WordNumbering(numberingXml).next("3", 1))
    }
}
