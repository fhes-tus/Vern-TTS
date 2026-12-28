package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class EpubDocumentParserTest {

    @Test
    fun parse_createsValidEpubBook_fromSyntheticArchive() {
        val containerXml = """
            <?xml version="1.0"?>
            <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
              <rootfiles>
                <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
              </rootfiles>
            </container>
        """.trimIndent()

        val opfXml = """
            <?xml version="1.0" encoding="utf-8"?>
            <package xmlns="http://www.idpf.org/2007/opf" version="2.0">
              <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                <dc:title>Adventures in Wonderland</dc:title>
              </metadata>
              <manifest>
                <item id="chapter1" href="chap1.xhtml" media-type="application/xhtml+xml"/>
                <item id="chapter2" href="chap2.xhtml" media-type="application/xhtml+xml"/>
              </manifest>
              <spine>
                <itemref idref="chapter1"/>
                <itemref idref="chapter2"/>
              </spine>
            </package>
        """.trimIndent()

        val chap1Xhtml = """
            <!DOCTYPE html>
            <html>
            <head><title>Down the Rabbit-Hole</title></head>
            <body>
              <h1>Down the Rabbit-Hole</h1>
              <p>Alice was beginning to get very tired of sitting by her sister on the bank.</p>
              <p>Once or twice she had peeped into the book her sister was reading.</p>
            </body>
            </html>
        """.trimIndent()

        val chap2Xhtml = """
            <!DOCTYPE html>
            <html>
            <head><title>The Pool of Tears</title></head>
            <body>
              <h1>The Pool of Tears</h1>
              <p>Curiouser and curiouser! cried Alice.</p>
            </body>
            </html>
        """.trimIndent()

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zip ->
            zip.putNextEntry(ZipEntry("META-INF/container.xml"))
            zip.write(containerXml.toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("OEBPS/content.opf"))
            zip.write(opfXml.toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("OEBPS/chap1.xhtml"))
            zip.write(chap1Xhtml.toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("OEBPS/chap2.xhtml"))
            zip.write(chap2Xhtml.toByteArray())
            zip.closeEntry()
        }

        val book = EpubDocumentParser.parse(baos.toByteArray(), "Fallback Title")

        assertEquals("Adventures in Wonderland", book.title)
        assertEquals(2, book.totalChapters)
        assertEquals("Down the Rabbit-Hole", book.chapters[0].title)
        assertTrue(book.chapters[0].paragraphs.any { it.contains("Alice was beginning to get very tired") })
        assertEquals("The Pool of Tears", book.chapters[1].title)
        assertTrue(book.chapters[1].paragraphs.any { it.contains("Curiouser and curiouser!") })
    }

    @Test
    fun parse_keepsTheImagesOfAChapter() {
        val containerXml = """
            <?xml version="1.0"?>
            <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
              <rootfiles>
                <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
              </rootfiles>
            </container>
        """.trimIndent()

        val opfXml = """
            <?xml version="1.0" encoding="utf-8"?>
            <package xmlns="http://www.idpf.org/2007/opf" version="2.0">
              <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                <dc:title>Illustrated Story</dc:title>
              </metadata>
              <manifest>
                <item id="chap1" href="chap1.xhtml" media-type="application/xhtml+xml"/>
                <item id="cover_img" href="cover.jpg" media-type="image/jpeg"/>
              </manifest>
              <spine>
                <itemref idref="chap1"/>
              </spine>
            </package>
        """.trimIndent()

        val chap1Xhtml = """
            <!DOCTYPE html>
            <html>
            <head><title>Chapter 1</title></head>
            <body>
              <h1>Chapter 1</h1>
              <img src="cover.jpg" alt="Cover"/>
              <p>Text under image.</p>
            </body>
            </html>
        """.trimIndent()

        val fakeImageBytes = ByteArray(1024) { 0x42 }

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zip ->
            zip.putNextEntry(ZipEntry("META-INF/container.xml"))
            zip.write(containerXml.toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("OEBPS/content.opf"))
            zip.write(opfXml.toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("OEBPS/chap1.xhtml"))
            zip.write(chap1Xhtml.toByteArray())
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("OEBPS/cover.jpg"))
            zip.write(fakeImageBytes)
            zip.closeEntry()
        }

        val bookWithImages = EpubDocumentParser.parse(baos.toByteArray(), "Story")
        assertEquals(1, bookWithImages.chapters[0].images.size)
        assertEquals(1024, bookWithImages.chapters[0].images[0].size)
    }

    private fun book(manifest: String, spine: String, vararg files: Pair<String, String>) = EpubDocumentParser.parse(zipOf(
        "META-INF/container.xml" to """<container><rootfiles><rootfile full-path="OEBPS/content.opf"/></rootfiles></container>""",
        "OEBPS/content.opf" to """<package xmlns:dc="d"><metadata><dc:title>Peter &amp; Wendy</dc:title></metadata><manifest>$manifest</manifest><spine>$spine</spine></package>""",
        *files.map { "OEBPS/${it.first}" to it.second }.toTypedArray()), "")
    private fun item(id: String, more: String = "") = """<item id="$id" href="$id.xhtml" media-type="application/xhtml+xml" $more/>"""
    private fun stored(book: EpubBook) = book.chapters.map { it.text }

    @Test
    fun aChapterWithoutAHeadingTakesItsNameFromTheContents() {
        val book = book(item("nav", """properties="nav"""") + item("a") + item("b") + item("c") + item("notes"), """<itemref idref="nav"/><itemref idref="a"/><itemref idref="b"/><itemref idref="c"/><itemref idref="notes" linear="no"/>""",
            "nav.xhtml" to """<nav epub:type="toc"><ol><li><a href="a.xhtml">I. The House</a></li><li><a href="b.xhtml#x">II. The Shadow</a></li><li><a href="c.xhtml">Preface</a></li></ol></nav>""",
            "a.xhtml" to "<title>untitled</title><p>All children grow up.</p>",
            "b.xhtml" to """<h1>The Shadow</h1><p>She started up<a epub:type="noteref" href="notes.xhtml#n1">1</a>.</p>""",
            "c.xhtml" to """<p class="title">Preface</p><p>This book was written slowly.</p>""",
            "notes.xhtml" to """<p id="n1">1. With a cry.</p>""")
        assertEquals("Peter & Wendy", book.title)
        assertEquals(listOf("# I. The House\n\nAll children grow up.", "# The Shadow\n\nShe started up¹.\n\nNotes:\n\n1. With a cry.", "# Preface\n\nThis book was written slowly."), stored(book))
        assertEquals(listOf("I. The House", "The Shadow", "Preface"), book.chapters.map { it.title })
    }

    @Test
    fun chaptersThatShareAFileEachGetTheirHeading() {
        val book = book(item("nav", """properties="nav"""") + item("a"), """<itemref idref="a"/>""",
            "nav.xhtml" to """<nav epub:type="toc"><ol><li><a href="a.xhtml">Part One</a><ol><li><a href="a.xhtml#c1">1. The House</a></li><li><a href="a.xhtml#c2">2. The Shadow</a></li><li><a href="a.xhtml#c3">3. Come Away</a></li></ol></li></ol></nav>""",
            "a.xhtml" to """<body><p>Part One</p><div><p id="c1"><b>1. The House</b></p><p>All children grow up.</p><p><a id="c2"></a>She started up.</p></div><a id="c3"/><h2>Come Away!</h2><p>They flew.</p></body>""")
        assertEquals(listOf("# Part One\n\n## 1. The House\n\nAll children grow up.\n\n## 2. The Shadow\n\nShe started up.\n\n## Come Away!\n\nThey flew."), stored(book))
    }

    @Test
    fun theOlderKindOfContentsNamesChaptersToo() {
        val book = book(item("a") + """<item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>""", """<itemref idref="a"/>""", "a.xhtml" to "<p>Text</p>",
            "toc.ncx" to """<ncx><navMap><navPoint><navLabel><text>Chapter One</text></navLabel><content src="a.xhtml"/></navPoint></navMap></ncx>""")
        assertEquals(listOf("# Chapter One\n\nText"), stored(book))
    }

    @Test
    fun aHeadingThatThePageSaysTwiceIsWrittenOnce() {
        val book = book(item("a"), """<itemref idref="a"/>""", "a.xhtml" to "<h1>Chapter V. The Island Come True</h1><h2>Chapter V.</h2><h2>The Island Come True</h2><p>Feeling that Peter was on his way back.</p>")
        assertEquals(listOf("# Chapter V. The Island Come True\n\nFeeling that Peter was on his way back."), stored(book))
    }

    @Test
    fun parse_handlesCorruptedOrEmptyArchiveGracefully() {
        val emptyBytes = ByteArray(0)
        val book = EpubDocumentParser.parse(emptyBytes, "Safe Default")
        assertNotNull(book)
        assertEquals("Safe Default", book.title)
        assertEquals(1, book.totalChapters)
    }
}
