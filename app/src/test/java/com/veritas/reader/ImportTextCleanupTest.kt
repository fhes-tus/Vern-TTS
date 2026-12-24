package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportTextCleanupTest {
    @Test fun subtitlesKeepOnlyWhatIsSaid() {
        val srt = """
            1
            00:00:01,000 --> 00:00:03,500
            Hello there.

            2
            00:00:04,000 --> 00:00:06,000
            <i>How are you?</i>
        """.trimIndent()
        assertEquals("Hello there. How are you?", ImportTextCleanup.subtitles(srt))
        val vtt = "WEBVTT\n\nNOTE written by hand\nnot spoken\n\n00:01.000 --> 00:02.000 align:start\nOne line\n"
        assertEquals("One line", ImportTextCleanup.subtitles(vtt))
    }

    @Test fun markdownLosesItsSymbolsButKeepsItsShape() {
        val md = """
            # Title
            Some **bold** and *soft* words with a [link](https://example.com) and `code`.
            Second line of the same paragraph.

            Subheading
            ----------
            - first item
            - second ~~old~~ item

            > A quote
            ![a picture](pic.png)

            [ref]: https://example.com
        """.trimIndent()
        val text = ImportTextCleanup.markdown(md)
        assertTrue(text, text.startsWith("# Title\n\nSome bold and soft words with a link and code. Second line of the same paragraph."))
        assertTrue(text, "## Subheading" in text)
        assertTrue(text, "• first item\n• second old item" in text)
        assertTrue(text, "A quote a picture" in text)
        listOf("**", "](", "`", "~~", "[ref]").forEach { assertFalse("$it left in: $text", it in text) }
    }

    @Test fun markdownKeepsItsCodeQuotationsAndBreaks() {
        assertEquals("Run this:\n\n`if (a) {`\n`    b()`\n`}`\n\nDone.", ImportTextCleanup.markdown("Run this:\n```kotlin\nif (a) {\n    b()\n}\n```\nDone."))
        assertEquals("He wrote:\n\n> Quoted words that go on.\n\n> A second one.\n\nMore.", ImportTextCleanup.markdown("He wrote:\n> Quoted\n> words that go on.\n>\n> A second one.\n\nMore."))
        assertEquals("One.\n\n* * *\n\nTwo.", ImportTextCleanup.markdown("One.\n\n---\n\nTwo."))
    }

    @Test fun webPagesDropTheirHeadAndMarkHeadings() {
        val html = "<html><head><title>Site name</title></head><body><!-- hidden --><noscript>Enable JS</noscript>" +
            "<h1>Chapter</h1><p>Text</p><ul><li>One</li></ul></body></html>"
        val prepared = ImportTextCleanup.htmlBeforeTags(html)
        listOf("Site name", "hidden", "Enable JS").forEach { assertFalse(it, it in prepared) }
        assertTrue(prepared, "# Chapter" in prepared)
        assertTrue(prepared, "• One" in prepared)
    }

    @Test fun onlySubtitlesAndMarkdownAreChanged() {
        assertEquals("a  *b*", ImportTextCleanup.forFile("notes.txt", "a  *b*"))
        assertEquals("b", ImportTextCleanup.forFile("NOTES.MD", "*b*"))
    }

    /** Android's pattern engine rejects a lone "}" that the PC accepts; one stopped every text import in 3.1.0. */
    @Test fun noPatternInTheAppHasABraceAndroidRejects() {
        val pattern = Regex("(?:Regex|Pattern\\.compile)\\(\\s*\"{3}(.*?)\"{3}")
        val bad = java.io.File("src/main/java").walk().filter { it.extension == "kt" }.flatMap { file ->
            pattern.findAll(file.readText()).map { it.groupValues[1] }.filter { raw ->
                raw.replace(Regex("\\$\\{[^}]*\\}"), "").replace(Regex("\\\\[pPxN]\\{[^}]*\\}"), "").replace(Regex("\\\\."), "")
                    .replace(Regex("\\{\\d+(,\\d*)?\\}"), "").replace(Regex("\\[\\^?\\]?[^\\]]*\\]"), "").contains(Regex("[{}]"))
            }.map { "${file.name}: $it" }
        }.toList()
        assertEquals(emptyList<String>(), bad)
    }
}
