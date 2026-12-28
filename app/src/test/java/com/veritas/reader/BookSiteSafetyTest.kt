package com.veritas.reader

import com.veritas.reader.ui.screens.bookSiteAllows
import com.veritas.reader.ui.screens.looksLikePlainText
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BookSiteSafetyTest {
    @Test
    fun aSiteCannotLeaveItsOwnAddress() {
        val library = "https://openlibrary.org/search?q=a"
        assertTrue(bookSiteAllows(library, "https://openlibrary.org/search?q=a b|c"))
        assertTrue(bookSiteAllows(library, "https://ia800.us.archive.org/1/a book.epub"))
        assertTrue(bookSiteAllows("https://oceanofpdf.com", "https://fs1.oceanofpdf.com/x"))
        listOf("http://openlibrary.org/", "https://openlibrary.org.evil.example/", "https://evilopenlibrary.org/",
            "https://openlibrary.org:8443/", "https://user@openlibrary.org/", "https://127.0.0.1/",
            "file:///data/data/x", "javascript:alert(1)", "intent://scan/#Intent;end", "")
            .forEach { assertFalse(it, bookSiteAllows(library, it)) }
    }

    @Test
    fun onlyRealTextPassesAsText() {
        assertTrue(looksLikePlainText("Chapter 1\r\nIt was a dark night…".toByteArray()))
        listOf("MZ\u0090 program", "<!DOCTYPE html><p>Sign in", "PK\u0003\u0004zip", "").forEach {
            assertFalse(it, looksLikePlainText(it.toByteArray()))
        }
    }
}
