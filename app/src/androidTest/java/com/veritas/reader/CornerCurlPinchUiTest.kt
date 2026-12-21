package com.veritas.reader

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.veritas.reader.ui.screens.CornerCurlOverlay
import com.veritas.reader.ui.screens.CurlPage
import com.veritas.reader.ui.screens.cornerCurlGestures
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
}
