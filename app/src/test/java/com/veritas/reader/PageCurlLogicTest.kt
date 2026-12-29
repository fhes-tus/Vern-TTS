package com.veritas.reader

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.veritas.reader.ui.screens.CurlDragAxis
import com.veritas.reader.ui.screens.PageCurlFold
import com.veritas.reader.ui.screens.SidewaysArea
import com.veritas.reader.ui.screens.curlDragAxis
import com.veritas.reader.ui.screens.movesSidewaysArea
import org.junit.Assert.*
import org.junit.Test

class PageCurlLogicTest {
    @Test fun verticalDriftDoesNotBecomeAHorizontalPageTurn() {
        assertEquals(CurlDragAxis.Undecided, curlDragAxis(Offset(6f, 3f), 8f))
        assertEquals(CurlDragAxis.Vertical, curlDragAxis(Offset(12f, 36f), 8f))
        assertEquals(CurlDragAxis.Vertical, curlDragAxis(Offset(28f, 24f), 8f))
        assertEquals(CurlDragAxis.Horizontal, curlDragAxis(Offset(-34f, 9f), 8f))
        assertEquals(CurlDragAxis.Horizontal, curlDragAxis(Offset(34f, 9f), 8f))
    }

    @Test fun theFrontEdgeRecedesContinuouslyAndRevealsTheNextPage() {
        for (width in listOf(1f, 360f, 1080f)) {
            val folds = (0..100).map { PageCurlFold.at(width, it / 100f) }
            assertEquals(width, folds.first().edge, 0f)
            assertEquals(0f, folds.last().edge, 0f)
            assertTrue(PageCurlFold.at(width, .01f).radius < width * .0002f)
            assertTrue(PageCurlFold.at(width, .99f).radius < width * .0002f)
            assertTrue(folds.zipWithNext().all { (a, b) -> b.edge <= a.edge })
            assertTrue(folds.all { it.edge >= it.spine && it.sourceEdge <= width + .01f })
            assertTrue(folds[75].edge < width * .4f)
        }
    }

    @Test fun aDragOnAWideTableIsTheTablesUntilItsEnd() {
        val table = Rect(20f, 300f, 340f, 600f)
        val on = Offset(200f, 400f)
        val beside = Offset(200f, 200f)
        fun moves(down: Offset, bookX: Float, back: Boolean, forward: Boolean) = movesSidewaysArea(down, bookX, listOf(SidewaysArea(Rect.Zero, true, true), SidewaysArea(table, back, forward)))
        // In the middle of the table both ways are its own.
        assertTrue(moves(on, -20f, back = true, forward = true))
        assertTrue(moves(on, 20f, back = true, forward = true))
        // At an end the page turns that way, and only that way.
        assertFalse(moves(on, -20f, back = true, forward = false))
        assertTrue(moves(on, 20f, back = true, forward = false))
        assertFalse(moves(on, 20f, back = false, forward = true))
        assertTrue(moves(on, -20f, back = false, forward = true))
        // A table that fits, a finger beside it, and a table on a page that is not in sight.
        assertFalse(moves(on, -20f, back = false, forward = false))
        assertFalse(moves(beside, -20f, back = true, forward = true))
        assertFalse(movesSidewaysArea(Offset.Zero, -20f, listOf(SidewaysArea(Rect.Zero, true, true))))
        // Right to left: a finger that goes right reads onwards, and the table's end is on the left.
        val fingerX = 20f
        assertTrue(moves(on, -fingerX, back = false, forward = true))
        assertFalse(moves(on, -fingerX, back = true, forward = false))
    }
}
