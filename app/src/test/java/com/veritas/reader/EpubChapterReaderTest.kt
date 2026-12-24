package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Test

class EpubChapterReaderTest {
    private fun blocks(html: String) = EpubChapterReader.read(html, "OEBPS/text/ch1.xhtml")
    private fun text(html: String) = DocumentTextWriter.write(listOf(DocumentPage(1, blocks(html)))).substringAfter('\n', "")
    private fun check(expected: String, html: String) {
        assertEquals("as HTML", expected, text(html))
        assertEquals("as XHTML", expected, text("""<?xml version="1.0"?><html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="e"><body>$html</body></html>"""))
    }

    @Test fun tagsInsideAWordDoNotSplitIt() {
        check("just now", "<p><i>j</i><i>u</i><i>s</i><i>t</i> now</p>")
        check("Once upon a time", "<p><span>O</span>nce upon\n   a time</p>")
    }

    @Test fun signsAreDecodedOnce() = check("it’s — &lt; é", "<p>it&#8217;s &mdash; &amp;lt; &eacute;</p>")

    @Test fun onlyTheHeadingOfThePageIsWritten() = assertEquals("## One\n\nText", text("<html><head><title>Ch 1</title><style>p{}</style></head><body><h2>One</h2><p>Text</p></body></html>"))

    @Test fun noteMarksAreRaisedOrLeftOut() {
        check("word¹.", """<p>word<a epub:type="noteref" href="#n1">1</a>.</p>""")
        check("word¹ on", """<p>word<sup><a href="#n1">1</a></sup> on</p>""")
        check("word on", """<p>word<sup><a href="#n1">*</a></sup> on</p>""")
        check("word¹² on", """<p>word<a href="#n1"><sup>[12]</sup></a> on</p>""")
        check("in 1990 on", """<p>in 1990<sup><a href="#n1">2</a></sup> on</p>""")
    }

    @Test fun aNoteIsKeptWithItsMark() = assertEquals(listOf(DocBlock.Paragraph("Yield³."), DocBlock.Note("3", "A source.")),
        blocks("""<p>Yield<a epub:type="noteref" href="#n1">3</a>.</p><aside epub:type="footnote" id="n1"><p><a href="#r1">3</a>. A source. <a href="#r1" epub:type="backlink">↩</a></p></aside>"""))

    @Test fun aNoteOfAFileThatIsNotReadIsFetched() = assertEquals(listOf(DocBlock.Paragraph("Yield¹."), DocBlock.Note("1", "From afar.")),
        EpubChapterReader.read("""<p>Yield<a epub:type="noteref" href="../notes.xhtml#n1">1</a>.</p>""", "OEBPS/text/ch1.xhtml") { path, id -> "From afar.".takeIf { path == "OEBPS/notes.xhtml" && id == "n1" } })

    @Test fun powersAndEndings() {
        check("10⁸ and 26th and H₂O and xⁿ", "<p>10<sup>8</sup> and 26<sup>th</sup> and H<sub>2</sub>O and x<sup>n</sup></p>")
    }

    @Test fun lineBreaksArePartOfThePoem() {
        check("Line one\nLine two", "<p>Line one<br/>Line two</p>")
        check("First\n\nSecond", "<div>First<br/><br/>Second</div>")
    }

    @Test fun codeKeepsItsLines() = assertEquals(listOf(DocBlock.Code("a = 1\n  b = 2")), blocks("<pre>a = 1\n  b = 2</pre>"))

    @Test fun everyPictureKeepsItsPlace() {
        val html = """<p>Before <img src="a.png" alt="A cell"/> after</p><svg xmlns:xlink="x"><image xlink:href="../img/b%20c.jpg"/></svg><img src="c.svg"/><img src="data:image/png;base64,AA"/>"""
        assertEquals(listOf(DocBlock.Paragraph("Before after"), DocBlock.Image("OEBPS/text/a.png", "A cell"), DocBlock.Image("OEBPS/img/b c.jpg"), DocBlock.Image("OEBPS/text/c.svg")), blocks(html))
    }

    @Test fun aFirstLetterThatIsAPictureJoinsItsWord() = check("Once upon a time", """<p><img src="o.png" alt="O"/>nce upon a time</p>""")

    @Test fun aCellOverTwoRowsKeepsTheColumns() = check("| A | B |\n| --- | --- |\n|  | C |", """<table><tr><td rowspan="2">A</td><td>B</td></tr><tr><td>C</td></tr></table>""")

    @Test fun listsKeepTheirNumbersAndLevels() {
        check("3. Heat\n\n4. Pump\n\n  • Oil\n\n5. Cool", "<ol start=\"3\"><li>Heat</li><li><p>Pump</p><ul><li>Oil</li></ul></li><li>Cool</li></ol>")
        check("a. One\n\nb. Two", "<ol type=\"a\"><li>One</li><li>Two</li></ol>")
        check("1) One", "<ul><li>1) One</li></ul>")
    }

    @Test fun tablesKeepTheirCells() {
        check("| A; B | C |\n| --- | --- |\n| D | E |", "<table><tr><td><p>A</p><p>B</p></td><td>C</td></tr><tr><td>D</td><td>E</td></tr></table>")
        check("A frame\n\nMore", "<table><tr><td><p>A frame</p></td></tr><tr><td><p>More</p></td></tr></table>")
        assertEquals("a table that only holds pictures", listOf("OEBPS/text/1.png", "OEBPS/text/2.png"),
            blocks("""<table><tr><td><img src="1.png"/></td><td><img src="2.png"/></td></tr></table>""").map { (it as DocBlock.Image).path })
    }

    @Test fun whatIsNotShownIsNotRead() {
        check("Text", """<p hidden="hidden">Secret</p><script>x()</script><p style="display: none">Gone</p><p>Text<span epub:type="pagebreak" title="12">12</span></p>""")
        check("漢字", "<p><ruby>漢字<rp>(</rp><rt>かんじ</rt><rp>)</rp></ruby></p>")
        check("cooperate", "<p>coop\u00ADerate</p>")
    }

    @Test fun equationsKeepTheirMeaning() = check("E = mc² and (a + b)/2", """<p><math><mi>E</mi><mo> = </mo><mi>m</mi><msup><mi>c</mi><mn>2</mn></msup></math> and <math><mfrac><mrow><mi>a</mi><mo> + </mo><mi>b</mi></mrow><mn>2</mn></mfrac></math></p>""")
}
