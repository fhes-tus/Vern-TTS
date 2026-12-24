package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ArchiveImportTest {
    private fun word(body: String) = "word/document.xml" to
        "<w:document xmlns:w='word'><w:body>$body</w:body></w:document>".toByteArray()
    private val hello = word("<w:p><w:r><w:t>Hello.</w:t></w:r></w:p>")
    private fun textOf(bytes: ByteArray) = ReaderTextIndex.stripInternalMarkers(DocumentExtractor.extractDocx(fileOf(bytes)).text).trim()

    @Test fun aLargeVideoBesideTheTextIsNeverRead() {
        assertEquals("Hello.", textOf(zipOfBytes(hello, "word/media/film.mp4" to ByteArray(17 * 1024 * 1024))))
    }

    @Test fun aPictureTooLargeToReadIsCounted() {
        val body = DocumentExtractor.extractDocx(fileOf(zipOfBytes(hello, "word/media/big.png" to ByteArray(17 * 1024 * 1024),
            "word/media/small.png" to ByteArray(10))))
        assertEquals(1, body.skippedPictures)
    }

    @Test fun aPictureWithADamagedChecksumIsIgnored() {
        val picture = ByteArray(64) { 7 }
        val bytes = zipOfBytes(hello, "word/media/a.png" to picture, stored = setOf("word/media/a.png"))
        val at = (0..bytes.size - picture.size).first { start -> picture.indices.all { bytes[start + it] == picture[it] } }
        bytes[at + 20] = 9
        assertEquals("Hello.", textOf(bytes))
    }

    @Test fun aDamagedMainPartIsAClearError() {
        for (file in listOf(zipOf("word/styles.xml" to "<w:styles/>"), zipOf("word/document.xml" to "<w:document><w:body><w:p>"), "PK\u0003\u0004 not a zip".toByteArray())) {
            val error = assertThrows(DamagedDocumentException::class.java) { DocumentExtractor.extractDocx(fileOf(file)) }
            assertEquals("This Word file is damaged: its main text could not be read.", error.message)
        }
        val epub = assertThrows(DamagedDocumentException::class.java) { DocumentExtractor.extractEpub(fileOf(zipOf("mimetype" to "application/epub+zip"))) }
        assertEquals("This EPUB file is damaged: its main text could not be read.", epub.message)
    }

    @Test fun aDocumentWithoutTextGivesNoText() {
        assertEquals("", DocumentExtractor.extractDocx(fileOf(zipOfBytes(word("<w:p/>")))).text)
        val container = "META-INF/container.xml" to "<container><rootfiles><rootfile full-path='book.opf'/></rootfiles></container>"
        val book = "book.opf" to "<package><manifest></manifest><spine></spine></package>"
        assertEquals("", DocumentExtractor.extractEpub(fileOf(zipOf(container, book))).text)
        assertFalse(DocxDocumentParser.parse(fileOf(zipOfBytes(word("<w:p/>"))), "Doc").readable)
        assertTrue(DocxDocumentParser.parse(fileOf(zipOfBytes(hello)), "Doc").readable)
    }

    @Test fun aDamagedChapterDoesNotStopTheOthers() {
        val bytes = zipOf("a.xhtml" to "<p>First chapter.</p>", "b.xhtml" to "<p>Second chapter.</p>")
        // The compressed data of the first file no longer unpacks.
        val name = "a.xhtml".toByteArray()
        val at = (0..bytes.size - name.size).first { start -> name.indices.all { bytes[start + it] == name[it] } } + name.size
        for (i in 0 until 6) bytes[at + i] = 0xFF.toByte()
        assertTrue(DocumentExtractor.extractEpub(fileOf(bytes)).text.contains("Second chapter."))
    }
}
