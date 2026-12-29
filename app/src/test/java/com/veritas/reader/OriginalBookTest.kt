package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class OriginalBookTest {
    @get:Rule val folder = TemporaryFolder()

    private fun deck(vararg parts: Pair<String, String>): File = folder.newFile().also { file ->
        ZipOutputStream(file.outputStream()).use { out -> parts.forEach { (name, text) -> out.putNextEntry(ZipEntry(name)); out.write(text.toByteArray()); out.closeEntry() } }
    }
    private fun read(files: BookFiles) = ZipInputStream(files.whole()).use { zip -> generateSequence { zip.nextEntry }.associate { it.name to zip.readBytes().decodeToString() } }

    private val still = """<p:sld xmlns:p="p"><p:sp><p:nvSpPr><p:cNvPr id="2"/></p:nvSpPr></p:sp></p:sld>"""
    private val leaving = """<p:sld xmlns:p="p"><p:sp><p:nvSpPr><p:cNvPr id="2"/></p:nvSpPr></p:sp><p:cTn presetClass="exit"><p:spTgt spid="2"/></p:cTn></p:sld>"""

    @Test
    fun aDeckIsDrawnAsItsAnimationsLeaveIt() {
        val file = deck("ppt/slides/slide1.xml" to still, "ppt/slides/slide2.xml" to leaving, "ppt/media/a.png" to "picture")
        val before = file.readBytes()
        val parts = read(SlideBookFiles(file, folder.newFolder()))
        assertEquals(still, parts["ppt/slides/slide1.xml"])
        assertTrue("p:sp>" !in parts.getValue("ppt/slides/slide2.xml"))
        assertEquals("picture", parts["ppt/media/a.png"])
        assertTrue(before.contentEquals(file.readBytes()))
    }

    @Test
    fun aDeckWithoutLeavingShapesIsUsedAsItIs() {
        val file = deck("ppt/slides/slide1.xml" to still); val copies = folder.newFolder()
        assertTrue(file.readBytes().contentEquals(SlideBookFiles(file, copies).whole().readBytes()))
        assertEquals(0, copies.list()!!.size)
    }

    @Test
    fun textFilesBecomePages() {
        fun page(name: String, bytes: ByteArray): OriginalBook = OriginalBook.text(SavedDocument("1", name, "", "", 0, 0, 0, 0, 0, "", originalFileName = name), folder.newFile().also { it.writeBytes(bytes) }, null)
        fun OriginalBook.shown() = files.part("text.html")!!.readBytes().decodeToString()
        assertTrue("<pre>Hello</pre>" in page("a.txt", "Hello".toByteArray()).shown())
        assertTrue("<th>Name</th>" in page("a.csv", "Name,Age\nAma,3\n".toByteArray()).shown())
        val html = page("a.html", "<meta charset=\"windows-1252\"><p>Caf\u00e9</p>".toByteArray(charset("windows-1252")))
        assertTrue("<p>Caf\u00e9</p>" in html.shown())
        assertEquals("utf-8", OriginalPageServer({ null }, html.files).answer("https://original.vern/part/text.html").charset)
        assertNull(html.files.part("other"))
        assertTrue(page("long.txt", ByteArray(PlainPageHtml.TEXT_LIMIT + 5) { 'a'.code.toByte() }).cut)
    }
}
