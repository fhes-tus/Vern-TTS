package com.veritas.reader

import com.veritas.reader.ui.screens.PageContentSegment
import com.veritas.reader.ui.screens.READER_PROSE_SEGMENT_CHARS
import com.veritas.reader.ui.screens.initialReaderSegments
import com.veritas.reader.ui.screens.parsePageContentSegments
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LongChapterSegmentsTest {
    private fun chapter(paragraphs: Int): ReaderPart {
        val text = StringBuilder()
        val ranges = mutableListOf<ReaderPartSentenceRange>()
        repeat(paragraphs) { p ->
            if (p > 0) text.append("\n\n")
            repeat(4) { s ->
                if (s > 0) text.append(' ')
                val start = text.length
                text.append("Paragraph $p sentence $s runs on for a while so the page grows long enough.")
                ranges += ReaderPartSentenceRange(ranges.size, start, text.length)
            }
        }
        return ReaderPart(0, ReaderPageRange(0, 1, 1), 0, ranges.size, text.toString(), ranges)
    }

    @Test fun aLongChapterBecomesBoundedPiecesThatKeepEverySentence() {
        val part = chapter(400) // about 125,000 characters, one EPUB chapter page
        val segments = parsePageContentSegments(part, emptyList())
        assertTrue(segments.size > 20)
        val prose = segments.filterIsInstance<PageContentSegment.Prose>()
        assertTrue(prose.all { it.subPart.text.length <= READER_PROSE_SEGMENT_CHARS })
        assertEquals(segments.indices.toList(), segments.map { it.segmentIndex })
        // Every sentence is shown exactly once, whole, and pieces cut at paragraph ends.
        val seen = prose.flatMap { piece -> piece.subPart.sentenceRanges.map { it.sentenceIndex } }
        assertEquals(part.sentenceRanges.map { it.sentenceIndex }, seen)
        prose.dropLast(1).forEach { assertTrue(it.subPart.text.endsWith(".\n")) }
        assertTrue(prose.drop(1).all { it.subPart.text.startsWith("Paragraph") })
    }

    @Test fun theFirstFrameShowsAboutTwoScreens() {
        val segments = parsePageContentSegments(chapter(400), emptyList())
        val first = initialReaderSegments(segments)
        assertTrue(first in 1..3)
    }

    @Test fun aShortPageStaysOnePiece() {
        val part = chapter(3)
        val segments = parsePageContentSegments(part, emptyList())
        assertEquals(1, segments.size)
        assertEquals(part.text, (segments.single() as PageContentSegment.Prose).subPart.text)
        assertEquals(1, initialReaderSegments(segments))
    }
}
