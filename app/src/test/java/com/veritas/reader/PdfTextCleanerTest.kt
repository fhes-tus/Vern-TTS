package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfTextCleanerTest {
    @Test fun aLineToFillInIsNoHeading() {
        val form = PdfTextCleaner.cleanPages(listOf("NAME : ……………………………\n\nSCHOOL : ..........................\n\nNUMBER : ____________\n\nABOUT THE COURSE")).text
        assertFalse(form, "# NAME" in form || "# SCHOOL" in form || "# NUMBER" in form)
        assertTrue(form, "# ABOUT THE COURSE" in form)
        assertFalse("## SCHOOL" in "SCHOOL : ......................".smartFormatPdfContent())
    }

    @Test fun wordSpacingDotsAreRepairedWithoutDeletingRealPunctuationOrLinks() {
        val original = """inTRODUcTiOn:
            |
            |Notes from the chapter. The.secret.is.to.ask.the.right.question. Then read it aloud.
            |Dynamic. Bible. study. involves. writing. down. your. observations . Keep this spacing readable.
            |Read to.you. See https://www.example.org/of.things, U.S.A., 3.14 and 2 Tim. 3:16.
        """.trimMargin()
        val cleaned = PdfTextCleaner.repairPdfSpacing(original)
        assertTrue(cleaned.startsWith("Introduction:"))
        assertTrue(cleaned.contains("Notes from the chapter. The secret is to ask the right question. Then read it aloud."))
        assertTrue(cleaned.contains("Dynamic Bible study involves writing down your observations. Keep"))
        assertTrue(cleaned.contains("Read to you. See https://www.example.org/of.things, U.S.A., 3.14 and 2 Tim. 3:16."))
    }

    @Test fun repeatedContentsAndChapterEntriesAreNeverRunningHeaders() {
        val pages = listOf("Publisher details\nCopyright notice", "A dedication to family.",
            "Contents\nIntroduction\nWhat is self-love?\nPart One: A Matter of Vibes\nIntroduction\nA chapter\nPart Two: Positive Habits\nIntroduction",
            "Meditate\nPart Three: Make Yourself a Priority\nIntroduction\nA chapter\nPart Four: Accepting Yourself\nIntroduction\nA chapter\nPart Five: Mind Work\nIntroduction",
            "Part Six: The Next Steps\nA chapter\nA final chapter")
        val cleaned = PdfTextCleaner.cleanPages(pages).text
        org.junit.Assert.assertEquals(6, Regex("Introduction").findAll(cleaned).count())
        assertTrue(cleaned.contains("Contents"))
        assertTrue(cleaned.contains("Publisher details"))
    }

    @Test fun runningHeadersAreRemovedOnlyAtPageEdges() {
        val pages = (1..3).map { page ->
            "A running title\nFirst body line $page.\nSecond body line.\nThird body line.\nA running title\nFourth body line.\nFifth body line.\nSixth body line.\n$page"
        }
        val result = PdfTextCleaner.cleanPages(pages)
        org.junit.Assert.assertEquals(3, Regex("A running title").findAll(result.text).count())
    }

    @Test fun `page metadata never becomes spoken prose`() {
        val text = PdfTextCleaner.cleanPages(listOf("A readable paragraph."), listOf(47),
            PdfImportOptions(includePageMarkers = true)).text
        assertTrue(text.contains(ReaderTextIndex.pageMarker(47)))
        assertFalse(text.contains("Page 47"))
    }

    @Test fun `legacy page labels are silent without shifting offsets`() {
        val original = "Page 102\nHe would hardly reply to my questions, and waited."
        val spoken = SpeechSanitizer.forSpeech(original)
        assertTrue(spoken.length == original.length)
        assertFalse(spoken.contains("Page 102"))
        assertTrue(spoken.indexOf("questions") == original.indexOf("questions"))
    }

    @Test
    fun `cleanPages does not turn book text with wide spacing or tabs into pipe tables`() {
        val page = listOf(
            "me    to    a    larger    hospital    in    Cincinnati.",
            "I    was    rolled    out    of    the    emergency    room    doors",
            "and    toward    the    helipad    across    the    street.",
            "",
            "The stretcher rattled on a bumpy sidewalk."
        ).joinToString("\n")

        val result = PdfTextCleaner.cleanPages(listOf(page), listOf(1), PdfImportOptions(includePageMarkers = false))
        val text = result.text

        assertFalse("Should never contain pipe symbols in book prose", text.contains("|"))
        assertTrue("Should merge paragraph continuously without pipes", text.contains("me to a larger hospital in Cincinnati. I was rolled out of the emergency room doors and toward the helipad across the street."))
        assertTrue("Summary paragraph should be separated by double newline", text.contains("\n\nThe stretcher rattled on a bumpy sidewalk."))
    }

    @Test
    fun `cleanPages preserves existing markdown pipe tables`() {
        val page = listOf(
            "| Parameter | Value |",
            "| Speed | 100 km/h |",
            "| Temperature | 25 C |",
            "",
            "End of specs."
        ).joinToString("\n")

        val result = PdfTextCleaner.cleanPages(listOf(page), listOf(1), PdfImportOptions(includePageMarkers = false))
        val text = result.text

        assertTrue("Should preserve existing markdown table", text.contains("| Parameter | Value |\n| Speed | 100 km/h |\n| Temperature | 25 C |"))
    }

    @Test fun repeatedTableHeadersAndSeparatorsAreNotRemovedAsPageFurniture() {
        val rows = "| Item | Value |\n| --- | --- |\n| Speed | 60 |"
        val pages = (1..3).map { "$rows\n\nExplanation for table $it." }
        val cleaned = PdfTextCleaner.cleanPages(pages)
        org.junit.Assert.assertEquals(3, cleaned.text.split(rows).size - 1)
    }

    @Test fun paragraphStartRetainsIndentationAndWrappedLinesReflow() {
        val page = "The first paragraph ends here.\n\n   The next paragraph begins here\n    and continues on the next line."
        val cleaned = PdfTextCleaner.cleanPages(listOf(page)).text
        assertTrue(cleaned.contains("\n\n   The next paragraph begins here and continues on the next line."))
    }

    @Test
    fun `cleanPages does not break regular sentences with spacing after period`() {
        val page = listOf(
            "This is the first sentence.   Then here is another sentence on the same line.",
            "And another normal paragraph follows."
        ).joinToString("\n")

        val result = PdfTextCleaner.cleanPages(listOf(page), listOf(1), PdfImportOptions(includePageMarkers = false))
        val text = result.text

        assertFalse("Should not treat sentence with space after period as table", text.contains("|"))
    }

    @Test
    fun `cleanPages does not treat continuous words in paragraph as headings`() {
        val page = listOf(
            "In his groundbreaking work, James Clear introduced",
            "The Four Laws of Behavior Change",
            "which explain how human habits are formed and maintained."
        ).joinToString("\n")

        val result = PdfTextCleaner.cleanPages(listOf(page), listOf(1), PdfImportOptions(includePageMarkers = false))
        val text = result.text

        assertFalse("Should not treat title-cased words in middle of sentence as heading", text.contains("# The Four Laws"))
        assertTrue("Should merge paragraph continuously", text.contains("In his groundbreaking work, James Clear introduced The Four Laws of Behavior Change which explain"))
    }

    @Test
    fun `cleanPages preserves genuine chapter headings and subheadings`() {
        val page = listOf(
            "CHAPTER 1",
            "The Fundamentals of Atomic Habits",
            "A habit is a routine or practice performed regularly.",
            "An automatic response to a specific type of situation."
        ).joinToString("\n")

        val result = PdfTextCleaner.cleanPages(listOf(page), listOf(1), PdfImportOptions(includePageMarkers = false))
        val text = result.text

        assertTrue("Should recognize Chapter heading", text.contains("# CHAPTER 1"))
        assertTrue("Should preserve paragraph body", text.contains("A habit is a routine or practice performed regularly. An automatic response"))
    }

    @Test
    fun `cleanPages recognizes isolated uppercase headings but excludes shouting dialogue`() {
        val page = listOf(
            "RACHE",
            "The body lay in the centre of the room.",
            "\"STOP!\" cried the inspector.",
            "He pointed at the wall."
        ).joinToString("\n")

        val result = PdfTextCleaner.cleanPages(listOf(page), listOf(1), PdfImportOptions(includePageMarkers = false))
        val text = result.text

        assertTrue("Should recognize isolated uppercase heading RACHE", text.contains("# RACHE"))
        assertFalse("Should not treat exclamation dialogue as heading", text.contains("# \"STOP!\""))
        assertFalse("Should not treat dialogue as heading", text.contains("# STOP!"))
    }

    @Test
    fun `cleanPages does not chop sentences starting with Part into headings`() {
        val page = listOf(
            "Part 2 updates the study of judgment heuristics and explores a major puzzle: Why is it",
            "so difficult for us to think statistically?",
            "",
            "Part 5 offers some reflections on a distinction between two selves."
        ).joinToString("\n")

        val result = PdfTextCleaner.cleanPages(listOf(page), listOf(1), PdfImportOptions(includePageMarkers = false))
        val text = result.text

        assertFalse("Should not make Part 2 sentence into a heading", text.contains("# Part 2"))
        assertFalse("Should not make Part 5 sentence into a heading", text.contains("# Part 5"))
        assertTrue("Sentence wrapped across lines should be merged seamlessly", text.contains("Part 2 updates the study of judgment heuristics and explores a major puzzle: Why is it so difficult for us to think statistically?"))
    }

    @Test
    fun `cleanPages recognizes isolated topic headings like Plot Synopsis and Conflict`() {
        val page = listOf(
            "The story began on a dark and stormy night.",
            "",
            "Plot Synopsis",
            "",
            "The protagonist embarks on a dangerous journey across the desert.",
            "",
            "Conflict",
            "",
            "A sudden sandstorm separates the travelers."
        ).joinToString("\n")

        val result = PdfTextCleaner.cleanPages(listOf(page), listOf(1), PdfImportOptions(includePageMarkers = false))
        val text = result.text

        assertTrue("Should recognize Plot Synopsis as heading", text.contains("# Plot Synopsis"))
        assertTrue("Should recognize Conflict as heading", text.contains("# Conflict"))
    }

    @Test
    fun `cleanPages preserves bullet list items on separate lines`() {
        val page = listOf(
            "Here are the key takeaways:",
            "• First important principle of the book",
            "• Second important principle with details",
            "• Third conclusion to consider",
            "",
            "Following paragraph continues normally."
        ).joinToString("\n")

        val result = PdfTextCleaner.cleanPages(listOf(page), listOf(1), PdfImportOptions(includePageMarkers = false))
        val text = result.text

        assertTrue("Bullet items should not be flattened with single spaces", text.contains("• First important principle"))
        assertTrue("Subsequent bullet should be on separate line", text.contains("• First important principle of the book\n• Second important principle"))
        assertTrue("Third bullet should be on separate line", text.contains("• Second important principle with details\n• Third conclusion to consider"))
    }


    @Test
    fun `cleanPages reassembles chapter prefix and title across lines into unified heading`() {
        val page = listOf(
            "CHAPTER 1",
            "The Concept of Attention",
            "",
            "Attention is an active cognitive process that focuses awareness."
        ).joinToString("\n")

        val result = PdfTextCleaner.cleanPages(listOf(page), listOf(1), PdfImportOptions(includePageMarkers = false))
        val text = result.text

        assertTrue("Should reassemble chapter prefix and title", text.contains("# CHAPTER 1: The Concept of Attention"))
        assertTrue("Prose should be separated below heading", text.contains("Attention is an active cognitive process"))
    }

    @Test
    fun `cleanPages preserves table of contents items on distinct lines`() {
        val page = listOf(
            "CONTENTS",
            "1 The Sign of the Four . . . . . 63",
            "2 A Study in Scarlet . . . . . 1",
            "3 The Hound of the Baskervilles . . . . . 150"
        ).joinToString("\n")

        val result = PdfTextCleaner.cleanPages(listOf(page), listOf(1), PdfImportOptions(includePageMarkers = false))
        val text = result.text

        assertTrue("TOC lines should not be glued into one paragraph", text.contains("1 The Sign of the Four . . . . . 63\n2 A Study in Scarlet . . . . . 1"))
        assertTrue("Subsequent TOC line should be on next line", text.contains("2 A Study in Scarlet . . . . . 1\n3 The Hound of the Baskervilles . . . . . 150"))
    }

    @Test
    fun `cleanPages preserves subheading followed by dialogue quote as separate blocks`() {
        val page = listOf(
            "Speaking of Attention and Effort",
            "“I had to turn my mind away from the noise in the street,” she said."
        ).joinToString("\n")

        val result = PdfTextCleaner.cleanPages(listOf(page), listOf(1), PdfImportOptions(includePageMarkers = false))
        val text = result.text

        assertTrue("Subheading should be recognized as heading", text.contains("# Speaking of Attention and Effort"))
        assertTrue("Dialogue quote should start on a new paragraph below the heading", text.contains("\n\n“I had to turn my mind away"))
    }

    // ── With the look of each line ───────────────────────────────────────────

    private fun line(text: String, size: Float = 10f, bold: Boolean = false, gap: Float = 1.2f, indent: Float = 0f, fill: Float = 1f) = PdfLineStyle(text, size, bold, gap, indent, fill)
    private fun styled(vararg lines: PdfLineStyle): String = PdfTextCleaner.cleanPages(listOf(lines.joinToString("\n") { it.text }), listOf(1), PdfImportOptions(),
        PdfPageContext(listOf(lines.toList()), 10f)).text.substringAfter('\n')

    @Test fun aLineInTitleCaseIsAHeadingOnlyWhenItLooksLikeOne() {
        assertEquals("We looked at them. The Results Of The Study Were Clear In All Cases.",
            styled(line("We looked at them."), line("The Results Of The Study"), line("Were Clear In All Cases.")))
        assertEquals("We looked at them.\n\n# The Results Of The Study\n\nWere Clear In All Cases.",
            styled(line("We looked at them."), line("The Results Of The Study", size = 14f), line("Were Clear In All Cases.")))
        assertEquals("# The Results Of The Study\n\nWere Clear In All Cases.", styled(line("The Results Of The Study", bold = true), line("Were Clear In All Cases.")))
        assertEquals("# CHAPTER TWO\n\nIt rained.", styled(line("CHAPTER TWO"), line("It rained.")))
    }

    @Test fun aLargeLineIsAHeadingWhateverItsWords() {
        assertEquals("# What we found out\n\nit rained all day.", styled(line("What we found out", size = 14f), line("it rained all day.")))
        val long = "This line is set in large type because it introduces the chapter and it goes on for far too many letters to be a title"
        assertEquals(long, styled(line(long, size = 14f)))
    }

    @Test fun aSentenceThatStartsWithANumberIsNoHeading() {
        val text = styled(line("1 In this study we measured the yield of maize and"), line("beans."))
        assertEquals("1 In this study we measured the yield of maize and beans.", text)
        assertEquals("[[VERITAS_PAGE:1]]\n$text", "[[VERITAS_PAGE:1]]\n$text".smartFormatPdfContent())
        val sentence = "2 In the second part of this study we measured the yield of maize and beans on forty farms in the north of the country."
        assertEquals(sentence, sentence.smartFormatPdfContent())
    }

    @Test fun aTitleOverTwoLinesIsOneHeading() = assertEquals("# EFFECTS OF RAINFALL ON MAIZE YIELD\n\nIt rained.",
        styled(line("EFFECTS OF RAINFALL ON", size = 16f), line("MAIZE YIELD", size = 16f), line("It rained.", gap = 2f)))

    @Test fun aWiderGapOrAnIndentStartsAParagraph() {
        assertEquals("One ends here.\n\nTwo starts here and goes on.", styled(line("One ends here."), line("Two starts here", gap = 1.8f), line("and goes on.")))
        assertEquals("One ends here.\n\nTwo starts here and goes on.", styled(line("One ends here."), line("Two starts here", indent = 1.5f), line("and goes on.")))
        assertEquals("a page set further in", "One ends here. Two starts here and goes on.",
            styled(line("One ends here.", indent = 1.5f), line("Two starts here", indent = 1.5f), line("and goes on.", indent = 1.5f)))
        assertEquals("the second line of a source hangs", "Mensah, K. Rainfall. In Journal of Farming, 12.", styled(line("Mensah, K. Rainfall."), line("In Journal of", indent = 2f), line("Farming, 12.", indent = 2f)))
        assertEquals("a talk", "“Come in.”\n\n“I will.”\n\n“Now.”",
            styled(line("“Come in.”", indent = 1.5f, fill = .3f), line("“I will.”", indent = 1.5f, fill = .3f), line("“Now.”", indent = 1.5f, fill = .3f)))
    }

    @Test fun linesThatEndWellBeforeTheMarginStayLines() {
        assertEquals("1.1 The Forgotten Key\n1.2 The Ten Commandments\n1.3 Our Ally", styled(line("1.1 The Forgotten Key", fill = .4f), line("1.2 The Ten Commandments", fill = 1f), line("1.3 Our Ally", fill = .2f)))
        assertEquals("a paragraph after a short last line", "It rained all day.\n\nThen the sun came out and", styled(line("It rained all day.", fill = .4f), line("Then the sun came out and")))
        assertEquals("a picture beside the text", "The rain fell on the maize.", styled(line("The rain fell", fill = .4f), line("on the maize.", fill = .4f)))
    }

    @Test fun aStatementOnASlideIsNoTitle() {
        assertEquals("Milk must be stored cold and warmed to the heat of the body.[3]", styled(line("Milk must be stored cold and warmed to the heat of the body.[3]", size = 14f)))
        assertEquals("• HONOURARIUM", styled(line("• HONOURARIUM", bold = true)))
    }

    @Test fun bulletsOfSymbolFontsAreBullets() = assertEquals("• Heat\n• Cold", PdfTextCleaner.cleanPages(listOf("\uF0B7 Heat\n\uF0A7Cold")).text.substringAfter('\n'))

    // ── With the rest of the file ────────────────────────────────────────────

    private val first = PdfPageText("The most valuable people were not the ones with the best initial", emptyList())
    private val second = PdfPageText("ideas but the ones who changed. Then more.", emptyList())
    private fun joined(vararg pages: String, scan: PdfFileScan? = null) = PdfTextCleaner.cleanPages(pages.toList(), pages.indices.map { it + 1 }, PdfImportOptions(), PdfPageContext(scan = scan)).text
        .split(Regex("\\s*\\[\\[VERITAS_PAGE:\\d+]]\\n")).drop(1)

    @Test fun aWordKeepsTheHyphenItHasElsewhere() {
        val scan = PdfFileScan(emptySet(), setOf("well-known"), 0f)
        assertEquals(listOf("A well-known observation."), joined("A well-\nknown obser-\nvation.", scan = scan))
        assertEquals("shown in the same batch", listOf("A well-known man.", "The well-known man."), joined("A well-\nknown man.", "The well-known man."))
    }

    @Test fun runningLinesOfTheFileAreRemovedFromASmallBatch() = assertEquals(listOf("It rained."),
        joined("Rainfall and Maize 12\nIt rained.", scan = PdfFileScan(setOf("rainfall and maize #"), emptySet(), 0f)))

    @Test fun aSentenceOverTwoPagesStandsWholeOnTheFirst() {
        assertEquals(listOf("The most valuable people were not the ones with the best initial ideas but the ones who changed.", "Then more."), joined(first.text, second.text))
        assertEquals("a word broken by the page", listOf("We made an observation.", "Then more."), joined("We made an obser-", "vation. Then more."))
    }

    @Test fun batchesAgreeOnTheSentenceBetweenThem() {
        val options = PdfImportOptions()
        val one = PdfTextCleaner.cleanPages(listOf(first.text), listOf(1), options, PdfPageContext(after = second)).text
        val two = PdfTextCleaner.cleanPages(listOf(second.text), listOf(2), options, PdfPageContext(before = first)).text
        assertEquals("[[VERITAS_PAGE:1]]\n${first.text} ideas but the ones who changed.", one)
        assertEquals("[[VERITAS_PAGE:2]]\nThen more.", two)
    }

    @Test fun nothingElseMovesBetweenPages() {
        for (next in listOf("# Methods\n\nWe looked.", "| a | b |\n| --- | --- |", "Ideas start here. Then more.", "“ideas,” she said. Then more.", "ideas that never end on this page", "ideas alone."))
            assertEquals(next, 1, joined(first.text, next).first().lines().size.also { assertTrue(next, joined(first.text, next).first().endsWith("initial")) })
        assertEquals(listOf("It rained.", "ideas grew. Then more."), joined("It rained.", "ideas grew. Then more."))
    }
}
