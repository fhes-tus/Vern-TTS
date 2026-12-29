package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderLineKindsTest {
    @Test fun titlesNeedANumberOrAShortLine() {
        for (line in listOf("Chapter 1", "CHAPTER ONE", "Part II", "Part Two: The River", "Book 3", "Introduction", "Prologue",
            "METHODS AND MATERIALS", "# Results", "CHAPTER I.", "Chapter 4 The Long Road", "Preface:", "Section 2.1 – Soil", "Chapter"))
            assertTrue(line, ReaderLineKinds.isTitle(line))
        for (line in listOf("Part of me wanted to stay.", "Book now to save 20%.", "Introduction to the topic was given by the dean.",
            "Chapter by chapter we moved on", "Preface it with a joke, she said.", "NASA.", "Chapter 3 describes the results.",
            "Book I gave him", "Section 4 applies here.", "", "2024")) assertFalse(line, ReaderLineKinds.isTitle(line))
    }

    @Test fun everyMarkerIsAList() {
        for ((line, marker) in listOf("• a" to "•", "1. a" to "1.", "a) b" to "a)", "(iv) b" to "(iv)", "iv. b" to "iv.", "2.1 Soil" to "2.1",
            "◦ b" to "◦", "- b" to "-", "12) b" to "12)", "(3) b" to "(3)"))
            assertEquals(line, marker, ReaderLineKinds.listPrefix(line)?.marker)
        assertEquals(1, ReaderLineKinds.listPrefix("  • a")?.indent)
        assertEquals(0, ReaderLineKinds.listPrefix("• a")?.indent)
        assertEquals(4, ReaderLineKinds.listPrefix("  • a")?.contentStart)
        for (line in listOf("I. Asimov wrote it", "3.5 kg of rice", "2.1 million people", "a man came", "2024 was wet", "– Hello, she said", "-5 degrees", "•", "* * *", "- - -"))
            assertNull(line, ReaderLineKinds.listPrefix(line))
    }

    @Test fun linksStopBeforeTheFullStop() {
        val text = "See https://who.int/a_(b). Or www.fao.org, info@who.int; not e.g.this"
        val links = ReaderLineKinds.links(text)
        assertEquals(listOf("https://who.int/a_(b)", "https://www.fao.org", "mailto:info@who.int"), links.map { it.address })
        assertEquals(listOf("https://who.int/a_(b)", "www.fao.org", "info@who.int"), links.map { text.substring(it.range) })
    }

    @Test fun aLinkInBracketsLeavesTheBracket() =
        assertEquals(listOf("http://a.org/x"), ReaderLineKinds.links("(see http://a.org/x)").map { it.address })

    @Test fun aNoteNumberFindsItsNote() {
        val page = "The result² was clear. 10² units.\n\nNotes:\n\n1. First.\n\n2. A source."
        assertEquals(page.indexOf("2. A source."), ReaderLineKinds.noteFor(page, page.indexOf("²")))
        assertNull(ReaderLineKinds.noteFor(page, page.indexOf("10²") + 2))
        assertNull("a letter", ReaderLineKinds.noteFor(page, 2))
        val without = "The result³ was clear."
        assertNull(ReaderLineKinds.noteFor(without, without.indexOf("³")))
    }

    @Test fun aNestedBulletKeepsItsOwnLineAndLevel() {
        val part = ReaderTextIndex.build("• Soil\n  ◦ Clay\n  ◦ Sand\n• Water").parts.single()
        assertEquals("• Soil\n  ◦ Clay\n  ◦ Sand\n• Water", part.text)
    }
}
