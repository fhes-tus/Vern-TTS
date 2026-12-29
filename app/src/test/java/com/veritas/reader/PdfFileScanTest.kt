package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfFileScanTest {
    private fun page(vararg lines: String) = PdfPageText(lines.joinToString("\n"), emptyList())

    @Test fun aLineAtTheTopOfAQuarterOfThePagesRunsThroughTheBook() {
        val pages = (1..40).map { n ->
            page(if (n % 4 == 0) "Rainfall and Maize $n" else if (n <= 3) "A chapter of its own" else "Words of page ${"abcdefghijklmnopqrstuvwxyzabcdefghijklmnop"[n]}${"qwertyuiopasdfghjklzxcvbnmqwertyuiopasdf"[n - 1]}",
                "The body goes on.", "And on.", "A well-known body line in the middle $n.", "Third from the end.", "Second.", "Last of ${('a' + n % 26)}${('a' + n / 2)}.")
        }
        val scan = PdfFileScanner.summarize(pages)
        assertTrue("rainfall and maize #" in scan.runningLines)
        assertFalse("a chapter of its own" in scan.runningLines)
        assertTrue("well-known" in scan.hyphenated)
    }

    @Test fun wordsBrokenAtALineEndAreNotTakenForHyphenatedOnes() =
        assertEquals(emptySet<String>(), PdfFileScanner.summarize(listOf(page("the obser-", "vation - and more"))).hyphenated)

    @Test fun pagesAreSpreadOverTheWholeFile() {
        assertEquals((1..12).toSet(), PdfFileScanner.sample(1..12).toSet())
        val pages = PdfFileScanner.sample(1..400)
        assertEquals(40, pages.toSet().size)
        assertTrue(pages.min() <= 10 && pages.max() >= 390)
        assertTrue("the first few already reach over the file", pages.take(6).max() > 200)
    }
}
