package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Test

class SlideBuildUpsTest {
    private fun part(content: String, left: Float = .1f, top: Float = content.hashCode().and(7) / 10f) = SlidePart(SlideBox(left, top, left + .3f, top + .1f), content)
    private val a = part("A"); private val b = part("B"); private val c = part("C"); private val x = part("X")

    @Test fun aSlideThatGrowsIsOneRun() {
        assertEquals(listOf(0..2), SlideBuildUps.runs(listOf(listOf(a), listOf(a, b), listOf(c, a, b))))
    }

    @Test fun otherSlidesStayApart() {
        assertEquals("B is gone", listOf(0..0, 1..1), SlideBuildUps.runs(listOf(listOf(a, b), listOf(a, c))))
        assertEquals("nothing was added", listOf(0..0, 1..1), SlideBuildUps.runs(listOf(listOf(a, b), listOf(a, b))))
        assertEquals("moved", listOf(0..0, 1..1), SlideBuildUps.runs(listOf(listOf(a), listOf(a.copy(box = SlideBox(.13f, a.box.top, .43f, a.box.bottom)), b))))
        assertEquals("only neighbours count", listOf(0..0, 1..1, 2..2), SlideBuildUps.runs(listOf(listOf(a), listOf(x), listOf(a, b))))
        assertEquals("an empty slide starts nothing", listOf(0..0, 1..1), SlideBuildUps.runs(listOf(emptyList(), listOf(a))))
        assertEquals("a repeated part must repeat", listOf(0..0, 1..1), SlideBuildUps.runs(listOf(listOf(a, a), listOf(a, b, c))))
    }
}
