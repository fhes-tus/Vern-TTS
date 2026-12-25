package com.veritas.reader

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import com.veritas.reader.ui.screens.CornerCurlOverlay
import com.veritas.reader.ui.screens.CurlPage
import com.veritas.reader.ui.screens.OriginalPages
import com.veritas.reader.ui.screens.cornerCurlGestures
import com.veritas.reader.ui.screens.movesUnderPageCurl
import com.veritas.reader.ui.screens.readerFontPinch
import com.veritas.reader.ui.screens.rememberCornerCurlState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Pinch to change the text size with the page curl on (owner, 21 December 2026: pinch did nothing). */
class CornerCurlPinchUiTest {
    @get:Rule val rule = createComposeRule()

    private fun setUp(onSize: (Int) -> Unit, sizeNow: () -> Int, pinching: (Boolean) -> Unit, pinchNow: () -> Boolean): () -> PagerState {
        lateinit var pager: PagerState
        rule.setContent {
            pager = rememberPagerState(initialPage = 1, pageCount = { 3 })
            val curl = rememberCornerCurlState(pager)
            MaterialTheme {
                Box(Modifier.fillMaxSize().cornerCurlGestures(curl, true, rtl = false)) {
                    HorizontalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = false, pageSpacing = 0.dp, beyondViewportPageCount = 1) { page ->
                        CurlPage(curl, page) {
                            Box(Modifier.fillMaxSize().testTag("page-$page").readerFontPinch(sizeNow(), onSize, pinching)) {
                                androidx.compose.ui.viewinterop.AndroidView(factory = { context -> android.widget.TextView(context).apply {
                                    text = ("Page $page text that can be selected and pinched.\n\n").repeat(30)
                                    setTextIsSelectable(true)
                                } }, update = { it.textSize = sizeNow().toFloat() }, modifier = Modifier.fillMaxSize())
                            }
                        }
                    }
                    CornerCurlOverlay(curl, Color.White)
                }
            }
        }
        return { pager }
    }

    @Test fun pinchWithBothFingersTogetherGrowsTheText() {
        var size by mutableStateOf(18)
        var pinching by mutableStateOf(false)
        val pager = setUp({ size = it }, { size }, { pinching = it }, { pinching })
        rule.onNodeWithTag("page-1").performTouchInput {
            down(0, Offset(centerX - 80f, centerY)); down(1, Offset(centerX + 80f, centerY))
            moveTo(0, Offset(centerX - 140f, centerY)); moveTo(1, Offset(centerX + 140f, centerY))
            moveTo(0, Offset(centerX - 200f, centerY)); moveTo(1, Offset(centerX + 200f, centerY))
            up(0); up(1)
        }
        rule.runOnIdle { assertTrue("text grew: $size", size > 18); assertEquals(1, pager().currentPage) }
    }

    @Test fun pinchWhereOneFingerSlidesFirstStillGrowsTheText() {
        var size by mutableStateOf(18)
        var pinching by mutableStateOf(false)
        var sawPinch = false
        val pager = setUp({ size = it }, { size }, { pinching = it; if (it) sawPinch = true }, { pinching })
        rule.onNodeWithTag("page-1").performTouchInput {
            down(0, Offset(centerX - 40f, centerY))
            // A real hand: the first finger drifts sideways past the touch slop before the second lands.
            moveTo(0, Offset(centerX - 80f, centerY)); moveTo(0, Offset(centerX - 100f, centerY))
            down(1, Offset(centerX + 60f, centerY))
            moveTo(0, Offset(centerX - 160f, centerY)); moveTo(1, Offset(centerX + 140f, centerY))
            moveTo(0, Offset(centerX - 220f, centerY)); moveTo(1, Offset(centerX + 220f, centerY))
            up(0); up(1)
        }
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(1_000)
        rule.runOnIdle { assertTrue("text grew: $size, pinch seen: $sawPinch", size > 18); assertEquals(1, pager().currentPage) }
    }

    /** Owner, 24 December 2026: with the curl on, a wide table could not be moved sideways. */
    @Test fun aWideTableMovesUntilItsEndAndThenThePageTurns() {
        lateinit var pager: PagerState
        val tables = List(3) { ScrollState(0) }
        rule.setContent {
            pager = rememberPagerState(initialPage = 1, pageCount = { 3 })
            val curl = rememberCornerCurlState(pager)
            Box(Modifier.fillMaxSize().cornerCurlGestures(curl, true, rtl = false)) {
                HorizontalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = false, beyondViewportPageCount = 1) { page ->
                    CurlPage(curl, page) {
                        Column(Modifier.fillMaxSize()) {
                            Box(Modifier.fillMaxWidth().testTag("table-$page").movesUnderPageCurl(tables[page]).horizontalScroll(tables[page])) { Spacer(Modifier.size(1500.dp, 200.dp)) }
                            Box(Modifier.fillMaxSize().testTag("text-$page"))
                        }
                    }
                }
                CornerCurlOverlay(curl, Color.White)
            }
        }
        fun swipe(tag: String, left: Boolean) {
            rule.onNodeWithTag(tag).performTouchInput { if (left) swipeLeft() else swipeRight() }
            rule.waitForIdle()
        }
        swipe("table-1", left = true)
        rule.runOnIdle { assertTrue("the table moved", tables[1].value > 0); assertEquals(1, pager.currentPage) }
        rule.runOnIdle { tables[1].dispatchRawDelta(100_000f) }
        val end = tables[1].maxValue
        swipe("table-1", left = true)
        rule.runOnIdle { assertEquals(2, pager.currentPage); assertEquals(end, tables[1].value) }
        // The next table is at its beginning, so the page turns back; the first one still has a way to go back.
        swipe("table-2", left = false)
        rule.runOnIdle { assertEquals(1, pager.currentPage); assertEquals(0, tables[2].value) }
        swipe("table-1", left = false)
        rule.runOnIdle { assertEquals(1, pager.currentPage); assertTrue(tables[1].value < end) }
        swipe("text-1", left = true)
        rule.runOnIdle { assertEquals(2, pager.currentPage) }
    }

    private fun pages(at: Int, turned: MutableList<Int>, onTap: () -> Unit) = rule.setContent {
        OriginalPages(at, 5, "flip", false, false, false, { turned += it }) { page, _ ->
            Box(Modifier.fillMaxSize().testTag("page-$page").pointerInput(Unit) { detectTapGestures { onTap() } })
        }
    }

    @Test
    fun aQuickSwipeSeenOnlyAtItsStartAndItsEndTurnsThePage() {
        val turned = mutableListOf<Int>()
        pages(2, turned) {}
        rule.onNodeWithTag("page-2").performTouchInput {
            down(Offset(width * .85f, centerY)); advanceEventTime(16)
            moveTo(0, Offset(width * .78f, centerY)); advanceEventTime(180)
            updatePointerTo(0, Offset(width * .15f, centerY)); up()
        }
        rule.runOnIdle { assertEquals(listOf(3), turned) }
    }

    @Test
    fun aSwipePastTheFirstPageIsNoTap() {
        val turned = mutableListOf<Int>()
        var taps = 0
        pages(0, turned) { taps++ }
        rule.onNodeWithTag("page-0").performTouchInput { swipe(Offset(width * .2f, centerY), Offset(width * .8f, centerY), 200) }
        rule.runOnIdle { assertEquals(0, taps); assertEquals(emptyList<Int>(), turned) }
        rule.onNodeWithTag("page-0").performTouchInput { click() }
        rule.runOnIdle { assertEquals(1, taps) }
    }
}
