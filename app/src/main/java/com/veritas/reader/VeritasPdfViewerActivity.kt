package com.veritas.reader

import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.graphics.Color
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.TouchApp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.pdf.PdfRect
import androidx.pdf.Highlight
import androidx.pdf.view.PdfView
import androidx.pdf.viewer.fragment.PdfViewerFragment
import com.veritas.reader.ui.VeritasSleekSliderView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

class VeritasPdfViewerActivity : AppCompatActivity() {
    internal val activity: VeritasPdfViewerActivity get() = this
    internal lateinit var repository: DocumentRepository
    internal var document: SavedDocument? = null
    internal val bookDelivery by lazy { BookDelivery(applicationContext, repository, lifecycleScope) }
    internal var fragmentContainer: PdfPaperLayout? = null
    internal var pdfChromeSettings by androidx.compose.runtime.mutableStateOf(ReaderSettings())
    internal var viewerFragment: PdfViewerFragment? = null
    internal var pdfView: PdfView? = null
    internal var isSyncEnabled = true
    /** Opened to look at one table: the reader keeps its own place, whatever page is left here. */
    private val atTable get() = intent.getBooleanExtra(EXTRA_AT_TABLE, false)
    /** What the Compose bars show (PdfViewerChrome.kt). */
    internal val pdfChrome = PdfChromeState()
    internal var highlightJob: Job? = null
    /** The PDF's printed letters, for lighting the whole spoken sentence (PdfSentenceLocator, 21 December 2026). */
    @Volatile private var pageChars: PdfPageChars? = null
    private var smallPages: PdfPageSource? = null
    private var looking: Job? = null
    private var lookedFor = emptyList<Int>()
    internal var extractedChunks: List<String> = emptyList()
    internal var readerTextModel: ReaderTextModel? = null
    internal var lastHighlightKey: String = ""
    internal var lastHighlightPage: Int? = null
    internal var pendingManualPageSync = false
    internal var lastSyncedTargetPage: Int? = null
    internal var outlineHost: androidx.compose.ui.platform.ComposeView? = null
    internal var toolbarChrome: View? = null
    internal var bottomChrome: View? = null
    internal var chromeHideJob: Job? = null
    internal var chromeVisible = false
    internal var chromeMenuOpen = false
    internal var tapDownX = 0f
    internal var tapDownY = 0f
    internal var tapDownTime = 0L
    internal var tapMoved = false
    internal var pdfFitWidthZoom = 0f
    internal var pdfSelectionActive = false
    internal var pdfSwipeStartX = 0f
    internal var pdfSwipeStartY = 0f
    internal var pdfSwipeEligible = false
    internal var pdfSwipeClaimed = false
    internal var pdfSwipeMultiTouch = false
    internal var pdfSwipeTracking = false
    internal var pdfNavigationPage = 0
    private var initialPdfPage: Int? = null
    internal var pdfFocusTurnDirection = 0
    internal var pdfVisiblePagesCount = 0
    internal var pdfDefaultPageSpacing: Int? = null
    internal var pdfDefaultMinZoom: Float? = null
    internal var pdfDefaultViewportMargins: android.graphics.Rect? = null
    internal val pdfPageDimensions = linkedMapOf<Int, Pair<Float, Float>>()
    internal var pdfFocusRequest: Int? = null
    internal var pdfFocusPosted = false
    internal var pdfFocusApplying = false
    internal var pdfFocusInitialized = false
    internal var pdfVerticalSwipeBlocked = false
    // Expandable bottom panel state
    internal var panelExpanded = false
    internal var panelExpansionAnimator: android.animation.ValueAnimator? = null
    internal var keepAwakeTimerJob: Job? = null
    internal var pdfTocItems: List<PdfTocItem> = emptyList()
    internal var pdfLinksByPage: Map<Int, List<PdfLinkItem>> = emptyMap()
    internal var allDocumentLinks: List<PdfLinkItem> = emptyList()
    internal var isExtractingToc = false

    internal var isLightTheme = false
    internal var colorPrimary = 0
    internal var colorBackground = 0
    internal var colorToolbar = 0
    internal var colorSurface = 0
    internal var colorPlayerSurface = 0
    internal var colorSurfaceVariant = 0
    internal var colorTextPrimary = 0
    internal var colorTextSecondary = 0
    internal var colorOutline = 0
    internal var colorSyncBackground = 0
    internal var colorActiveStrip = 0
    internal var colorAccentButton = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The voice may be elsewhere in the book: it must not pull the page away from the table that was asked for.
        isSyncEnabled = !(atTable && PlaybackStateStore.isPlaying)
        WindowCompat.enableEdgeToEdge(window)
        preferFastestRefreshRate()
        repository = DocumentRepository(applicationContext)

        val settings = repository.loadReaderSettings()
        pdfChromeSettings = settings
        paperToneMode = PaperToneMode.fromString(settings.paperToneMode)
        val scheme = veritasReaderColorScheme(settings, this)

        isLightTheme = scheme.background.luminance() > 0.45f

        colorPrimary = scheme.primary.toArgb()
        colorBackground = scheme.background.toArgb()
        colorToolbar = VeritasPackStyle.headerColorForPack(scheme, settings.themePackId).toArgb()
        colorSurface = scheme.surface.toArgb()
        colorPlayerSurface = VeritasPackStyle.playerSurfaceColorForPack(scheme, settings.themePackId,
            settings.reduceTransparency || settings.themeId.contains("high_contrast") || settings.themePackId == "liquid_glass").toArgb()
        colorSurfaceVariant = scheme.surfaceVariant.toArgb()
        colorTextPrimary = scheme.onSurface.toArgb()
        colorTextSecondary = scheme.onSurfaceVariant.toArgb()
        colorOutline = scheme.outlineVariant.toArgb()
        colorSyncBackground = scheme.primaryContainer.toArgb()
        colorActiveStrip = scheme.primary.toArgb()
        colorAccentButton = scheme.primary.toArgb()

        val documentId = intent.getStringExtra(EXTRA_DOCUMENT_ID).orEmpty()
        // Finding the book can rebuild its sentence index, so it happens off the main thread (15 December 2026).
        lifecycleScope.launch {
            val found = withContext(Dispatchers.IO) {
                repository.findDocument(documentId)?.let { book -> repository.originalUri(book)?.let { book to it } }
            }
            if (found == null) showFallback(getString(R.string.ov_pdf_missing)) else openViewer(found.first, found.second)
        }
    }

    private fun openViewer(metadata: SavedDocument, uri: android.net.Uri) {
        document = metadata
        bookDelivery.opened(metadata.id)
        buildLayout(metadata.title.ifBlank { getString(R.string.app_name) })
        applyPaperToneMode()
        loadHighlightTextAsync(metadata)
        loadPdfMetadataAndLinks(uri)
        runCatching {
            var fragment = supportFragmentManager.findFragmentByTag(VIEWER_TAG) as? PdfViewerFragment
            if (fragment == null) {
                fragment = PdfViewerFragment()
                supportFragmentManager.beginTransaction()
                    .replace(requireNotNull(fragmentContainer).id, fragment, VIEWER_TAG)
                    .commitNowAllowingStateLoss()
                fragment.documentUri = uri
            } else {
                fragment.documentUri = uri
            }
            viewerFragment = fragment
            schedulePdfViewLookup(fragment)
            showOriginalTip()
        }.onFailure { error ->
            showFallback(getString(R.string.ov_pdf_failed))
        }
    }

    private fun showOriginalTip() {
        if (com.veritas.reader.ui.screens.VernTips.seen(this, com.veritas.reader.ui.screens.VernTip.ORIGINAL)) return
        val parent = findViewById<ViewGroup>(android.R.id.content) ?: return
        val host = androidx.compose.ui.platform.ComposeView(this).apply {
            setViewCompositionStrategy(androidx.compose.ui.platform.ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        }
        parent.addView(host, android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT, android.view.Gravity.BOTTOM))
        host.setContent {
            val settings = pdfChromeSettings
            androidx.compose.material3.MaterialTheme(
                colorScheme = veritasReaderColorScheme(settings, this),
                typography = com.veritas.reader.ui.veritasTypography(com.veritas.reader.ui.VeritasUiFont.fromId(settings.uiFontId)),
                shapes = veritasPackShapes(settings.themePackId)
            ) {
                com.veritas.reader.ui.screens.VernTipCard(com.veritas.reader.ui.screens.VernTip.ORIGINAL, here = true,
                    androidx.compose.ui.Modifier.fillMaxWidth().wrapContentWidth().navigationBarsPadding().padding(bottom = 88.dp))
            }
        }
    }



    private fun resetInactivityTimer() {
        keepAwakeTimerJob?.cancel()
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        keepAwakeTimerJob = lifecycleScope.launch {
            delay(20L * 60L * 1000L) // 20 minutes
            window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // Native Original mode shares the same process-wide idle policy and session ledger.
    private var readingSessionJob: Job? = null
    private val pdfWindowOverlay = Any()

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (readingSessionJob?.isActive == true) {
            ReadingSessionTracker.get(applicationContext).readerOverlay("pdf", pdfWindowOverlay, !hasFocus)
        }
    }

    override fun onResume() {
        super.onResume()
        readingSessionJob?.cancel()
        ReadingSessionTracker.get(applicationContext).readerOverlay("pdf", pdfWindowOverlay, !hasWindowFocus())
        readingSessionJob = lifecycleScope.launch {
            while (true) {
                val visiblePage = runCatching { pdfView?.firstVisiblePage?.plus(1) }.getOrNull()
                val visibleLocation = readerTextModel?.sentences?.indexOfFirst { it.pageNumber == visiblePage }?.takeIf { it >= 0 }
                ReadingSessionTracker.get(applicationContext).reader("pdf", document?.id,
                    visibleLocation ?: document?.currentIndex ?: 0)
                delay(5_000)
            }
        }
        val settings = repository.loadReaderSettings()
        pdfChromeSettings = settings
        val newTone = PaperToneMode.fromString(settings.paperToneMode)
        if (newTone != paperToneMode) {
            paperToneMode = newTone
            pdfChrome.tone.value = newTone
            applyPaperToneMode()
        }
        if (chromeVisible) scheduleChromeAutoHide()
        resetInactivityTimer()
    }

    override fun onPause() {
        super.onPause()
        if (!intent.hasExtra(EXTRA_READER_INDEX)) saveCurrentProgress()
        recordViewerReadingSession()
        keepAwakeTimerJob?.cancel()
        window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun recordViewerReadingSession() {
        readingSessionJob?.cancel()
        ReadingSessionTracker.get(applicationContext).let { tracker ->
            tracker.reader("pdf", null)
            tracker.readerOverlay("pdf", pdfWindowOverlay, false)
        }
    }

    override fun dispatchTouchEvent(ev: MotionEvent?): Boolean {
        if (ev?.actionMasked == MotionEvent.ACTION_DOWN) ReadingSessionTracker.get(applicationContext).interaction()
        resetInactivityTimer()
        val view = pdfView
        if (ev != null && view != null) {
            if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
                fun contains(target: View?): Boolean {
                    val rect = android.graphics.Rect()
                    return target != null && target.isShown && target.getGlobalVisibleRect(rect) && rect.contains(ev.rawX.toInt(), ev.rawY.toInt())
                }
                pdfSwipeTracking = !chromeMenuOpen && contains(view) &&
                    !(chromeVisible && (contains(toolbarChrome) || contains(bottomChrome)))
            }
            if (pdfSwipeTracking) {
                val location = IntArray(2).also(view::getLocationOnScreen)
                val local = MotionEvent.obtain(ev).apply { offsetLocation(ev.rawX - ev.x - location[0], ev.rawY - ev.y - location[1]) }
                val wasClaimed = pdfSwipeClaimed
                val consumed = handlePdfPageSwipe(view, local)
                local.recycle()
                if (consumed && !wasClaimed && ev.actionMasked == MotionEvent.ACTION_MOVE) {
                    val cancel = MotionEvent.obtain(ev).apply { action = MotionEvent.ACTION_CANCEL }
                    super.dispatchTouchEvent(cancel)
                    cancel.recycle()
                    hideChrome()
                }
                if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) pdfSwipeTracking = false
                if (consumed) return true
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onDestroy() {
        ReadingSessionTracker.get(applicationContext).readerOverlay("pdf", pdfWindowOverlay, false)
        panelExpansionAnimator?.cancel()
        toolbarChrome?.animate()?.cancel()
        bottomChrome?.animate()?.cancel()
        pdfView?.animate()?.cancel()
        highlightJob?.cancel()
        chromeHideJob?.cancel()
        pageChars?.let { chars -> Thread { chars.close() }.start() }
        pageChars = null
        smallPages?.close()
        smallPages = null
        super.onDestroy()
    }

    override fun finish() {
        if (intent.hasExtra(EXTRA_READER_INDEX) && !atTable && PlaybackStateStore.pendingOriginalSelection?.documentId != document?.id) {
            val position = currentReadingPosition()
            if (position != null) {
                setResult(RESULT_OK, Intent()
                    .putExtra(EXTRA_DOCUMENT_ID, document?.id)
                    .putExtra(EXTRA_READER_INDEX, position))
            }
        }
        super.finish()
    }

    private fun currentReadingPosition(): Int? {
        val metadata = document ?: return null
        val enteredPage = initialPdfPage ?: return null
        val model = readerTextModel ?: return null
        if (PlaybackStateStore.isPlaying && PlaybackStateStore.activeDocumentId == metadata.id) return null
        val viewedPage = pdfFocusRequest ?: pdfNavigationPage
        // Keep the exact sentence when the reader only looks at the original of the same page.
        if (viewedPage == enteredPage) return null
        return model.sentences.indices.minByOrNull { abs(model.sentences[it].pageNumber - (viewedPage + 1)) }
    }

    private fun saveCurrentProgress() {
        val metadata = document ?: return
        val model = readerTextModel ?: return
        val position = currentReadingPosition() ?: return
        lifecycleScope.launch(Dispatchers.IO) {
            repository.updateProgress(metadata.id, position, model.sentences.size)
            if (PlaybackStateStore.activeDocumentId == metadata.id && !PlaybackStateStore.isPlaying) {
                PlaybackStateStore.currentIndex = position
            }
        }
    }




    override fun onActionModeStarted(mode: android.view.ActionMode?) {
        super.onActionModeStarted(mode)
        pdfSelectionActive = true
        handleActionModeStarted(mode)
    }


    override fun onActionModeFinished(mode: android.view.ActionMode?) {
        super.onActionModeFinished(mode)
        pdfSelectionActive = false
    }

    internal fun toggleSearch() {
        val fragment = viewerFragment ?: return
        runCatching {
            fragment.isTextSearchActive = !fragment.isTextSearchActive
        }.onFailure {
            Toast.makeText(this, com.veritas.reader.AppText.get(this, com.veritas.reader.R.string.toast_pdf_search_unavailable), Toast.LENGTH_SHORT).show()
        }
    }

    internal fun rotateViewer() {
        requestedOrientation = com.veritas.reader.ui.screens.turnedOver(resources.configuration.orientation)
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        pdfChrome.landscape.value = newConfig.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        placePdfDock()
    }

    internal fun openOriginal() {
        val metadata = document ?: return
        val uri = repository.originalUri(metadata) ?: run {
            Toast.makeText(this, com.veritas.reader.AppText.get(this, com.veritas.reader.R.string.toast_file_prepare_failed), Toast.LENGTH_SHORT).show()
            return
        }
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, metadata.originalMimeType.ifBlank { "application/pdf" })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching { startActivity(Intent.createChooser(intent, "Open original document")) }
    }



    internal var paperToneMode = PaperToneMode.ACTIVE_THEME

    private fun setPdfPaperLayer(paint: android.graphics.Paint?) {
        fragmentContainer?.light(paint)
    }

    /** Dark paper and light text; pictures and pages that are dark already keep their colours. */
    private fun setPdfDarkPaper(paper: Int, ink: Int) {
        fragmentContainer?.dark(paper, ink)
        lookAtPages()
    }

    /** Finds the pictures of the pages on screen and of their neighbours, for the dark tones. */
    private fun lookAtPages() {
        val container = fragmentContainer?.takeIf { it.isDark } ?: return
        val view = pdfView ?: return
        val book = document ?: return
        val first = view.firstVisiblePage
        val shown = (first until first + view.visiblePagesCount.coerceAtLeast(1)).toList()
        val wanted = (shown + (shown.last() + 1) + (first - 1)).filter { it in 0 until pdfChrome.pageCount.intValue && !container.knows(it) }
        if (wanted.isEmpty() || looking?.isActive == true && wanted.first() in lookedFor) return
        looking?.cancel()
        lookedFor = wanted
        looking = lifecycleScope.launch {
            val uri = withContext(Dispatchers.IO) { repository.originalUri(book) } ?: return@launch
            val small = smallPages ?: PdfPageSource(applicationContext, uri).also { smallPages = it }
            val marks = pageMarks(uri)
            for (page in wanted) {
                val look = withContext(Dispatchers.IO) {
                    runCatching { DarkPage.look(small.render(page, 96), marks.pictures(page)) }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }.getOrNull()
                } ?: PageLook(turned = true)
                container.look(page, look)
            }
            // The reader may have scrolled on meanwhile.
            looking = null
            lookAtPages()
        }
    }

    @Synchronized
    private fun pageMarks(uri: android.net.Uri): PdfPageChars = pageChars ?: PdfPageChars(applicationContext, uri).also { pageChars = it }

    /** The printed letters of a page and their places. Reads the file: call it away from the main thread. */
    internal fun pageLetters(page: Int): List<PdfPageChar>? =
        runCatching { document?.let(repository::originalUri)?.let(::pageMarks)?.chars(page) }.getOrNull()?.takeIf { it.isNotEmpty() }

    internal fun applyPaperToneMode() {
        when (paperToneMode) {
            PaperToneMode.ACTIVE_THEME -> {
                val settings = repository.loadReaderSettings()
                val scheme = veritasReaderColorScheme(settings, activity)
                val bgR = scheme.surface.red
                val bgG = scheme.surface.green
                val bgB = scheme.surface.blue

                val isDark = scheme.background.luminance() < .3f
                if (isDark) {
                    setPdfDarkPaper(scheme.surface.toArgb(), scheme.onSurface.toArgb())
                } else {
                    val paint = android.graphics.Paint().apply {
                        colorFilter = android.graphics.ColorMatrixColorFilter(floatArrayOf(
                            bgR, 0f,  0f,  0f, 0f,
                            0f,  bgG, 0f,  0f, 0f,
                            0f,  0f,  bgB, 0f, 0f,
                            0f,  0f,  0f,  1f, 0f
                        ))
                    }
                    setPdfPaperLayer(paint)
                }
            }
            PaperToneMode.DARK -> {
                // Kindle Dark Slate: #141414 background, #E4E4E4 text
                setPdfDarkPaper(0xFF141414.toInt(), 0xFFE4E4E4.toInt())
            }
            PaperToneMode.WARM_SEPIA -> {
                // Multiplicative Tint: #FBF0D9 background (251, 240, 217). Preserves 100% natural colors in photos!
                val rScale = 251f / 255f
                val gScale = 240f / 255f
                val bScale = 217f / 255f
                val paint = android.graphics.Paint().apply {
                    colorFilter = android.graphics.ColorMatrixColorFilter(floatArrayOf(
                        rScale, 0f,     0f,     0f, 0f,
                        0f,     gScale, 0f,     0f, 0f,
                        0f,     0f,     bScale, 0f, 0f,
                        0f,     0f,     0f,     1f, 0f
                    ))
                }
                setPdfPaperLayer(paint)
            }
            PaperToneMode.NATURAL_WHITE -> {
                setPdfPaperLayer(null)
            }
            PaperToneMode.AGED_PAPER -> {
                // Multiplicative tint to aged stock #E9DAB8; photos keep their colours.
                val paint = android.graphics.Paint().apply {
                    colorFilter = android.graphics.ColorMatrixColorFilter(floatArrayOf(
                        233f / 255f, 0f, 0f, 0f, 0f,
                        0f, 218f / 255f, 0f, 0f, 0f,
                        0f, 0f, 184f / 255f, 0f, 0f,
                        0f, 0f, 0f, 1f, 0f
                    ))
                }
                setPdfPaperLayer(paint)
            }
        }
    }

    internal fun cyclePaperToneMode() {
        paperToneMode = paperToneMode.next()
        val currentSettings = repository.loadReaderSettings()
        repository.saveReaderSettings(currentSettings.copy(paperToneMode = paperToneMode.name.lowercase()))
        applyPaperToneMode()
        val toneLabel = getString(paperToneMode.labelRes())
        Toast.makeText(this, getString(R.string.reader_paper_tone_selected, toneLabel), Toast.LENGTH_SHORT).show()
    }



    /**
     * Follows the voice: the highlight moves when the spoken sentence or the playing state changes. Before
     * 15 December 2026 this checked every 0.9 s, playing or not.
     */
    private fun startHighlightUpdates() {
        if (highlightJob?.isActive == true) return
        highlightJob = lifecycleScope.launch {
            androidx.compose.runtime.snapshotFlow {
                listOf(PlaybackStateStore.isPlaying, PlaybackStateStore.activeDocumentId, PlaybackStateStore.currentIndex,
                    PlaybackStateStore.currentSentenceStart, PlaybackStateStore.currentSentenceEnd)
            }.collect {
                updateSentenceHighlight()
            }
        }
    }

    private fun loadHighlightTextAsync(metadata: SavedDocument) {
        lifecycleScope.launch {
            val model = withContext(Dispatchers.IO) {
                ReaderTextModelCache.get(metadata.id, repository.readText(metadata), metadata.pageCount)
            }
            readerTextModel = model
            extractedChunks = model.sentences.map { it.text }
        }
    }

    private fun schedulePdfViewLookup(fragment: PdfViewerFragment) {
        lifecycleScope.launch {
            repeat(24) {
                val found = fragment.view?.let(::findPdfView) ?: fragmentContainer?.let(::findPdfView)
                if (found != null) {
                    pdfView = found
                    fragmentContainer?.pageSize = { pdfPageDimensions[it] }
                    fragmentContainer?.pdf = found
                    pdfFitWidthZoom = found.zoom
                    pdfDefaultPageSpacing = found.verticalPageSpacing
                    pdfDefaultMinZoom = found.minZoom
                    updatePdfSwipeViewport()
                    listOfNotNull(toolbarChrome, bottomChrome).forEach { chrome ->
                        chrome.addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
                            if (bottom - top != oldBottom - oldTop || right - left != oldRight - oldLeft) updatePdfSwipeViewport()
                        }
                    }
                    found.addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
                        if (initialPdfPage != null && pdfChromeSettings.pdfNavigationMode == "swipe" &&
                            (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop)) {
                            focusPdfPage(pdfFocusRequest ?: pdfNavigationPage)
                        }
                    }
                    // Web and mail links open; anything else a file asks for is left alone.
                    found.setLinkClickListener(object : PdfView.LinkClickListener {
                        override fun onLinkClicked(externalLink: androidx.pdf.content.ExternalLink): Boolean =
                            externalLink.uri.scheme?.lowercase() !in setOf("http", "https", "mailto")
                    })
                    found.setOnTouchListener { _, event ->
                        handleDocumentChromeTouch(found, event)
                        false
                    }
                    found.addOnViewportChangedListener(object : PdfView.OnViewportChangedListener {
                        override fun onViewportChanged(firstVisiblePage: Int, visiblePagesCount: Int,
                            pageLocations: android.util.SparseArray<android.graphics.RectF>, zoomLevel: Float) {
                            pdfChrome.page.intValue = firstVisiblePage
                            runCatching { found.pdfDocument?.pageCount }.getOrNull()?.let { pdfChrome.pageCount.intValue = it }
                            val pageWidth = pageLocations[firstVisiblePage]?.width() ?: return
                            pdfVisiblePagesCount = visiblePagesCount
                            if (zoomLevel > 0f) for (index in 0 until pageLocations.size()) {
                                val rect = pageLocations.valueAt(index)
                                if (rect.width() > 0 && rect.height() > 0) pdfPageDimensions[pageLocations.keyAt(index)] =
                                    (rect.width() / zoomLevel) to (rect.height() / zoomLevel)
                            }
                            lookAtPages()
                            while (pdfPageDimensions.size > 64) pdfPageDimensions.remove(pdfPageDimensions.keys.first())
                            if (pdfChromeSettings.pdfNavigationMode != "swipe" && pageWidth > 0f && found.width > 0)
                                pdfFitWidthZoom = zoomLevel * found.width / pageWidth
                            // AndroidX can report page one before the saved destination is ready.
                            if (initialPdfPage == null) return
                            if (pdfFocusRequest != null && !pdfFocusApplying) {
                                schedulePdfPageFocus()
                                return
                            }
                            val previousPage = pdfNavigationPage
                            var mostVisible = firstVisiblePage
                            var largestArea = -1f
                            for (index in 0 until pageLocations.size()) {
                                val rect = android.graphics.RectF(pageLocations.valueAt(index))
                                if (rect.intersect(0f, 0f, found.width.toFloat(), found.height.toFloat())) {
                                    val area = rect.width() * rect.height()
                                    if (area > largestArea) { mostVisible = pageLocations.keyAt(index); largestArea = area }
                                }
                            }
                            pdfNavigationPage = mostVisible
                            if (pdfChromeSettings.pdfNavigationMode == "swipe" && !pdfFocusApplying &&
                                (!pdfFocusInitialized || previousPage != mostVisible || pdfFocusRequest != null)) {
                                if (pdfFocusRequest == null) pdfFocusRequest = mostVisible
                                schedulePdfPageFocus()
                            }
                        }
                    })
                    startHighlightUpdates()

                    // Initial scroll to saved page
                    launch {
                        val metadata = document ?: return@launch
                        var retryCount = 0
                        while (readerTextModel == null && retryCount < 50) {
                            delay(100)
                            retryCount++
                        }
                        val model = readerTextModel ?: return@launch

                        var docRetryCount = 0
                        while (runCatching { found.pdfDocument }.getOrNull() == null && docRetryCount < 50) {
                            delay(100)
                            docRetryCount++
                        }
                        val pdfDoc = runCatching { found.pdfDocument }.getOrNull() ?: return@launch

                        val startIndex = if (!atTable && PlaybackStateStore.activeDocumentId == metadata.id && PlaybackStateStore.isPlaying) {
                            PlaybackStateStore.currentIndex
                        } else intent.getIntExtra(EXTRA_READER_INDEX, metadata.currentIndex)
                        val safeIndex = startIndex.coerceIn(0, model.sentences.lastIndex.coerceAtLeast(0))
                        val targetPage = model.sentences.getOrNull(safeIndex)?.pageNumber?.minus(1) ?: 0
                        val pageCount = pdfDoc.pageCount.coerceAtLeast(1)
                        val scrollPage = targetPage.coerceIn(0, pageCount - 1)
                        runCatching {
                            initialPdfPage = scrollPage
                            pdfNavigationPage = scrollPage
                            navigateToPdfPage(scrollPage)
                        }
                    }

                    return@launch
                }
                delay(150)
            }
        }
    }

    private fun findPdfView(view: View): PdfView? {
        if (view is PdfView) return view
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                findPdfView(view.getChildAt(index))?.let { return it }
            }
        }
        return null
    }

    internal fun handleDocumentChromeTouch(view: View, event: MotionEvent) {
        val slop = ViewConfiguration.get(this).scaledTouchSlop
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                tapDownX = event.x
                tapDownY = event.y
                tapDownTime = event.eventTime
                tapMoved = false
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.x - tapDownX
                val dy = event.y - tapDownY
                if ((dx * dx + dy * dy) > (slop * slop)) {
                    // The finger is scrolling, not tapping — glide the bars away
                    // the moment the scroll starts.
                    if (!tapMoved && chromeVisible) hideChrome()
                    tapMoved = true
                }
            }
            MotionEvent.ACTION_UP -> {
                val quickTap = event.eventTime - tapDownTime < 360L
                val dx = event.x - tapDownX
                val dy = event.y - tapDownY
                val moved = tapMoved || (dx * dx + dy * dy) > (slop * slop)
                // A clean tap anywhere on the document checks links or toggles chrome.
                if (!moved && quickTap) {
                    if (!isLinkAt(event.x, event.y)) {
                        toggleChromeFromDocumentTap()
                    }
                }
            }
            MotionEvent.ACTION_CANCEL -> tapMoved = false
        }
    }

    private fun toggleChromeFromDocumentTap() {
        if (chromeMenuOpen) return
        if (chromeVisible) {
            hideChrome()
        } else {
            showChrome()
            scheduleChromeAutoHide()
        }
    }

    internal fun showChrome(keepVisible: Boolean = false) {
        chromeVisible = true
        toolbarChrome?.let { animateChrome(it, offscreenY = -it.height.toFloat()) }
        bottomChrome?.let { animateDock(it) }
        moveEditButton()
        chromeHideJob?.cancel()
        if (!keepVisible) scheduleChromeAutoHide()
    }

    internal fun hideChrome() {
        chromeHideJob?.cancel()
        // While the bottom panel is expanded the user is actively adjusting
        // controls (speed/pitch sliders, queue) — never pull the bars away.
        if (chromeMenuOpen || panelExpanded || !chromeVisible) return
        chromeVisible = false
        toolbarChrome?.let { animateChrome(it, offscreenY = -it.height.toFloat()) }
        bottomChrome?.let { animateDock(it) }
        moveEditButton()
    }

    /** The viewer's own pencil stands where the dock does, so it leaves while the bars are here. */
    private fun moveEditButton() {
        val pencil = viewerFragment?.view?.findViewById<View>(androidx.pdf.viewer.fragment.R.id.toolBoxView) ?: return
        pencil.animate().translationY(if (chromeVisible) pencil.height * 2f else 0f).setDuration(if (pdfChromeSettings.reduceMotion) 0L else 155L).start()
    }

    /** The dock leaves downwards, or to the right while it stands upright in landscape. */
    private fun animateDock(dock: View) =
        if (pdfChrome.landscape.value) animateChrome(dock, offscreenY = dock.width.toFloat(), alongX = true)
        else animateChrome(dock, offscreenY = dock.height.toFloat())

    private fun animateChrome(bar: View, offscreenY: Float, alongX: Boolean = false) {
        val showing = chromeVisible
        val reduced = pdfChromeSettings.reduceMotion
        val offset = if (reduced) 0f else offscreenY
        bar.animate().cancel()
        bar.importantForAccessibility = if (showing) View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
            else View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        fun place(value: Float) { if (alongX) bar.translationX = value else bar.translationY = value }
        val current = if (alongX) bar.translationX else bar.translationY
        if (showing && bar.visibility != View.VISIBLE) {
            place(offset)
            bar.alpha = 0f
            bar.visibility = View.VISIBLE
        }
        if (reduced) place(0f)
        val targetAlpha = if (showing) 1f else 0f
        val targetOffset = if (showing) 0f else offset
        if (!ValueAnimator.areAnimatorsEnabled() || (bar.alpha == targetAlpha && current == targetOffset)) {
            bar.alpha = targetAlpha
            place(targetOffset)
            bar.visibility = if (showing) View.VISIBLE else View.INVISIBLE
            return
        }
        bar.animate()
            .apply { if (alongX) translationX(targetOffset).translationY(0f) else translationY(targetOffset).translationX(0f) }
            .alpha(targetAlpha)
            .setDuration(if (reduced) 120L else if (showing) 220L else 155L)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction {
                if (!showing && !chromeVisible) bar.visibility = View.INVISIBLE
            }
            .start()
    }

    internal fun scheduleChromeAutoHide() {
        chromeHideJob?.cancel()
        if (!chromeVisible || chromeMenuOpen || panelExpanded || chromeNeedsTimeForAccessibility()) return
        chromeHideJob = lifecycleScope.launch {
            delay(CHROME_AUTO_HIDE_MS)
            if (!chromeNeedsTimeForAccessibility()) hideChrome()
        }
    }

    private fun chromeNeedsTimeForAccessibility(): Boolean {
        val accessibility = getSystemService(android.view.accessibility.AccessibilityManager::class.java)
        return accessibility?.isTouchExplorationEnabled == true || toolbarChrome?.hasFocus() == true || bottomChrome?.hasFocus() == true
    }

    internal suspend fun updateSentenceHighlight(forceSync: Boolean = false) {
        val view = pdfView ?: return
        val metadata = document ?: return
        if (PlaybackStateStore.activeDocumentId != metadata.id || !PlaybackStateStore.isPlaying) {
            if (lastHighlightKey.isNotBlank()) {
                view.setHighlights(emptyList())
                lastHighlightKey = ""
                lastHighlightPage = null
            }
            return
        }
        val manualSync = forceSync || pendingManualPageSync
        if (manualSync) pendingManualPageSync = false
        val safeSentenceIndex = PlaybackStateStore.currentIndex.coerceAtLeast(0)
        val chunk = extractedChunks.getOrNull(safeSentenceIndex).orEmpty()
        val start = PlaybackStateStore.currentSentenceStart.coerceIn(0, chunk.length)
        val end = PlaybackStateStore.currentSentenceEnd.coerceIn(0, chunk.length)
        val document = runCatching { view.pdfDocument }.getOrNull() ?: return
        val pageCount = document.pageCount.coerceAtLeast(1)
        val estimatedPage = readerTextModel
            ?.sentences
            ?.getOrNull(safeSentenceIndex)
            ?.pageNumber
            ?.minus(1)
            ?: if (PlaybackStateStore.chunkCount > 1) {
                ((safeSentenceIndex.toFloat() / (PlaybackStateStore.chunkCount - 1).toFloat()) * (pageCount - 1)).toInt()
            } else {
                view.firstVisiblePage.coerceIn(0, pageCount - 1)
            }
        val targetPage = estimatedPage.coerceIn(0, pageCount - 1)
        val syncEnabled = isSyncEnabled
        val visiblePage = runCatching { view.firstVisiblePage }.getOrDefault(targetPage).coerceIn(0, pageCount - 1)
        if (syncEnabled && !manualSync && lastSyncedTargetPage == targetPage && abs(visiblePage - targetPage) >= 1) {
            window.decorView.post {
                isSyncEnabled = false
                updateSyncPillUi()
            }
            lastSyncedTargetPage = null
            return
        }
        if (!syncEnabled && !manualSync) {
            lastSyncedTargetPage = null
        }
        if (chunk.isBlank()) return
        val sentence = chunk.substring(start, end.coerceAtLeast(start)).replace(Regex("\\s+"), " ").trim()
        if (sentence.length < 12) {
            view.setHighlights(emptyList())
            lastHighlightKey = ""
            lastHighlightPage = null
            return
        }
        val key = "$safeSentenceIndex:$start:$end"
        if (key == lastHighlightKey && !manualSync) return
        lastHighlightKey = key

        val previousHighlightPage = lastHighlightPage
        val centerPage = (previousHighlightPage ?: targetPage).coerceIn(0, pageCount - 1)
        val pageRange = maxOf(0, centerPage - 4)..minOf(pageCount - 1, centerPage + 4)
        lastHighlightPage = null
        val highlights = withContext(Dispatchers.IO) {
            locateWholeSentence(metadata, sentence, centerPage, pageCount) ?: findSentenceHighlights(document, sentence, pageRange)
        }
        view.setHighlights(highlights)
        if (syncEnabled || manualSync) {
            val scrollPage = (lastHighlightPage ?: targetPage).coerceIn(0, pageCount - 1)
            if (manualSync || lastSyncedTargetPage != scrollPage) {
                runCatching { navigateToPdfPage(scrollPage) }
                lastSyncedTargetPage = scrollPage
            }
        }
    }

    /**
     * The whole sentence, line by line, from the letters' own places on the page; it may run onto the next page.
     * Null when this PDF has no text to match (a scan) or the sentence is not near [center], so the older word search
     * below can still try.
     */
    private fun locateWholeSentence(metadata: SavedDocument, sentence: String, center: Int, pageCount: Int): List<Highlight>? {
        val chars = repository.originalUri(metadata)?.let(::pageMarks) ?: return null
        val color = Color.argb(150, 255, 200, 0)
        fun bands(page: Int, letters: List<PdfPageChar>, range: IntRange) = PdfSentenceLocator.lineBoxes(letters, range).map {
            Highlight(PdfRect(page, android.graphics.RectF(it.left, it.top, it.right, it.bottom)), color)
        }
        val near = (maxOf(0, center - 2)..minOf(pageCount - 1, center + 2)).sortedBy { abs(it - center) }
        for (page in near) {
            val letters = chars.chars(page)
            PdfSentenceLocator.find(letters, sentence)?.let { range ->
                lastHighlightPage = page
                return bands(page, letters, range)
            }
        }
        for (page in near) {
            val letters = chars.chars(page)
            val next = if (page + 1 < pageCount) chars.chars(page + 1) else emptyList()
            val (start, end) = PdfSentenceLocator.findAcross(letters, next, sentence) ?: continue
            lastHighlightPage = page
            return bands(page, letters, start) + (end?.let { bands(page + 1, next, it) } ?: emptyList())
        }
        return null
    }

    private suspend fun findSentenceHighlights(
        document: androidx.pdf.PdfDocument,
        sentence: String,
        pageRange: IntRange
    ): List<Highlight> {
        fun sanitize(str: String): String = str
            .replace('\u2018', '\'')
            .replace('\u2019', '\'')
            .replace('\u201C', '"')
            .replace('\u201D', '"')
            .replace('\u2014', ' ') // em-dash
            .replace('\u2013', ' ') // en-dash
            .replace('\u2212', '-') // minus
            .replace("ﬁ", "fi")
            .replace("ﬂ", "fl")
            .replace("ﬀ", "ff")
            .replace("ﬃ", "ffi")
            .replace("ﬄ", "ffl")
            .replace(Regex("[\\r\\n\\t]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

        val cleanSentence = sanitize(sentence)
        val words = cleanSentence.split(' ').filter { it.isNotBlank() }
        val alphanumericWords = words.map { it.replace(Regex("[^a-zA-Z0-9]"), "") }.filter { it.length >= 3 }
        val stopWords = setOf("the", "and", "for", "are", "but", "not", "you", "all", "any", "can", "had", "her", "was", "one", "our", "out", "day", "get", "has", "him", "his", "how", "man", "new", "now", "old", "see", "two", "way", "who", "boy", "did", "its", "let", "put", "say", "she", "too", "use", "with", "from", "that", "this", "they", "have", "been", "were", "what", "when", "your", "said", "each", "which", "their", "time", "will", "about", "many", "then", "them", "some", "into", "more", "other")
        val distinctiveWords = alphanumericWords.filter { it.lowercase() !in stopWords }

        val candidates = buildList {
            // Level 1: Full raw sentence prefix
            add(cleanSentence.take(160))
            if (cleanSentence.length > 80) add(cleanSentence.take(80))

            // Level 2: Punctuation-stripped prefix
            val stripped = cleanSentence.replace(Regex("[.,:;!?\"'()\\[\\]{}]"), " ").replace(Regex("\\s+"), " ").trim()
            if (stripped != cleanSentence) {
                add(stripped.take(120))
                if (stripped.length > 60) add(stripped.take(60))
            }

            // Level 3: Distinctive word n-grams (3-5 words)
            if (distinctiveWords.size >= 4) {
                add(distinctiveWords.take(4).joinToString(" "))
                if (distinctiveWords.size >= 8) {
                    add(distinctiveWords.drop(distinctiveWords.size / 2).take(4).joinToString(" "))
                }
            }

            // Level 4: Sliding consecutive word windows (3-5 words)
            if (words.size >= 5) {
                add(words.take(5).joinToString(" "))
                add(words.takeLast(minOf(5, words.size)).joinToString(" "))
                if (words.size >= 8) {
                    val mid = words.size / 2
                    add(words.subList(maxOf(0, mid - 2), minOf(words.size, mid + 3)).joinToString(" "))
                }
            }
            if (words.size in 3..4) {
                add(words.joinToString(" "))
            }

            // Level 5: Longest distinctive words
            val longestWords = alphanumericWords.sortedByDescending { it.length }.take(3)
            if (longestWords.size >= 2 && longestWords.first().length >= 6) {
                add(longestWords.joinToString(" "))
            }
        }.map { sanitize(it) }
            .filter { it.length >= 6 }
            .distinct()

        for (query in candidates) {
            val highlights = runCatching {
                val matches = document.searchDocument(query, pageRange)
                buildList {
                    for (i in 0 until matches.size()) {
                        val page = matches.keyAt(i)
                        if (lastHighlightPage == null) lastHighlightPage = page
                        matches.valueAt(i).firstOrNull()?.bounds?.forEach { rect ->
                            add(Highlight(PdfRect(page, rect), Color.argb(170, 255, 200, 0)))
                        }
                    }
                }
            }.getOrDefault(emptyList())
            if (highlights.isNotEmpty()) return highlights
        }
        return emptyList()
    }



    companion object {
        internal const val EXTRA_DOCUMENT_ID = "document_id"
        internal const val EXTRA_READER_INDEX = "reader_index"
        private const val EXTRA_AT_TABLE = "at_table"
        private const val VIEWER_TAG = "veritas_pdf_viewer"
        private const val CHROME_AUTO_HIDE_MS = 4_000L

        fun intent(context: Context, documentId: String, readerIndex: Int? = null, atTable: Boolean = false): Intent {
            return Intent(context, VeritasPdfViewerActivity::class.java)
                .putExtra(EXTRA_DOCUMENT_ID, documentId)
                .putExtra(EXTRA_AT_TABLE, atTable)
                .apply { readerIndex?.let { putExtra(EXTRA_READER_INDEX, it) } }
        }
    }
}




data class OverflowMenuItem(
    val title: String,
    val subtitle: String? = null,
    val iconRes: Int? = null,
    val isHeader: Boolean = false,
    val enabled: Boolean = true,
    val action: (() -> Unit)? = null,
    val choices: List<OverflowMenuItem> = emptyList(),
    val selected: Boolean = false
)
