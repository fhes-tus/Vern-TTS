package com.veritas.reader

import androidx.compose.foundation.layout.navigationBarsPadding
import kotlin.math.roundToInt
import com.veritas.reader.ui.screens.paperTextureOver
import com.veritas.reader.ui.screens.viewerBarSlide
import com.veritas.reader.ui.screens.ViewerAction
import com.veritas.reader.ui.screens.ViewerMoreSheet
import com.veritas.reader.ui.screens.ViewerSettings
import com.veritas.reader.ui.screens.ViewerTextSheet
import com.veritas.reader.ui.screens.ViewerDock
import com.veritas.reader.ui.screens.ViewerTopBar
import com.veritas.reader.ui.screens.OriginalPages
import kotlinx.coroutines.launch
import androidx.compose.runtime.produceState
import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.ZoomIn
import com.veritas.reader.ui.screens.KeepScreenAwake
import com.veritas.reader.ui.screens.SmartOutlineDialog
import com.veritas.reader.ui.screens.monitorReadingActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The search of the reader, for the original view. */
internal class ViewerSearch(val query: String, val matches: Int, val current: Int, val inPicture: Boolean, val onQuery: (String) -> Unit, val onPrevious: () -> Unit, val onNext: () -> Unit)

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ActualDocumentView(
    document: SavedDocument,
    repository: DocumentRepository,
    /** 1-based page the active sentence sits on; 0 when it is not known yet. */
    activeSentencePage: Int,
    /** Text of the sentence being spoken, used to highlight the matching line. */
    activeSentenceText: String,
    /** The place of that sentence in the book's text; -1 when it is not known. */
    activeSentenceIndex: Int = -1,
    isPlaying: Boolean,
    statusMessage: String,
    queueCount: Int,
    rate: Float,
    pitch: Float,
    fontSizeSp: Int,
    sectionSpacingDp: Int = 10,
    canGoPrevious: Boolean,
    canGoNext: Boolean,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPageChanged: (Int, Int) -> Unit,
    onOpenExternal: () -> Unit,
    onRateChange: (Float) -> Unit,
    onPitchChange: (Float) -> Unit,
    onFontSizeChange: (Int) -> Unit,
    onSectionSpacingChange: (Int) -> Unit = {},
    onOpenVoiceStudio: () -> Unit,
    voices: List<TtsVoiceOption>,
    voiceSettings: VoiceSettings,
    onVoiceSelected: (TtsVoiceOption) -> Unit,
    /** Selected text plus the 1-based page it was selected on, so the match can be scoped. */
    onReadFromSentence: ((String, Int) -> Unit)? = null,
    onSelectionAction: (ReaderSelectionAction, String, Int) -> Unit = { _, _, _ -> },
    initialPaperToneMode: PaperToneMode? = null,
    /** The reader's live settings; without them they are read once from the repository. */
    readerSettings: ReaderSettings? = null,
    onPaperToneModeChange: ((PaperToneMode) -> Unit)? = null,
    readerDocument: ReaderDocument? = null,
    /** Where the real pages stay when this view is left. */
    keeper: com.veritas.reader.ui.screens.RealPagesKeeper? = null,
    /** This book's bookmarks and notes, for the Bookmarks panel opened over the page. */
    annotations: List<ReaderAnnotation> = emptyList(),
    /** Moves reading to a sentence (a bookmark was chosen); the page follows. */
    onJumpToSentence: (Int) -> Unit = {},
    /** Opens Book notes over the page. */
    onOpenBookNotes: () -> Unit = {},
    /**
     * Changes the reader's settings (page effect, Scrolling) through the reader, so the reader shows them too; without
     * it they are saved straight to the repository.
     */
    onReaderSettingsUpdate: ((ReaderSettings.() -> ReaderSettings) -> Unit)? = null,
    /** Leaves the original for the Listen page; without it, Listen just closes the original. */
    onListen: (() -> Unit)? = null,
    /** Leaves the original for the text; without it, that is what closing does. */
    onText: (() -> Unit)? = null,
    /** Finds words in the book; the reading place goes to a match, and the page marks it. */
    search: ViewerSearch? = null,
    animatedVisibilityScope: androidx.compose.animation.AnimatedVisibilityScope? = null,
    onClose: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val resources = LocalResources.current
    val storedSettings = remember(document.id, readerSettings == null) { if (readerSettings == null) repository.loadReaderSettings() else null }
    val pageSettings = readerSettings ?: storedSettings ?: ReaderSettings()
    val settingsScope = rememberCoroutineScope()
    /** Saves through the reader when it is there, else straight to the repository; a started save always finishes. */
    val updateSettings: (ReaderSettings.() -> ReaderSettings) -> Unit = { change ->
        onReaderSettingsUpdate?.invoke(change) ?: settingsScope.launch(Dispatchers.IO + kotlinx.coroutines.NonCancellable) {
            repository.saveReaderSettings(repository.loadReaderSettings().change())
        }
    }
    val startPaperTone = initialPaperToneMode ?: PaperToneMode.fromString(pageSettings.paperToneMode)
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val isLandscape = configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    // Looked up once per book, not on every redraw (it checks the file on disk).
    val original = remember(document.id, document.originalFileName) { repository.originalUri(document) }
    // Opening Original view used to discard where the reader actually was and start at
    // page 1. Seed from the active sentence's own page instead.
    var pageIndex by remember(document.id) {
        mutableIntStateOf((activeSentencePage - 1).coerceAtLeast(0))
    }
    var pageCount by remember(document.id) { mutableIntStateOf(1) }
    var pdfReady by remember(document.id) { mutableStateOf(false) }
    var bitmap by remember(document.id) { mutableStateOf<Bitmap?>(null) }
    var message by remember(document.id) { mutableStateOf<String?>(null) }
    var showMenu by remember { mutableStateOf(false) }
    var zoomScale by remember(document.id) { mutableFloatStateOf(1f) }
    var zoomOffset by remember(document.id) { mutableStateOf(Offset.Zero) }
    var rotationDegrees by remember(document.id) { mutableIntStateOf(0) }
    var pageTurnDirection by remember(document.id) { mutableIntStateOf(0) }
    var topBarVisible by remember { mutableStateOf(!isLandscape) }
    var bottomBarVisible by remember { mutableStateOf(!isLandscape) }
    var paperToneMode by remember(startPaperTone) {
        mutableStateOf(startPaperTone)
    }
    var selectedCanvasText by remember { mutableStateOf<String?>(null) }
    var showJumpToPageDialog by remember { mutableStateOf(false) }
    var showDocInfoDialog by remember { mutableStateOf(false) }
    var showOutlineDialog by remember { mutableStateOf(false) }
    var showViewerSettings by remember { mutableStateOf(false) }
    var showViewerMore by remember { mutableStateOf(false) }
    var pageEffect by remember(document.id) { mutableStateOf(pageSettings.pageTurnStyle) }
    // Pages one under the other, shared with the reader's Scrolling switch as the page effect is.
    var scrolling by remember(document.id) { mutableStateOf(pageSettings.readingLayout == "scroll") }
    var showBookmarks by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    TrackReaderOverlay("main", showMenu || showJumpToPageDialog || showDocInfoDialog || showOutlineDialog || showViewerSettings || showViewerMore || showBookmarks)
    var outlineOrigin by remember { mutableStateOf(Offset.Unspecified) }
    // The book's text is read off the main thread when the reader has not handed it over already.
    val actualReaderDoc by produceState(readerDocument, document.id, readerDocument) {
        if (value == null) value = withContext(Dispatchers.IO) { buildReaderDocument(document, repository.readText(document)) }
    }
    var documentOutline by remember(document.id) { mutableStateOf<List<VeritasDocumentOutlineEntry>>(emptyList()) }
    LaunchedEffect(document.id, actualReaderDoc?.chunks?.size) {
        val chunks = actualReaderDoc?.chunks ?: return@LaunchedEffect
        documentOutline = withContext(Dispatchers.IO) { repository.loadDocumentOutline(document, chunks) }
    }
    var interactionTrigger by remember { mutableLongStateOf(0L) }
    KeepScreenAwake(enabled = true, interactionTrigger = interactionTrigger)

    // Bars retire on their own after a quiet spell so the page owns the screen while reading.
    // Keyed on interactionTrigger, which monitorReadingActivity bumps on any touch, so each
    // touch restarts this countdown rather than stacking another one behind it. Tapping the
    // page brings them back. Held open while a menu, dialog or text selection is up: those are
    // all driven from the bars, and collapsing underneath them would strand the user again.
    LaunchedEffect(
        interactionTrigger,
        topBarVisible,
        bottomBarVisible,
        showMenu,
        showJumpToPageDialog,
        showDocInfoDialog,
        showOutlineDialog,
        selectedCanvasText,
        showViewerSettings,
        showViewerMore,
        showBookmarks,
        showSearch
    ) {
        val overlayOpen = showMenu || showViewerSettings || showViewerMore || showBookmarks || showSearch ||
            showJumpToPageDialog ||
            showDocInfoDialog ||
            showOutlineDialog ||
            selectedCanvasText != null
        if ((topBarVisible || bottomBarVisible) && !overlayOpen) {
            kotlinx.coroutines.delay(BARS_AUTO_HIDE_MS)
            topBarVisible = false
            bottomBarVisible = false
        }
    }

    // What kind of file this is can mean reading its first bytes, so it is worked out off the main thread.
    val kind by produceState<OriginalKind?>(null, document.id, document.originalFileName) {
        value = withContext(Dispatchers.IO) { detectOriginalKind(document, repository, context) }
    }
    // The real pages, drawn by the page renderer. The simple view below stands in when this phone or this file cannot have them.
    var realAttempt by remember(document.id) { mutableIntStateOf(0) }
    var simpleReason by remember(document.id, realAttempt) { mutableStateOf(OriginalRendererSupport.reason(OriginalRendererSupport.installedVersion(), OriginalRendererSupport.crashesOf(document.id), false)) }
    var lineClosed by remember(document.id, realAttempt) { mutableStateOf(false) }
    val realAllowed = kind in OriginalRendererSupport.READY && original != null && simpleReason == null
    val realSentences by produceState<List<ReaderSentence>?>(null, document.id, actualReaderDoc) {
        value = actualReaderDoc?.let { book -> withContext(Dispatchers.IO) { ReaderTextModelCache.get(document.id, book.rawText, document.pageCount).sentences } }
    }
    val real = com.veritas.reader.ui.screens.rememberRealPages(document, original, kind, repository, realSentences, realAllowed, realAttempt, pageSettings.uiFontId, keeper) { simpleReason = it }
    val realChapters = realAllowed && (kind == OriginalKind.EPUB || kind == OriginalKind.TEXT)
    // Chapters stand one under the other in one page that scrolls; turned, each is a page of its own.
    val chapterList = realChapters && (scrolling || kind == OriginalKind.TEXT)
    val realDrawn = real?.renderer?.pages?.collectAsState()?.value ?: 0
    val realCounting = real?.renderer?.counting?.collectAsState()?.value == true && real.word
    val realReady = real != null && if (real.chapters) true else realDrawn > 0 && (!real.slides || real.steps != null)
    val isPdf = kind == OriginalKind.PDF
    val isImage = kind == OriginalKind.IMAGE
    val isPresentation = kind == OriginalKind.PRESENTATION
    val isEpub = kind == OriginalKind.EPUB
    val isDocx = kind == OriginalKind.DOCX
    val isText = kind == OriginalKind.TEXT
    // Kinds whose pages turn in OriginalPages, which owns the swipe.
    val pagedKind = isPdf || isPresentation || isEpub || isDocx
    var textOriginal by remember(document.id) { mutableStateOf<List<String>?>(null) }
    // One open PDF for the whole visit: pages are drawn from it and kept (see PdfPageSource).
    val pdfSource = remember(original, isPdf) { if (isPdf && original != null) PdfPageSource(context, original) else null }
    DisposableEffect(pdfSource) { onDispose { pdfSource?.close() } }

    var pptxDeck by remember { mutableStateOf<PptxDeck?>(null) }
    var currentSlideImages by remember { mutableStateOf<Map<String, Bitmap>>(emptyMap()) }
    var showSpeakerNotes by remember { mutableStateOf(false) }
    var epubBook by remember { mutableStateOf<EpubBook?>(null) }
    var docxDoc by remember { mutableStateOf<DocxDocument?>(null) }

    // Parsing belongs to the document, not the page.
    LaunchedEffect(original?.toString(), kind, realAllowed) {
        message = null
        if (realAllowed) return@LaunchedEffect
        if (original == null) {
            message = resources.getString(R.string.ov_no_original)
            return@LaunchedEffect
        }
        if (kind == null) return@LaunchedEffect
        if (isPresentation) {
            val loaded = withContext(Dispatchers.IO) {
                runCatching { loadPresentationDeck(context, original, document) }
            }
            loaded.onSuccess { deck ->
                pptxDeck = deck
                pageCount = deck.slideCount.coerceAtLeast(1)
                if (pageIndex > pageCount - 1) pageIndex = pageCount - 1
            }.onFailure { e ->
                if (e is kotlinx.coroutines.CancellationException) throw e
                message = resources.getString(R.string.ov_slides_failed)
            }
        } else if (isEpub) {
            val loaded = withContext(Dispatchers.IO) {
                runCatching { loadEpubBook(context, original, document.title, repository.originalFile(document)) }
            }
            loaded.onSuccess { book ->
                epubBook = book
                pageCount = book.totalChapters.coerceAtLeast(1)
                if (pageIndex > pageCount - 1) pageIndex = pageCount - 1
            }.onFailure { e ->
                if (e is kotlinx.coroutines.CancellationException) throw e
                message = resources.getString(R.string.ov_epub_failed)
            }
        } else if (isDocx) {
            val loaded = withContext(Dispatchers.IO) {
                runCatching { loadDocxDocument(context, original, document.title, repository.originalFile(document)) }
            }
            loaded.onSuccess { doc ->
                docxDoc = doc
                pageCount = doc.totalPages.coerceAtLeast(1)
                if (pageIndex > pageCount - 1) pageIndex = pageCount - 1
            }.onFailure { e ->
                if (e is kotlinx.coroutines.CancellationException) throw e
                message = resources.getString(R.string.ov_docx_failed)
            }
        } else if (isText) {
            val loaded = withContext(Dispatchers.IO) { runCatching { loadTextOriginal(context, original, document.originalFileName) } }
            loaded.onSuccess { textOriginal = it; pageCount = 1 }.onFailure { e ->
                if (e is kotlinx.coroutines.CancellationException) throw e
                message = resources.getString(R.string.ov_unsupported)
            }
        } else if (!isPdf && !isImage) {
            message = resources.getString(R.string.ov_unsupported)
        }
    }

    // The pager already renders and retains the visible PDF and its neighbours.
    LaunchedEffect(original?.toString(), isPdf, isImage, pdfSource) {
        if (original == null) return@LaunchedEffect
        if (isPdf && pdfSource != null) {
            pdfReady = false
            val count = withContext(Dispatchers.IO) { runCatching { pdfSource.pageCount() }.getOrDefault(0) }
            if (count > 0) {
                pageCount = count
                pageIndex = pageIndex.coerceIn(0, count - 1)
                pdfReady = true
            } else {
                message = resources.getString(R.string.ov_pdf_failed)
            }
        } else if (isImage) {
            val decoded = withContext(Dispatchers.IO) {
                runCatching { decodeImageBitmap(context, original) }
            }
            decoded.onSuccess { image ->
                bitmap = image
                pageCount = 1
            }.onFailure { e ->
                if (e is kotlinx.coroutines.CancellationException) throw e
                message = resources.getString(R.string.ov_image_failed)
            }
        }
    }

    // Slide images are page work and are re-read per slide rather than held for the whole deck.
    LaunchedEffect(original?.toString(), pageIndex, pptxDeck) {
        if (original == null || !isPresentation) return@LaunchedEffect
        currentSlideImages = emptyMap()
        val deck = pptxDeck ?: return@LaunchedEffect
        val slide = deck.slides.getOrNull(pageIndex.coerceIn(0, (deck.slideCount - 1).coerceAtLeast(0)))
            ?: return@LaunchedEffect
        currentSlideImages = emptyMap()
        val images = withContext(Dispatchers.IO) {
            loadSlideImageMap(context, original, slide, repository.originalFile(document))
        }
        currentSlideImages = images
    }

    var linkAsked by remember { mutableStateOf<String?>(null) }
    var selectingOnPage by remember(document.id) { mutableStateOf(false) }
    val following = remember(document.id) { OriginalFollowing() }
    var askedForPlace by remember(document.id) { mutableIntStateOf(0) }
    /** A part of the book outside its order, such as its notes, is shown over the chapter. */
    var besideBook by remember(document.id) { mutableStateOf(false) }
    /** The page goes back to the reading place, wherever the reader has turned to. */
    fun showPlace() { following.release(); askedForPlace++; besideBook = false }
    /** A page the reader turned to, until its first sentence is known. */
    var turnedByHand by remember(document.id) { mutableStateOf<Int?>(null) }
    LaunchedEffect(real, realReady, realDrawn) {
        val pages = real?.takeIf { realReady } ?: return@LaunchedEffect
        val opening = pageCount <= 1
        pageCount = when { pages.chapters -> pages.book.chapters.size; pages.slides -> pages.steps?.pageCount ?: 1; else -> realDrawn }.coerceAtLeast(1)
        if (opening && !pages.word && kind != OriginalKind.TEXT) pageIndex = pages.pageOfNumber(activeSentencePage.coerceAtLeast(1)).coerceIn(0, pageCount - 1)
        else if (opening) pageIndex = 0
        if (opening && pages.chapters) pages.firstChapter = pageIndex
    }
    // The simple view counts its pages by itself. Kinds without real pages are not touched.
    LaunchedEffect(simpleReason) { if (simpleReason != null && kind in OriginalRendererSupport.READY) { pageCount = 1; pageIndex = (activeSentencePage - 1).coerceAtLeast(0) } }
    if (real?.word == true) {
        com.veritas.reader.ui.screens.ReadWordPages(real, activeSentenceIndex, (activeSentencePage - 1).coerceAtLeast(0))
        LaunchedEffect(real, activeSentenceIndex, real.known, pageIndex, askedForPlace) {
            val byHand = turnedByHand
            if (byHand != null && real.index.has(byHand)) {
                // While nothing is read aloud the reading place comes along with the reader.
                val first = if (isPlaying) null else withContext(Dispatchers.Default) { real.index.firstSentenceOn(byHand) }
                turnedByHand = null
                if (first != null && first != activeSentenceIndex) return@LaunchedEffect onJumpToSentence(first)
            }
            val page = withContext(Dispatchers.Default) { real.index.pageAround(activeSentenceIndex, following.voice ?: pageIndex) } ?: return@LaunchedEffect
            following.turnTo(page.coerceIn(0, pageCount - 1), pageIndex)?.let { pageIndex = it }
        }
    }
    LaunchedEffect(pageIndex) { real?.stepsBack = 0; selectingOnPage = false }

    LaunchedEffect(activeSentencePage, pageCount, pageIndex, askedForPlace) {
        if (realAllowed) {
            val pages = real?.takeIf { realReady && !it.word && kind != OriginalKind.TEXT } ?: return@LaunchedEffect
            // The page of chapters tells itself where the voice has come to.
            if (activeSentencePage > 0 && !chapterList) following.turnTo(pages.pageOfNumber(activeSentencePage).coerceIn(0, pageCount - 1), pageIndex)?.let { pageIndex = it }
            return@LaunchedEffect
        }
        // Sentences are not spread evenly across pages, so scaling reading progress by page
        // count drifted further the longer the document ran. The sentence carries its own
        // page number; use it.
        if ((isPdf || isPresentation || isEpub || isDocx) && pageCount > 1 && activeSentencePage > 0) {
            following.turnTo((activeSentencePage - 1).coerceIn(0, pageCount - 1), pageIndex)?.let { syncedPage ->
                pageTurnDirection = if (syncedPage > pageIndex) 1 else -1
                pageIndex = syncedPage
            }
        }
    }

    // In chapters the zoom is the size of their text, and stays as the reader left it.
    val viewPrefs = remember { context.getSharedPreferences("vern_original_view", android.content.Context.MODE_PRIVATE) }
    LaunchedEffect(document.id, realChapters) {
        zoomOffset = Offset.Zero
        zoomScale = if (realChapters) viewPrefs.getFloat("text_size", 1f).coerceIn(MIN_CANVAS_ZOOM, MAX_CANVAS_ZOOM) else 1f
        if (realChapters) androidx.compose.runtime.snapshotFlow { zoomScale }.collect { size -> viewPrefs.edit().putFloat("text_size", size).apply() }
    }

    // Passed on as { selectPage(it) }, not ::selectPage: two references to a function in here count as equal, and the page view
    // would go on calling the first one, with the values of that time.
    fun selectPage(target: Int, place: String = "") {
        if (!pagedKind || pageCount <= 1 && !realChapters) return
        val safeTarget = target.coerceIn(0, pageCount - 1)
        besideBook = false
        if (realChapters && (chapterList || place.isNotEmpty())) real?.asked = com.veritas.reader.ui.screens.ChapterAsked(safeTarget, place)
        if (safeTarget != pageIndex) {
            pageTurnDirection = if (safeTarget > pageIndex) 1 else -1
            pageIndex = safeTarget
            following.turned()
            if (real?.word == true) turnedByHand = safeTarget
            else onPageChanged((real?.number(safeTarget) ?: (safeTarget + 1)) - 1, real?.count(pageCount) ?: pageCount)
        }
    }
    fun readFromPage(text: String, chapter: Int? = null) {
        val sentences = real?.sentences ?: return
        val found = if (chapter != null) real.sentenceSaying(text, chapter, activeSentenceIndex) ?: return else real.index.sentenceSaying(text, activeSentenceIndex.coerceAtLeast(0).takeIf { sentences.getOrNull(it)?.pageNumber == real.number(pageIndex) }
            ?: sentences.indexOfFirst { it.pageNumber >= real.number(pageIndex) }.coerceAtLeast(0)) ?: return
        onReadFromSentence?.invoke(sentences[found].text, sentences[found].pageNumber)
    }
    fun openPageLink(address: String) {
        when {
            address.startsWith("page:") -> address.removePrefix("page:").toIntOrNull()?.let { selectPage(real?.steps?.pageOfSlide(it + 1) ?: it) }
            address.startsWith("part:") -> {
                val path = address.removePrefix("part:").substringBefore('#'); val place = address.substringAfter('#', "")
                val chapter = real?.book?.chapters?.indexOfFirst { it.path == path } ?: -1
                if (chapter >= 0) selectPage(chapter, place)
                // Notes that the book keeps out of its order open over the chapter; Back and their own links lead back.
                else real?.let { pages ->
                    besideBook = true
                    pages.rendererAt(if (chapterList) 0 else pages.placeOf(pageIndex, chapterPlaces(pageEffect))).run("vern.aside(${org.json.JSONObject.quote(path)},${org.json.JSONObject.quote(place)})")
                }
            }
            else -> linkAsked = address
        }
    }
    val chapterReader = ChapterReader(on = { message ->
        when (message) {
            is OriginalMessage.Chapter -> if (chapterList) pageIndex = message.index.coerceIn(0, pageCount - 1)
            // While nothing is read aloud the reading place comes along with the reader.
            is OriginalMessage.Seen -> if (!isPlaying) {
                val seen = real?.sentenceSaying(message.text, message.index, activeSentenceIndex)
                if (seen != null) { if (seen != activeSentenceIndex) onJumpToSentence(seen) }
                else if (isEpub) onPageChanged(message.index, pageCount)
            }
            OriginalMessage.Tap -> { topBarVisible = !topBarVisible; bottomBarVisible = !bottomBarVisible }
            is OriginalMessage.ReadFrom -> readFromPage(message.text, message.index)
            is OriginalMessage.Link -> openPageLink(message.address)
            else -> Unit
        }
    }, onSelection = { action, chapter, text ->
        onSelectionAction(action, text, real?.run { sentenceSaying(text, chapter, activeSentenceIndex)?.let { sentences[it].pageNumber } } ?: (maxOf(chapter, 0) + 1))
    }, onZoom = { zoomScale = it })

    /** Closes the notes that lie over the chapter, and leaves the chapter where it was. */
    fun showPlaceInBook() {
        besideBook = false
        val pages = real ?: return
        pages.rendererAt(if (chapterList) 0 else pages.placeOf(pageIndex, chapterPlaces(pageEffect))).run("vern.back()")
    }

    // Page-turn entrance: when a freshly rendered page arrives, it slides in a little
    // from the swipe direction while fading, instead of hard-cutting. 0 = just arrived.
    val pageEnter = remember { Animatable(1f) }
    LaunchedEffect(bitmap) {
        if (bitmap != null && !isPdf && !pageSettings.reduceMotion && pageEffect != "none") {
            pageEnter.snapTo(0f)
            pageEnter.animateTo(1f, tween(durationMillis = 260, easing = LinearOutSlowInEasing))
        }
    }

    val topBarOffset by animateFloatAsState(
        targetValue = if (topBarVisible) 0f else -300f,
        animationSpec = com.veritas.reader.ui.VeritasMotion.spatial(),
        label = "topBarOffset"
    )
    val bottomBarOffset by animateFloatAsState(
        targetValue = if (bottomBarVisible) 0f else 400f,
        animationSpec = com.veritas.reader.ui.VeritasMotion.spatial(),
        label = "bottomBarOffset"
    )

    val colorScheme = MaterialTheme.colorScheme
    val activeBg = colorScheme.background
    val activeSurface = colorScheme.surface
    val activeOnSurface = colorScheme.onSurface
    val isThemeDark = remember(activeBg) {
        val bg = activeBg
        (0.299f * bg.red + 0.587f * bg.green + 0.114f * bg.blue) < 0.5f
    }

    // Dynamic theme palette ColorMatrix: Active Theme maps white paper to theme's dark surface,
    // Dark mode maps to dark slate, and Natural White disables filter. In dark tones pictures and dark pages keep their colours (DarkPage).
    val darkPages = paperToneMode == PaperToneMode.DARK || paperToneMode == PaperToneMode.ACTIVE_THEME && isThemeDark
    val pdfMarks = remember(original, isPdf, darkPages) { if (isPdf && darkPages && original != null) PdfPageChars(context.applicationContext, original) else null }
    DisposableEffect(pdfMarks) { onDispose { pdfMarks?.let { marks -> Thread { marks.close() }.start() } } }
    val darkThemeColorFilter = remember(activeSurface, activeOnSurface, isThemeDark, paperToneMode) {
        when (paperToneMode) {
            PaperToneMode.ACTIVE_THEME -> {
                if (isThemeDark) {
                    ColorFilter.colorMatrix(ColorMatrix(DarkPage.matrix(activeSurface.toArgb(), activeOnSurface.toArgb())))
                } else {
                    val rScale = activeSurface.red
                    val gScale = activeSurface.green
                    val bScale = activeSurface.blue
                    ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(
                        rScale, 0f,     0f,     0f, 0f,
                        0f,     gScale, 0f,     0f, 0f,
                        0f,     0f,     bScale, 0f, 0f,
                        0f,     0f,     0f,     1f, 0f
                    )))
                }
            }
            PaperToneMode.DARK -> {
                // Kindle Dark Slate: #141414 background, #E4E4E4 text
                ColorFilter.colorMatrix(ColorMatrix(DarkPage.matrix(0xFF141414.toInt(), 0xFFE4E4E4.toInt())))
            }
            PaperToneMode.WARM_SEPIA -> {
                // Multiplicative Tint: #FBF0D9 background (251, 240, 217). Preserves 100% natural colors in photos!
                val rScale = 251f / 255f
                val gScale = 240f / 255f
                val bScale = 217f / 255f
                ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(
                    rScale, 0f,     0f,     0f, 0f,
                    0f,     gScale, 0f,     0f, 0f,
                    0f,     0f,     bScale, 0f, 0f,
                    0f,     0f,     0f,     1f, 0f
                )))
            }
            PaperToneMode.NATURAL_WHITE -> null
            PaperToneMode.AGED_PAPER -> ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(
                233f / 255f, 0f, 0f, 0f, 0f,
                0f, 218f / 255f, 0f, 0f, 0f,
                0f, 0f, 184f / 255f, 0f, 0f,
                0f, 0f, 0f, 1f, 0f
            )))
        }
    }

    var selectionCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val (selectionClipboard, customToolbar, selectionMenuProvider) = rememberDocumentSelectionToolbar({ selectionCoordinates }) { action, text ->
        onSelectionAction(action, text, real?.storedPage(pageIndex, text, activeSentenceIndex) ?: (pageIndex + 1))
    }

    val isTransitionSettled = animatedVisibilityScope?.transition?.let {
        it.currentState == it.targetState
    } ?: true
    // Real pages have a live WebView in them. Every glass button would draw it once more, which makes it flicker
    // (owner, 25 December 2026): the bars take the clear glass of the PDF viewer instead.
    val glassEnabled = VeritasPackStyle.glassChromeEnabled() && isDeviceGlassCapable() && !realAllowed
    val readerBackdrop = if (glassEnabled) rememberVeritasLayerBackdrop() else null
    val effectiveBackdrop = if (isTransitionSettled) readerBackdrop else null
    CompositionLocalProvider(
        androidx.compose.ui.platform.LocalTextToolbar provides customToolbar,
        androidx.compose.ui.platform.LocalClipboard provides selectionClipboard,
        androidx.compose.foundation.text.contextmenu.provider.LocalTextContextMenuToolbarProvider provides selectionMenuProvider,
        androidx.compose.foundation.text.contextmenu.provider.LocalTextContextMenuDropdownProvider provides selectionMenuProvider,
        LocalVeritasBackdrop provides effectiveBackdrop,
        com.veritas.reader.ui.kit.LocalGlassBehindUnavailable provides realAllowed
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(colorScheme.background)
                .onGloballyPositioned { selectionCoordinates = it }
                .monitorReadingActivity { interactionTrigger = System.currentTimeMillis() }
        ) {
            // 1. Full-screen rendering canvas with universal Zoom & Pan
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .recordVeritasBackdrop(effectiveBackdrop, isTransitionSettled && glassEnabled)
                    .background(colorScheme.background),
                contentAlignment = Alignment.Center
            ) {
                // Nothing inside the recorded page may sample that recording: it would draw itself without end
                // (Notes selection bar crash, 21 December 2026). Glass in here takes its solid look.
                androidx.compose.runtime.CompositionLocalProvider(com.veritas.reader.LocalVeritasBackdrop provides null) {
            val density = LocalDensity.current
            val viewportWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
            val viewportHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
            val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
            /** The list of pages, while they stand one under the other. */
            var pageList by remember { mutableStateOf<androidx.compose.foundation.lazy.LazyListState?>(null) }
            fun clampOffset(offset: Offset, scale: Float): Offset {
                // A slide in an upright screen is lower than the screen: there is nothing above or below it to move to.
                val ratio = if (pageList != null) null else real?.ratio ?: pdfSource?.lastRatio
                val high = if (ratio == null) viewportHeightPx else minOf(viewportHeightPx, viewportWidthPx / ratio)
                val wide = if (ratio == null) viewportWidthPx else minOf(viewportWidthPx, viewportHeightPx * ratio)
                val mostX = OriginalZoom.reach(wide, viewportWidthPx, scale)
                val mostY = OriginalZoom.reach(high, viewportHeightPx, scale)
                return Offset(offset.x.coerceIn(-mostX, mostX), offset.y.coerceIn(-mostY, mostY))
            }
            /** Moves larger pages with the finger; returns how far it went on past the side of the page. */
            fun moveBy(by: Offset, scrollBy: ((Float) -> Float)? = pageList?.let { list -> { delta -> list.dispatchRawDelta(delta) } }): Float {
                val wanted = zoomOffset + by
                val at = clampOffset(wanted, zoomScale)
                zoomOffset = if (scrollBy == null) at
                    else Offset(at.x, OriginalZoom.moveList(zoomOffset.y, by.y, zoomScale, OriginalZoom.reach(viewportHeightPx, viewportHeightPx, zoomScale), scrollBy))
                return wanted.x - at.x
            }
            var glide by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
            val glideDecay = androidx.compose.animation.rememberSplineBasedDecay<Offset>()
            fun glideOn(speed: Offset) {
                glide?.cancel()
                glide = settingsScope.launch {
                    suspend fun run(scrollBy: ((Float) -> Float)?) {
                        var last = Offset.Zero
                        androidx.compose.animation.core.AnimationState(Offset.VectorConverter, Offset.Zero, speed).animateDecay(glideDecay) { moveBy(value - last, scrollBy); last = value }
                    }
                    val list = pageList
                    // The list tells of the page it comes to rest on; a scroll that starts and ends in one frame would go unseen.
                    if (list != null) list.scroll { androidx.compose.runtime.withFrameNanos { }; run { scrollBy(it) } } else run(null)
                }
            }
            // A larger page that was turned is seen from where one goes on reading.
            var turnedPastSide by remember { mutableIntStateOf(0) }
            LaunchedEffect(pageIndex) {
                if (zoomScale > 1.05f && !realChapters && !scrolling) {
                    val start = clampOffset(Offset(Float.MAX_VALUE, Float.MAX_VALUE), zoomScale)
                    val side = if (rtl) -start.x else start.x
                    zoomOffset = if (turnedPastSide < 0) Offset(-side, zoomOffset.y) else Offset(side, start.y)
                }
                turnedPastSide = 0
            }
            LaunchedEffect(zoomScale, viewportWidthPx, viewportHeightPx) { if (!realChapters) zoomOffset = clampOffset(zoomOffset, zoomScale) }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    // Two fingers belong to the zoom before anything on the page sees them. Chapters have their own (OriginalRenderer).
                    .pointerInput(viewportWidthPx, viewportHeightPx, realChapters) {
                        if (realChapters) return@pointerInput
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                            var pinched = false
                            do {
                                val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                                if (event.changes.count { it.pressed } < 2) continue
                                pinched = true
                                glide?.cancel()
                                val centroid = event.calculateCentroid(useCurrent = true)
                                if (centroid != Offset.Unspecified) {
                                    val next = (zoomScale * event.calculateZoom()).coerceIn(MIN_CANVAS_ZOOM, MAX_CANVAS_ZOOM)
                                    val focal = centroid - Offset(viewportWidthPx / 2f, viewportHeightPx / 2f)
                                    val offset = (zoomOffset - focal) * (next / zoomScale) + focal + event.calculatePan()
                                    zoomScale = next
                                    zoomOffset = clampOffset(offset, next)
                                }
                                event.changes.forEach { it.consume() }
                            } while (event.changes.any { it.pressed })
                            // The list takes over what the fingers moved up or down, so that it stands where it is seen.
                            if (pinched && pageList != null) { val by = zoomOffset.y; zoomOffset = zoomOffset.copy(y = 0f); moveBy(Offset(0f, by)) }
                        }
                    }
                    .pointerInput(viewportWidthPx, viewportHeightPx, kind, realAllowed, real != null, scrolling, rtl) {
                        if (realChapters) return@pointerInput
                        val swipeThreshold = 48.dp.toPx()
                        val turnThreshold = 64.dp.toPx()
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            // A touch that the page itself took (a tap on a word, a link), or that only stops a glide, is no tap here.
                            val answered = down.isConsumed || glide?.isActive == true
                            glide?.cancel()
                            val speed = androidx.compose.ui.input.pointer.util.VelocityTracker()
                            var total = Offset.Zero
                            var past = 0f
                            var panning = false
                            // The page itself, or two fingers, did something with this touch.
                            var taken = answered
                            var lastTouchUptime = down.uptimeMillis

                            do {
                                val event = awaitPointerEvent()
                                lastTouchUptime = event.changes.maxOfOrNull { it.uptimeMillis } ?: lastTouchUptime
                                val pressed = event.changes.filter { it.pressed }
                                if (pressed.size > 1) { taken = true; speed.resetTracking(); continue }
                                val change = pressed.firstOrNull() ?: continue
                                if (change.isConsumed) { taken = true; continue }
                                val by = change.positionChange()
                                total += by
                                if (zoomScale > 1.05f) {
                                    if (!panning && total.getDistance() > viewConfiguration.touchSlop) panning = true
                                    if (panning && by != Offset.Zero) {
                                        speed.addPosition(change.uptimeMillis, change.position)
                                        val over = moveBy(by)
                                        past = if (over == 0f) 0f else past + over
                                        change.consume()
                                    }
                                } else if (!taken && !pagedKind && kotlin.math.abs(total.x) > swipeThreshold / 2 && kotlin.math.abs(total.x) > kotlin.math.abs(total.y) * 1.4f) {
                                    change.consume()
                                }
                            } while (event.changes.any { it.pressed })

                            if (panning) {
                                val step = if (scrolling || !pagedKind || kotlin.math.abs(total.x) < kotlin.math.abs(total.y)) 0 else OriginalZoom.turn(past, turnThreshold, rtl)
                                if (step != 0 && pageIndex + step in 0 until pageCount) { turnedPastSide = step; selectPage(pageIndex + step) }
                                else glideOn(speed.calculateVelocity().let { Offset(it.x, it.y) })
                                return@awaitEachGesture
                            }
                            // The pages answer the taps on themselves; this is the empty room around them, and PDF pages.
                            if (!taken) {
                                val absX = kotlin.math.abs(total.x)
                                val absY = kotlin.math.abs(total.y)
                                if (zoomScale <= 1.05f && !pagedKind && absX > swipeThreshold && absX > absY * 1.4f) {
                                    selectPage(pageIndex + if (total.x < 0) 1 else -1)
                                } else if (absX < viewConfiguration.touchSlop && absY < viewConfiguration.touchSlop && lastTouchUptime - down.uptimeMillis < 300) {
                                    // Tapping the page is the only way back to the bars on this
                                    // path. Full Screen Mode is toggled from the overflow menu,
                                    // which lives in the top bar it hides, and landscape starts
                                    // with both bars hidden — so without this the PDF view can
                                    // be left with no reachable control at all. The slide, EPUB
                                    // and DOCX canvases already have their own tap toggle.
                                    topBarVisible = !topBarVisible
                                    bottomBarVisible = !bottomBarVisible
                                }
                            }
                        }
                    }
                    // After the fingers: they are measured on the screen, not on the page they move.
                    .graphicsLayer {
                        val enter = pageEnter.value
                        // In a chapter zoom is the size of its text.
                        scaleX = if (realChapters) 1f else zoomScale
                        scaleY = if (realChapters) 1f else zoomScale
                        rotationZ = rotationDegrees.toFloat()
                        translationX = zoomOffset.x + if (isPdf) 0f else (1f - enter) * pageTurnDirection * 48.dp.toPx()
                        translationY = zoomOffset.y
                        alpha = if (isPdf) 1f else 0.3f + 0.7f * enter
                    },
                contentAlignment = Alignment.Center
            ) {
                val image = bitmap
                val toggleBars = { topBarVisible = !topBarVisible; bottomBarVisible = !bottomBarVisible }
                // Not of the keyboard: the page keeps its size while something is searched.
                val clear = Modifier.windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.systemBars.union(androidx.compose.foundation.layout.WindowInsets.displayCutout))
                // Turning pages keep clear of the bars; listed pages run under them (the bars hide on their own).
                val barsClearance = clear.padding(horizontal = 5.dp)
                    .padding(top = if (topBarVisible) 56.dp else 4.dp, bottom = if (bottomBarVisible) 76.dp else 4.dp)
                val pagesModifier = if (scrolling) clear else Modifier
                val pageBack = if (paperToneMode == PaperToneMode.ACTIVE_THEME) colorScheme.background else readerPaperColors(colorScheme, paperToneMode).first
                val canvasModifier: (Modifier) -> Modifier = { pageModifier ->
                    if (scrolling) pageModifier.padding(horizontal = 5.dp) else pageModifier.then(barsClearance)
                }
                when {
                    isPdf && pdfSource != null && pdfReady -> {
                        OriginalPages(pageIndex, pageCount, pageEffect, pageSettings.reduceMotion, scrolling, zoomScale > 1.05f, { selectPage(it) },
                            pagesModifier, pageBack, onList = { pageList = it }) { page, pageModifier ->
                            com.veritas.reader.ui.screens.OriginalPdfPage(pdfSource, page, pageCount, page == pageIndex, scrolling, zoomScale,
                                viewportWidthPx.toInt(), darkThemeColorFilter, pageModifier.paperTextureOver(paperToneMode), pdfMarks)
                        }
                    }
                    realAllowed -> {
                        if (real == null || !realReady) { CircularProgressIndicator(color = MaterialTheme.colorScheme.primary); if (real != null) com.veritas.reader.ui.screens.RendererAtWork(real) }
                        else if (real.chapters) {
                            val pages = real.book.chapters.indices
                            if (chapterList) {
                                com.veritas.reader.ui.screens.OriginalChapters(real, pages, 0, pageIndex, activeSentenceIndex, paperToneMode, zoomScale, pageSettings.reduceMotion, askedForPlace, chapterReader)
                                LaunchedEffect(real) { real.closeHelpers() }
                            } else {
                                val places = chapterPlaces(pageEffect)
                                var nearest by remember(real) { mutableIntStateOf(pageIndex) }
                                OriginalPages(pageIndex, pageCount, pageEffect, pageSettings.reduceMotion, false, false, { selectPage(it) }, paper = pageBack, onNearest = { nearest = it }) { page, pageModifier ->
                                    com.veritas.reader.ui.screens.OriginalChapters(real, page..page, real.placeOf(page, places).takeIf { page == nearest || real.begun && kotlin.math.abs(page - nearest) == 1 },
                                        pageIndex, activeSentenceIndex, paperToneMode, zoomScale, pageSettings.reduceMotion, askedForPlace, chapterReader, pageModifier)
                                }
                            }
                        } else {
                            com.veritas.reader.ui.screens.RendererAtWork(real)
                            OriginalPages(pageIndex, pageCount, pageEffect, pageSettings.reduceMotion, scrolling, zoomScale > 1.05f || selectingOnPage, { selectPage(it) },
                                pagesModifier, pageBack, onList = { pageList = it }) { page, pageModifier ->
                                com.veritas.reader.ui.screens.OriginalPicturePage(real, page, page == pageIndex, scrolling, zoomScale, viewportWidthPx.toInt(), darkThemeColorFilter, darkPages,
                                    activeSentenceIndex, onTap = toggleBars, onReadFrom = { readFromPage(it) }, onLink = { openPageLink(it) },
                                    onSelecting = { selectingOnPage = it }, modifier = pageModifier.paperTextureOver(paperToneMode))
                            }
                        }
                    }
                    image != null -> {
                        com.veritas.reader.ui.screens.RealPageImage(image, com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.l10n_rendered_original_document),
                            darkThemeColorFilter, if (darkPages) listOf(PictureBox(0f, 0f, 1f, 1f)) else null, Modifier.fillMaxSize())
                    }
                    isPresentation && pptxDeck != null -> {
                        OriginalPages(pageIndex, pageCount, pageEffect, pageSettings.reduceMotion, scrolling, zoomScale > 1.05f, { selectPage(it) },
                            pagesModifier, pageBack, onList = { pageList = it }) { page, pageModifier ->
                            val slide = pptxDeck?.slides?.getOrNull(page) ?: return@OriginalPages
                            // Slide pictures are read for the slide on screen; its neighbours show them once they arrive.
                            val images = if (page == pageIndex) currentSlideImages else emptyMap()
                            PresentationSlideCanvas(
                                slide = slide,
                                slideCount = pageCount,
                                slideImages = images.values.toList(),
                                slideImagesByPath = images,
                                showNotes = showSpeakerNotes,
                                onToggleNotes = { showSpeakerNotes = !showSpeakerNotes },
                                onNextSlide = { selectPage(page + 1) },
                                onPrevSlide = { selectPage(page - 1) },
                                onToggleBars = toggleBars,
                                onSelectText = { selectedCanvasText = it },
                                isPlaying = isPlaying,
                                activeSentencePage = activeSentencePage,
                                activeSentenceText = activeSentenceText,
                                paperToneMode = paperToneMode,
                                rotationDegrees = rotationDegrees,
                                isLandscape = isLandscape,
                                modifier = canvasModifier(pageModifier)
                            )
                        }
                    }
                    isEpub && epubBook != null -> {
                        OriginalPages(pageIndex, pageCount, pageEffect, pageSettings.reduceMotion, scrolling, zoomScale > 1.05f, { selectPage(it) },
                            pagesModifier, pageBack, onList = { pageList = it }) { page, pageModifier ->
                            val chapter = epubBook?.chapters?.getOrNull(page) ?: return@OriginalPages
                            EpubBookCanvas(
                                bookTitle = epubBook?.title ?: document.title,
                                chapter = chapter,
                                chapterCount = pageCount,
                                onNextChapter = { selectPage(page + 1) },
                                onPrevChapter = { selectPage(page - 1) },
                                onToggleBars = toggleBars,
                                onSelectText = { selectedCanvasText = it },
                                isPlaying = isPlaying,
                                activeSentencePage = activeSentencePage,
                                activeSentenceText = activeSentenceText,
                                paperToneMode = paperToneMode,
                                rotationDegrees = rotationDegrees,
                                isLandscape = isLandscape,
                                modifier = canvasModifier(pageModifier)
                            )
                        }
                    }
                    isDocx && docxDoc != null -> {
                        OriginalPages(pageIndex, pageCount, pageEffect, pageSettings.reduceMotion, scrolling, zoomScale > 1.05f, { selectPage(it) },
                            pagesModifier, pageBack, onList = { pageList = it }) { page, pageModifier ->
                            val docPage = docxDoc?.pages?.getOrNull(page) ?: return@OriginalPages
                            DocxDocumentCanvas(
                                docTitle = docxDoc?.title ?: document.title,
                                page = docPage,
                                pageCount = pageCount,
                                onNextPage = { selectPage(page + 1) },
                                onPrevPage = { selectPage(page - 1) },
                                onToggleBars = toggleBars,
                                onSelectText = { selectedCanvasText = it },
                                isPlaying = isPlaying,
                                activeSentencePage = activeSentencePage,
                                activeSentenceText = activeSentenceText,
                                paperToneMode = paperToneMode,
                                rotationDegrees = rotationDegrees,
                                isLandscape = isLandscape,
                                modifier = canvasModifier(pageModifier)
                            )
                        }
                    }
                    isText && textOriginal != null -> {
                        TextOriginalCanvas(
                            paragraphs = textOriginal.orEmpty(),
                            onToggleBars = { topBarVisible = !topBarVisible; bottomBarVisible = !bottomBarVisible },
                            onSelectText = { selectedCanvasText = it },
                            isPlaying = isPlaying,
                            activeSentenceText = activeSentenceText,
                            paperToneMode = paperToneMode,
                            modifier = Modifier.fillMaxSize().safeDrawingPadding()
                                .padding(top = if (topBarVisible) 56.dp else 4.dp, bottom = if (bottomBarVisible) 76.dp else 4.dp)
                        )
                    }
                    message == null && (kind == null || isPdf || isImage || isPresentation || isEpub || isDocx || isText) -> {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                    else -> {
                        ActualDocumentUnavailableNotice(
                            message = message,
                            hasOriginal = original != null,
                            onOpenExternal = onOpenExternal,
                            onClose = onClose
                        )
                    }
                }
            }

            // Zoom now lives in the Tt sheet (owner approved, 15 December 2026).
        }
}

        // 2. Top bar and dock drawn like the reader's (owner approved, 15 December 2026): DocumentViewerChrome.kt.
        val rotate = com.veritas.reader.ui.screens.rememberOrientationToggle().second
        val shownNumber = real?.number(pageIndex) ?: (pageIndex + 1)
        val shownCount = (real?.count(pageCount) ?: pageCount).coerceAtLeast(1)
        val pageLabel = resources.getString(R.string.reader_dock_page, com.veritas.reader.ui.screens.localizedUiValue(shownNumber), com.veritas.reader.ui.screens.localizedUiValue(shownCount)) +
            if (realCounting) "…" else ""
        ViewerTopBar(
            title = document.title,
            subtitle = listOf(pageLabel, document.sourceLabel).filter { it.isNotBlank() }.joinToString(" · "),
            onBack = { if (besideBook) showPlaceInBook() else onClose() },
            onContents = { showOutlineDialog = true },
            isLandscape = isLandscape,
            onToggleOrientation = {
                rotate()
                if (!realChapters) { zoomScale = 1f; zoomOffset = Offset.Zero }
            },
            onSearch = search?.let { { showSearch = true } },
            onMore = { showViewerMore = true },
            onListen = onListen ?: onClose,
            onTextSettings = { showViewerSettings = true },
            modifier = Modifier.align(Alignment.TopCenter).viewerBarSlide(topBarVisible, fromTop = true),
            pageColor = getCanvasColors(paperToneMode).first
        )

        // Table of Contents / Smart Outline Dialog
        val outlineDoc = actualReaderDoc
        if (showOutlineDialog && outlineDoc != null) {
            val model = remember(document.id, outlineDoc.rawText, document.pageCount) {
                ReaderTextModelCache.get(document.id, outlineDoc.rawText, document.pageCount)
            }
            SmartOutlineDialog(
                document = outlineDoc,
                documentOutline = documentOutline,
                origin = outlineOrigin,
                currentPage = if (real?.word == true) activeSentencePage else shownNumber,
                currentIndex = if (real?.word == true) activeSentenceIndex.coerceAtLeast(0) else model.sentences.firstOrNull { it.pageNumber >= shownNumber }?.index ?: 0,
                onJumpToDestination = { targetPage, targetIndex ->
                    showOutlineDialog = false
                    val resolvedPage = targetPage
                        ?: model.sentences.getOrNull(targetIndex)?.pageNumber
                        ?: documentOutline.firstOrNull { it.targetIndex == targetIndex }?.pageNumber
                        ?: 1
                    if (real?.word == true) {
                        val place = targetIndex.takeIf { targetPage == null || model.sentences.getOrNull(it)?.pageNumber == targetPage } ?: model.sentences.indexOfFirst { it.pageNumber >= resolvedPage }
                        // The page of a place that is not laid out yet follows once it is.
                        real.index.pageAround(place, pageIndex)?.let(::selectPage) ?: run { showPlace(); onJumpToSentence(place) }
                    } else if (realChapters && !isPlaying && model.sentences.getOrNull(targetIndex)?.pageNumber == resolvedPage) {
                        // A heading inside a chapter.
                        showPlace(); onJumpToSentence(targetIndex)
                    } else selectPage((real?.pageOfNumber(resolvedPage) ?: (resolvedPage - 1)).coerceIn(0, (pageCount - 1).coerceAtLeast(0)))
                },
                onDismiss = { showOutlineDialog = false },
                readerModel = model
            )
        }

        // Jump to Page Dialog
        com.veritas.reader.ui.screens.JumpToPageDialog(
            isOpen = showJumpToPageDialog,
            pageCount = shownCount,
            currentPageIndex = shownNumber - 1,
            onDismiss = { showJumpToPageDialog = false },
            onConfirm = { selectPage(real?.pageOfNumber(it + 1) ?: it) }
        )

        // Document Info Dialog
        DocumentInfoDialog(
            isOpen = showDocInfoDialog,
            document = document,
            isPdf = isPdf,
            isPresentation = isPresentation,
            isImage = isImage,
            pageCount = shownCount,
            pageIndex = shownNumber - 1,
            onDismiss = { showDocInfoDialog = false }
        )

        // Selected Text Action Card
        if (selectedCanvasText != null) {
            SelectedTextActionCard(
                selectedText = selectedCanvasText.orEmpty(),
                bottomBarVisible = bottomBarVisible,
                isLandscape = isLandscape,
                pageIndex = pageIndex,
                onDismiss = { selectedCanvasText = null },
                onReadFromSentence = onReadFromSentence,
                onAction = { action -> onSelectionAction(action, selectedCanvasText.orEmpty(), pageIndex + 1) },
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }

        androidx.activity.compose.BackHandler(enabled = besideBook) { showPlaceInBook() }
        if (search != null) {
            fun closeSearch() { showSearch = false; search.onQuery("") }
            androidx.activity.compose.BackHandler(enabled = showSearch) { closeSearch() }
            androidx.compose.animation.AnimatedVisibility(showSearch, Modifier.align(Alignment.BottomCenter).zIndex(9f),
                enter = androidx.compose.animation.fadeIn(com.veritas.reader.ui.VeritasMotion.effectsFast()) + androidx.compose.animation.slideInVertically(com.veritas.reader.ui.VeritasMotion.spatialFast()) { it / 5 },
                exit = androidx.compose.animation.fadeOut(com.veritas.reader.ui.VeritasMotion.effectsFast()) + androidx.compose.animation.slideOutVertically(com.veritas.reader.ui.VeritasMotion.spatialFast()) { it / 5 }) {
                com.veritas.reader.ui.screens.SearchPanel(showSearch, search.query, search.matches, search.current, search.inPicture, search.onQuery,
                    onPrevious = { showPlace(); search.onPrevious() }, onNext = { showPlace(); search.onNext() }, onClose = { closeSearch() },
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
            }
        }

        if (realAllowed && real != null && real.slides) {
            val aboveDock by androidx.compose.animation.core.animateDpAsState(if (bottomBarVisible && !isLandscape) 76.dp else 4.dp, com.veritas.reader.ui.VeritasMotion.spatial())
            com.veritas.reader.ui.screens.SlideExtras(real, pageIndex, showSpeakerNotes, { showSpeakerNotes = false }, Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(bottom = aboveDock))
        }

        // 3. The dock: play, Text | Original, Listen and text settings; a tap on the page hides the bars.
        ViewerDock(
            isPlaying = isPlaying,
            isPreparing = PlaybackStateStore.isPreparingFor(document.id),
            pageLabel = pageLabel,
            canGoPrevious = canGoPrevious,
            canGoNext = canGoNext,
            isLandscape = isLandscape,
            onPlayPause = { if (!isPlaying) showPlace(); onPlayPause() },
            onPrevious = { showPlace(); onPrevious() },
            onNext = { showPlace(); onNext() },
            onListen = onListen ?: onClose,
            onText = onText ?: onClose,
            onTextSettings = { showViewerSettings = true },
            modifier = if (isLandscape) Modifier.align(Alignment.CenterEnd).viewerBarSlide(bottomBarVisible && !showSearch, fromTop = false, fromEnd = true)
                else Modifier.align(Alignment.BottomCenter).viewerBarSlide(bottomBarVisible && !showSearch, fromTop = false),
            vertical = isLandscape,
            compactPageLabel = com.veritas.reader.ui.screens.compactPageLabel(shownNumber - 1, shownCount),
            pageColor = getCanvasColors(paperToneMode).first
        )
        if (showViewerSettings) ViewerTextSheet(ViewerSettings(
            paperTone = paperToneMode,
            onPaperTone = { newMode ->
                paperToneMode = newMode
                updateSettings { copy(paperToneMode = newMode.name.lowercase()) }
                onPaperToneModeChange?.invoke(newMode)
            },
            scrolling = scrolling,
            onScrolling = { on ->
                scrolling = on
                val layout = if (on) "scroll" else "pages"
                updateSettings { copy(readingLayout = layout) }
            },
            pageEffect = pageEffect.takeIf { pagedKind },
            onPageEffect = { effect ->
                pageEffect = effect
                updateSettings { copy(pageTurnStyle = effect) }
            },
            onBookmarks = { showBookmarks = true },
            onBookNotes = onOpenBookNotes,
            zoomPercent = (zoomScale * 100).roundToInt(),
            onZoomOut = { zoomScale = ((Math.round(zoomScale * 4f) - 1) / 4f).coerceIn(MIN_CANVAS_ZOOM, MAX_CANVAS_ZOOM); if (zoomScale <= 1f) zoomOffset = Offset.Zero },
            onZoomIn = { zoomScale = ((Math.round(zoomScale * 4f) + 1) / 4f).coerceIn(MIN_CANVAS_ZOOM, MAX_CANVAS_ZOOM) },
            onFitWidth = { zoomScale = 1f; zoomOffset = Offset.Zero },
            rate = rate, pitch = pitch, onRate = onRateChange, onPitch = onPitchChange,
            onOpenVoices = onOpenVoiceStudio,
            voiceLabel = voiceSettings.voiceLabel.ifBlank { voiceSettings.voiceName }
        )) { showViewerSettings = false }
        // Bookmarks open over the page; choosing one moves reading there and the page follows.
        val bookmarksDoc = actualReaderDoc
        if (showBookmarks && bookmarksDoc != null) com.veritas.reader.ui.screens.BookmarksOverviewDialog(
            document = bookmarksDoc,
            annotations = annotations,
            onJumpToSection = { index -> showBookmarks = false; showPlace(); onJumpToSentence(index) },
            onDismiss = { showBookmarks = false }
        )
        if (showViewerMore) ViewerMoreSheet(buildList {
            add(ViewerAction(resources.getString(R.string.ui_jump_to_page), R.drawable.ic_m3_jump_page, "viewer-jump") { showJumpToPageDialog = true })
            add(ViewerAction(resources.getString(R.string.ui_contents), R.drawable.ic_m3_toc, "viewer-more-contents") { showOutlineDialog = true })
            if (isPresentation) add(ViewerAction(resources.getString(R.string.ui_speaker_notes), R.drawable.ic_m3_book, "viewer-notes") { showSpeakerNotes = !showSpeakerNotes })
            add(ViewerAction(resources.getString(R.string.ui_document_info), R.drawable.ic_m3_info, "viewer-info") { showDocInfoDialog = true })
            if (original != null) add(ViewerAction(resources.getString(R.string.ui_open_in_external_app), R.drawable.ic_m3_open_in_new, "viewer-open-external", onClick = onOpenExternal))
        }) { showViewerMore = false }

        linkAsked?.let { address -> com.veritas.reader.ui.screens.OpenLinkDialog(PageLink(0..0, address)) { linkAsked = null } }
        val lineModifier = Modifier.align(Alignment.TopCenter).safeDrawingPadding().padding(top = if (topBarVisible) 64.dp else 0.dp)
        val reason = simpleReason
        if (reason != null && kind in OriginalRendererSupport.READY && !lineClosed) com.veritas.reader.ui.screens.SimpleViewLine(
            resources.getString(when (reason) {
                SimpleViewReason.WEBVIEW_OLD -> R.string.ov_simple_old
                SimpleViewReason.WEBVIEW_MISSING -> R.string.ov_simple_missing
                SimpleViewReason.PAGE_FAILED -> R.string.ov_simple_stopped
                SimpleViewReason.FILE_FAILED -> R.string.ov_simple_file
            }),
            when (reason) {
                SimpleViewReason.WEBVIEW_OLD -> resources.getString(R.string.ov_update)
                SimpleViewReason.WEBVIEW_MISSING -> resources.getString(R.string.ov_open_store)
                SimpleViewReason.PAGE_FAILED -> resources.getString(R.string.dict_try_again)
                SimpleViewReason.FILE_FAILED -> null
            },
            onAction = {
                if (reason == SimpleViewReason.PAGE_FAILED) { OriginalRendererSupport.forgetCrashes(document.id); pageCount = 1; realAttempt++ }
                else openPlayStoreForPackage(context, OriginalRendererSupport.packageName(context))
            }, onClose = { lineClosed = true }, modifier = lineModifier)
        else if (real?.book?.cut == true && !lineClosed) com.veritas.reader.ui.screens.SimpleViewLine(resources.getString(R.string.ov_first_part), null, {}, { lineClosed = true }, lineModifier)
        else if (real?.word == true && realReady && activeSentenceIndex > 0 && realCounting && remember(real.known, activeSentenceIndex) { real.index.pageAround(activeSentenceIndex, pageIndex) } == null)
            com.veritas.reader.ui.screens.SimpleViewLine(resources.getString(R.string.ov_finding_place), null, {}, { lineClosed = true }, lineModifier)

        com.veritas.reader.ui.screens.VernTipCard(com.veritas.reader.ui.screens.VernTip.ORIGINAL, here = true,
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = if (isLandscape) 0.dp else 88.dp).zIndex(10f),
            used = !topBarVisible && !bottomBarVisible)
    }
}
}





/** How many chapters are kept ready side by side; a phone with little memory only has the one that comes in, unless the page curl needs both. */
private fun chapterPlaces(pageEffect: String) = if (AppMemory.lowRam && pageEffect != "flip") 2 else 3

/** Quiet time before the reader's chrome collapses on its own. */
private const val BARS_AUTO_HIDE_MS = 5_000L
