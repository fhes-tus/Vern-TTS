package com.veritas.reader

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/** Classics come as Gutenberg's EPUB, with the plain text as the fallback (owner, 21 December 2026). */
class ClassicEpubDownloadTest {
    @Test
    fun aGutenbergTextLinkGivesItsEpubEditionsBestFirst() {
        assertEquals(listOf(
            "https://www.gutenberg.org/ebooks/11.epub3.images",
            "https://www.gutenberg.org/ebooks/11.epub.images",
            "https://www.gutenberg.org/cache/epub/11/pg11-images-3.epub"
        ), classicEpubSources("https://www.gutenberg.org/cache/epub/11/pg11.txt"))
        assertTrue(classicEpubSources("https://example.org/book.txt").isEmpty())
    }

    @Test
    fun theFirstRealEpubWinsAndAWebPageOrFailureIsSkipped() = runBlocking {
        val epub = byteArrayOf('P'.code.toByte(), 'K'.code.toByte(), 3, 4, 0, 0)
        val got = downloadClassicEpub("https://www.gutenberg.org/cache/epub/11/pg11.txt") { url ->
            when {
                url.endsWith("epub3.images") -> throw IOException("HTTP 503")
                url.endsWith("epub.images") -> "<html>".toByteArray()
                else -> epub
            }
        }
        assertArrayEquals(epub, got)
    }

    @Test
    fun noEpubMeansTheTextPathTakesOver() = runBlocking {
        assertNull(downloadClassicEpub("https://www.gutenberg.org/cache/epub/11/pg11.txt") { throw IOException("offline") })
        assertFalse(looksLikeEpub("Not a zip".toByteArray()))
    }

    @Test
    fun gutenbergsHeaderAndLicenceAreTrimmed() {
        val text = "The Project Gutenberg eBook of Alice\nRelease date\n*** START OF THE PROJECT GUTENBERG EBOOK ALICE ***\n" +
            "CHAPTER I.\nAlice was beginning to get very tired.\n*** END OF THE PROJECT GUTENBERG EBOOK ALICE ***\nLicence text"
        assertEquals("CHAPTER I.\nAlice was beginning to get very tired.", trimGutenbergFrame(text))
        assertEquals("Plain book.", trimGutenbergFrame("Plain book."))
    }
}
