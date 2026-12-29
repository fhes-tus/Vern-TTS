package com.veritas.reader.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.veritas.reader.ui.VeritasMotion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * The pages of an original in the original view: PDF pages, slides, EPUB chapters and Word pages (15 December 2026;
 * before, only PDFs had page effects and nothing could scroll). Side by side, they turn with the reader's page effect
 * (slide, page curl, light flip or none); with [scrolling] they sit one under the other in a list. Only the visible
 * page and its neighbours are composed. Zoom and pan belong to the host: while [zoomed], dragging pans instead.
 *
 * [page] draws one page; in a list it is given a modifier one screen tall, which pages that scroll inside themselves
 * (chapters, Word pages) need.
 */
@Composable
internal fun OriginalPages(
    pageIndex: Int,
    pageCount: Int,
    pageTurnStyle: String,
    reduceMotion: Boolean,
    scrolling: Boolean,
    zoomed: Boolean,
    onPageChanged: (Int) -> Unit,
    modifier: Modifier = Modifier,
    /** The back of a page while it curls. */
    paper: Color = MaterialTheme.colorScheme.background,
    /** The list of pages, for a host that moves it while [zoomed]; null when they turn. */
    onList: (LazyListState?) -> Unit = {},
    /** The page nearest to the middle, while they turn: before [onPageChanged], which waits until they rest. */
    onNearest: (Int) -> Unit = {},
    page: @Composable (index: Int, pageModifier: Modifier) -> Unit
) {
    val count = pageCount.coerceAtLeast(1)
    if (scrolling) {
        ScrollingPages(pageIndex, count, zoomed, onPageChanged, modifier, onList, page)
    } else {
        SideEffect { onList(null) }
        TurningPages(pageIndex, count, pageTurnStyle, reduceMotion, zoomed, onPageChanged, modifier, paper, onNearest) { index ->
            page(index, Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun TurningPages(
    pageIndex: Int,
    count: Int,
    pageTurnStyle: String,
    reduceMotion: Boolean,
    zoomed: Boolean,
    onPageChanged: (Int) -> Unit,
    modifier: Modifier,
    paper: Color,
    onNearest: (Int) -> Unit,
    page: @Composable (Int) -> Unit
) {
    val pager = rememberPagerState(initialPage = pageIndex.coerceIn(0, count - 1)) { count }
    val latestPage by rememberUpdatedState(pageIndex)
    val latestCallback by rememberUpdatedState(onPageChanged)
    val motion = !reduceMotion && pageTurnStyle != "none"
    val curl = motion && pageTurnStyle == "flip"
    val turnSpec = VeritasMotion.spatial<Float>()
    // The page curl follows the finger, as in the reader (CornerPageCurl.kt, owner 21 December 2026).
    val cornerCurl = rememberCornerCurlState(pager)
    val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
    // A page chosen elsewhere (the ‹ › buttons, contents, the voice moving on) turns with the effect when it is the next
    // or previous page; further jumps go straight there.
    val target = pageIndex.coerceIn(0, count - 1)
    // Keyed on the page alone: a page count that grows while the file is laid out must not pull at the reader's finger.
    LaunchedEffect(target) {
        if (pager.isScrollInProgress) {
            val before = pager.settledPage
            snapshotFlow { pager.isScrollInProgress }.first { !it }
            // The reader's own swipe led elsewhere, and is reported below.
            if (pager.settledPage != before) return@LaunchedEffect
        }
        if (pager.settledPage != target && pager.targetPage != target) {
            // A larger page was left at its side: the next one is there at once, at its own.
            if (zoomed) pager.scrollToPage(target)
            else if (curl && abs(target - pager.currentPage) == 1) cornerCurl.turn(target - pager.currentPage)
            else if (motion && abs(target - pager.currentPage) == 1) pager.animateScrollToPage(target, animationSpec = turnSpec)
            else pager.scrollToPage(target)
        }
    }
    LaunchedEffect(pager) {
        // Where the pages begin is no turn of the reader's: while they are still counted, a book opens at its first page for a moment.
        snapshotFlow { pager.settledPage to pager.isScrollInProgress }.drop(1).collect { (settled, moving) ->
            if (!moving && settled != latestPage) latestCallback(settled)
        }
    }
    val nearest by rememberUpdatedState(onNearest)
    LaunchedEffect(pager) { snapshotFlow { pager.currentPage }.collect { nearest(it) } }
    Box(modifier.fillMaxSize().cornerCurlGestures(cornerCurl, curl && !zoomed, rtl)) {
    HorizontalPager(pager, Modifier.fillMaxSize(),
        userScrollEnabled = !zoomed && !curl, beyondViewportPageCount = if (com.veritas.reader.AppMemory.lowRam && !curl) 0 else 1,
        pageSpacing = if (pageTurnStyle == "slide") 16.dp else 0.dp,
        flingBehavior = androidx.compose.foundation.pager.PagerDefaults.flingBehavior(pager,
            snapAnimationSpec = if (!motion) androidx.compose.animation.core.snap() else VeritasMotion.spatial())) { index ->
        if (curl) {
            CurlPage(cornerCurl, index) { page(index) }
        } else {
            Box(Modifier.fillMaxSize().graphicsLayer {
                if (motion && pageTurnStyle == "hinge" && pager.isScrollInProgress) {
                    val position = (pager.currentPage - index) + pager.currentPageOffsetFraction
                    translationX = position * size.width
                    rotationY = -position.coerceIn(-1f, 1f) * 90f
                    transformOrigin = TransformOrigin(if (position > 0f) 0f else 1f, .5f)
                    cameraDistance = 18f * density
                    shadowElevation = abs(position) * 10.dp.toPx()
                }
            }) {
                page(index)
            }
        }
    }
    if (curl) CornerCurlOverlay(cornerCurl, paper)
    }
}

@Composable
private fun ScrollingPages(
    pageIndex: Int,
    count: Int,
    zoomed: Boolean,
    onPageChanged: (Int) -> Unit,
    modifier: Modifier,
    onList: (LazyListState?) -> Unit,
    page: @Composable (Int, Modifier) -> Unit
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val screen = maxHeight
        val list = rememberLazyListState(initialFirstVisibleItemIndex = pageIndex.coerceIn(0, count - 1))
        SideEffect { onList(list) }
        val latestPage by rememberUpdatedState(pageIndex)
        val latestCallback by rememberUpdatedState(onPageChanged)
        val target = pageIndex.coerceIn(0, count - 1)
        val placing = remember { BooleanArray(1) }
        LaunchedEffect(target) {
            if (list.isScrollInProgress || list.pageInView() == target) return@LaunchedEffect
            placing[0] = true
            try { list.scrollToItem(target); repeat(2) { withFrameNanos { } } } finally { placing[0] = false }
        }
        LaunchedEffect(list) {
            // Only a scroll of the reader's turns the page. Pages that find their height, and the last ones, which cannot
            // reach the top, also bring another page under the middle of the screen.
            snapshotFlow { list.isScrollInProgress }.drop(1).collect { moving ->
                if (!moving && !placing[0]) list.pageInView().let { if (it != latestPage) latestCallback(it) }
            }
        }
        LazyColumn(Modifier.fillMaxSize().testTag("original-scroll-pages"), state = list, userScrollEnabled = !zoomed,
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(count, key = { it }) { index -> page(index, Modifier.fillMaxWidth().height(screen)) }
        }
    }
}

/** A PDF's pages side by side, as before the other kinds joined them (kept for the device tests). */
@Composable
internal fun OriginalPdfPager(
    source: com.veritas.reader.PdfPageSource,
    pageIndex: Int,
    pageCount: Int,
    currentBitmap: Bitmap?,
    settings: com.veritas.reader.ReaderSettings,
    zoom: Float,
    viewportWidthPx: Int,
    colorFilter: ColorFilter?,
    onPageChanged: (Int) -> Unit
) = OriginalPages(pageIndex, pageCount, settings.pageTurnStyle, settings.reduceMotion, scrolling = false, zoomed = zoom > 1.05f,
    onPageChanged = onPageChanged, modifier = Modifier.testTag("original-pdf-pager")) { page, pageModifier ->
    OriginalPdfPage(source, page, pageCount, page == pageIndex, false, zoom, viewportWidthPx, colorFilter, pageModifier)
}

/** The page under the middle of the screen. */
private fun LazyListState.pageInView(): Int {
    val info = layoutInfo
    val middle = (info.viewportStartOffset + info.viewportEndOffset) / 2
    return info.visibleItemsInfo.firstOrNull { it.offset <= middle && it.offset + it.size > middle }?.index
        ?: firstVisibleItemIndex
}

/** One PDF page of the original view, drawn at the width it is shown; the current page again, sharper, when zoomed. */
@Composable
internal fun OriginalPdfPage(
    source: com.veritas.reader.PdfPageSource,
    page: Int,
    pageCount: Int,
    isCurrent: Boolean,
    scrolling: Boolean,
    zoom: Float,
    viewportWidthPx: Int,
    colorFilter: ColorFilter?,
    modifier: Modifier,
    /** Set in dark tones: tells where the pictures of the page are. */
    marks: com.veritas.reader.PdfPageChars? = null
) {
    val places by produceState<List<com.veritas.reader.PictureBox>?>(null, marks, page) {
        value = marks?.let { withContext(Dispatchers.IO) { it.pictures(page) } }
    }
    val baseWidth = com.veritas.reader.PdfRenderWidth.forView(viewportWidthPx)
    val sharpWidth = if (isCurrent) com.veritas.reader.PdfRenderWidth.forView(viewportWidthPx, zoom) else baseWidth
    val rendered by produceState<Result<Bitmap>?>(null, source, page, baseWidth) {
        value = withContext(Dispatchers.IO) {
            runCatching { source.render(page, baseWidth) }.also {
                it.exceptionOrNull()?.let { error -> if (error is kotlinx.coroutines.CancellationException) throw error }
            }
        }
    }
    val sharp by produceState<Bitmap?>(null, source, page, sharpWidth) {
        value = if (sharpWidth == baseWidth) null else withContext(Dispatchers.IO) { runCatching { source.render(page, sharpWidth) }.getOrNull() }
    }
    val image = sharp ?: rendered?.getOrNull()
    // In a list a page takes its own height, so pages follow each other without gaps; until it is drawn, that of the page drawn last.
    val own = image?.takeIf { it.height > 0 }?.let { it.width.toFloat() / it.height }
    SideEffect { if (own != null) source.lastRatio = own }
    val ratio = own ?: source.lastRatio
    val shape = if (scrolling && ratio != null) Modifier.fillMaxWidth().aspectRatio(ratio)
        else modifier
    Box(shape, contentAlignment = Alignment.Center) {
        if (image != null) RealPageImage(image, "Original PDF page ${page + 1} of $pageCount", colorFilter, if (marks == null) null else places.orEmpty(), Modifier.fillMaxSize())
        else if (rendered?.isFailure == true) Text(menuString(com.veritas.reader.R.string.ui_could_not_render_this_page_use_page_navigation_to_try_again))
        else CircularProgressIndicator()
    }
}
