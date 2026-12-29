package com.veritas.reader.ui.screens

import androidx.compose.foundation.layout.navigationBarsPadding
import com.veritas.reader.readerTextFontId

import android.app.Activity
import android.widget.TextView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.veritas.reader.AiAssistantOption
import com.veritas.reader.AnnotationType
import com.veritas.reader.AskAiSettings
import com.veritas.reader.DocumentPageImageLoader
import com.veritas.reader.DocumentRepository
import com.veritas.reader.NarrationSettings
import com.veritas.reader.PaperToneMode
import com.veritas.reader.R
import com.veritas.reader.ReaderAnnotation
import com.veritas.reader.ReaderDocument
import com.veritas.reader.ReaderMode
import com.veritas.reader.ReaderPageRange
import com.veritas.reader.ReaderPart
import com.veritas.reader.ReaderPartSentenceRange
import com.veritas.reader.ReaderSettings
import com.veritas.reader.ReaderTextIndex
import com.veritas.reader.ReaderTextModelCache
import com.veritas.reader.ShareScope
import com.veritas.reader.SpeechSanitizer
import com.veritas.reader.TrackReaderOverlay
import com.veritas.reader.TtsVoiceOption
import com.veritas.reader.VeritasDocumentOutlineEntry
import com.veritas.reader.VeritasPackStyle
import com.veritas.reader.VeritasSleepTimerAction
import com.veritas.reader.VeritasSleepTimerSnapshot
import com.veritas.reader.VoiceSettings
import com.veritas.reader.getCanvasColors
import com.veritas.reader.recordVeritasBackdrop
import com.veritas.reader.ui.VeritasMotion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.veritas.reader.ui.kit.Surface

data class ReaderScreenState(
    val document: ReaderDocument,
    val currentIndex: Int,
    val isPlaying: Boolean,
    val isBackgroundActive: Boolean,
    val rate: Float,
    val pitch: Float,
    val statusMessage: String,
    val queueCount: Int,
    val isQueued: Boolean,
    val annotations: List<ReaderAnnotation>,
    val pronunciationRuleCount: Int,
    val readerSettings: ReaderSettings,
    val voiceSettings: VoiceSettings,
    val narrationSettings: NarrationSettings,
    val askAiSettings: AskAiSettings,
    val searchQuery: String,
    val searchMatches: List<Int>,
    val searchCursor: Int,
    val outlineEntries: List<VeritasDocumentOutlineEntry>,
    val hasCanvas: Boolean,
    val sleepTimerDurationMillis: Long,
    val sleepTimerEndsAtMillis: Long,
    val sleepTimerAction: VeritasSleepTimerAction,
    val readingListCount: Int,
    val activeDocumentReadingListCount: Int,
    val voices: List<TtsVoiceOption>,
    val readerMode: ReaderMode,
    /** The file the book was made from is there. */
    val hasOriginal: Boolean = true,
    val searchInPictures: Set<Int> = emptySet(),
    /** The page and the picture whose words were just added, which can still be undone. */
    val addedPicture: Pair<Int, Int>? = null
)

data class ReaderPageItem(
    val pageNumber: Int,
    val text: String,
    val sentenceStartIndex: Int,
    val sentenceEndIndexExclusive: Int,
    val sentenceRanges: List<ReaderPartSentenceRange>
) {
    fun toReaderPart(partIndex: Int = 0): ReaderPart {
        return ReaderPart(
            index = partIndex,
            pageRange = ReaderPageRange(partIndex, pageNumber, pageNumber),
            sentenceStartIndex = sentenceStartIndex,
            sentenceEndIndexExclusive = sentenceEndIndexExclusive,
            text = text,
            sentenceRanges = sentenceRanges
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
    state: ReaderScreenState,
    listState: LazyListState,
    hasCanvas: Boolean,
    onBackToLibrary: () -> Unit,
    onSentenceClick: (Int) -> Unit,
    onSentenceDoubleTap: (Int) -> Unit,
    onPlayPause: () -> Unit,
    onStop: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onRateChange: (Float) -> Unit,
    onPitchChange: (Float) -> Unit,
    onFontSizeChange: (Int) -> Unit,
    onSectionSpacingChange: (Int) -> Unit = {},
    onToggleQueue: () -> Unit,
    onToggleBookmark: (Int) -> Unit,
    onEditNote: (Int) -> Unit,
    onEditNotes: (List<Int>) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onNextSearchMatch: () -> Unit,
    onPreviousSearchMatch: () -> Unit,
    onOpenReaderSettings: () -> Unit,
    onOpenPronunciationRules: () -> Unit,
    onOpenVoiceStudio: () -> Unit,
    onOpenNarrationStudio: () -> Unit,
    onOpenDocumentNotes: () -> Unit,
    onExportStudyGuidePdf: () -> Unit = {},
    onOpenCanvas: () -> Unit,
    /** Shows the table that starts at this sentence in the original; null when the book has none. */
    onOpenOriginalTable: ((Int) -> Unit)? = null,
    onOpenStudyTools: () -> Unit,
    onOpenTranslationTools: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onOpenReadingLists: () -> Unit,
    onOpenReadingHistory: () -> Unit,
    onAskCurrentSection: () -> Unit,
    onSelectAskAiAssistant: (AiAssistantOption, String) -> Unit,
    onOpenTextEditor: () -> Unit,
    onStartRecord: () -> Unit,
    onExportAudio: () -> Unit,
    onCopySelection: (String) -> Unit,
    onShareSelection: (String) -> Unit,
    onDefineSelection: (ReaderTextSelection) -> Unit,
    onTranslateSelection: (ReaderTextSelection) -> Unit,
    onAskAiSelection: (String) -> Unit,
    onEditSpeechSelection: (String) -> Unit,
    onReadSelection: (String) -> Unit,
    onEditExtractedSelection: (ReaderTextSelection) -> Unit,
    onAddPictureText: (Int, Int) -> Unit = { _, _ -> },
    onUndoPictureText: () -> Unit = {},
    onPlayQueue: () -> Unit,
    onVoiceSelected: (TtsVoiceOption) -> Unit,
    onPreviewVoice: (TtsVoiceOption) -> Unit = {},
    onLoadVoices: () -> Unit = {},
    voicesLoading: Boolean = false,
    voiceEngineControls: VoiceEngineControls = VoiceEngineControls(),
    onReaderModeChange: (ReaderMode) -> Unit,
    onPaperToneModeChange: (PaperToneMode) -> Unit = {},
    onAddGeneralNote: () -> Unit = {},
    onAddBookmarkGroup: (List<Int>, String) -> Unit = { _, _ -> },
    onShareToAi: (ShareScope, ReaderTextSelection?, IntRange?, Boolean) -> Unit = { _, _, _, _ -> },
    showShareToAi: Boolean = false,
    onDismissShareToAi: () -> Unit = {},
    sharedTransitionScope: androidx.compose.animation.SharedTransitionScope? = null,
    animatedVisibilityScope: androidx.compose.animation.AnimatedVisibilityScope? = null,
    onReadingSettingsChange: (com.veritas.reader.ReaderSettings) -> Unit = {}
) {
    val document = state.document
    val currentIndex = state.currentIndex
    val isPlaying = state.isPlaying
    val isBackgroundActive = state.isBackgroundActive
    val rate = state.rate
    val pitch = state.pitch
    val statusMessage = state.statusMessage
    val queueCount = state.queueCount
    val isQueued = state.isQueued
    val annotations = state.annotations
    state.pronunciationRuleCount
    val readerSettings = state.readerSettings
    state.voiceSettings
    val narrationSettings = state.narrationSettings
    val askAiSettings = state.askAiSettings
    val sleepTimerSnapshot = VeritasSleepTimerSnapshot(
        durationMillis = state.sleepTimerDurationMillis,
        endsAtMillis = state.sleepTimerEndsAtMillis,
        action = state.sleepTimerAction
    ).takeIf { state.sleepTimerDurationMillis > 0L && it.isActive() }
    val searchQuery = state.searchQuery
    val searchMatches = state.searchMatches
    val searchCursor = state.searchCursor
    // A word that is only in a picture must not colour the sentence beside it.
    val textMatches = remember(searchMatches, state.searchInPictures) { searchMatches.mapIndexed { place, sentence -> if (place in state.searchInPictures) -1 else sentence } }
    val hasCanvas = state.hasCanvas
    val context = LocalContext.current
    val density = LocalDensity.current
    LocalHapticFeedback.current
    var showTools by remember { mutableStateOf(false) }
    var showControlsSheet by remember { mutableStateOf(false) }
    var showVoiceList by remember { mutableStateOf(false) }
    var showFontSheet by remember { mutableStateOf(false) }
    var showDocumentDetails by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    LaunchedEffect(state.searchQuery) {
        if (state.searchQuery.isNotBlank()) showSearch = true
    }
    var showBookmarks by remember { mutableStateOf(false) }
    var showOutline by remember { mutableStateOf(false) }
    var outlineOrigin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Unspecified) }
    var showRsvpSpeedReader by remember(document.id) { mutableStateOf(false) }
    var showJumpToPageDialog by remember(document.id) { mutableStateOf(false) }
    val showAudioMode = state.readerMode == ReaderMode.LISTEN
    // "Select to here": the first sentences are kept while the reader goes to the last one, over as many pages as needed.
    var spanStart by remember(document.id, document.rawText) { mutableStateOf<IntRange?>(null) }
    var span by remember(document.id, document.rawText) { mutableStateOf<ReaderTextSelection?>(null) }
    var askedLink by remember(document.id) { mutableStateOf<com.veritas.reader.PageLink?>(null) }
    // A note's words and the way to it, after a tap on its raised number.
    var shownNote by remember(document.id, document.rawText) { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    fun clearSpan() {
        shownNote = null
        spanStart = null
        span = null
    }
    LaunchedEffect(showAudioMode) {
        if (showAudioMode) {
            showTools = false
            if (showSearch) {
                showSearch = false
                onSearchQueryChange("")
            }
            showBookmarks = false
            clearSpan()
        }
    }
    var selectedTextSelection by remember(document.id) { mutableStateOf<ReaderTextSelection?>(null) }
    var selectedTextView by remember(document.id) { mutableStateOf<TextView?>(null) }
    // The selected sentences while a selection has reached the end of its piece of the page, where Android's handles stop.
    var furtherFrom by remember(document.id, document.rawText) { mutableStateOf<IntRange?>(null) }
    val holdPage = selectedTextSelection != null || spanStart != null || span != null
    var pinchInProgress by remember(document.id) { mutableStateOf(false) }
    var feedbackSentenceIndex by remember(document.id) { mutableStateOf<Int?>(null) }
    var colorPaletteTargetIndexes by remember { mutableStateOf<List<Int>?>(null) }
    var showShareToAiSheet by remember { mutableStateOf(false) }
    var shareToAiSelection by remember { mutableStateOf<ReaderTextSelection?>(null) }
    var shareToAiNoPrompt by remember { mutableStateOf(false) }
    TrackReaderOverlay(if (showAudioMode) "listen" else "main",
        showTools || showDocumentDetails || showBookmarks || showOutline || showJumpToPageDialog ||
            showShareToAiSheet || colorPaletteTargetIndexes != null)
    var interactionTrigger by remember { mutableLongStateOf(0L) }
    LaunchedEffect(showShareToAi) {
        if (showShareToAi) {
            shareToAiSelection = null
            shareToAiNoPrompt = true
            showShareToAiSheet = true
        }
    }
    KeepScreenAwake(enabled = (state.readerMode == ReaderMode.TEXT), interactionTrigger = interactionTrigger)

    androidx.activity.compose.BackHandler(enabled = true) {
        when {
            showDocumentDetails -> showDocumentDetails = false
            showTools -> showTools = false
            showJumpToPageDialog -> showJumpToPageDialog = false
            showOutline -> showOutline = false
            showBookmarks -> showBookmarks = false
            showSearch -> {
                showSearch = false
                onSearchQueryChange("")
            }
            showRsvpSpeedReader -> showRsvpSpeedReader = false
            showShareToAiSheet -> showShareToAiSheet = false
            spanStart != null || span != null || shownNote != null -> clearSpan()
            selectedTextSelection != null -> {
                clearNativeTextSelection(selectedTextView)
                selectedTextView?.clearFocus()
                selectedTextSelection = null
            }
            else -> onBackToLibrary()
        }
    }

    val readerModel = remember(document.rawText, document.pageCount, document.chunks.size) {
        ReaderTextModelCache.get(document.id, document.rawText, document.pageCount)
    }

    val totalPages = remember(readerModel) {
        maxOf(
            readerModel.pageCount,
            readerModel.sentences.maxOfOrNull { it.pageNumber } ?: 1
        ).coerceAtLeast(1)
    }
    val pageItems = remember(readerModel) {
        val sentencesByPage = readerModel.sentences.groupBy { it.pageNumber }
        val maxPage = maxOf(
            totalPages,
            sentencesByPage.keys.maxOrNull() ?: 1
        )
        var runningSentenceIndex = 0
        (1..maxPage).map { pageNum ->
            val pageSentences = sentencesByPage[pageNum].orEmpty()
            if (pageSentences.isNotEmpty()) {
                val textBuilder = StringBuilder()
                val ranges = mutableListOf<ReaderPartSentenceRange>()
                pageSentences.forEachIndexed { i, sentence ->
                    val prevSentence = pageSentences.getOrNull(i - 1)
                    val sep = if (i == 0) "" else ReaderTextIndex.displaySeparator(
                        rawSeparator = sentence.separatorBefore,
                        previousSentence = prevSentence,
                        currentSentence = sentence
                    )
                    textBuilder.append(sep)
                    val start = textBuilder.length
                    textBuilder.append(sentence.text)
                    val end = textBuilder.length
                    ranges.add(ReaderPartSentenceRange(sentence.index, start, end))
                }
                val pageText = textBuilder.toString()
                runningSentenceIndex = pageSentences.last().index + 1
                ReaderPageItem(
                    pageNumber = pageNum,
                    text = pageText,
                    sentenceStartIndex = pageSentences.first().index,
                    sentenceEndIndexExclusive = runningSentenceIndex,
                    sentenceRanges = ranges
                )
            } else {
                val safeIndex = runningSentenceIndex.coerceIn(0, (readerModel.sentences.size - 1).coerceAtLeast(0))
                ReaderPageItem(
                    pageNumber = pageNum,
                    text = "",
                    sentenceStartIndex = safeIndex,
                    sentenceEndIndexExclusive = safeIndex,
                    sentenceRanges = emptyList()
                )
            }
        }.ifEmpty {
            val part = readerModel.parts.firstOrNull()
            listOf(
                ReaderPageItem(
                    pageNumber = 1,
                    text = part?.text.orEmpty(),
                    sentenceStartIndex = part?.sentenceStartIndex ?: 0,
                    sentenceEndIndexExclusive = part?.sentenceEndIndexExclusive ?: 0,
                    sentenceRanges = part?.sentenceRanges.orEmpty()
                )
            )
        }
    }

    val currentPageNumber = remember(readerModel.sentences, currentIndex) {
        readerModel.sentences.getOrNull(currentIndex)?.pageNumber ?: 1
    }
    val twoPages = showsTwoPages(readerSettings)
    val pagerState = rememberPagerState(
        initialPage = leftPage((pageItems.indexOfFirst { it.pageNumber == currentPageNumber }.takeIf { it >= 0 } ?: (currentPageNumber - 1))
            .coerceIn(0, (pageItems.size - 1).coerceAtLeast(0)), twoPages)
    ) { pagerPages(pageItems.size, twoPages) }
    val continuous = readerSettings.readingLayout == "scroll"
    val continuousState = rememberLazyListState(initialFirstVisibleItemIndex = pagerState.currentPage)
    var manualScrollSentence by remember(document.id) { mutableStateOf<Int?>(null) }
    val continuousSentenceOffsets = remember(document.id) { mutableMapOf<Int, Map<Int, Int>>() }
    val coroutineScope = rememberCoroutineScope()
    /** Where Vern itself put the page. Only a stop somewhere else is the reader's own scroll and moves their place. */
    var placedAt by remember(document.id) { mutableStateOf(-1 to 0) }
    fun scrollPosition() = continuousState.firstVisibleItemIndex to continuousState.firstVisibleItemScrollOffset
    suspend fun placeAt(page: Int, offset: Int = 0) {
        continuousState.scrollToItem(page, offset)
        placedAt = scrollPosition()
    }

    val latestIsPlaying = rememberUpdatedState(isPlaying)
    val latestTwoPages = rememberUpdatedState(twoPages)
    val latestCurrentIndex = rememberUpdatedState(currentIndex)
    val latestPageItems = rememberUpdatedState(pageItems)
    val latestSentences = rememberUpdatedState(readerModel.sentences)
    val handleSentenceClick: (Int) -> Unit = remember(onSentenceClick) {
        { idx ->
            onSentenceClick(idx)
        }
    }
    val handleJumpToDestination: (Int?, Int) -> Unit = remember(onSentenceClick, continuous, twoPages) {
        { targetPageNum, targetSentenceIdx ->
            if (targetPageNum != null) {
                val pageIdx = (latestPageItems.value.indexOfFirst { it.pageNumber == targetPageNum }
                    .takeIf { it >= 0 } ?: (targetPageNum - 1))
                    .coerceIn(0, (latestPageItems.value.size - 1).coerceAtLeast(0))
                coroutineScope.launch {
                    if (continuous) placeAt(pageIdx) else pagerState.scrollToPage(leftPage(pageIdx, twoPages))
                }
            }
            onSentenceClick(targetSentenceIdx)
        }
    }
    val handleSentenceDoubleTap: (Int) -> Unit = remember(onSentenceDoubleTap) {
        { idx ->
            feedbackSentenceIndex = idx
            onSentenceDoubleTap(idx)
        }
    }

    val curlPages = readerSettings.pageTurnStyle == "flip" && !readerSettings.reduceMotion && !twoPages
    val pageSyncMotion = VeritasMotion.spatialSlow<Float>()
    // The page curl follows the finger from where it takes the page (CornerPageCurl.kt, owner 21 December 2026).
    val cornerCurl = rememberCornerCurlState(pagerState)
    val readerRtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl

    suspend fun navigateReaderPage(page: Int) {
        val target = leftPage(page, twoPages)
        when {
            readerSettings.reduceMotion || readerSettings.pageTurnStyle == "none" ->
                pagerState.scrollToPage(target)
            curlPages && kotlin.math.abs(target - pagerState.settledPage) > 1 ->
                pagerState.scrollToPage(target)
            curlPages -> cornerCurl.turn(target - pagerState.settledPage)
            else -> pagerState.animateScrollToPage(target)
        }
    }

    LaunchedEffect(pinchInProgress, curlPages, continuous) {
        if (pinchInProgress && curlPages && !continuous && pagerState.currentPageOffsetFraction != 0f) {
            pagerState.requestScrollToPage(pagerState.settledPage)
        }
    }

    // Turning the tablet to its side can find an odd page at the left.
    LaunchedEffect(twoPages) {
        if (twoPages && pagerState.currentPage % 2 != 0) pagerState.scrollToPage(leftPage(pagerState.currentPage, true))
    }

    var followedPage by remember(document.id, continuous) { mutableStateOf<Int?>(null) }
    LaunchedEffect(currentPageNumber, pageItems.size, holdPage, continuous, twoPages) {
        if (holdPage || selectedTextView?.hasSelection() == true) return@LaunchedEffect
        val targetPage = leftPage((pageItems.indexOfFirst { it.pageNumber == currentPageNumber }.takeIf { it >= 0 } ?: (currentPageNumber - 1))
            .coerceIn(0, (pageItems.size - 1).coerceAtLeast(0)), twoPages)
        if (continuous) {
            // Closing a selection must not throw the reader back to the page they started from.
            if (manualScrollSentence != currentIndex && followedPage != targetPage) placeAt(targetPage)
            followedPage = targetPage
            return@LaunchedEffect
        }
        if (pagerState.isScrollInProgress) {
            val pageBeforeScroll = pagerState.settledPage
            androidx.compose.runtime.snapshotFlow { pagerState.isScrollInProgress }
                .first { !it }
            // A manual page turn updates the sentence from the settled-page observer.
            // An older sentence-follow request must not send the reader back.
            if (!latestIsPlaying.value && pagerState.settledPage != pageBeforeScroll) return@LaunchedEffect
        }
        if (pagerState.currentPage != targetPage) {
            if (curlPages) {
                navigateReaderPage(targetPage)
            } else if (!readerSettings.reduceMotion && readerSettings.pageTurnStyle != "none" && latestIsPlaying.value) {
                pagerState.animateScrollToPage(
                    page = targetPage,
                    animationSpec = pageSyncMotion
                )
            } else {
                pagerState.scrollToPage(targetPage)
            }
        }
    }

    LaunchedEffect(continuous, continuousState) {
        if (!continuous) return@LaunchedEffect
        placedAt = scrollPosition()
        androidx.compose.runtime.snapshotFlow { continuousState.isScrollInProgress }.collect { scrolling ->
            if (!scrolling && !latestIsPlaying.value && selectedTextSelection == null && scrollPosition() != placedAt) {
                placedAt = scrollPosition()
                val item = latestPageItems.value.getOrNull(continuousState.firstVisibleItemIndex)
                if (item != null && item.sentenceRanges.isNotEmpty()) {
                    val offsets = continuousSentenceOffsets[continuousState.firstVisibleItemIndex].orEmpty()
                    val anchor = offsets.entries.filter { it.value <= continuousState.firstVisibleItemScrollOffset }
                        .maxByOrNull { it.value }?.key ?: item.sentenceStartIndex
                    if (anchor != latestCurrentIndex.value) {
                        manualScrollSentence = anchor
                        onSentenceClick(anchor)
                    }
                }
            }
        }
    }

    val docRepository = remember(context) { DocumentRepository(context.applicationContext) }
    val visibleReadingPage = if (continuous) continuousState.firstVisibleItemIndex else pagerState.settledPage

    // Return to your place (owner, 21 December 2026): see ReturnToPlacePill.kt for when it shows.
    var restingPage by remember(document.id) { mutableStateOf<Int?>(null) }
    var restingSentence by remember(document.id) { mutableStateOf<Int?>(null) }
    LaunchedEffect(visibleReadingPage, isPlaying, document.id) {
        if (isPlaying) { restingPage = null; return@LaunchedEffect }
        if (restingPage != null) kotlinx.coroutines.delay(RestingPageMillis)
        restingPage = visibleReadingPage
        restingSentence = latestCurrentIndex.value
    }
    val spokenPageIdx = (pageItems.indexOfFirst { it.pageNumber == currentPageNumber }.takeIf { it >= 0 } ?: (currentPageNumber - 1))
        .coerceIn(0, (pageItems.size - 1).coerceAtLeast(0))
    val fingerPage = if (continuous) continuousState.firstVisibleItemIndex else pagerState.currentPage
    // Counted in turns: a pair of pages is one.
    val perTurn = if (twoPages) 2 else 1
    val returnTarget = returnToPlaceTarget(isPlaying, fingerPage / perTurn, spokenPageIdx / perTurn, restingPage?.div(perTurn))?.times(perTurn)
        ?.takeIf { !holdPage && pageItems.size > 1 }
    val returnToPlace: () -> Unit = {
        val target = returnTarget
        val sentence = restingSentence
        if (target != null) coroutineScope.launch {
            if (continuous) placeAt(target) else navigateReaderPage(target)
            if (!isPlaying && sentence != null) onSentenceClick(sentence)
        }
    }
    LaunchedEffect(visibleReadingPage, document.id) {
        val curPageIdx = visibleReadingPage
        val pagesToPrefetch = listOfNotNull(
            pageItems.getOrNull(curPageIdx)?.pageNumber,
            pageItems.getOrNull(curPageIdx - 1)?.pageNumber,
            pageItems.getOrNull(curPageIdx + 1)?.pageNumber,
            pageItems.getOrNull(curPageIdx + 2)?.pageNumber
        ).distinct()
        withContext(Dispatchers.IO) {
            for (pageNum in pagesToPrefetch) {
                DocumentPageImageLoader.loadPageMedia(context, docRepository, document.id.orEmpty(), pageNum)
            }
        }
    }

    LaunchedEffect(pagerState, continuous) {
        if (continuous) return@LaunchedEffect
        androidx.compose.runtime.snapshotFlow { pagerState.settledPage to pagerState.isScrollInProgress }
            .collect { (pageIdx, scrolling) ->
                if (!scrolling) {
                    val pages = latestPageItems.value
                    // Of an open pair, either page may hold the place.
                    val targetPageItem = pages.getOrNull(pageIdx + 1)?.takeIf {
                        latestTwoPages.value && latestCurrentIndex.value in it.sentenceStartIndex until it.sentenceEndIndexExclusive
                    } ?: pages.getOrNull(pageIdx)
                    val hasOwnSentences = targetPageItem != null && targetPageItem.sentenceRanges.isNotEmpty()
                    if (!continuous && targetPageItem != null && hasOwnSentences && !latestIsPlaying.value) {
                        val activeIdx = latestCurrentIndex.value
                        val isAlreadyOnTargetPage = activeIdx in targetPageItem.sentenceStartIndex until targetPageItem.sentenceEndIndexExclusive
                        val currentSentencePage =
                            latestSentences.value.getOrNull(activeIdx)?.pageNumber ?: 1
                        if (!isAlreadyOnTargetPage && currentSentencePage != targetPageItem.pageNumber) {
                            onSentenceClick(targetPageItem.sentenceStartIndex)
                        }
                    }
                }
            }
    }

    LaunchedEffect(pagerState) {
        androidx.compose.runtime.snapshotFlow { pagerState.currentPage }
            .collect {
                shownNote = null
                if (selectedTextSelection != null) {
                    clearNativeTextSelection(selectedTextView)
                    selectedTextView?.clearFocus()
                    selectedTextSelection = null
                }
            }
    }
    LaunchedEffect(pagerState) {
        androidx.compose.runtime.snapshotFlow { pagerState.isScrollInProgress }
            .collect { inProgress ->
                if (inProgress && selectedTextSelection != null) {
                    clearNativeTextSelection(selectedTextView)
                    selectedTextView?.clearFocus()
                    selectedTextSelection = null
                }
            }
    }

    val currentPart = readerModel.partForSentence(currentIndex)
    val currentPartIndex = currentPart?.index ?: 0
    val progress =
        if (document.chunks.isEmpty()) 0f else ((currentIndex + 1).toFloat() / document.chunks.size.toFloat()).coerceIn(
            0f,
            1f
        )
    val progressLabel = if (document.chunks.isEmpty()) {
        "${localizedUiValue(0)} / ${localizedUiValue(0)}"
    } else {
        menuString(
            R.string.reader_page_sentence_progress,
            currentPageNumber,
            totalPages,
            currentIndex + 1,
            document.chunks.size
        )
    }
    annotations.count { it.type == AnnotationType.BOOKMARK }
    annotations.count { it.type == AnnotationType.NOTE }
    currentPartIndex > 0
    currentPartIndex < readerModel.parts.lastIndex
    readerModel.parts.getOrNull(currentPartIndex - 1)?.sentenceStartIndex ?: 0
    readerModel.parts.getOrNull(currentPartIndex + 1)?.sentenceStartIndex
        ?: document.chunks.lastIndex

    LaunchedEffect(feedbackSentenceIndex) {
        if (feedbackSentenceIndex != null) {
            delay(420)
            feedbackSentenceIndex = null
        }
    }

    val isCollapsible = state.readerSettings.collapsibleReaderBars
    val dockRail = dockAsRail()
    var topBarVisible by rememberSaveable(isCollapsible) { mutableStateOf(true) }
    var bottomBarVisible by rememberSaveable(isCollapsible) { mutableStateOf(true) }

    val effectiveTopBarVisible = !isCollapsible || topBarVisible
    val effectiveBottomBarVisible = !isCollapsible || bottomBarVisible
    val isImmersiveTextReading = !showAudioMode && !effectiveTopBarVisible && !effectiveBottomBarVisible

    // Synchronize Android status and navigation bars with immersive reading mode in both portrait and landscape,
    // allowing normal Android edge swipe gestures to temporarily reveal system bars.
    val view = LocalView.current
    LaunchedEffect(isImmersiveTextReading, view) {
        val window = (context as? Activity)?.window ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, view)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (isImmersiveTextReading) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }
    DisposableEffect(view) {
        onDispose {
            val window = (context as? Activity)?.window ?: return@onDispose
            WindowCompat.getInsetsController(window, view).show(WindowInsetsCompat.Type.systemBars())
        }
    }

    val topBarOffset by animateFloatAsState(
        targetValue = if (effectiveTopBarVisible) 0f else -650f,
        animationSpec = VeritasMotion.spatial(),
        label = "readerTopBarOffset"
    )
    val bottomBarOffset by animateFloatAsState(
        targetValue = if (effectiveBottomBarVisible && spanStart == null && span == null && shownNote == null) 0f else 450f,
        animationSpec = VeritasMotion.spatial(),
        label = "readerBottomBarOffset"
    )

    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    var measuredTopBarHeightPx by remember { mutableIntStateOf(0) }
    val measuredTopBarDp = if (measuredTopBarHeightPx > 0) {
        with(density) { measuredTopBarHeightPx.toDp() }
    } else {
        topInset + 92.dp
    }
    // When top controls collapse, remove all reserved top layout height (0.dp) so the reading surface
    // truly expands edge-to-edge without an invisible spacer.
    val animatedTopPadding by animateDpAsState(
        targetValue = if (effectiveTopBarVisible) measuredTopBarDp else 0.dp,
        animationSpec = VeritasMotion.spatial(),
        label = "animatedTopPadding"
    )

    // What of the page the reader can see, in the window: it ends where the dock begins.
    val pageBounds = remember { FloatArray(2) }
    val dockCover = if (dockRail || !effectiveBottomBarVisible) 0f else with(density) {
        (WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 84.dp).toPx()
    }

    val paperTone = PaperToneMode.fromString(readerSettings.paperToneMode)
    val (canvasBg, _) = getCanvasColors(paperTone)
    val isTransitionSettled = animatedVisibilityScope?.transition?.let {
        it.currentState == EnterExitState.Visible && it.targetState == EnterExitState.Visible
    } ?: true
    val glassEnabled = VeritasPackStyle.glassChromeEnabled() && com.veritas.reader.isDeviceGlassCapable()
    val readerBackdrop = if (glassEnabled) com.veritas.reader.rememberVeritasLayerBackdrop() else null
    val effectiveBackdrop = if (isTransitionSettled) readerBackdrop else null

    if (!showAudioMode) {
        com.veritas.reader.VeritasBackdropProvider(effectiveBackdrop) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(canvasBg)
                    .monitorReadingActivity { interactionTrigger = System.currentTimeMillis() }
            ) {
                // 1. Full-bleed Reading Content Surface (extends to bottom edge behind the floating player)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .recordVeritasBackdrop(effectiveBackdrop, isTransitionSettled && glassEnabled)
                        .background(canvasBg)
                        .padding(top = animatedTopPadding.coerceAtLeast(0.dp))
                        // Landscape: the dock stands at the right edge, so the page stops short of it.
                        .padding(end = if (dockRail) DockRailSpace else 0.dp)
                ) {
                // Nothing inside the recorded page may sample that recording: it would draw itself without end
                // (Notes selection bar crash, 21 December 2026). Glass in here takes its solid look.
                androidx.compose.runtime.CompositionLocalProvider(com.veritas.reader.LocalVeritasBackdrop provides null) {
                    if (document.chunks.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_no_readable_text_found))
                        }
                    } else {
                        Box(
                            modifier = Modifier.fillMaxSize().onGloballyPositioned {
                                pageBounds[0] = it.positionInWindow().y
                                pageBounds[1] = pageBounds[0] + it.size.height
                            }
                        ) {
                            val renderReadingPage: @Composable (Int) -> Unit = { pageIndex ->
                                ReaderPageItemView(
                                    pageIndex = pageIndex,
                                    pageItems = pageItems,
                                    document = document,
                                    currentIndex = currentIndex,
                                    currentPageNumber = currentPageNumber,
                                    isPlaying = isPlaying,
                                    feedbackSentenceIndex = feedbackSentenceIndex,
                                    annotations = annotations,
                                    searchMatches = textMatches,
                                    foundInPicture = if (searchCursor in state.searchInPictures) searchMatches.getOrNull(searchCursor) else null,
                                    addedPicture = state.addedPicture,
                                    onAddPictureText = onAddPictureText,
                                    onUndoPictureText = onUndoPictureText,
                                    searchCursor = searchCursor,
                                    state = state,
                                    readerSettings = readerSettings,
                                    pagerState = pagerState,
                                    twoPages = twoPages,
                                    selectedTextView = selectedTextView,
                                    holdPage = holdPage,
                                    readerModel = readerModel,
                                    isCollapsible = isCollapsible,
                                    bottomBarVisible = effectiveBottomBarVisible,
                                    onLinkTap = { askedLink = it },
                                    onNoteTap = { words, goTo -> shownNote = words to goTo },
                                    onOpenOriginal = onOpenCanvas,
                                    onOpenOriginalTable = onOpenOriginalTable,
                                    onToggleBars = {
                                        if (shownNote != null) shownNote = null
                                        else if (isCollapsible) {
                                            topBarVisible = !topBarVisible
                                            bottomBarVisible = topBarVisible
                                        }
                                    },
                                    onHideBars = {
                                        topBarVisible = false
                                        bottomBarVisible = false
                                    },
                                    onSentenceClick = handleSentenceClick,
                                    onSentenceDoubleTap = handleSentenceDoubleTap,
                                    onSentenceLongPress = { },
                                    onToggleBookmark = onToggleBookmark,
                                    onEditNotes = onEditNotes,
                                    onTranslateSelection = onTranslateSelection,
                                    onCopySelection = onCopySelection,
                                    onDefineSelection = onDefineSelection,
                                    onShareSelection = onShareSelection,
                                    onEditSpeechSelection = onEditSpeechSelection,
                                    onEditExtractedSelection = onEditExtractedSelection,
                                    onAskAiSelection = onAskAiSelection,
                                    onReadSelection = onReadSelection,
                                    onSearchTriggered = { q ->
                                        onSearchQueryChange(q)
                                        showSearch = true
                                    },
                                    onSelectionChanged = { selectedTextSelection = it },
                                    // Every text on the page reports itself; the one with the selection keeps its place.
                                    onTextViewBound = { if (it?.hasSelection() == true || selectedTextView?.hasSelection() != true) selectedTextView = it },
                                    selectedSentences = span?.let { it.firstSentenceIndex until it.endSentenceIndexExclusive } ?: spanStart,
                                    onSelectToHere = { clearSpan(); spanStart = it },
                                    onSelectFurther = { furtherFrom = it },
                                    onSentenceTap = spanStart?.let { start -> { sentence ->
                                        spanStart = null
                                        span = com.veritas.reader.SentenceSpan.select(readerModel, minOf(sentence, start.first), maxOf(sentence, start.last))
                                    } },
                                    readingArea = { pageBounds[0] to pageBounds[1] - dockCover },
                                    onScrollPages = { step ->
                                        coroutineScope.launch { continuousState.followSelection(step) }
                                    },
                                    onOpenColorPalette = { colorPaletteTargetIndexes = it },
                                    onOpenShareToAi = { sel, noPrompt ->
                                        shareToAiSelection = sel
                                        shareToAiNoPrompt = noPrompt
                                        showShareToAiSheet = true
                                    },
                                    onFontSizeChange = onFontSizeChange,
                                    onPinchChanged = { pinchInProgress = it },
                                    continuous = continuous,
                                    onSentenceOffsets = { continuousSentenceOffsets[pageIndex] = it },
                                    onActiveOffset = { offset ->
                                        if (continuous && manualScrollSentence != currentIndex && !continuousState.isScrollInProgress && !holdPage) {
                                            coroutineScope.launch {
                                                placeAt(pageIndex, offset)
                                            }
                                        }
                                    }
                                )
                            }
                            if (continuous) {
                                LazyColumn(
                                    Modifier
                                        .fillMaxSize()
                                        .testTag("reader-continuous-scroll"),
                                    state = continuousState,
                                    overscrollEffect = rememberReaderEdgeStretch()
                                ) {
                                    itemsIndexed(pageItems, key = { _, page -> page.pageNumber }) { pageIndex, _ ->
                                        renderReadingPage(pageIndex)
                                    }
                                }
                            } else {
                                // Not switched off for a pinch: taking the gesture away mid-pinch also ended the pinch. The curl
                                // steps aside by itself when a second finger lands (owner, 21 December 2026).
                                Box(Modifier.fillMaxSize().cornerCurlGestures(cornerCurl,
                                    curlPages && selectedTextSelection == null, readerRtl)) {
                                val pairMotion = VeritasMotion.spatial<Float>()
                                HorizontalPager(
                                    state = pagerState,
                                    modifier = Modifier.fillMaxSize(),
                                    // With the curl on, the curl takes the drags and the pager only holds the page.
                                    userScrollEnabled = !curlPages && selectedTextSelection == null && !pinchInProgress,
                                    pageSize = if (twoPages) HalfWidthPage else androidx.compose.foundation.pager.PageSize.Fill,
                                    flingBehavior = if (twoPages) remember(pagerState, density, pairMotion) { PairTurn(pagerState, density, pairMotion) }
                                    else androidx.compose.foundation.pager.PagerDefaults.flingBehavior(
                                        state = pagerState,
                                        snapAnimationSpec = VeritasMotion.spatial<Float>()
                                    ),
                                    pageSpacing = 0.dp,
                                    // The curl needs the next and previous pages drawn, even on low-memory phones.
                                    beyondViewportPageCount = if (com.veritas.reader.AppMemory.lowRam && !curlPages) 0 else if (twoPages) 2 else 1,
                                    key = { pageItems.getOrNull(it)?.pageNumber ?: it }
                                ) { pageIndex ->
                                    if (pageIndex > pageItems.lastIndex) Box(Modifier.fillMaxSize())
                                    else if (curlPages) {
                                        CurlPage(cornerCurl, pageIndex) {
                                            renderReadingPage(pageIndex)
                                        }
                                    } else {
                                    val flip = readerSettings.pageTurnStyle == "hinge" && !twoPages && !readerSettings.reduceMotion && pagerState.isScrollInProgress
                                    Box(
                                        Modifier
                                            .fillMaxSize()
                                            .zIndex(if (pagerState.currentPage == pageIndex) 1f else 0f)
                                            .graphicsLayer {
                                                if (flip) {
                                                    val offset = ((pagerState.currentPage - pageIndex) + pagerState.currentPageOffsetFraction).coerceIn(-1f, 1f)
                                                    translationX = offset * size.width
                                                    rotationY = -offset * 90f
                                                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(if (offset > 0f) 0f else 1f, .5f)
                                                    cameraDistance = 18f * density.density
                                                    shadowElevation = kotlin.math.abs(offset) * 10.dp.toPx()
                                                }
                                            }
                                            .drawWithContent {
                                                drawContent()
                                                if (flip) {
                                                    val fold = kotlin.math.abs((pagerState.currentPage - pageIndex) + pagerState.currentPageOffsetFraction).coerceIn(0f, 1f)
                                                    drawRect(
                                                        androidx.compose.ui.graphics.Brush.horizontalGradient(
                                                            listOf(
                                                                androidx.compose.ui.graphics.Color.Black.copy(alpha = fold * .18f),
                                                                androidx.compose.ui.graphics.Color.Transparent,
                                                                androidx.compose.ui.graphics.Color.Black.copy(alpha = fold * .08f)
                                                            )
                                                        )
                                                    )
                                                }
                                            }
                                    ) {
                                        renderReadingPage(pageIndex)
                                    }
                                    }
                                }
                                if (curlPages) CornerCurlOverlay(cornerCurl, canvasBg)
                                }
                            }
                        }
                    }
                }
}

                ReturnToPlacePill(
                    targetPageLabel = returnTarget?.let { localizedUiValue((pageItems.getOrNull(it)?.pageNumber ?: (it + 1))) },
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = animatedTopPadding + 12.dp).zIndex(5f),
                    pageColor = canvasBg,
                    onReturn = returnToPlace
                )

                // 2. Docked Top app bar (Collapsible; occupies 0 layout height when collapsed)
                ReaderTopAppBar(
                    onReadingSettingsChange = onReadingSettingsChange,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .onGloballyPositioned { coords ->
                            if (coords.size.height > 0) {
                                measuredTopBarHeightPx = coords.size.height
                            }
                        },
                        document = document,
                        progressLabel = progressLabel,
                        topBarOffset = topBarOffset,
                        pageColor = canvasBg,
                        topBarVisible = topBarVisible,
                        onBackToLibrary = onBackToLibrary,
                        showSearch = showSearch,
                        onToggleSearch = { visible ->
                            showSearch = visible
                            if (!visible) {
                                onSearchQueryChange("")
                            } else {
                                topBarVisible = true
                                bottomBarVisible = true
                            }
                        },
                        onOpenDocumentNotes = onOpenDocumentNotes,
                        onOpenOutline = { showOutline = true },
                        onOutlinePositioned = { outlineOrigin = it },
                        showTools = showTools,
                        onShowToolsChange = { showTools = it },
                        showBookmarks = showBookmarks,
                        onToggleBookmarks = { showBookmarks = it },
                        hasCanvas = hasCanvas,
                        noteCount = annotations.count { it.type == AnnotationType.NOTE },
                        narrationSettings = narrationSettings,
                        isQueued = isQueued,
                        queueCount = queueCount,
                        askAiSettings = askAiSettings,
                        onOpenCanvas = onOpenCanvas,
                        onOpenStudyTools = onOpenStudyTools,
                        onOpenTranslationTools = onOpenTranslationTools,
                        sleepTimerSnapshot = sleepTimerSnapshot,
                        onOpenSleepTimer = onOpenSleepTimer,
                        state = state,
                        onOpenReadingLists = onOpenReadingLists,
                        onOpenReadingHistory = onOpenReadingHistory,
                        onAskCurrentSection = onAskCurrentSection,
                        onOpenAskAi = { noPrompt ->
                            shareToAiSelection = null
                            shareToAiNoPrompt = noPrompt
                            showShareToAiSheet = true
                        },
                        onSelectAskAiAssistant = onSelectAskAiAssistant,
                        onOpenTextEditor = onOpenTextEditor,
                        onOpenTextSettings = { showControlsSheet = true },
                        onStartRecord = onStartRecord,
                        onOpenReaderSettings = onOpenReaderSettings,
                        onOpenVoiceStudio = onOpenVoiceStudio,
                        onOpenNarrationStudio = onOpenNarrationStudio,
                        onOpenPronunciationRules = onOpenPronunciationRules,
                        onExportAudio = onExportAudio,
                        onExportStudyGuidePdf = onExportStudyGuidePdf,
                        onToggleQueue = onToggleQueue,
                        onPlayQueue = onPlayQueue,
                        onOpenRsvpSpeedReader = { showRsvpSpeedReader = true },
                        onOpenDocumentDetails = { showDocumentDetails = true },
                        onOpenJumpToPage = { showJumpToPageDialog = true },
                        onAddGeneralNote = onAddGeneralNote,
                        onAddSentenceNote = { onEditNote(currentIndex) },
                        onOpenBookmarks = { showBookmarks = true },
                        onReaderModeChange = onReaderModeChange,
                        pageItems = pageItems,
                        pagerState = pagerState,
                        coroutineScope = coroutineScope,
                        progress = progress,
                        onSearchQueryChange = onSearchQueryChange,
                        onPaperToneModeChange = onPaperToneModeChange,
                        onSentenceClick = handleSentenceClick,
                        verticalPageIndex = if (continuous) visibleReadingPage else null,
                        onVerticalPageSelected = if (continuous) {
                            { target ->
                                coroutineScope.launch {
                                    placeAt(target)
                                    pageItems.getOrNull(target)?.takeIf { it.sentenceRanges.isNotEmpty() }?.let { onSentenceClick(it.sentenceStartIndex) }
                                }
                            }
                        } else {
                            null
                        }
                    )
                    val currentChunkText = remember(currentIndex, document.chunks) {
                        document.chunks.getOrNull(currentIndex)?.trim().orEmpty()
                    }
                    val isTablePlaying = remember(currentChunkText) {
                        SpeechSanitizer.isTableRow(currentChunkText)
                    }
                    val isFigurePlaying = remember(currentChunkText) {
                        currentChunkText.startsWith("Figure", ignoreCase = true) ||
                            currentChunkText.startsWith("Fig.", ignoreCase = true)
                    }

                    var dockHeightPx by remember { mutableIntStateOf(0) }

                    // 3. Floating Bottom Player Panel (Collapsible overlay; does not reserve permanent layout height)
                    Box(
                        modifier = Modifier
                            .align(if (dockRail) Alignment.CenterEnd else Alignment.BottomCenter)
                            .then(if (dockRail) Modifier.fillMaxHeight() else Modifier.fillMaxWidth())
                            .graphicsLayer { if (dockRail) translationX = bottomBarOffset else translationY = bottomBarOffset }
                            .onSizeChanged { dockHeightPx = it.height }
                            .testTag("reader-bottom-controls")
                    ) {
                        val curReadingPage = if (continuous) visibleReadingPage else pagerState.currentPage
                        val totalPages = pageItems.size.coerceAtLeast(1)

                        ReaderDock(
                            isPlaying = isPlaying,
                            isPreparing = com.veritas.reader.PlaybackStateStore.isPreparingFor(document.id),
                            pageIndex = curReadingPage,
                            pageCount = totalPages,
                            sleepTimer = sleepTimerSnapshot,
                            canGoPrevious = currentIndex > 0,
                            canGoNext = currentIndex < document.chunks.lastIndex || queueCount > 0,
                            onPlayPause = onPlayPause,
                            onPrevious = onPrevious,
                            onNext = onNext,
                            onModeChange = onReaderModeChange,
                            onOpenTools = { showControlsSheet = true },
                            pageColor = canvasBg,
                            vertical = dockRail,
                            hasOriginal = state.hasOriginal
                        )
                    }

                // Skips what is being read. It keeps its own place above the dock, and stays when the bars are put away.
                val skipBottom by animateDpAsState(
                    if (dockRail || !effectiveBottomBarVisible) WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 16.dp
                    else with(density) { dockHeightPx.toDp() } + 8.dp,
                    animationSpec = VeritasMotion.spatial(), label = "readerSkipBottom"
                )
                AnimatedVisibility(
                    visible = isPlaying && (isTablePlaying || isFigurePlaying) && furtherFrom == null && spanStart == null && span == null && shownNote == null && !showSearch,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = skipBottom.coerceAtLeast(0.dp)).zIndex(5f),
                    enter = fadeIn(VeritasMotion.effectsFast()) + slideInVertically(VeritasMotion.spatialFast()) { it / 2 },
                    exit = fadeOut(VeritasMotion.effectsFast()) + slideOutVertically(VeritasMotion.spatialFast()) { it / 2 }
                ) {
                    ReaderPillButton(menuString(if (isTablePlaying) com.veritas.reader.R.string.ui_skip_table else com.veritas.reader.R.string.ui_skip_figure), "reader-skip") {
                        val target = if (isTablePlaying) {
                            (currentIndex + 1 until document.chunks.size).firstOrNull { i ->
                                val t = document.chunks[i].trim()
                                !SpeechSanitizer.isTableRow(t) && !SpeechSanitizer.isTableSeparatorLine(t)
                            } ?: (document.chunks.size - 1)
                        } else {
                            (currentIndex + 1).coerceAtMost(document.chunks.lastIndex)
                        }
                        handleSentenceClick(target)
                    }
                }

                AnimatedVisibility(
                    visible = furtherFrom != null && spanStart == null && span == null && !showSearch,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = skipBottom.coerceAtLeast(0.dp)).zIndex(5f),
                    enter = fadeIn(VeritasMotion.effectsFast()),
                    exit = fadeOut(VeritasMotion.effectsFast())
                ) {
                    ReaderPillButton(menuString(com.veritas.reader.R.string.reader_select_further), "reader-select-further") {
                        val from = furtherFrom ?: return@ReaderPillButton
                        clearNativeTextSelection(selectedTextView)
                        clearSpan()
                        spanStart = from
                    }
                }

                if (spanStart != null || span != null) ReaderSpanBar(
                    model = readerModel,
                    span = span,
                    onClose = ::clearSpan,
                    onCopy = { onCopySelection(it.text); clearSpan() },
                    onHighlight = { colorPaletteTargetIndexes = it.sentenceIndexes; clearSpan() },
                    onNote = { onEditNotes(it.sentenceIndexes); clearSpan() },
                    onListen = { onReadSelection(it.text); clearSpan() },
                    onTranslate = { onTranslateSelection(it); clearSpan() },
                    onShare = { onShareSelection(it.text); clearSpan() },
                    onAskAi = {
                        shareToAiSelection = it
                        shareToAiNoPrompt = false
                        showShareToAiSheet = true
                        clearSpan()
                    },
                    pageColor = canvasBg,
                    modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp).zIndex(6f)
                )

                shownNote?.takeIf { spanStart == null && span == null }?.let { (words, goTo) ->
                    ReaderNoteCard(words, onClose = { shownNote = null }, onGoTo = { shownNote = null; goTo() },
                        modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp).zIndex(6f))
                }

                // Only the first of these that applies shows. The sentence card and search need the same place.
                Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding()
                    .padding(bottom = if (dockRail) 0.dp else 88.dp, end = if (dockRail) DockRailSpace else 0.dp).zIndex(5f)) {
                    val clear = !holdPage && !showSearch && shownNote == null
                    VernTipCard(VernTip.READER, readerSettings.showGestureTips, used = pinchInProgress || selectedTextSelection != null)
                    VernTipCard(VernTip.PAGE_CURL, curlPages && clear)
                    VernTipCard(VernTip.RETURN_PILL, returnTarget != null && clear)
                }

                // 4. Floating Search Panel (Anchored cleanly to IME keyboard)
                AnimatedVisibility(
                    visible = showSearch,
                    modifier = Modifier.align(Alignment.BottomCenter),
                    enter = fadeIn(VeritasMotion.effectsFast()) +
                        slideInVertically(VeritasMotion.spatialFast()) { it / 5 },
                    exit = fadeOut(VeritasMotion.effectsFast()) +
                        slideOutVertically(VeritasMotion.spatialFast()) { it / 5 }
                ) {
                    SearchPanel(
                        visible = showSearch,
                        query = searchQuery,
                        matchCount = searchMatches.size,
                        currentMatch = if (searchMatches.isEmpty()) 0 else searchCursor + 1,
                        inPicture = searchCursor in state.searchInPictures,
                        onQueryChange = onSearchQueryChange,
                        onPrevious = onPreviousSearchMatch,
                        onNext = onNextSearchMatch,
                        onClose = {
                            showSearch = false
                            onSearchQueryChange("")
                        },
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }

    askedLink?.let { link -> OpenLinkDialog(link) { askedLink = null } }

    ReaderDialogsAndSheetsHost(
        showAudioMode = showAudioMode,
        onListenFontSizeChange = { onReadingSettingsChange(readerSettings.copy(listenFontSizeSp = it)) },
        document = document,
        currentIndex = currentIndex,
        isPlaying = isPlaying,
        state = state,
        hasCanvas = state.hasOriginal,
        onPlayPause = onPlayPause,
        onNext = onNext,
        onPrevious = onPrevious,
        onReaderModeChange = onReaderModeChange,
        onToggleBookmark = onToggleBookmark,
        onRateChange = onRateChange,
        onSentenceClick = handleSentenceClick,
        onSentenceDoubleTap = handleSentenceDoubleTap,
        onJumpToDestination = handleJumpToDestination,
        onOpenSleepTimer = onOpenSleepTimer,
        onOpenVoiceStudio = onOpenVoiceStudio,
        onOpenNarrationStudio = onOpenNarrationStudio,
        onExportAudio = onExportAudio,
        showOutline = showOutline,
        outlineOrigin = outlineOrigin,
        onDismissOutline = { showOutline = false },
        showRsvpSpeedReader = showRsvpSpeedReader,
        onDismissRsvpSpeedReader = { targetSentenceIndex ->
            showRsvpSpeedReader = false
            if (targetSentenceIndex != currentIndex) {
                handleSentenceClick(targetSentenceIndex)
            }
        },
        showDocumentDetails = showDocumentDetails,
        onDismissDocumentDetails = { showDocumentDetails = false },
        colorPaletteTargetIndexes = colorPaletteTargetIndexes,
        onDismissColorPalette = {
            colorPaletteTargetIndexes = null
            clearNativeTextSelection(selectedTextView)
        },
        onSetColorPaletteTarget = { colorPaletteTargetIndexes = it },
        showShareToAiSheet = showShareToAiSheet,
        onDismissShareToAiSheet = { showShareToAiSheet = false },
        shareToAiSelection = shareToAiSelection,
        shareToAiNoPrompt = shareToAiNoPrompt,
        onShareToAi = onShareToAi,
        onSelectAskAiAssistant = onSelectAskAiAssistant,
        onAskAiSelection = onAskAiSelection,
        showBookmarks = showBookmarks,
        onDismissBookmarks = { showBookmarks = false },
        selectedTextView = selectedTextView,
        readerModel = readerModel,
        currentPart = currentPart,
        annotations = annotations,
        onAddBookmarkGroup = onAddBookmarkGroup,
        onDismissShareToAi = onDismissShareToAi,
        onPitchChange = onPitchChange,
        onVoiceSelected = onVoiceSelected,
        onPreviewVoice = onPreviewVoice,
        onLoadVoices = onLoadVoices,
        voicesLoading = voicesLoading,
        onListenFontChange = { id -> onReadingSettingsChange(readerSettings.copy(listenFontId = id)) },
        onOpenOutline = { showOutline = true },
        onOpenBookmarks = { showBookmarks = true },
        voiceEngineControls = voiceEngineControls
    )

    if (showControlsSheet) {
        ReaderControlsSheet(
            readerSettings = readerSettings,
            rate = rate,
            pitch = pitch,
            voiceSettings = state.voiceSettings,
            onDismiss = { showControlsSheet = false },
            onReadingSettingsChange = onReadingSettingsChange,
            onFontSizeChange = onFontSizeChange,
            onSectionSpacingChange = onSectionSpacingChange,
            onPaperToneModeChange = onPaperToneModeChange,
            onRateChange = onRateChange,
            onPitchChange = onPitchChange,
            onOpenRsvp = { showRsvpSpeedReader = true },
            onOpenAppearance = onOpenReaderSettings,
            onOpenBookmarks = { showBookmarks = true },
            onOpenBookNotes = onOpenDocumentNotes,
            onOpenVoiceList = { showVoiceList = true },
            onOpenFonts = { showFontSheet = true }
        )
    }
    if (showFontSheet) {
        ReaderFontSheet(
            selectedFontId = readerSettings.readerTextFontId(),
            onBack = { showFontSheet = false; showControlsSheet = true },
            onDismiss = { showFontSheet = false },
            onSelect = { id -> onReadingSettingsChange(readerSettings.copy(readerFontId = id)) }
        )
    }
    if (showVoiceList) {
        ReaderVoiceListSheet(
            voices = state.voices,
            voiceSettings = state.voiceSettings,
            loading = voicesLoading,
            onLoadVoices = onLoadVoices,
            onBack = { showVoiceList = false; showControlsSheet = true },
            onDismiss = { showVoiceList = false },
            onVoiceSelected = onVoiceSelected,
            onPreviewVoice = onPreviewVoice,
            onOpenAdvanced = onOpenVoiceStudio,
            engineControls = voiceEngineControls
        )
    }

    JumpToPageDialog(
        isOpen = showJumpToPageDialog,
        currentPageIndex = if (continuous) visibleReadingPage else pagerState.currentPage,
        pageCount = pageItems.size.coerceAtLeast(1),
        onDismiss = { showJumpToPageDialog = false },
        onConfirm = { targetPageIndex ->
            coroutineScope.launch {
                val target = targetPageIndex.coerceIn(0, (pageItems.size - 1).coerceAtLeast(0))
                if (continuous) {
                    placeAt(target)
                    pageItems.getOrNull(target)?.takeIf { it.sentenceRanges.isNotEmpty() }?.let { onSentenceClick(it.sentenceStartIndex) }
                } else {
                    navigateReaderPage(target)
                }
            }
        }
    )
}
