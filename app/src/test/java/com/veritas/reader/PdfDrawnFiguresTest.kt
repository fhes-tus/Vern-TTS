package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfDrawnFiguresTest {
    private val width = 600f; private val height = 800f
    private fun find(ink: List<InkBox>, words: List<PdfLineBox> = emptyList()) = PdfDrawnFigures.find(ink, words, width, height)
    /** [count] small paths in rows inside the box. */
    private fun chart(left: Float, top: Float, right: Float, bottom: Float, count: Int = 60): List<InkBox> = List(count) {
        val x = left + (right - left - 8f) * (it % 10) / 9f; val y = top + (bottom - top - 8f) * (it / 10) / ((count - 1) / 10)
        InkBox(x, y, x + 8f, y + 8f, false)
    } + InkBox(left, top, right, top, true) + InkBox(left, top, left, bottom, true) + InkBox(left, bottom, right, bottom, true) +
        List(9) { InkBox(left, top + (bottom - top) * (it + 1) / 10f, right, top + (bottom - top) * (it + 1) / 10f, true) }
    private fun line(top: Float, left: Float = 60f, right: Float = 540f) = PdfLineBox(left, top, right, top + 11f)

    @Test fun aChartIsOneFigureWithItsLabels() {
        val figure = find(chart(100f, 200f, 500f, 460f), listOf(line(60f), line(465f, 250f, 330f), line(600f))).single()
        assertEquals(PdfLineBox(100f, 200f, 500f, 476f), figure)
    }

    @Test fun ruledTablesAndHeaderLinesAreNoFigures() {
        val table = List(25) { InkBox(60f, 100f + it * 12f, 540f, 100f + it * 12f, true) } + List(6) { InkBox(60f + it * 96f, 100f, 60f + it * 96f, 400f, true) }
        assertEquals(emptyList<PdfLineBox>(), find(table))
        assertEquals(emptyList<PdfLineBox>(), find(listOf(InkBox(60f, 50f, 540f, 51f, true))))
    }

    @Test fun aFrameAroundThePageIsNone() {
        assertEquals(emptyList<PdfLineBox>(), find(List(30) { InkBox(5f + it, 5f + it, 595f - it, 795f - it, true) }))
        assertEquals("nor does it join what stands inside it", 1, find(chart(100f, 200f, 500f, 460f) + InkBox(5f, 5f, 595f, 795f, true)).size)
    }

    @Test fun twoGroupsApartAreTwo() {
        assertEquals(2, find(chart(100f, 100f, 500f, 250f) + chart(100f, 350f, 500f, 500f)).size)
    }

    @Test fun ornamentsAmongTheTextAreNone() {
        val text = (0 until 50).map { line(60f + it * 14f) }
        assertEquals(emptyList<PdfLineBox>(), find(List(60) { InkBox(60f + (it * 37) % 470, 60f + it * 11f, 66f + (it * 37) % 470, 66f + it * 11f, false) }, text))
    }

    @Test fun manyPathsAreGroupedQuickly() {
        val started = System.nanoTime()
        assertTrue(find(List(20_000) { InkBox(100f + it % 400, 100f + it / 100f, 101f + it % 400, 101f + it / 100f, false) }).size == 1)
        assertTrue("took ${(System.nanoTime() - started) / 1_000_000} ms", System.nanoTime() - started < 3_000_000_000)
    }
}
