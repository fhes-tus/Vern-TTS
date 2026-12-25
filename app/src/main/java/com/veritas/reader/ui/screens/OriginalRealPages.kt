package com.veritas.reader.ui.screens

import android.content.ClipData
import android.view.ViewGroup
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.veritas.reader.*
import com.veritas.reader.R
import com.veritas.reader.ui.bookFontFile
import com.veritas.reader.ui.kit.Surface
import com.veritas.reader.ui.kit.TextButton
import com.veritas.reader.ui.VeritasUiFont
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import kotlin.math.roundToInt

/**
 * The real pages of an open original: its renderer, and how its pages and Vern's own page numbers go together. Pages of the
 * view count from 0, the numbers a reader sees and Vern's text use from 1.
 */
@Stable
internal class RealPages(val bookId: String, val kind: OriginalKind, val book: OriginalBook, val renderer: OriginalRenderer, val sentences: List<ReaderSentence>) {
    val index = OriginalPageIndex(sentences)
    /** Grows as more pages are searched. */
    var known by mutableIntStateOf(0)
    var steps by mutableStateOf<SlideSteps?>(null)
    var deck: PptxDeck? = null
    /** Words read off slides that are pictures, by slide. */
    val seen = mutableStateMapOf<Int, List<PdfPageChar>>()
    /** The words of the pages were read again after their ends stopped moving. */
    var settled = false
    /** How many steps before the finished slide are shown. */
    var stepsBack by mutableIntStateOf(0)
    /** The place inside the next chapter that a link asked for. */
    var wantedPlace = ""
    /** Width to height of the page drawn last: pages still to come take as much room, so that the list does not jump when they arrive. */
    var ratio by mutableStateOf<Float?>(null)

    val chapters get() = book.kind == RenderedKind.CHAPTERS
    val slides get() = kind == OriginalKind.PRESENTATION
    val word get() = kind == OriginalKind.DOCX

    suspend fun readSteps() {
        if (!slides || steps != null) return
        val found = withContext(Dispatchers.IO) { book.slides() }
        val drawn = renderer.pages.first { it > 0 }
        deck = found
        steps = SlideSteps(found?.let(PptxExtractor::steps)?.takeIf { it.isNotEmpty() && it.last().last == drawn } ?: List(drawn) { it + 1..it + 1 })
    }

    /** Draws the page of [sentence], so that it is there when it is asked for. */
    suspend fun drawPlace(sentence: Int, width: Int) {
        val guess = ((sentences.getOrNull(sentence) ?: return).pageNumber - 1).coerceAtLeast(0)
        if (slides) { renderer.page(rendered(pageOfNumber(guess + 1), true), width, false); return }
        for (page in (0 until renderer.pages.value).sortedBy { kotlin.math.abs(it - guess) }.take(12)) {
            if (!index.has(page)) renderer.words(page)?.let { words -> withContext(Dispatchers.Default) { index.set(page, words) }; known++ }
            val found = withContext(Dispatchers.Default) { index.pageAround(sentence, guess) } ?: continue
            renderer.page(found, width, false)
            return
        }
    }

    /** The number a reader knows this page by. */
    fun number(page: Int): Int = if (slides) steps?.slides(page)?.last ?: (page + 1) else page + 1
    fun count(pages: Int): Int = if (slides) steps?.let { it.slides(it.pageCount - 1).last } ?: pages else pages
    fun pageOfNumber(number: Int): Int = if (slides) steps?.pageOfSlide(number) ?: (number - 1) else number - 1

    /** The page the renderer draws for this page of the view. */
    fun rendered(page: Int, current: Boolean): Int = if (slides) (steps?.slides(page) ?: (page + 1..page + 1)).let { if (current) (it.last - stepsBack).coerceAtLeast(it.first) else it.last } - 1 else page

    /** The page number Vern's text uses where this page says [text]. */
    fun storedPage(page: Int, text: String, near: Int): Int =
        if (!word) number(page) else (index.sentenceSaying(text, index.firstSentenceOn(page) ?: near) ?: index.firstSentenceOn(page))?.let { sentences.getOrNull(it)?.pageNumber } ?: (page + 1)

    /** The words of sentence [sentence] among [words], the words of page [rendered], when it stands there. */
    suspend fun place(words: List<PdfPageChar>, rendered: Int, sentence: Int): IntRange? {
        val text = sentences.getOrNull(sentence)?.text ?: return null
        val before = sentences.getOrNull(sentence - 1)?.takeIf { it.pageNumber == sentences[sentence].pageNumber }?.let { PdfSentenceLocator.find(words, it.text)?.last }
        PdfSentenceLocator.find(words, text, if (before == null) 0 else before + 1)?.let { return it }
        if (!word) return null
        renderer.words(rendered + 1)?.let { next -> PdfSentenceLocator.findAcross(words, next, text)?.let { return it.first } }
        if (rendered > 0) renderer.words(rendered - 1)?.let { last -> PdfSentenceLocator.findAcross(last, words, text)?.second?.let { return it } }
        return null
    }
}

/**
 * Keeps the real pages of the open book ready while the reader looks at its text, so that they are there at once.
 * Everything here runs on the main thread.
 */
@Stable
internal class RealPagesKeeper : AutoCloseable {
    private var kept: RealPages? = null
    private var closed = false
    val empty get() = kept == null

    /** The pages of a book as they were left, if its words are still the same. They are the caller's now, to [keep] or to close. */
    fun take(bookId: String, kind: OriginalKind, sentences: List<ReaderSentence>): RealPages? {
        val pages = kept ?: return null
        kept = null
        if (pages.bookId == bookId && pages.kind == kind && pages.sentences === sentences && pages.renderer.failure.value == null) return pages.also { it.renderer.onStart() }
        pages.renderer.close()
        return null
    }

    fun keep(pages: RealPages) {
        if (closed || AppMemory.lowRam || pages.chapters || pages.renderer.failure.value != null) return pages.renderer.close()
        letGo()
        pages.stepsBack = 0
        kept = pages
    }

    fun letGo() { kept?.renderer?.close(); kept = null }
    override fun close() { closed = true; letGo() }
}

private suspend fun openRealPages(context: android.content.Context, document: SavedDocument, original: android.net.Uri, kind: OriginalKind, repository: DocumentRepository,
    sentences: List<ReaderSentence>, uiFontId: String): RealPages? {
    val opened = withContext(Dispatchers.IO) {
        runCatching { OriginalBook.open(context, document, original, kind, repository.originalFile(document) ?: stageOriginalArchive(context, original), VeritasUiFont.fromId(uiFontId).bookFontFile()) }
            .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }.getOrNull()
    } ?: return null
    return RealPages(document.id, kind, opened, OriginalRenderer(context, opened.files, document.id, opened.kind), sentences)
}

/**
 * Makes the real pages of a Word file or slides ready while its text is on the screen, for a reader who looks at them now
 * and then: starting the renderer and laying out the file is what takes time. It waits until nothing is read aloud ([calm])
 * and the screen has nothing to do, and gives everything back when Vern leaves the screen.
 */
@Composable
internal fun WarmRealPages(keeper: RealPagesKeeper, document: SavedDocument, repository: DocumentRepository, text: String, sentence: Int, calm: Boolean, uiFontId: String) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val place by rememberUpdatedState(sentence)
    val quiet by rememberUpdatedState(calm)
    var working by remember(keeper) { mutableStateOf<RealPages?>(null) }
    LaunchedEffect(keeper, text, owner) {
        if (AppMemory.lowRam || !OriginalRendererSupport.wasUsed(context)) return@LaunchedEffect
        val kind = withContext(Dispatchers.IO) { detectOriginalKind(document, repository, context) }
        if (kind != OriginalKind.DOCX && kind != OriginalKind.PRESENTATION) return@LaunchedEffect
        if (OriginalRendererSupport.reason(OriginalRendererSupport.installedVersion(), OriginalRendererSupport.crashesOf(document.id), false) != null) return@LaunchedEffect
        val original = withContext(Dispatchers.IO) { repository.originalUri(document) } ?: return@LaunchedEffect
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            try {
                if (keeper.empty) {
                    delay(2_500)
                    snapshotFlow { quiet }.first { it }
                    kotlinx.coroutines.suspendCancellableCoroutine { wait -> android.os.Looper.myQueue().addIdleHandler { if (wait.isActive) wait.resumeWith(Result.success(Unit)); false } }
                    val sentences = withContext(Dispatchers.Default) { ReaderTextModelCache.get(document.id, text, document.pageCount).sentences }
                    val pages = openRealPages(context, document, original, kind, repository, sentences, uiFontId) ?: return@repeatOnLifecycle
                    keeper.keep(pages)
                    working = pages
                    kotlinx.coroutines.withTimeoutOrNull(60_000) {
                        combine(pages.renderer.counting, pages.renderer.failure) { counting, failure -> !counting || failure != null }.first { it }
                        pages.readSteps()
                        pages.drawPlace(place, PdfRenderWidth.forView(context.resources.displayMetrics.widthPixels))
                    }
                    working = null
                }
                kotlinx.coroutines.awaitCancellation()
            } finally {
                working = null
                if (!owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) keeper.letGo()
            }
        }
    }
    working?.let { RendererAtWork(it) }
}

/**
 * Opens [original] for its real pages; null while it opens and when the simple view stands in, for the reason given to
 * [onSimple]. When the view goes, [keeper] has them; without one they are closed.
 */
@Composable
internal fun rememberRealPages(document: SavedDocument, original: android.net.Uri?, kind: OriginalKind?, repository: DocumentRepository, sentences: List<ReaderSentence>?,
    allowed: Boolean, attempt: Int, uiFontId: String, keeper: RealPagesKeeper? = null, onSimple: (SimpleViewReason) -> Unit): RealPages? {
    val context = LocalContext.current
    val simple by rememberUpdatedState(onSimple)
    var real by remember(document.id, attempt) { mutableStateOf<RealPages?>(null) }
    val ready = allowed && kind != null && original != null && sentences != null
    LaunchedEffect(document.id, original, kind, ready, attempt) {
        if (!ready) return@LaunchedEffect
        val pages = keeper?.take(document.id, kind, sentences) ?: openRealPages(context, document, original, kind, repository, sentences, uiFontId)
            ?: return@LaunchedEffect simple(SimpleViewReason.FILE_FAILED)
        try {
            real = pages
            if (!pages.chapters) OriginalRendererSupport.use(context)
            launch { pages.readSteps() }
            simple(pages.renderer.failure.first { it != null }!!)
        } finally {
            real = null
            if (keeper != null) keeper.keep(pages) else pages.renderer.close()
        }
    }
    val pages = real
    if (pages != null) {
        val owner = LocalLifecycleOwner.current
        DisposableEffect(pages, owner) {
            val watch = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_STOP) pages.renderer.onStop() else if (event == Lifecycle.Event.ON_START) pages.renderer.onStart()
            }
            owner.lifecycle.addObserver(watch)
            onDispose { owner.lifecycle.removeObserver(watch) }
        }
    }
    return pages
}

/** The WebView that draws the pictures: it must be on the screen to work, so it lies behind the page, one dot large. */
@Composable
internal fun RendererAtWork(real: RealPages) {
    if (!real.chapters) AndroidView({ real.renderer.view.apply { (parent as? ViewGroup)?.removeView(this) } }, Modifier.size(1.dp))
}

/**
 * Word pages have no numbers in common with Vern's text. Their words are read in the background, those near the reading place
 * first: until that place is found while the pages are still counted, and all of them afterwards.
 */
@Composable
internal fun ReadWordPages(real: RealPages, sentence: Int, guess: Int) {
    val pages by real.renderer.pages.collectAsState()
    val counting by real.renderer.counting.collectAsState()
    val place by rememberUpdatedState(sentence)
    LaunchedEffect(real, counting) { if (!counting && !real.settled) { real.settled = true; real.index.clear(); real.known++ } }
    LaunchedEffect(real, counting, if (counting) pages else 0) {
        if (counting && (place <= 0 || real.index.pageAround(place, guess) != null)) return@LaunchedEffect
        for (page in (0 until pages).sortedBy { kotlin.math.abs(it - guess) }) {
            if (real.index.has(page)) continue
            val words = real.renderer.words(page) ?: continue
            withContext(Dispatchers.Default) { real.index.set(page, words) }
            real.known++
            if (counting && withContext(Dispatchers.Default) { real.index.pageAround(place, guess) } != null) return@LaunchedEffect
        }
    }
}

private val Band = Color(255, 200, 0)

/** One page drawn as a picture, with its words: the sentence being read, taps, links and selection. */
@Composable
internal fun OriginalPicturePage(
    real: RealPages,
    page: Int,
    isCurrent: Boolean,
    scrolling: Boolean,
    zoom: Float,
    viewportWidthPx: Int,
    colorFilter: ColorFilter?,
    darkPages: Boolean,
    sentence: Int,
    showNotes: Boolean,
    onCloseNotes: () -> Unit,
    onTap: () -> Unit,
    onReadFrom: (String) -> Unit,
    onLink: (String) -> Unit,
    onSelecting: (Boolean) -> Unit,
    modifier: Modifier
) {
    val rendered = real.rendered(page, isCurrent)
    val counting by real.renderer.counting.collectAsState()
    val base = PdfRenderWidth.forView(viewportWidthPx)
    val sharp = if (isCurrent) PdfRenderWidth.forView(viewportWidthPx, zoom).coerceAtMost(maxOf(base, 2160)) else base
    val drawn by produceState<RenderedOriginalPage?>(null, real, rendered, base, sharp, isCurrent, counting) {
        // The picture shown before stays until the new one is there.
        real.renderer.page(rendered, base, isCurrent)?.let { value = it }
        if (sharp > base) real.renderer.page(rendered, sharp, isCurrent)?.let { value = it }
    }
    val shown = drawn
    val words = remember(shown, real.seen[rendered]) { shown?.words.orEmpty() + if (shown?.page == rendered) real.seen[rendered].orEmpty() else emptyList() }
    LaunchedEffect(shown) {
        val now = shown ?: return@LaunchedEffect
        if (real.word) { withContext(Dispatchers.Default) { real.index.set(now.page, now.words) }; real.known++ }
        // A blank slide whose text Vern has: the renderer cannot read this file.
        val typed = real.deck?.slides?.getOrNull(now.page)?.let { it.titleLines + it.contentLines }.orEmpty()
        if (isCurrent && now.blank && now.words.isEmpty() && typed.any { line -> line.count { it.isLetterOrDigit() } > 2 }) real.renderer.fail(SimpleViewReason.FILE_FAILED)
    }
    LaunchedEffect(real, rendered, isCurrent, shown != null) {
        // The next pages are drawn while this one is read.
        if (isCurrent && shown != null && !AppMemory.lowRam) for (next in rendered + 1..minOf(rendered + 2, real.renderer.pages.value - 1)) real.renderer.page(next, base, false)
    }
    val lit by produceState<IntRange?>(null, words, sentence, isCurrent, scrolling) {
        val said = real.sentences.getOrNull(sentence)
        val now = shown
        val here = now != null && said != null && (real.word || said.pageNumber == real.number(page))
        value = if (!here) null else withContext(Dispatchers.Default) { real.place(words, now.page, sentence) }
        // Slides made of pictures hold their words in the picture: it is read once, when it is needed.
        if (now != null && real.slides && isCurrent && now.page !in real.seen && (now.words.isEmpty() || here && value == null && real.deck?.slides?.getOrNull(now.page)?.pictures?.isNotEmpty() != false)) {
            real.seen[now.page] = runCatching { PictureScanner.seen(now.bitmap) }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }.getOrDefault(emptyList())
                .let { seenWords(it, OriginalMessages.WIDE, now.height) }.filter { word -> now.words.none { it.covers(word) } }
        }
    }
    var chosen by remember(shown?.page, real) { mutableStateOf<WordSpan?>(null) }
    LaunchedEffect(isCurrent) { if (!isCurrent) chosen = null }
    val selecting by rememberUpdatedState(onSelecting)
    LaunchedEffect(chosen != null) { selecting(chosen != null) }
    DisposableEffect(Unit) { onDispose { if (chosen != null) selecting(false) } }

    val ratio = shown?.let { it.bitmap.width.toFloat() / it.bitmap.height }
    LaunchedEffect(ratio) { if (ratio != null) real.ratio = ratio }
    val room = ratio ?: real.ratio
    val shape = if (scrolling && room != null) Modifier.fillMaxWidth().aspectRatio(room) else modifier
    Box(shape, contentAlignment = Alignment.Center) {
        if (shown == null || ratio == null) { CircularProgressIndicator(); return@Box }
        Box(Modifier.aspectRatio(ratio)) {
            val words1 by rememberUpdatedState(words)
            val links by rememberUpdatedState(shown.links)
            val tap by rememberUpdatedState(onTap)
            val readFrom by rememberUpdatedState(onReadFrom)
            val link by rememberUpdatedState(onLink)
            var place by remember { mutableStateOf<LayoutCoordinates?>(null) }
            val said = remember(words) { PagePictureSelection.text(words, WordSpan(0, words.lastIndex)).take(4_000) }
            val band = Band.copy(alpha = if (colorFilter != null && MaterialTheme.colorScheme.background.luminance() < .4f) .34f else .42f)
            val chosenColor = MaterialTheme.colorScheme.primary.copy(alpha = .3f)
            RealPageImage(shown.bitmap, null, colorFilter, if (darkPages) shown.pictures else null, Modifier.fillMaxSize().semantics { contentDescription = said }.testTag("original-picture-page")
                .onGloballyPositioned { place = it }
                .pointerInput(real) {
                    fun point(at: Offset) = at * (OriginalMessages.WIDE / size.width)
                    detectTapGestures(
                        onDoubleTap = { at -> point(at).let { PagePictureSelection.wordAt(words1, it.x, it.y) }?.let { first -> readFrom(words1.subList(first, minOf(first + 24, words1.size)).joinToString(" ") { it.text }) } },
                        onLongPress = { at -> point(at).let { PagePictureSelection.wordAt(words1, it.x, it.y) }?.let { chosen = WordSpan(it, it) } },
                        onTap = { at ->
                            val here = point(at)
                            val leads = links.firstOrNull { here.x in it.left - 8f..it.right + 8f && here.y in it.top - 8f..it.bottom + 8f }
                            if (chosen != null) chosen = null else if (leads != null) link(leads.address) else tap()
                        })
                })
            Canvas(Modifier.fillMaxSize()) {
                val scale = size.width / OriginalMessages.WIDE
                fun bands(range: IntRange, color: Color) = PdfSentenceLocator.lineBoxes(words, range).forEach {
                    drawRoundRect(color, Offset(it.left * scale, it.top * scale), Size((it.right - it.left) * scale, (it.bottom - it.top) * scale), CornerRadius(2.dp.toPx()))
                }
                lit?.let { bands(it, band) }
                chosen?.let { bands(it.first..it.last, chosenColor) }
            }
            chosen?.let { span -> SelectionEnds(words, span, zoom, place) { chosen = it } }
            if (shown.hidden) Surface(Modifier.align(Alignment.TopStart).padding(6.dp), shape = RoundedCornerShape(50)) {
                Text(menuString(R.string.ov_hidden_slide), Modifier.padding(horizontal = 10.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium)
            }
        }
        val run = if (isCurrent) real.steps?.slides(page) else null
        if (run != null && run.count() > 1) StepBar(run.count() - real.stepsBack, run.count(), Modifier.align(Alignment.BottomCenter)) { real.stepsBack = run.count() - it }
        if (showNotes && isCurrent && real.slides) NotesCard(shown.notes.orEmpty(), onCloseNotes, Modifier.align(Alignment.BottomCenter))
    }
}

private fun PdfPageChar.covers(other: PdfPageChar) = (other.left + other.right) / 2 in left..right && (other.top + other.bottom) / 2 in top..bottom

/** The two ends of a selection, and the usual menu for it. */
@Composable
private fun BoxScope.SelectionEnds(words: List<PdfPageChar>, span: WordSpan, zoom: Float, place: LayoutCoordinates?, onChange: (WordSpan) -> Unit) {
    val toolbar = LocalTextToolbar.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var dragging by remember { mutableStateOf(false) }
    val now by rememberUpdatedState(span)
    DisposableEffect(toolbar) { onDispose { toolbar.hide() } }
    LaunchedEffect(span, dragging, words) {
        if (dragging) return@LaunchedEffect toolbar.hide()
        val on = place?.takeIf { it.isAttached } ?: return@LaunchedEffect
        val scale = on.size.width / OriginalMessages.WIDE
        val lines = PdfSentenceLocator.lineBoxes(words, span.first..span.last)
        if (lines.isEmpty()) return@LaunchedEffect
        val from = on.localToRoot(Offset(lines.minOf { it.left } * scale, lines.minOf { it.top } * scale))
        val to = on.localToRoot(Offset(lines.maxOf { it.right } * scale, lines.maxOf { it.bottom } * scale))
        toolbar.showMenu(Rect(from, to), onCopyRequested = {
            // The menu takes the text from the clipboard call itself, before this returns.
            scope.launch(start = CoroutineStart.UNDISPATCHED) { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("", PagePictureSelection.text(words, now)))) }
        })
    }
    BoxWithConstraints(Modifier.matchParentSize()) {
        val scale = constraints.maxWidth / OriginalMessages.WIDE
        val dot = (22 / zoom.coerceAtLeast(1f)).dp
        val dotPx = with(LocalDensity.current) { dot.toPx() }
        val color = MaterialTheme.colorScheme.primary
        for (start in listOf(true, false)) {
            val word = words.getOrNull(if (start) span.first else span.last) ?: continue
            val corner = Offset((if (start) word.left else word.right) * scale, word.bottom * scale)
            val latestCorner by rememberUpdatedState(corner)
            Box(Modifier.offset { IntOffset((corner.x - if (start) dotPx * 1.5f else dotPx * .5f).roundToInt(), corner.y.roundToInt()) }.size(dot * 2)
                .testTag(if (start) "selection-start" else "selection-end")
                .pointerInput(words, start) {
                    var finger = Offset.Zero
                    // The end may have passed the other one while it was dragged.
                    var fixed = 0
                    detectDragGestures(
                        onDragStart = { finger = latestCorner - Offset(0f, 6.dp.toPx()); fixed = if (start) now.last else now.first; dragging = true },
                        onDragEnd = { dragging = false }, onDragCancel = { dragging = false }) { change, by ->
                        change.consume()
                        finger += by
                        PagePictureSelection.wordAt(words, finger.x / scale, finger.y / scale)?.let { onChange(WordSpan(minOf(fixed, it), maxOf(fixed, it))) }
                    }
                }) {
                Canvas(Modifier.size(dot).align(Alignment.TopCenter)) {
                    drawRoundRect(color, cornerRadius = CornerRadius(size.width / 2))
                    drawRect(color, if (start) Offset(size.width / 2, 0f) else Offset.Zero, Size(size.width / 2, size.height / 2))
                }
            }
        }
    }
}

@Composable
private fun StepBar(step: Int, count: Int, modifier: Modifier, onStep: (Int) -> Unit) = Surface(modifier.padding(6.dp), shape = RoundedCornerShape(50)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton({ onStep(step - 1) }, enabled = step > 1) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, menuString(R.string.dict_previous)) }
        Text(menuString(R.string.ov_step, localizedUiValue(step), localizedUiValue(count)), style = MaterialTheme.typography.labelLarge)
        IconButton({ onStep(step + 1) }, enabled = step < count) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, menuString(R.string.dict_next)) }
    }
}

@Composable
private fun NotesCard(notes: String, onClose: () -> Unit, modifier: Modifier) = Surface(modifier.padding(8.dp).widthIn(max = 560.dp).fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
    Row(Modifier.padding(start = 16.dp, top = 4.dp, bottom = 10.dp, end = 4.dp), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f).padding(top = 10.dp).heightIn(max = 180.dp).verticalScroll(rememberScrollState())) {
            Text(menuString(R.string.ui_speaker_notes), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Text(notes.ifBlank { "–" }, style = MaterialTheme.typography.bodyMedium)
        }
        IconButton(onClose) { Icon(Icons.Filled.Close, menuString(R.string.ui_close)) }
    }
}

/** A chapter as its book designed it. The one WebView shows the current chapter; its neighbours are paper with their names. */
@Composable
internal fun OriginalChapterPage(
    real: RealPages,
    page: Int,
    isCurrent: Boolean,
    sentence: Int,
    tone: PaperToneMode,
    zoom: Float,
    calm: Boolean,
    onTap: () -> Unit,
    onReadFrom: (String) -> Unit,
    onSelection: (ReaderSelectionAction, String) -> Unit,
    onLink: (String) -> Unit,
    /** Pulled on past the end of the chapter (1) or its start (-1). */
    onEdge: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val chapter = real.book.chapters.getOrNull(page) ?: return
    val (paper, ink) = getCanvasColors(tone)
    Box(modifier.fillMaxSize().background(paper), contentAlignment = Alignment.Center) {
        Text(chapter.title, Modifier.padding(32.dp), color = ink.copy(alpha = .7f), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        if (!isCurrent) return@Box
        val renderer = real.renderer
        val ready by renderer.ready.collectAsState()
        var shown by remember(real) { mutableStateOf<String?>(null) }
        val tap by rememberUpdatedState(onTap)
        val readFrom by rememberUpdatedState(onReadFrom)
        val select by rememberUpdatedState(onSelection)
        val link by rememberUpdatedState(onLink)
        val edge by rememberUpdatedState(onEdge)
        DisposableEffect(real, page) {
            renderer.onChapter = { message ->
                when (message) {
                    is OriginalMessage.Shown -> shown = message.path
                    OriginalMessage.Tap -> tap()
                    is OriginalMessage.ReadFrom -> readFrom(message.text)
                    is OriginalMessage.Link -> link(message.address)
                    is OriginalMessage.Edge -> edge(message.step)
                    else -> Unit
                }
            }
            renderer.onSelection = { action, text -> select(action, text) }
            onDispose { renderer.onChapter = {}; renderer.onSelection = { _, _ -> } }
        }
        val accent = readableDocumentInk(MaterialTheme.colorScheme.primary, paper)
        val dark = paper.luminance() < .4f
        val colours = remember(paper, ink, accent, tone, calm) {
            JSONObject().put("paper", css(paper)).put("ink", css(ink)).put("link", css(accent)).put("mark", css(Band.copy(alpha = if (dark) .34f else .5f)))
                .put("dark", dark).put("own", tone == PaperToneMode.NATURAL_WHITE).put("calm", calm).toString()
        }
        LaunchedEffect(ready, colours) { if (ready > 0) renderer.run("vern.tone($colours)") }
        LaunchedEffect(ready, chapter.path) {
            if (ready == 0) return@LaunchedEffect
            shown = null
            renderer.textSize((zoom * 100).roundToInt())
            renderer.run("vern.show(${JSONObject.quote(chapter.path)},${JSONObject.quote(real.wantedPlace)})")
            real.wantedPlace = ""
        }
        LaunchedEffect(zoom) {
            if (shown == null) return@LaunchedEffect
            // A pinch sends many sizes; the text is laid out once it rests.
            delay(150)
            renderer.run("vern.hold()")
            renderer.textSize((zoom * 100).roundToInt())
            delay(80)
            renderer.run("vern.settle()")
        }
        LaunchedEffect(shown, sentence) {
            if (shown != chapter.path) return@LaunchedEffect
            val said = real.sentences.getOrNull(sentence)?.takeIf { real.kind == OriginalKind.TEXT || it.pageNumber == page + 1 }
            val before = real.sentences.getOrNull(sentence - 1)?.takeIf { it.pageNumber == said?.pageNumber }
            renderer.run("vern.highlight(${said?.let { JSONObject.quote(it.text) }},${before?.let { JSONObject.quote(it.text) }})")
        }
        AndroidView({ renderer.view.apply { (parent as? ViewGroup)?.removeView(this) } }, Modifier.fillMaxSize().alpha(if (shown == null) 0f else 1f).testTag("original-chapter"))
    }
}

private fun css(color: Color): String = "#%06x%02x".format(color.toArgb() and 0xFFFFFF, (color.alpha * 255).roundToInt())

/** Says above the page why the simple view stands in, or that only a part is shown; one action, and a way to close it. */
@Composable
internal fun SimpleViewLine(text: String, action: String?, onAction: () -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) =
    Surface(modifier.padding(horizontal = 12.dp, vertical = 6.dp).widthIn(max = 560.dp).fillMaxWidth().testTag("simple-view-line"), shape = RoundedCornerShape(18.dp)) {
        Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.weight(1f).padding(vertical = 10.dp), style = MaterialTheme.typography.bodyMedium)
            if (action != null) TextButton(onClick = onAction) { Text(action) }
            IconButton(onClose) { Icon(Icons.Filled.Close, menuString(R.string.ui_close)) }
        }
    }
