package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Test

/** Where the cells of a table with merged cells stand, without drawing any. */
class ReaderTableGridTest {
    private fun rows(vararg rows: String) = rows.map { it.split(',') }
    private fun cells(rows: List<List<String>>, vararg spans: TableSpan) =
        ReaderTableRules.grid(rows, spans.toList()).flatten().joinToString(" ") { "${it.row},${it.column}:${it.down}x${it.across}" }

    @Test fun coveredCellsAreNotDrawn() =
        assertEquals("0,0:2x2 0,2:1x1 1,2:1x1 2,0:1x1 2,1:1x1 2,2:1x1", cells(rows("A,,B", ",,C", "D,E,F"), TableSpan(0, 0, 2, 2)))

    @Test fun aMergeThatHidesWordsIsNotMade() = assertEquals("0,0:1x1 0,1:1x1", cells(rows("A,B"), TableSpan(0, 0, 1, 2)))

    @Test fun twoMergesNeverShareACell() =
        assertEquals("0,0:2x1 0,1:1x1 1,1:1x1", cells(rows("A,B", ","), TableSpan(0, 0, 2, 1), TableSpan(1, 0, 1, 2)))

    @Test fun aMergeOutsideTheTableIsNotMade() = assertEquals("0,0:1x1 0,1:1x1",
        cells(rows("A,"), TableSpan(0, 0, 2, 1), TableSpan(0, 1, 1, 2), TableSpan(-1, 0, 2, 1), TableSpan(0, 0, 1, Int.MAX_VALUE), TableSpan(5, 5, 1, 1), TableSpan(0, 0, 0, 2)))

    @Test fun rowsOfOneMergeAreDrawnTogether() = assertEquals(listOf(0..0, 1..3, 4..4),
        ReaderTableRules.runs(ReaderTableRules.grid(rows("a,b", "c,d", ",e", "f,", "g,h"), listOf(TableSpan(1, 0, 2, 1), TableSpan(2, 1, 2, 1)))))

    @Test fun aVeryTallMergeIsDrawnRowByRow() {
        val rows = List(500) { listOf(if (it == 0) "Region" else "", "$it") }
        assertEquals(500, ReaderTableRules.runs(ReaderTableRules.grid(rows, listOf(TableSpan(0, 0, 500, 1)))).size)
        // Merges that reach into each other tie rows too.
        val chain = List(500) { listOf("", "", "x") }
        val spans = (0 until 490 step 5).map { TableSpan(it, it / 5 % 2, 8, 1) }
        assertEquals(1, ReaderTableRules.runs(ReaderTableRules.grid(chain, spans)).maxOf { it.count() })
    }

    @Test fun aTallCellStretchesItsLastRow() {
        val cells = listOf(TableSpan(3, 0, 2, 1) to 100, TableSpan(3, 1, 1, 1) to 30, TableSpan(4, 1, 1, 1) to 20)
        assertEquals(listOf(30, 69), ReaderTableRules.rowHeights(3..4, cells, line = 1).toList())
        assertEquals(listOf(30, 20), ReaderTableRules.rowHeights(3..4, cells.map { (cell, height) -> cell to minOf(height, 30) }, line = 1).toList())
    }

    private fun widths(available: Float, shares: List<Int>, vararg rows: String) =
        ReaderTableRules.columnWidths(rows(*rows), available, 40f, 200f, shares) { it.length * 10f }.map { it.toInt() }

    @Test fun columnsKeepTheProportionsOfTheDocument() = assertEquals(listOf(60, 180, 60), widths(300f, listOf(200, 600, 200), "ab,cd,ef"))
    @Test fun aNarrowColumnStillHoldsItsLongestWord() = assertEquals(listOf(100, 100, 100), widths(300f, listOf(10, 495, 495), "wonderland is,cd,ef"))
    @Test fun aWideTableIsStillScrolled() = assertEquals(listOf(100, 200, 200), widths(300f, listOf(100, 450, 450), "aaaaa aaaaaaaaaa,${"b ".repeat(20)},${"c ".repeat(20)}"))
    @Test fun aLineOfChineseIsNotOneWord() = assertEquals(listOf(60, 240), widths(300f, listOf(200, 800), "${"表".repeat(12)},x"))
    private fun fitted(available: Float, shares: List<Int>, vararg rows: String) =
        ReaderTableRules.fitted(rows(*rows), available, 70f, shares) { it.length * 10f }?.map { it.toInt() }

    @Test fun aTableThatCanBeReadTakesTheWidthOfThePage() =
        assertEquals(listOf(30, 220, 50, 60), fitted(360f, listOf(61, 690, 113, 136), "NO.,TARGETS,MARKS,STATUS", "1,${"word ".repeat(80)},5,"))
    @Test fun aTableWithTooManyLongTextsIsNotSqueezed() =
        assertEquals(null, fitted(360f, List(6) { 160 }, List(6) { "word ".repeat(20) }.joinToString(",")))
    @Test fun wordsAreNotBrokenToFit() = assertEquals(null, fitted(100f, listOf(500, 500), "abcdef,abcdef"))

    @Test fun widthsForOtherColumnsAreLeftOut() = assertEquals(listOf(150, 150), widths(300f, listOf(900, 50, 50), "abcd,efgh"))
}
