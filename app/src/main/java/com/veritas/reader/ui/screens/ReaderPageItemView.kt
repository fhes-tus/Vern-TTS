package com.veritas.reader.ui.screens

import com.veritas.reader.readerTextFontId
import com.veritas.reader.isWarmPaper

import android.annotation.SuppressLint
import android.graphics.Paint
import android.view.GestureDetector
import android.view.MotionEvent
import android.widget.TextView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.DialogProperties
import com.veritas.reader.VernDialog as Dialog
import com.veritas.reader.AnnotationPill
import com.veritas.reader.AnnotationType
import com.veritas.reader.CoverExtractor
import com.veritas.reader.DocumentPageImageLoader
import com.veritas.reader.DocumentRepository
import com.veritas.reader.InlineIllustrationPlanner
import com.veritas.reader.PaperToneMode
import com.veritas.reader.PlaybackStateStore
import com.veritas.reader.ReaderAnnotation
import com.veritas.reader.ReaderDocument
import com.veritas.reader.ReaderPart
import com.veritas.reader.ReaderPartSentenceRange
import com.veritas.reader.ReaderSettings
import com.veritas.reader.ReaderTextModel
import com.veritas.reader.getCanvasColors
import com.veritas.reader.ui.OnboardingController
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.gestures.animateScrollBy
import com.veritas.reader.ui.kit.Card
import com.veritas.reader.ui.kit.Surface
import com.veritas.reader.ui.kit.VernMaterial

@SuppressLint("WrongConstant")
private fun TextView.useJustifiedText() {
    // Justified like a printed book (owner, 21 December 2026; it was left-aligned before). Inter-word justification
    // only widens spaces, so the line breaks, and therefore the pages, stay the same as the left-aligned measure.
    justificationMode = android.text.Layout.JUSTIFICATION_MODE_INTER_WORD
}

private class TextViewHolder(
    var touchInProgress: Boolean = false,
    var renderedPage: Any? = null,
    var presentationSpans: List<Any> = emptyList(),
    var fontSizeSp: Int = -1,
    var extraSpacingPx: Float = -1f,
    var lineMultiplier: Float = -1f,
    var textColor: Int = 0,
    var uiFontId: String? = null,
    var targetWeight: Int = -1,
    var onToggleBars: () -> Unit = {},
    var onSentenceDoubleTap: (Int) -> Unit = {},
    var onSentenceTap: ((Int) -> Unit)? = null,
    var isCollapsible: Boolean = false,
    var part: ReaderPart? = null,
    var haptics: androidx.compose.ui.hapticfeedback.HapticFeedback? = null,
    var detector: GestureDetector? = null
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReaderPageItemView(
    pageIndex: Int,
    pageItems: List<ReaderPageItem>,
    document: ReaderDocument,
    currentIndex: Int,
    currentPageNumber: Int,
    isPlaying: Boolean,
    feedbackSentenceIndex: Int?,
    annotations: List<ReaderAnnotation>,
    searchMatches: List<Int>,
    searchCursor: Int,
    state: ReaderScreenState,
    readerSettings: ReaderSettings,
    pagerState: androidx.compose.foundation.pager.PagerState,
    twoPages: Boolean = false,
    selectedTextView: TextView?,
    /** Text is selected, or being selected: the page stays where the reader put it, even while the voice moves on. */
    holdPage: Boolean,
    readerModel: ReaderTextModel,
    isCollapsible: Boolean,
    bottomBarVisible: Boolean,
    onToggleBars: () -> Unit,
    onHideBars: () -> Unit,
    onSentenceClick: (Int) -> Unit,
    onSentenceDoubleTap: (Int) -> Unit,
    onSentenceLongPress: (Int) -> Unit,
    onToggleBookmark: (Int) -> Unit,
    onEditNotes: (List<Int>) -> Unit,
    onTranslateSelection: (ReaderTextSelection) -> Unit,
    onCopySelection: (String) -> Unit,
    onDefineSelection: (ReaderTextSelection) -> Unit,
    onShareSelection: (String) -> Unit,
    onEditSpeechSelection: (String) -> Unit,
    onEditExtractedSelection: (ReaderTextSelection) -> Unit,
    onAskAiSelection: (String) -> Unit,
    onReadSelection: (String) -> Unit,
    onSearchTriggered: (String) -> Unit,
    onSelectionChanged: (ReaderTextSelection?) -> Unit,
    onTextViewBound: (TextView?) -> Unit,
    onOpenColorPalette: (List<Int>) -> Unit,
    onOpenShareToAi: (ReaderTextSelection?, Boolean) -> Unit,
    onFontSizeChange: (Int) -> Unit = {},
    onPinchChanged: (Boolean) -> Unit = {},
    continuous: Boolean = false,
    onActiveOffset: (Int) -> Unit = {},
    onSentenceOffsets: (Map<Int, Int>) -> Unit = {},
    selectedSentences: IntRange? = null,
    /** Set while the reader is asked for the last sentence of a selection: any tap on the page answers. */
    onSentenceTap: ((Int) -> Unit)? = null,
    onSelectToHere: (IntRange) -> Unit = {},
    /** Top and bottom of the part of the page that can be seen, in the window. */
    readingArea: () -> Pair<Float, Float> = { 0f to 0f },
    onScrollPages: (Float) -> Unit = {}
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    androidx.compose.ui.platform.LocalDensity.current

    val pageItem = pageItems.getOrNull(pageIndex)
    if (pageItem == null) {
        Box(
            modifier = Modifier.then(if (continuous) Modifier.fillMaxWidth() else Modifier.fillMaxSize()),
            contentAlignment = Alignment.Center
        ) {
            Text(
                com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_page_not_found),
                style = MaterialTheme.typography.bodyMedium
            )
        }
    } else {
        val pageNumber = pageItem.pageNumber
        val part = remember(pageItem) { pageItem.toReaderPart(pageIndex) }

        val docRepository = remember(context) {
            DocumentRepository(context.applicationContext)
        }
        var pageMedia by remember(document.id, pageNumber) {
            mutableStateOf(
                DocumentPageImageLoader.getCachedPageMedia(document.id.orEmpty(), pageNumber)
                    ?: com.veritas.reader.DocumentPageMedia(emptyList())
            )
        }
        val pageBitmaps = pageMedia.bitmaps
        var inlineFollowingTexts by remember(document.id, pageNumber) { mutableStateOf(pageMedia.followingTexts) }
        var pageMediaReady by remember(document.id, pageNumber) {
            mutableStateOf(DocumentPageImageLoader.getCachedPageImages(document.id.orEmpty(), pageNumber) != null)
        }
        LaunchedEffect(document.id, pageNumber) {
            if (!pageMediaReady) {
                try {
                    coroutineScope {
                        val loading = async { DocumentPageImageLoader.loadPageMedia(context, docRepository, document.id.orEmpty(), pageNumber) }
                        val early = kotlinx.coroutines.withTimeoutOrNull(300L) { loading.await() }
                        if (early != null) {
                            pageMedia = early
                            inlineFollowingTexts = early.followingTexts
                        }
                        pageMediaReady = true
                        if (early == null) pageMedia = loading.await()
                    }
                } finally {
                    pageMediaReady = true
                }
            }
        }

        val paperTone = PaperToneMode.fromString(readerSettings.paperToneMode)
        val (canvasBg, canvasTextColor) = getCanvasColors(paperTone)
        val paperAccent = com.veritas.reader.readableDocumentInk(MaterialTheme.colorScheme.primary, canvasBg)

        val sentenceBackground = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
        val highlightBackground = MaterialTheme.colorScheme.tertiaryContainer
        val feedbackBackground = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.18f)
        val textColor = canvasTextColor.toArgb()

        val activeSentenceColor = sentenceBackground.toArgb()
        val highlightColor = highlightBackground.toArgb()
        val feedbackColor = feedbackBackground.toArgb()
        // Search matches stay amber, as readers expect, but follow the paper: solid on light paper, see-through on
        // dark paper so its light text stays readable (they were fixed yellows on every paper).
        val darkPaper = canvasBg.luminance() < .4f
        val searchMatchColor = (if (darkPaper) Color(0xFFFFC107).copy(alpha = .30f) else Color(0xFFFFD54F).copy(alpha = .65f)).toArgb()
        val activeSearchMatchColor = (if (darkPaper) Color(0xFFFFB300).copy(alpha = .55f) else Color(0xFFFFB300)).toArgb()

        val bookmarkedSentenceIndexes = remember(annotations) {
            annotations
                .filter { it.type == AnnotationType.BOOKMARK }
                .map { it.chunkIndex }
                .toSet()
        }
        val bookmarkedSentences = remember(annotations) {
            annotations
                .filter { it.type == AnnotationType.BOOKMARK }
                .associate { it.chunkIndex to (it.highlightColor ?: "#FFE082") }
        }
        val bookmarked =
            annotations.any { it.type == AnnotationType.BOOKMARK && it.chunkIndex in part.sentenceStartIndex until part.sentenceEndIndexExclusive }
        val note =
            annotations.firstOrNull { it.type == AnnotationType.NOTE && it.chunkIndex == currentIndex }

        val imageAnchors = remember(part, inlineFollowingTexts) {
            InlineIllustrationPlanner.anchors(part, inlineFollowingTexts)
        }
        val placedImageIndexes = imageAnchors.map { it.imageIndex }.toSet()
        val unplacedBitmaps = pageBitmaps.filterIndexed { index, _ -> index !in placedImageIndexes }.filterNotNull()

        val layoutDirection = LocalLayoutDirection.current
        val horizontalCutoutValues = WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal).asPaddingValues()
        val startCutoutPad = horizontalCutoutValues.calculateLeftPadding(layoutDirection)
        val endCutoutPad = horizontalCutoutValues.calculateRightPadding(layoutDirection)
        val topSafeValues = WindowInsets.statusBars.union(WindowInsets.displayCutout.only(WindowInsetsSides.Top)).asPaddingValues()
        val topCutoutClearance = topSafeValues.calculateTopPadding()
        val bottomNavInset = WindowInsets.navigationBarsIgnoringVisibility.asPaddingValues().calculateBottomPadding()
        // Keep the end of the scroll range fixed when a swipe hides the player and system bars.
        val floatingPlayerClearance = bottomNavInset + 84.dp

        val latestToggleBars by rememberUpdatedState(onToggleBars)
        // Full-bleed edge-to-edge rectangular page: 0.dp outer margins, RectangleShape (0.dp radius),
        // no border, no shadow/elevation, and no decorative spine overlay.
        Box(
            modifier = Modifier
                .then(if (continuous) Modifier.fillMaxWidth() else Modifier.fillMaxSize())
                .pointerInput(isCollapsible) {
                    if (!isCollapsible) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        val origin = down.position
                        var eligible = true
                        var released = false
                        do {
                            val event = awaitPointerEvent(PointerEventPass.Final)
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (event.changes.size > 1 || change == null) eligible = false
                            if (change != null) {
                                if (change.isConsumed || (change.position - origin).getDistance() > viewConfiguration.touchSlop ||
                                    change.uptimeMillis - down.uptimeMillis >= viewConfiguration.longPressTimeoutMillis
                                ) {
                                    eligible = false
                                }
                                released = !change.pressed
                            }
                        } while (event.changes.any { it.pressed })
                        if (eligible && released) latestToggleBars()
                    }
                }
                .readerFontPinch(readerSettings.fontSizeSp, onFontSizeChange, onPinchChanged)
        ) {
            Surface(
                modifier = Modifier
                    .then(if (continuous) Modifier.fillMaxWidth() else Modifier.fillMaxSize())
                    .testTag("reader-paper-$pageNumber"),
                shape = RectangleShape,
                color = canvasBg,
                border = null,
                shadowElevation = 0.dp
            ) {
                BoxWithConstraints(
                    modifier = Modifier
                        .then(if (continuous) Modifier.fillMaxWidth() else Modifier.fillMaxSize())
                        // Continuous scroll has no page edges, so only the grain repeats there.
                        .paperTexture(paperTone, pageEdges = !continuous),
                    contentAlignment = Alignment.TopCenter
                ) {
                    // Modest responsive inner horizontal gutters (~20.dp on phones, respecting horizontal cutouts).
                    // On very wide displays (tablets/desktops), apply a comfortable max reading line width
                    // scaled with the user's chosen fontSizeSp without making phone landscape columns narrow.
                    val baseInnerHorizontalPad = 20.dp
                    val startPad = baseInnerHorizontalPad + startCutoutPad
                    val endPad = baseInnerHorizontalPad + endCutoutPad
                    val availableInnerWidth = (maxWidth - startPad - endPad).coerceAtLeast(240.dp)
                    val strategicMaxLineWidth = (readerSettings.fontSizeSp * 44).coerceIn(720, 1040).dp
                    val topHeaderClearance = if (!continuous && !bottomBarVisible && isCollapsible) {
                        topCutoutClearance.coerceAtLeast(8.dp)
                    } else {
                        8.dp
                    }

                    Column(
                        modifier = Modifier
                            .then(if (continuous) Modifier.fillMaxWidth() else Modifier.fillMaxSize())
                            .padding(
                                start = startPad,
                                end = endPad,
                                top = topHeaderClearance,
                                bottom = 0.dp
                            )
                            .then(
                                if (availableInnerWidth > strategicMaxLineWidth) {
                                    Modifier.widthIn(max = strategicMaxLineWidth)
                                } else {
                                    Modifier
                                }
                            )
                    ) {
                        // Page Top Header Strip (Book title & page number inside the reading surface, tappable to toggle bars)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {
                                    if (isCollapsible) onToggleBars()
                                },
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = document.title,
                                style = MaterialTheme.typography.labelSmall,
                                color = canvasTextColor.copy(alpha = 0.7f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 8.dp)
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (bookmarked) {
                                    AnnotationPill(
                                        Icons.Filled.Bookmark,
                                        com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.l10n_bookmarked)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                }
                                if (readerSettings.showSectionNumbers) Text(
                                    text = com.veritas.reader.ui.screens.menuString(
                                        com.veritas.reader.R.string.l10n_dynamic_150,
                                        com.veritas.reader.ui.screens.localizedUiValue(pageNumber),
                                        com.veritas.reader.ui.screens.localizedUiValue(pageItems.size)
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = VernMaterial.ink(if (paperTone.isWarmPaper) Color(0xFF6D4C41) else paperAccent))
                            }
                        }

                        Spacer(Modifier.height(12.dp))

                        // Scrollable content on page
                        val pageScrollState = rememberScrollState()
                        val pageEdgeStretch = if (continuous) null else rememberReaderEdgeStretch()
                        val pageDragged by pageScrollState.interactionSource.collectIsDraggedAsState()
                        val latestHideBars by rememberUpdatedState(onHideBars)
                        LaunchedEffect(pageScrollState, pagerState, pageIndex, isCollapsible) {
                            if (!isCollapsible || continuous) return@LaunchedEffect
                            // Automatic sentence following also scrolls this column.
                            // It must not undo a tap that just revealed the controls.
                            snapshotFlow {
                                pageDragged && pageScrollState.value > 60 && pagerState.currentPage == leftPage(pageIndex, twoPages)
                            }.collect { hide -> if (hide) latestHideBars() }
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(if (continuous) Modifier else Modifier.weight(1f))
                                .testTag("reader-page-scroll-$pageNumber")
                                .then(if (continuous) Modifier else Modifier.verticalScroll(pageScrollState, overscrollEffect = pageEdgeStretch))
                                .padding(bottom = floatingPlayerClearance)
                        ) pageContent@{
                            if (!pageMediaReady) {
                                Text(
                                    com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_preparing_page_illustrations),
                                    color = canvasTextColor,
                                    modifier = Modifier.padding(vertical = 24.dp)
                                )
                                return@pageContent
                            }
                            if (pageItem.text.isBlank()) {
                                Text(
                                    text = if (document.partial) {
                                        com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_only_part_of_this_document_has_been_extracted_no_text_is_availabl)
                                    } else {
                                        com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_no_readable_text_was_extracted_for_this_page)
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = canvasTextColor.copy(alpha = 0.7f),
                                    modifier = Modifier.padding(vertical = 24.dp)
                                )
                            }
                            if (pageNumber == 1) {
                                val coverFile = remember(document.id) { CoverExtractor.coverFile(context, document.id.orEmpty()) }
                                // Read and decoded off the main thread, at display size, not full size while drawing.
                                val coverBitmap = androidx.compose.runtime.produceState<android.graphics.Bitmap?>(null, coverFile, document.id, document.title) {
                                    value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { coverFile?.takeIf { it.exists() }?.let { file ->
                                        com.veritas.reader.BookCoverLoader.decodeLarge { file.inputStream() }
                                    } ?: run {
                                        val classic = CURATED_CLASSICS.firstOrNull { c ->
                                            document.title.contains(c.title, ignoreCase = true) ||
                                                (document.id?.contains(c.id, ignoreCase = true) == true)
                                        }
                                        if (classic != null) {
                                            com.veritas.reader.BookCoverLoader.decodeLarge { context.assets.open("covers/${classic.id}.jpg") }
                                        } else if (document.title.contains("Who Moved My Cheese", ignoreCase = true)) {
                                            com.veritas.reader.BookCoverLoader.decodeLarge { context.assets.open("covers/who_moved_my_cheese.jpg") }
                                        } else null
                                    } }
                                }.value
                                if (coverBitmap != null) {
                                    var coverExpanded by remember { mutableStateOf(false) }
                                    if (coverExpanded) {
                                        ReaderImageViewerDialog(bitmap = coverBitmap, onDismiss = { coverExpanded = false })
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 10.dp),
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .width(72.dp)
                                                .height(100.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable { coverExpanded = true }
                                        ) {
                                            androidx.compose.foundation.Image(
                                                bitmap = coverBitmap.asImageBitmap(),
                                                contentDescription = com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.l10n_cover),
                                                modifier = Modifier.then(if (continuous) Modifier.fillMaxWidth() else Modifier.fillMaxSize()),
                                                contentScale = androidx.compose.ui.layout.ContentScale.Crop
                                            )
                                        }
                                    }
                                }
                            }

                            val currentFontId = readerSettings.readerTextFontId()
                            val boldTypeface = remember(currentFontId, context) {
                                com.veritas.reader.readerTextTypeface(context, currentFontId, weight = 700, isBold = true)
                            }

                            val isCurrentOnThisPage = currentIndex in part.sentenceStartIndex until part.sentenceEndIndexExclusive
                            val activeSentenceOnThisPage = if (isCurrentOnThisPage) currentIndex else -1
                            val segments = remember(part, imageAnchors) { parsePageContentSegments(part, imageAnchors) }
                            val segmentTopPx = remember { mutableStateMapOf<Int, Float>() }
                            val segmentTextViews = remember { mutableMapOf<Int, TextView>() }
                            var activeTextView by remember { mutableStateOf<TextView?>(null) }
                            val selectionScope = androidx.compose.runtime.rememberCoroutineScope()
                            val latestReadingArea by rememberUpdatedState(readingArea)
                            fun followSelection(view: TextView, offset: Int) {
                                val layout = view.layout ?: return
                                val line = layout.getLineForOffset(offset.coerceIn(0, view.text.length))
                                val top = IntArray(2).also(view::getLocationInWindow)[1] + view.totalPaddingTop
                                val (areaTop, areaBottom) = latestReadingArea()
                                val step = SelectionEdge.scrollBy(top + layout.getLineTop(line).toFloat(), top + layout.getLineBottom(line).toFloat(), areaTop, areaBottom)
                                if (step == 0f) return
                                if (continuous) onScrollPages(step)
                                else selectionScope.launch { pageScrollState.animateScrollBy(step, androidx.compose.animation.core.tween(150)) }
                            }
                            fun reportSentenceOffsets() {
                                if (!continuous) return
                                val offsets = mutableMapOf<Int, Int>()
                                segments.forEach { segment ->
                                    val top = segmentTopPx[segment.segmentIndex] ?: return@forEach
                                    when (segment) {
                                        is PageContentSegment.Prose -> {
                                            val view = segmentTextViews[segment.segmentIndex] ?: return@forEach
                                            val layout = view.layout ?: return@forEach
                                            segment.subPart.sentenceRanges.forEach { range ->
                                                val line = layout.getLineForOffset(range.start.coerceIn(0, view.text.length))
                                                offsets[range.sentenceIndex] = (top + layout.getLineTop(line)).toInt()
                                            }
                                        }
                                        is PageContentSegment.Table -> offsets[segment.sentenceStartIndex] = top.toInt()
                                        is PageContentSegment.Image -> Unit
                                    }
                                }
                                onSentenceOffsets(offsets)
                            }

                            val activeSegment = segments.firstOrNull { segment ->
                                when (segment) {
                                    is PageContentSegment.Prose -> activeSentenceOnThisPage in segment.subPart.sentenceStartIndex until segment.subPart.sentenceEndIndexExclusive
                                    is PageContentSegment.Table -> activeSentenceOnThisPage in segment.sentenceStartIndex until segment.sentenceEndIndexExclusive
                                    is PageContentSegment.Image -> false
                                }
                            }
                            val activeSegmentTop = activeSegment?.let { segmentTopPx[it.segmentIndex] }
                            // A table has one vertical anchor even when its active row changes.
                            val scrollAnchor = (activeSegment as? PageContentSegment.Table)?.sentenceStartIndex
                                ?: activeSentenceOnThisPage
                            LaunchedEffect(scrollAnchor, activeSegment, readerSettings.fontSizeSp, activeSegmentTop) {
                                if (holdPage || segmentTextViews.values.any { it.hasSelection() }) return@LaunchedEffect
                                if (activeSegmentTop != null && (continuous || !pageScrollState.isScrollInProgress)) {
                                    if (activeSegment is PageContentSegment.Table) {
                                        val tableTop = activeSegmentTop
                                        val currentScroll = pageScrollState.value
                                        val viewportHeight = pageScrollState.viewportSize
                                        val isVisible = viewportHeight > 0 && tableTop >= currentScroll && tableTop <= (currentScroll + viewportHeight - 80)

                                        if (continuous) onActiveOffset((tableTop + 40).toInt().coerceAtLeast(0))
                                        else if (!isVisible) {
                                            pageScrollState.animateScrollTo((tableTop - 60).toInt().coerceAtLeast(0))
                                        }
                                    } else if (activeSegment is PageContentSegment.Prose) {
                                        val tv = segmentTextViews[activeSegment.segmentIndex] ?: return@LaunchedEffect
                                        var attempts = 0
                                        while (tv.layout == null && attempts < 10) {
                                            kotlinx.coroutines.delay(30)
                                            attempts++
                                        }
                                        val layout = tv.layout ?: return@LaunchedEffect
                                        val range = activeSegment.subPart.sentenceRanges.firstOrNull { it.sentenceIndex == activeSentenceOnThisPage } ?: return@LaunchedEffect
                                        val safeOffset = range.start.coerceIn(0, (tv.text?.length ?: 1) - 1)
                                        val line = layout.getLineForOffset(safeOffset)
                                        val lineTop = layout.getLineTop(line)
                                        val lineBottom = layout.getLineBottom(line)
                                        val sentenceY = (activeSegmentTop + lineTop).toInt()
                                        val currentScroll = pageScrollState.value
                                        val viewportHeight = pageScrollState.viewportSize
                                        val isVisible = viewportHeight > 0 &&
                                            sentenceY >= currentScroll &&
                                            (sentenceY + (lineBottom - lineTop)) <= (currentScroll + viewportHeight - 80)
                                        if (continuous) onActiveOffset(sentenceY.coerceAtLeast(0))
                                        else if (!isVisible) {
                                            val targetY = (sentenceY - 60).coerceAtLeast(0)
                                            pageScrollState.animateScrollTo(targetY)
                                        }
                                    }
                                }
                            }

                            // Long pages arrive a piece per frame so the first screen shows at once and touch never waits.
                            var shownSegments by remember(segments) { mutableStateOf(initialReaderSegments(segments)) }
                            LaunchedEffect(segments) {
                                while (shownSegments < segments.size) {
                                    androidx.compose.runtime.withFrameNanos { }
                                    shownSegments++
                                }
                            }
                            segments.take(shownSegments).forEach { segment ->
                                androidx.compose.runtime.key(segment.segmentIndex, segment::class) {
                                    when (segment) {
                                        is PageContentSegment.Image -> ReaderInlineIllustration(
                                            pageBitmaps.getOrNull(segment.imageIndex), segment.imageIndex,
                                            onTap = onSentenceTap?.let { tap -> { sentenceBeside(segments, segment.segmentIndex)?.let(tap) } }
                                        )
                                        is PageContentSegment.Prose -> {
                                            ReaderProseBlock(
                                                subPart = segment.subPart,
                                                segmentIndex = segment.segmentIndex,
                                                activeSentenceOnThisPage = activeSentenceOnThisPage,
                                                isPlaying = isPlaying,
                                                feedbackSentenceIndex = feedbackSentenceIndex,
                                                bookmarkedSentences = bookmarkedSentences,
                                                searchMatches = searchMatches,
                                                searchCursor = searchCursor,
                                                activeSentenceColor = activeSentenceColor,
                                                highlightColor = highlightColor,
                                                feedbackColor = feedbackColor,
                                                searchMatchColor = searchMatchColor,
                                                activeSearchMatchColor = activeSearchMatchColor,
                                                state = state,
                                                readerSettings = readerSettings,
                                                paperTone = paperTone,
                                                pageBitmaps = pageBitmaps,
                                                textColor = textColor,
                                                boldTypeface = boldTypeface,
                                                currentPageNumber = currentPageNumber,
                                                isVisiblePage = if (continuous) currentPageNumber == pageNumber else pagerState.currentPage == leftPage(pageIndex, twoPages),
                                                pageNumber = pageNumber,
                                                document = document,
                                                bookmarkedSentenceIndexes = bookmarkedSentenceIndexes,
                                                isCollapsible = isCollapsible,
                                                onToggleBars = onToggleBars,
                                                onSentenceDoubleTap = onSentenceDoubleTap,
                                                onTextViewBound = onTextViewBound,
                                                onSelectionChanged = onSelectionChanged,
                                                onSearchTriggered = onSearchTriggered,
                                                onToggleBookmark = onToggleBookmark,
                                                onOpenColorPalette = onOpenColorPalette,
                                                onEditNotes = onEditNotes,
                                                onTranslateSelection = onTranslateSelection,
                                                onCopySelection = onCopySelection,
                                                onDefineSelection = onDefineSelection,
                                                onShareSelection = onShareSelection,
                                                onOpenShareToAi = onOpenShareToAi,
                                                onEditSpeechSelection = onEditSpeechSelection,
                                                onEditExtractedSelection = onEditExtractedSelection,
                                                onAskAiSelection = onAskAiSelection,
                                                onReadSelection = onReadSelection,
                                                selectedSentences = selectedSentences,
                                                onSentenceTap = onSentenceTap,
                                                onSelectToHere = onSelectToHere,
                                                onSelectionMoved = ::followSelection,
                                                onGloballyPositionedTop = { top ->
                                                    segmentTopPx[segment.segmentIndex] = top
                                                    reportSentenceOffsets()
                                                },
                                                onTextViewActive = { tv ->
                                                    activeTextView = tv
                                                    segmentTextViews[segment.segmentIndex] = tv
                                                }
                                            )
                                        }
                                        is PageContentSegment.Table -> {
                                            ReaderComposeTableCard(
                                                table = segment,
                                                activeSentenceIndex = activeSentenceOnThisPage,
                                                paperTone = paperTone,
                                                canvasTextColor = canvasTextColor,
                                                onSentenceClick = onSentenceTap ?: onSentenceClick,
                                                onSentenceDoubleTap = onSentenceDoubleTap,
                                                onSkipTable = {
                                                    onSentenceClick(segment.sentenceEndIndexExclusive.coerceAtMost((document.chunks.size - 1).coerceAtLeast(0)))
                                                },
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .onGloballyPositioned {
                                                        segmentTopPx[segment.segmentIndex] = it.readerBlockTop() ?: return@onGloballyPositioned
                                                        reportSentenceOffsets()
                                                    }
                                            )
                                        }
                                    }
                                }
                            }

                            if (unplacedBitmaps.isNotEmpty()) {
                                unplacedBitmaps.forEachIndexed { imgIdx, bmp ->
                                    var expanded by remember { mutableStateOf(false) }
                                    if (expanded) {
                                        ReaderImageViewerDialog(bitmap = bmp, onDismiss = { expanded = false })
                                    }
                                    Spacer(modifier = Modifier.height(14.dp))
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
                                            .clickable { expanded = true }
                                            .padding(vertical = 4.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        androidx.compose.foundation.Image(
                                            bitmap = bmp.asImageBitmap(),
                                            contentDescription = "Illustration ${imgIdx + 1}",
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(max = 320.dp),
                                            contentScale = androidx.compose.ui.layout.ContentScale.Fit
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(14.dp))
                                }
                            }

                            if (!note?.note.isNullOrBlank()) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                                    shape = MaterialTheme.shapes.small
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_note),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            note.note,
                                            style = MaterialTheme.typography.bodyMedium,
                                            maxLines = 3,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }

                            // Extra scrollable tail spacer inside the scroll container so final lines can be scrolled
                            // comfortably above the floating bottom player and tapped to toggle bars.
                            Spacer(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(if (continuous) 36.dp else 72.dp)
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null
                                    ) {
                                        if (isCollapsible) onToggleBars()
                                    }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ReaderImageViewerDialog(
    bitmap: android.graphics.Bitmap,
    onDismiss: () -> Unit
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        VernDialogBars(Color.Black)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.95f))
        ) {
            androidx.compose.foundation.Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.l10n_full_view_image),
                contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            scale = (scale * zoom).coerceIn(0.8f, 5f)
                            if (scale > 1f) {
                                offsetX += pan.x
                                offsetY += pan.y
                            } else {
                                offsetX = 0f
                                offsetY = 0f
                            }
                        }
                    }
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offsetX,
                        translationY = offsetY
                    )
            )

            // Top control bar with close button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                        .size(40.dp)
                ) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_close),
                        tint = Color.White
                    )
                }
            }
        }
    }
}

@Composable
internal fun ReaderInlineIllustration(bitmap: android.graphics.Bitmap?, imageIndex: Int, onTap: (() -> Unit)? = null) {
    var expanded by remember { mutableStateOf(false) }
    if (expanded && bitmap != null) {
        ReaderImageViewerDialog(bitmap = bitmap, onDismiss = { expanded = false })
    }
    // The frame exists before decoding and keeps the same height afterwards.
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp)
            .height(280.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
            .then(if (bitmap != null || onTap != null) Modifier.clickable { if (onTap != null) onTap() else expanded = true } else Modifier),
        contentAlignment = Alignment.Center
    ) {
        if (bitmap != null) {
            androidx.compose.foundation.Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = "Illustration ${imageIndex + 1}",
                modifier = Modifier
                    .fillMaxSize()
                    .padding(6.dp),
                contentScale = androidx.compose.ui.layout.ContentScale.Fit
            )
        } else {
            Text(
                com.veritas.reader.ui.screens.menuString(
                    com.veritas.reader.R.string.l10n_dynamic_151,
                    com.veritas.reader.ui.screens.localizedUiValue(imageIndex + 1)
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

internal sealed class PageContentSegment {
    abstract val segmentIndex: Int
    data class Image(val imageIndex: Int, override val segmentIndex: Int) : PageContentSegment()
    data class Prose(
        val subPart: ReaderPart,
        override val segmentIndex: Int
    ) : PageContentSegment()

    data class Table(
        val rows: List<List<String>>,
        val sentenceStartIndex: Int,
        val sentenceEndIndexExclusive: Int,
        override val segmentIndex: Int,
        val rowSentenceIndices: List<Int> = emptyList()
    ) : PageContentSegment()
}

internal fun parsePageContentSegments(
    part: ReaderPart,
    anchors: List<com.veritas.reader.InlineIllustrationAnchor> = InlineIllustrationPlanner.anchors(part)
): List<PageContentSegment> {
    if (anchors.isEmpty()) return withBoundedProse(parseTableContentSegments(part))
    val result = mutableListOf<PageContentSegment>()
    var cursor = 0
    fun proseUntil(end: Int) {
        if (end > cursor && part.text.substring(cursor, end).isNotBlank()) {
            result.addAll(parseTableContentSegments(createSubPart(part, cursor, end, 0).subPart))
        }
    }
    anchors.forEach { anchor ->
        if (anchor.start >= cursor && anchor.endExclusive <= part.text.length) {
            proseUntil(anchor.start)
            result.add(PageContentSegment.Image(anchor.imageIndex, 0))
            cursor = anchor.endExclusive
        }
    }
    proseUntil(part.text.length)
    return withBoundedProse(result)
}

/**
 * Most characters one prose text view holds. A long EPUB chapter is one page; laid out as a
 * single selectable TextView it measured for over ten seconds on a mid-range phone and froze
 * the app. Pieces this size break at paragraph ends and are added a frame at a time.
 */
internal const val READER_PROSE_SEGMENT_CHARS = 4_000

private fun withBoundedProse(segments: List<PageContentSegment>): List<PageContentSegment> =
    segments.flatMap { segment ->
        if (segment is PageContentSegment.Prose) splitLongProse(segment.subPart) else listOf(segment)
    }.mapIndexed { index, segment ->
        when (segment) {
            is PageContentSegment.Prose -> segment.copy(segmentIndex = index)
            is PageContentSegment.Table -> segment.copy(segmentIndex = index)
            is PageContentSegment.Image -> segment.copy(segmentIndex = index)
        }
    }

// The scroll modifier translates the whole content column. Measure inside that column.
private fun LayoutCoordinates.readerBlockTop(): Float? =
    parentLayoutCoordinates?.localPositionOf(this, includeMotionFrameOfReference = false)?.y

private fun parseTableContentSegments(part: ReaderPart): List<PageContentSegment> {
    val text = part.text
    if (text.isBlank()) return emptyList()

    if (!text.contains('|')) {
        return listOf(PageContentSegment.Prose(part, 0))
    }

    data class LineInfo(val text: String, val start: Int, val end: Int)
    val lines = mutableListOf<LineInfo>()
    var lineStart = 0
    while (lineStart <= text.length) {
        val newline = text.indexOf('\n', lineStart)
        val lineEnd = if (newline == -1) text.length else newline
        lines.add(LineInfo(text.substring(lineStart, lineEnd), lineStart, lineEnd))
        if (newline == -1) break
        lineStart = newline + 1
    }

    data class TableRange(
        val startLineIdx: Int,
        val endLineIdxExclusive: Int,
        val startOffset: Int,
        val endOffset: Int
    )
    val tableRanges = mutableListOf<TableRange>()

    var idx = 0
    while (idx < lines.size) {
        val trimmed = lines[idx].text.trim()
        val isTable = isTableLine(trimmed)
        val isSep = isTableSeparator(trimmed)

        if (isTable || isSep) {
            val tableStartLine = idx
            val tableStartOffset = lines[idx].start

            var endIdx = idx + 1
            while (endIdx < lines.size) {
                val nextTrimmed = lines[endIdx].text.trim()
                if (isTableLine(nextTrimmed) || isTableSeparator(nextTrimmed)) {
                    endIdx++
                } else if (nextTrimmed.isEmpty()) {
                    var lookAhead = endIdx + 1
                    while (lookAhead < lines.size && lines[lookAhead].text.trim().isEmpty()) {
                        lookAhead++
                    }
                    if (lookAhead < lines.size && (isTableLine(lines[lookAhead].text.trim()) || isTableSeparator(lines[lookAhead].text.trim()))) {
                        endIdx = lookAhead + 1
                    } else {
                        break
                    }
                } else {
                    break
                }
            }

            val groupLines = lines.subList(tableStartLine, endIdx)
            val contentRows = groupLines.filter {
                val t = it.text.trim()
                t.isNotEmpty() && !isTableSeparator(t)
            }
            if (contentRows.isNotEmpty()) {
                val endOffset = lines[endIdx - 1].end
                tableRanges.add(TableRange(tableStartLine, endIdx, tableStartOffset, endOffset))
            }
            idx = endIdx
        } else {
            idx++
        }
    }

    if (tableRanges.isEmpty()) {
        return listOf(PageContentSegment.Prose(part, 0))
    }

    val segments = mutableListOf<PageContentSegment>()
    var currentOffset = 0
    var segIndex = 0

    for (range in tableRanges) {
        if (range.startOffset > currentOffset) {
            val proseText = text.substring(currentOffset, range.startOffset)
            if (proseText.isNotBlank()) {
                segments.add(createSubPart(part, currentOffset, range.startOffset, segIndex++))
            }
        }

        val groupLines = lines.subList(range.startLineIdx, range.endLineIdxExclusive)
        val parsedRows = mutableListOf<List<String>>()
        val rowSentenceIndices = mutableListOf<Int>()

        groupLines.forEach { lineInfo ->
            val rowStr = lineInfo.text.trim()
            if (isTableSeparator(rowStr) || rowStr.isEmpty()) return@forEach

            val matchingSentence = part.sentenceRanges.maxByOrNull { sr ->
                maxOf(0, minOf(sr.endExclusive, lineInfo.end) - maxOf(sr.start, lineInfo.start))
            }?.takeIf { sr ->
                maxOf(0, minOf(sr.endExclusive, lineInfo.end) - maxOf(sr.start, lineInfo.start)) > 0
            }?.sentenceIndex

            if (isTableLine(rowStr)) {
                val cells = rowStr.trim('|')
                    .split('|')
                    .map { it.trim() }
                if (cells.any { it.isNotBlank() }) {
                    parsedRows.add(cells)
                    val fallback = (rowSentenceIndices.lastOrNull()?.plus(1)) ?: part.sentenceStartIndex
                    rowSentenceIndices.add(matchingSentence ?: fallback)
                }
            }
        }

        if (parsedRows.isNotEmpty()) {
            val tableSentenceRanges = part.sentenceRanges.filter {
                it.endExclusive > range.startOffset && it.start < range.endOffset
            }
            val startSentence = rowSentenceIndices.minOrNull()
                ?: tableSentenceRanges.minOfOrNull { it.sentenceIndex }
                ?: part.sentenceStartIndex
            val endSentence = (rowSentenceIndices.maxOrNull()?.plus(1))
                ?: (tableSentenceRanges.maxOfOrNull { it.sentenceIndex }?.plus(1))
                ?: (startSentence + parsedRows.size)

            segments.add(
                PageContentSegment.Table(
                    rows = parsedRows,
                    sentenceStartIndex = startSentence,
                    sentenceEndIndexExclusive = endSentence,
                    segmentIndex = segIndex++,
                    rowSentenceIndices = rowSentenceIndices
                )
            )
        }

        currentOffset = range.endOffset
    }

    if (currentOffset < text.length) {
        val proseText = text.substring(currentOffset)
        if (proseText.isNotBlank()) {
            segments.add(createSubPart(part, currentOffset, text.length, segIndex++))
        }
    }

    return segments.ifEmpty { listOf(PageContentSegment.Prose(part, 0)) }
}

/** The sentence a picture belongs to: the one just before it, or the first after it on a page that starts with it. */
internal fun sentenceBeside(segments: List<PageContentSegment>, segmentIndex: Int): Int? {
    fun PageContentSegment.sentences(): IntRange? = when (this) {
        is PageContentSegment.Prose -> subPart.sentenceStartIndex until subPart.sentenceEndIndexExclusive
        is PageContentSegment.Table -> sentenceStartIndex until sentenceEndIndexExclusive
        is PageContentSegment.Image -> null
    }
    return segments.take(segmentIndex).asReversed().firstNotNullOfOrNull { it.sentences() }?.last
        ?: segments.drop(segmentIndex + 1).firstNotNullOfOrNull { it.sentences() }?.first
}

/** Pieces shown on the first frame: about two screens of text. */
internal fun initialReaderSegments(segments: List<PageContentSegment>): Int {
    var chars = 0
    segments.forEachIndexed { index, segment ->
        chars += when (segment) {
            is PageContentSegment.Prose -> segment.subPart.text.length
            is PageContentSegment.Table -> segment.rows.sumOf { row -> row.sumOf { it.length } }
            is PageContentSegment.Image -> 1_000
        }
        if (chars >= 6_000) return index + 1
    }
    return segments.size
}

internal fun splitLongProse(part: ReaderPart, limit: Int = READER_PROSE_SEGMENT_CHARS): List<PageContentSegment.Prose> {
    val text = part.text
    if (text.length <= limit) return listOf(PageContentSegment.Prose(part, 0))
    val pieces = mutableListOf<PageContentSegment.Prose>()
    var cursor = 0
    while (cursor < text.length) {
        while (cursor < text.length && text[cursor].isWhitespace()) cursor++
        if (cursor >= text.length) break
        val hardEnd = minOf(cursor + limit, text.length)
        var end = hardEnd
        var next = hardEnd
        if (hardEnd < text.length) {
            val floor = cursor + limit / 2
            val paragraph = text.lastIndexOf("\n\n", hardEnd - 2)
            val line = text.lastIndexOf('\n', hardEnd - 1)
            val sentence = part.sentenceRanges.lastOrNull { it.endExclusive in (floor + 1)..hardEnd }?.endExclusive
            when {
                // Keep one newline so the gap between paragraphs survives the cut.
                paragraph > floor -> { end = paragraph + 1; next = paragraph + 2 }
                line > floor -> { end = line; next = line + 1 }
                sentence != null -> { end = sentence; next = sentence }
            }
        }
        if (text.substring(cursor, end).isNotBlank()) pieces += createSubPart(part, cursor, end, 0)
        cursor = maxOf(next, cursor + 1)
    }
    return pieces.ifEmpty { listOf(PageContentSegment.Prose(part, 0)) }
}

private fun createSubPart(part: ReaderPart, startOffset: Int, endOffset: Int, segmentIndex: Int): PageContentSegment.Prose {
    val subText = part.text.substring(startOffset, endOffset)
    val subSentenceRanges = part.sentenceRanges.mapNotNull { r ->
        if (r.endExclusive <= startOffset || r.start >= endOffset) null
        else {
            val shiftedStart = (r.start - startOffset).coerceIn(0, subText.length)
            val shiftedEnd = (r.endExclusive - startOffset).coerceIn(shiftedStart, subText.length)
            if (shiftedEnd > shiftedStart) {
                ReaderPartSentenceRange(
                    r.sentenceIndex,
                    shiftedStart,
                    shiftedEnd,
                    r.sentenceCharOffset + (startOffset - r.start).coerceAtLeast(0)
                )
            } else null
        }
    }
    val startSentence = subSentenceRanges.minOfOrNull { it.sentenceIndex } ?: part.sentenceStartIndex
    val endSentence = (subSentenceRanges.maxOfOrNull { it.sentenceIndex }?.plus(1)) ?: (startSentence + 1)
    val subPart = ReaderPart(
        index = part.index,
        pageRange = part.pageRange,
        sentenceStartIndex = startSentence,
        sentenceEndIndexExclusive = endSentence,
        text = subText,
        sentenceRanges = subSentenceRanges
    )
    return PageContentSegment.Prose(subPart, segmentIndex)
}

@Composable
internal fun ReaderComposeTableCard(
    table: PageContentSegment.Table,
    activeSentenceIndex: Int,
    paperTone: PaperToneMode,
    canvasTextColor: Color,
    onSentenceClick: (Int) -> Unit,
    onSentenceDoubleTap: (Int) -> Unit,
    onSkipTable: () -> Unit,
    modifier: Modifier = Modifier
) {
    val maxCols = (table.rows.maxOfOrNull { it.size } ?: 1).coerceAtLeast(1)
    val paperAccent = com.veritas.reader.readableDocumentInk(MaterialTheme.colorScheme.primary, getCanvasColors(paperTone).first)
    val isWide = maxCols >= 3 || table.rows.any { row -> row.any { it.length > 25 } }
    var isCardView by rememberSaveable(table.segmentIndex) { mutableStateOf(false) }
    val cardBg = when (paperTone) {
        PaperToneMode.WARM_SEPIA -> Color(0xFFEFE4CC)
        PaperToneMode.AGED_PAPER -> Color(0xFFE0CEA6)
        PaperToneMode.DARK -> Color(0xFF22252A)
        PaperToneMode.NATURAL_WHITE -> Color(0xFFF8F9FA)
        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    }
    val borderColor = when (paperTone) {
        PaperToneMode.WARM_SEPIA, PaperToneMode.AGED_PAPER -> Color(0xFF8D6E63).copy(alpha = 0.25f)
        PaperToneMode.DARK -> Color(0xFF44474E).copy(alpha = 0.35f)
        PaperToneMode.NATURAL_WHITE -> Color(0xFFE2E4E8)
        else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)
    }
    val headerBg = when (paperTone) {
        PaperToneMode.NATURAL_WHITE -> MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
        PaperToneMode.WARM_SEPIA, PaperToneMode.AGED_PAPER -> Color(0xFF8D6E63).copy(alpha = 0.12f)
        else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
    }
    val rowTextColor = when (paperTone) {
        PaperToneMode.NATURAL_WHITE -> Color(0xFF1C1B1F)
        else -> canvasTextColor
    }
    val activeRowBg = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)

    Surface(
        modifier = modifier.padding(vertical = 6.dp),
        shape = RoundedCornerShape(12.dp),
        color = cardBg) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = com.veritas.reader.ui.screens.menuString(
                        com.veritas.reader.R.string.l10n_dynamic_152,
                        com.veritas.reader.ui.screens.localizedUiValue(table.rows.size)
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = paperAccent
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // View mode toggle pill: Grid / Cards
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)) {
                        Row(
                            modifier = Modifier.padding(2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (!isCardView) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f) else Color.Transparent,
                                modifier = Modifier.clickable { isCardView = false }
                            ) {
                                Text(
                                    text = com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_table_view_grid),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (!isCardView) FontWeight.Bold else FontWeight.Normal,
                                    color = if (!isCardView) paperAccent else rowTextColor.copy(alpha = 0.6f),
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (isCardView) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f) else Color.Transparent,
                                modifier = Modifier.clickable { isCardView = true }
                            ) {
                                Text(
                                    text = com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_table_view_cards),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (isCardView) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isCardView) paperAccent else rowTextColor.copy(alpha = 0.6f),
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    // Skip table button
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                        modifier = Modifier.clickable { onSkipTable() }
                    ) {
                        Text(
                            text = com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_skip_table),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = paperAccent
                        )
                    }
                }
            }

            HorizontalDivider(
                color = borderColor.copy(alpha = 0.5f),
                modifier = Modifier.padding(bottom = 4.dp)
            )

            if (!isCardView) {
                val contentModifier = if (isWide) {
                    Modifier.horizontalScroll(rememberScrollState())
                } else {
                    Modifier.fillMaxWidth()
                }

                Column(modifier = contentModifier) {
                    table.rows.forEachIndexed { rowIndex, row ->
                        val isHeaderRow = (rowIndex == 0)
                        val rowSentenceIndex = table.rowSentenceIndices.getOrNull(rowIndex)
                            ?: (table.sentenceStartIndex + rowIndex)
                                .coerceAtMost((table.sentenceEndIndexExclusive - 1).coerceAtLeast(table.sentenceStartIndex))
                        val isRowActive = (activeSentenceIndex == rowSentenceIndex)
                        val activeColIndex = if (isRowActive) PlaybackStateStore.activeTableColumnIndex else -1

                        val rowBg = when {
                            isRowActive -> activeRowBg
                            isHeaderRow -> headerBg
                            else -> Color.Transparent
                        }

                        Row(
                            modifier = Modifier
                                .then(if (isWide) Modifier.widthIn(min = (maxCols * 115).dp) else Modifier.fillMaxWidth())
                                .background(rowBg)
                                .clickable { onSentenceClick(rowSentenceIndex) }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            for (colIdx in 0 until maxCols) {
                                val cellText = row.getOrNull(colIdx).orEmpty()
                                val isCellSpotlighted = isRowActive && (activeColIndex == colIdx || (activeColIndex == -1 && colIdx == 0))
                                val cellModifier = if (isWide) {
                                    Modifier.widthIn(min = 105.dp, max = 240.dp)
                                } else {
                                    Modifier.weight(1f)
                                }

                                Box(
                                    modifier = cellModifier
                                        .background(
                                            if (isCellSpotlighted) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f) else Color.Transparent,
                                            RoundedCornerShape(4.dp)
                                        )
                                        .padding(horizontal = 4.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = cellText,
                                        style = if (isHeaderRow) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodySmall,
                                        fontWeight = if (isHeaderRow || isRowActive) FontWeight.Bold else FontWeight.Normal,
                                        color = if (isCellSpotlighted || isHeaderRow) paperAccent else rowTextColor
                                    )
                                }
                            }
                        }

                        if (rowIndex < table.rows.lastIndex) {
                            HorizontalDivider(
                                color = borderColor.copy(alpha = 0.3f),
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                        }
                    }
                }
            } else {
                // Card View Mode: Each data row rendered as a structured, readable card
                val headers = table.rows.firstOrNull().orEmpty()
                val dataRows = table.rows.drop(1)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    dataRows.forEachIndexed { dataIdx, row ->
                        val rowIndex = dataIdx + 1
                        val rowSentenceIndex = table.rowSentenceIndices.getOrNull(rowIndex)
                            ?: (table.sentenceStartIndex + rowIndex)
                                .coerceAtMost((table.sentenceEndIndexExclusive - 1).coerceAtLeast(table.sentenceStartIndex))
                        val isRowActive = (activeSentenceIndex == rowSentenceIndex)
                        val activeColIndex = if (isRowActive) PlaybackStateStore.activeTableColumnIndex else -1

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isRowActive) activeRowBg else cardBg,
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                if (isRowActive) paperAccent.copy(alpha = 0.6f) else borderColor.copy(alpha = 0.5f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSentenceClick(rowSentenceIndex) }
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                for (colIdx in 0 until maxCols) {
                                    val cellText = row.getOrNull(colIdx).orEmpty()
                                    if (cellText.isBlank()) continue
                                    val colHeader = headers.getOrNull(colIdx).orEmpty()
                                    val isCellSpotlighted = isRowActive && (activeColIndex == colIdx || (activeColIndex == -1 && colIdx == 0))

                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(
                                                if (isCellSpotlighted) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else Color.Transparent,
                                                RoundedCornerShape(6.dp)
                                            )
                                            .padding(horizontal = 4.dp, vertical = 2.dp)
                                    ) {
                                        if (colHeader.isNotBlank()) {
                                            Text(
                                                text = colHeader,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = paperAccent
                                            )
                                        }
                                        Text(
                                            text = cellText,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = rowTextColor,
                                            fontWeight = if (isCellSpotlighted) FontWeight.SemiBold else FontWeight.Normal
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReaderProseBlock(
    subPart: ReaderPart,
    segmentIndex: Int,
    activeSentenceOnThisPage: Int,
    isPlaying: Boolean,
    feedbackSentenceIndex: Int?,
    bookmarkedSentences: Map<Int, String>,
    searchMatches: List<Int>,
    searchCursor: Int,
    activeSentenceColor: Int,
    highlightColor: Int,
    feedbackColor: Int,
    searchMatchColor: Int,
    activeSearchMatchColor: Int,
    state: ReaderScreenState,
    readerSettings: ReaderSettings,
    paperTone: PaperToneMode,
    pageBitmaps: List<android.graphics.Bitmap?>,
    textColor: Int,
    boldTypeface: android.graphics.Typeface?,
    currentPageNumber: Int,
    isVisiblePage: Boolean,
    pageNumber: Int,
    document: ReaderDocument,
    bookmarkedSentenceIndexes: Set<Int>,
    isCollapsible: Boolean,
    onToggleBars: () -> Unit,
    onSentenceDoubleTap: (Int) -> Unit,
    onTextViewBound: (TextView?) -> Unit,
    onSelectionChanged: (ReaderTextSelection?) -> Unit,
    onSearchTriggered: (String) -> Unit,
    onToggleBookmark: (Int) -> Unit,
    onOpenColorPalette: (List<Int>) -> Unit,
    onEditNotes: (List<Int>) -> Unit,
    onTranslateSelection: (ReaderTextSelection) -> Unit,
    onCopySelection: (String) -> Unit,
    onDefineSelection: (ReaderTextSelection) -> Unit,
    onShareSelection: (String) -> Unit,
    onOpenShareToAi: (ReaderTextSelection?, Boolean) -> Unit,
    onEditSpeechSelection: (String) -> Unit,
    onEditExtractedSelection: (ReaderTextSelection) -> Unit,
    onAskAiSelection: (String) -> Unit,
    onReadSelection: (String) -> Unit,
    selectedSentences: IntRange?,
    onSentenceTap: ((Int) -> Unit)?,
    onSelectToHere: (IntRange) -> Unit,
    onSelectionMoved: (TextView, Int) -> Unit,
    onGloballyPositionedTop: (Float) -> Unit,
    onTextViewActive: (TextView) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val selectionColor = androidx.compose.foundation.text.selection.LocalTextSelectionColors.current.backgroundColor.toArgb()

    val renderedPage = remember(
        selectedSentences,
        selectionColor,
        subPart,
        activeSentenceOnThisPage,
        isPlaying,
        feedbackSentenceIndex,
        bookmarkedSentences,
        searchMatches,
        searchCursor,
        activeSentenceColor,
        highlightColor,
        feedbackColor,
        searchMatchColor,
        activeSearchMatchColor,
        state.readerSettings.bionicReading,
        readerSettings.sectionSpacingDp,
        state.searchQuery,
        boldTypeface,
        textColor,
        context
    ) {
        buildReaderPartSpannable(
            part = subPart,
            activeSentenceIndex = activeSentenceOnThisPage,
            feedbackSentenceIndex = feedbackSentenceIndex,
            highlightedSentences = bookmarkedSentences,
            searchMatches = searchMatches,
            searchCursor = searchCursor,
            activeSentenceColor = activeSentenceColor,
            defaultHighlightColor = highlightColor,
            feedbackColor = feedbackColor,
            searchMatchColor = searchMatchColor,
            activeSearchMatchColor = activeSearchMatchColor,
            bionicReading = state.readerSettings.bionicReading,
            context = context,
            pageBitmaps = emptyList(),
            sectionSpacingDp = readerSettings.sectionSpacingDp,
            searchQuery = state.searchQuery,
            textColor = textColor,
            boldTypeface = boldTypeface,
            selectedSentences = selectedSentences,
            selectionColor = selectionColor
        )
    }

    if (subPart.text.isNotBlank()) {
        AndroidView(
            modifier = modifier
                .testTag("reader-prose-$pageNumber-$segmentIndex")
                .fillMaxWidth()
                .onGloballyPositioned {
                    it.readerBlockTop()?.let(onGloballyPositionedTop)
                },
            factory = { viewContext ->
                ReaderSelectableText(viewContext).apply {
                    setTextIsSelectable(true)
                    // Publisher text chooses its direction independently of the app's menus.
                    textDirection = android.view.View.TEXT_DIRECTION_FIRST_STRONG_LTR
                    textAlignment = android.view.View.TEXT_ALIGNMENT_TEXT_START
                    isFocusable = true
                    isFocusableInTouchMode = true
                    includeFontPadding = false
                    paintFlags = paintFlags or Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG
                    setSpannableFactory(object : android.text.Spannable.Factory() {
                        override fun newSpannable(source: CharSequence): android.text.Spannable {
                            return if (source is SafeSpannableString) source else SafeSpannableString(source)
                        }
                    })
                    val delegator = DelegatingActionModeCallback()
                    customSelectionActionModeCallback = delegator
                    useJustifiedText()
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                        breakStrategy = android.graphics.text.LineBreaker.BREAK_STRATEGY_BALANCED
                        hyphenationFrequency = android.text.Layout.HYPHENATION_FREQUENCY_NONE
                    }
                    val holder = TextViewHolder()
                    val touchSlop = android.view.ViewConfiguration.get(viewContext).scaledTouchSlop
                    var downX = 0f
                    var downY = 0f
                    var doubleTapHandled = false
                    var selectedBeforeTouch = false
                    fun sentenceAt(event: MotionEvent): Int? {
                        val currentPart = holder.part ?: return null
                        val offset = getOffsetForPosition(event.x, event.y).coerceIn(0, currentPart.text.length)
                        return currentPart.sentenceRanges.firstOrNull { offset in it.start until it.endExclusive }?.sentenceIndex
                    }

                    val detector = GestureDetector(
                        viewContext,
                        object : GestureDetector.SimpleOnGestureListener() {
                            override fun onSingleTapConfirmed(event: MotionEvent): Boolean {
                                if (this@apply.hasSelection()) {
                                    return false
                                }
                                holder.onSentenceTap?.let { tap ->
                                    sentenceAt(event)?.let(tap)
                                    return true
                                }
                                if (holder.isCollapsible) {
                                    holder.onToggleBars()
                                    return true
                                }
                                return false
                            }

                            override fun onDoubleTap(event: MotionEvent): Boolean {
                                val sentence = sentenceAt(event)
                                if (sentence != null) {
                                    clearNativeTextSelection(this@apply)
                                    holder.haptics?.performHapticFeedback(HapticFeedbackType.Confirm)
                                    (holder.onSentenceTap ?: holder.onSentenceDoubleTap)(sentence)
                                    doubleTapHandled = true
                                    return true
                                }
                                return false
                            }
                        }
                    )
                    holder.detector = detector
                    tag = holder
                    // TalkBack cannot tap through the touch listener below; its "activate" shows or hides the bars,
                    // as a tap does (16 December 2026). Touch is unchanged.
                    accessibilityDelegate = object : android.view.View.AccessibilityDelegate() {
                        override fun onInitializeAccessibilityNodeInfo(host: android.view.View, info: android.view.accessibility.AccessibilityNodeInfo) {
                            super.onInitializeAccessibilityNodeInfo(host, info)
                            if (holder.isCollapsible) info.addAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK)
                        }
                        override fun performAccessibilityAction(host: android.view.View, action: Int, args: android.os.Bundle?): Boolean {
                            if (action == android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK && holder.isCollapsible) {
                                holder.onToggleBars()
                                return true
                            }
                            return super.performAccessibilityAction(host, action, args)
                        }
                    }

                    setOnTouchListener { v, event ->
                        when (event.actionMasked) {
                            MotionEvent.ACTION_DOWN -> {
                                holder.touchInProgress = true
                                downX = event.x
                                downY = event.y
                                doubleTapHandled = false
                                selectedBeforeTouch = this.hasSelection()
                            }
                            MotionEvent.ACTION_MOVE -> {
                                val dx = kotlin.math.abs(event.x - downX)
                                val dy = kotlin.math.abs(event.y - downY)
                                // A long press that selects keeps the finger; with text already selected a drag scrolls the page.
                                if (this.hasSelection() && !selectedBeforeTouch) {
                                    v.parent?.requestDisallowInterceptTouchEvent(true)
                                } else if (dx > touchSlop || dy > touchSlop) {
                                    v.parent?.requestDisallowInterceptTouchEvent(false)
                                }
                            }
                            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                                holder.touchInProgress = false
                                v.parent?.requestDisallowInterceptTouchEvent(false)
                            }
                        }
                        detector.onTouchEvent(event)
                        doubleTapHandled
                    }
                }
            },
            onRelease = { released ->
                runCatching {
                    released.parent?.requestDisallowInterceptTouchEvent(false)
                    clearNativeTextSelection(released)
                    released.clearFocus()
                }
            },
            update = { textView ->
                onTextViewActive(textView)
                val holder = textView.tag as? TextViewHolder ?: TextViewHolder().also { textView.tag = it }

                if (isVisiblePage) onTextViewBound(textView)
                (textView as ReaderSelectableText).onSelectionMoved = { offset -> onSelectionMoved(textView, offset) }
                holder.onSentenceTap = onSentenceTap
                holder.onToggleBars = onToggleBars
                holder.onSentenceDoubleTap = onSentenceDoubleTap
                holder.isCollapsible = isCollapsible
                holder.haptics = haptics

                textView.useJustifiedText()
                if (holder.renderedPage !== renderedPage && !textView.hasSelection() && !holder.touchInProgress) {
                    val currentText = textView.text
                    if (currentText is android.text.Spannable && currentText.toString() == renderedPage.toString()) {
                        holder.presentationSpans = updateReaderPresentationSpans(currentText, holder.presentationSpans, renderedPage)
                        textView.invalidate()
                    } else {
                        clearNativeTextSelection(textView)
                        holder.presentationSpans = renderedPage.getSpans(0, renderedPage.length, Any::class.java).toList()
                        textView.text = renderedPage
                    }
                    holder.part = subPart
                    holder.renderedPage = renderedPage
                }
                if (holder.textColor != textColor) {
                    holder.textColor = textColor
                    textView.setTextColor(textColor)
                }
                if (holder.fontSizeSp != readerSettings.fontSizeSp) {
                    holder.fontSizeSp = readerSettings.fontSizeSp
                    textView.textSize = readerSettings.fontSizeSp.toFloat()
                }
                val currentFontId = readerSettings.readerTextFontId()
                val targetWeight = if (paperTone == PaperToneMode.DARK) 400 else 450
                if (holder.uiFontId != currentFontId || holder.targetWeight != targetWeight) {
                    holder.uiFontId = currentFontId
                    holder.targetWeight = targetWeight
                    textView.typeface = com.veritas.reader.readerTextTypeface(context, currentFontId, weight = targetWeight)
                }
                val extraSpacingPx = 0f
                // Book leading: 1.30 at the tightest step up to 1.65; the default (10) gives ~1.38.
                val lineMult = 1.30f + ((readerSettings.sectionSpacingDp - 6).coerceAtLeast(0) * (0.35f / 18f))
                if (holder.lineMultiplier != lineMult || holder.extraSpacingPx != extraSpacingPx) {
                    holder.lineMultiplier = lineMult
                    holder.extraSpacingPx = extraSpacingPx
                    textView.setLineSpacing(
                        extraSpacingPx,
                        lineMult
                    )
                }
                val actionModeCb = readerSelectionActionModeCallback(
                    textView = textView,
                    part = holder.part ?: subPart,
                    documentId = document.id,
                    context = context,
                    haptics = haptics,
                    bookmarkedSentenceIndexes = bookmarkedSentenceIndexes,
                    onSelectionChanged = { sel ->
                        if (sel != null) onTextViewBound(textView)
                        onSelectionChanged(sel)
                    },
                    onSearchQueryChange = {
                        onSearchTriggered(it)
                    },
                    onToggleBookmark = { idx ->
                        onToggleBookmark(idx)
                    },
                    onHighlightSelection = { sel ->
                        onOpenColorPalette(sel.sentenceIndexes)
                    },
                    onEditNotes = onEditNotes,
                    onTranslateSelection = onTranslateSelection,
                    onCopySelection = onCopySelection,
                    onDefineSelection = onDefineSelection,
                    onShareSelection = onShareSelection,
                    onShareSelectionToAi = { sel ->
                        onOpenShareToAi(sel, false)
                    },
                    onEditSpeechSelection = onEditSpeechSelection,
                    onEditExtractedSelection = onEditExtractedSelection,
                    onAskAiSelection = onAskAiSelection,
                    onReadSelection = onReadSelection,
                    onSelectToHere = onSelectToHere
                )
                val delegator = (textView.customSelectionActionModeCallback as? DelegatingActionModeCallback)
                    ?: DelegatingActionModeCallback().also {
                        textView.customSelectionActionModeCallback = it
                    }
                delegator.delegate = actionModeCb
            }
        )
    }
}
