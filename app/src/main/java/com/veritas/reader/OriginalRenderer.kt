package com.veritas.reader

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.util.Log
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.InputStream

internal class RenderedOriginalPage(val page: Int, val bitmap: Bitmap, val words: List<PdfPageChar>, val links: List<PageArea>, val notes: String?, val hidden: Boolean,
    /** The page came out as one plain colour. */
    val blank: Boolean, val pictures: List<PictureBox>) {
    /** The height of the page when it is [OriginalMessages.WIDE] wide, as its words are measured. */
    val height: Float get() = OriginalMessages.WIDE * bitmap.height / bitmap.width
}

/** What the renderer is asked to open. [page]: the page of the app that does it. */
internal enum class RenderedKind(val page: String, val opens: String?) {
    SLIDES("page.html", "slides"), OLD_SLIDES("page.html", "oldSlides"), WORD("page.html", "word"),
    /** Chapters are shown by the WebView itself. */
    CHAPTERS("chapter.html", null)
}

/** The page of Vern that holds the chapters at this moment, and what it does with what they tell. */
internal class ChapterReader(val on: (OriginalMessage) -> Unit, val onSelection: (ReaderSelectionAction, Int, String) -> Unit, val onZoom: (Float) -> Unit)

/** One thing that is asked of the page, and which goes first. */
internal class PageRequest(val what: String, val page: Int, val width: Int, var visible: Boolean) {
    /** A [RenderedOriginalPage], a list of words, or null when it cannot be had. */
    val answer = CompletableDeferred<Any?>()
    /** How many are waiting for the answer. */
    var users = 0

    companion object {
        /** The newest request for the page on screen, then the newest of the others; reading words waits for pictures. */
        fun next(waiting: List<PageRequest>): PageRequest? = waiting.lastOrNull { it.visible } ?: waiting.lastOrNull { it.what == "draw" } ?: waiting.firstOrNull()
    }
}

/**
 * The one WebView that draws the pages of an open document, or shows its chapters. It has no way out: [OriginalPageServer]
 * answers all it asks for. Everything here runs on the main thread; [page] and [words] go there by themselves. When its process stops, a new one takes over once; the
 * second time the simple view does. All WebViews of the app share that process, so a [helper], which shows the chapters beside
 * the one that is read, starts again without counting.
 */
internal class OriginalRenderer(private val context: Context, private val book: BookFiles, private val bookId: String, private val kind: RenderedKind, private val helper: Boolean = false) : AutoCloseable {
    val pages = MutableStateFlow(0)
    /** Word pages are still being counted, and their ends may move. */
    val counting = MutableStateFlow(true)
    val failure = MutableStateFlow<SimpleViewReason?>(null)
    /** Who is told what happens in a chapter. The last one to come has the WebView; one that leaves takes away only itself. */
    var reader: ChapterReader? = null
    /** The size of the text, as the page has it. */
    var zoom = 1f
    /** Holds the WebView, so that a new one can take its place. */
    val view = FrameLayout(context)
    /** The chapter page is loaded and takes orders; it counts up when a new WebView took over. */
    val ready: StateFlow<Int> get() = readyCount
    private val readyCount = MutableStateFlow(0)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val server = OriginalPageServer({ path -> open(path) }, book)
    private val waiting = ArrayList<PageRequest>()
    private var current: PageRequest? = null
    private var web: WebView? = null
    private var opened = false
    private var timer: Job? = null
    private var stopped = false
    /** Counts up when page ends have moved, so that pictures from before are not kept. */
    private var layout = 0
    private var closed = false
    private val cache = object : LinkedHashMap<Int, RenderedOriginalPage>(4, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, RenderedOriginalPage>?) = size > (if (AppMemory.lowRam) 2 else 6) || size > 3 && values.sumOf { it.bitmap.allocationByteCount.toLong() } > MOST_BYTES
    }

    init { start() }

    private fun open(path: String): InputStream? = try { context.assets.open(path) } catch (_: java.io.IOException) { null }

    /** The page as a picture at least [widthPx] wide, from the last few pages or drawn now; null when it cannot be had. */
    suspend fun page(index: Int, widthPx: Int, visible: Boolean): RenderedOriginalPage? = withContext(Dispatchers.Main.immediate) {
        cache[index]?.takeIf { it.bitmap.width >= widthPx } ?: ask("draw", index, widthPx, visible) as? RenderedOriginalPage
    }

    @Suppress("UNCHECKED_CAST")
    suspend fun words(index: Int): List<PdfPageChar>? = withContext(Dispatchers.Main.immediate) { cache[index]?.words ?: ask("words", index, 0, false) as? List<PdfPageChar> }

    private suspend fun ask(what: String, page: Int, width: Int, visible: Boolean): Any? {
        if (closed || failure.value != null) return null
        val request = (waiting + listOfNotNull(current)).firstOrNull { it.what == what && it.page == page && it.width >= width }
            ?: PageRequest(what, page, width, visible).also { waiting.add(it) }
        if (visible) request.visible = true
        request.users++
        next()
        // A page that nobody waits for any more is not drawn.
        return try { request.answer.await() } finally { if (--request.users == 0) waiting.remove(request) }
    }

    /** Runs an order of the chapter page; [result] gets its answer as JSON. */
    fun run(script: String, result: ((String?) -> Unit)? = null) { web?.evaluateJavascript(script, result) }

    fun onStop() { stopped = true; timer?.cancel(); web?.onPause() }
    fun onStart() { if (!stopped) return; stopped = false; web?.onResume(); arm() }

    fun fail(reason: SimpleViewReason) {
        if (failure.value != null) return
        failure.value = reason
        end()
    }

    override fun close() {
        if (closed) return
        closed = true
        end()
        scope.cancel()
    }

    private fun end() {
        timer?.cancel()
        current?.answer?.complete(null)
        current = null
        waiting.toList().forEach { it.answer.complete(null) }
        cache.clear()
        discard()
    }

    private fun discard() {
        web?.let { view.removeView(it); it.stopLoading(); it.removeJavascriptInterface(BRIDGE); it.destroy() }
        web = null
        opened = false
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun start() {
        val made = try { PageWebView(context) } catch (error: Exception) {
            // The package that draws web pages is missing or being updated.
            Log.w(TAG, "No WebView", error)
            failure.value = SimpleViewReason.WEBVIEW_MISSING
            return
        }
        web = made
        made.settings.apply {
            javaScriptEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            domStorageEnabled = false
            javaScriptCanOpenWindowsAutomatically = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            setSupportZoom(false)
            setGeolocationEnabled(false)
        }
        made.setBackgroundColor(Color.TRANSPARENT)
        // A page that leaves the screen with the focus makes Compose look for the next one to have it while it is still
        // taking the page away, and that ends the app ("LayoutNode should be attached to an owner", 25 December 2026).
        made.isFocusable = false
        made.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_BOUND, true)
        made.webViewClient = Client()
        made.addJavascriptInterface(Bridge(made), BRIDGE)
        view.addView(made, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        made.loadUrl("${OriginalPageServer.ROOT}/app/${kind.page}")
        arm()
    }

    private fun next() {
        if (!opened || current != null || closed) return
        val request = PageRequest.next(waiting) ?: return
        waiting.remove(request)
        current = request
        run(if (request.what == "draw") "vern.draw(${request.page},${request.width})" else "vern.words(${request.page})")
        arm()
    }

    /** No answer for a long time is as good as a stopped page. */
    private fun arm() {
        timer?.cancel()
        if (stopped || closed || web == null || opened && current == null || kind == RenderedKind.CHAPTERS && opened) return
        timer = scope.launch {
            delay(if (!opened || counting.value) OPENING_MS else ANSWER_MS)
            gone("no answer")
        }
    }

    /** [crash]: a page process that the phone stopped to get its memory back did nothing wrong. */
    private fun gone(why: String, crash: Boolean = true) {
        if (closed || failure.value != null) return
        Log.w(TAG, "The page stopped: $why")
        if (!crash && view.parent == null && kind != RenderedKind.CHAPTERS) return fail(SimpleViewReason.PAGE_FAILED) // Kept for later: it is opened again when it is needed.
        if (crash && !helper && OriginalRendererSupport.countCrash(bookId) >= 2) return fail(SimpleViewReason.PAGE_FAILED)
        timer?.cancel()
        current?.let(waiting::add)
        current = null
        discard()
        start()
    }

    private fun onMessage(message: OriginalMessage) {
        if (closed || failure.value != null) return
        when (message) {
            OriginalMessage.Ready -> if (kind.opens == null) { opened = true; timer?.cancel(); readyCount.value++ } else run("vern.open({kind:${JSONObject.quote(kind.opens)}})")
            is OriginalMessage.Opened -> {
                opened = true
                pages.value = message.pages
                if (message.final && counting.value) { counting.value = false; layout++; cache.clear() }
                next()
                if (current == null) timer?.cancel()
            }
            is OriginalMessage.Page -> {
                val request = current?.takeIf { it.what == "draw" && it.page == message.page } ?: return
                current = null
                timer?.cancel()
                next()
                val drawnFor = layout
                scope.launch {
                    val bitmap = withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(message.picture, 0, message.picture.size) }
                    val page = bitmap?.let { RenderedOriginalPage(message.page, it, message.words, message.links, message.notes, message.hidden, message.blank, message.pictures) }
                    if (page != null && drawnFor == layout) cache[message.page] = page
                    request.answer.complete(page)
                }
            }
            is OriginalMessage.Words -> finish(message.page, message.words)
            is OriginalMessage.Failed -> {
                Log.w(TAG, "${message.what} ${message.page}: ${message.message}")
                // Words that cannot be read leave the page itself as it is.
                if (message.what == "words" && message.page != null) finish(message.page, null) else fail(SimpleViewReason.FILE_FAILED)
            }
            OriginalMessage.Sideways -> web?.parent?.requestDisallowInterceptTouchEvent(true)
            else -> reader?.on?.invoke(message)
        }
    }

    private fun finish(page: Int, words: List<PdfPageChar>?) {
        val done = current?.takeIf { it.what == "words" && it.page == page } ?: return
        current = null
        timer?.cancel()
        done.answer.complete(words)
        next()
    }

    private inner class Bridge(private val from: WebView) {
        @JavascriptInterface
        fun say(json: String) {
            val message = OriginalMessages.parse(json)
            scope.launch { if (web === from) onMessage(message) }
        }
    }

    private inner class Client : WebViewClient() {
        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
            val scheme = request.url.scheme
            if (scheme == "blob" || scheme == "data") return null
            val answer = server.answer(request.url.toString())
            return if (answer.status == 200) WebResourceResponse(answer.mimeType, answer.charset, 200, "OK", answer.headers, answer.body)
                else WebResourceResponse(answer.mimeType, null, answer.status, "Refused", answer.headers, "".byteInputStream())
        }
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            if (web === view) gone("its process ended", detail.didCrash()) else view.destroy()
            return true
        }
    }

    /** Selecting text in a chapter opens Vern's actions instead of the browser's, and two fingers change the size of its text. */
    private inner class PageWebView(context: Context) : WebView(context) {
        /** How much larger the text is than when the two fingers came down. */
        private var times = 1f
        private var pinching = false
        private val fingers = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScaleBegin(detector: ScaleGestureDetector): Boolean { times = 1f; return true }
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                times = (times * detector.scaleFactor).coerceIn(MIN_CANVAS_ZOOM / zoom, MAX_CANVAS_ZOOM / zoom)
                val dot = resources.displayMetrics.density
                run("vern.pinch($times,${detector.focusX / dot},${detector.focusY / dot})")
                return true
            }
            override fun onScaleEnd(detector: ScaleGestureDetector) = run("vern.pinched()") { answer ->
                answer?.toFloatOrNull()?.let { zoom = it; reader?.onZoom?.invoke(it) }
            }
        }).apply { isQuickScaleEnabled = false }

        @SuppressLint("ClickableViewAccessibility") // Taps go on to the page, which tells of them itself.
        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (kind != RenderedKind.CHAPTERS) return super.onTouchEvent(event)
            fingers.onTouchEvent(event)
            if (event.actionMasked == MotionEvent.ACTION_POINTER_DOWN && !pinching) {
                pinching = true
                parent?.requestDisallowInterceptTouchEvent(true)
                // The page forgets the first finger: it neither scrolls nor taps while there are two.
                MotionEvent.obtain(event).let { it.action = MotionEvent.ACTION_CANCEL; super.onTouchEvent(it); it.recycle() }
            }
            if (!pinching) return super.onTouchEvent(event)
            if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) pinching = false
            return true
        }

        override fun startActionMode(callback: ActionMode.Callback, type: Int): ActionMode? = super.startActionMode(Actions(callback), type)

        private inner class Actions(private val own: ActionMode.Callback) : ActionMode.Callback2() {
            private fun fill(menu: Menu) {
                menu.clear()
                menu.addReaderSelectionActions(context, true) { action ->
                    evaluateJavascript("vern.selection()") { answer ->
                        val chosen = runCatching { JSONObject(answer) }.getOrNull()
                        run("vern.clearSelection()")
                        val text = chosen?.optString("text").orEmpty()
                        if (chosen != null && text.isNotBlank()) reader?.onSelection?.invoke(action, chosen.optInt("index", -1), text)
                    }
                }
            }
            override fun onCreateActionMode(mode: ActionMode, menu: Menu) = own.onCreateActionMode(mode, menu).also { fill(menu) }
            override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean { own.onPrepareActionMode(mode, menu); fill(menu); return true }
            override fun onActionItemClicked(mode: ActionMode, item: MenuItem) = own.onActionItemClicked(mode, item)
            override fun onDestroyActionMode(mode: ActionMode) = own.onDestroyActionMode(mode)
            override fun onGetContentRect(mode: ActionMode, view: View, outRect: android.graphics.Rect) {
                (own as? ActionMode.Callback2)?.onGetContentRect(mode, view, outRect) ?: super.onGetContentRect(mode, view, outRect)
            }
        }
    }

    private companion object {
        const val TAG = "OriginalRenderer"
        const val BRIDGE = "Vern"
        const val ANSWER_MS = 20_000L
        const val MOST_BYTES = 56L * 1024 * 1024
        const val OPENING_MS = 60_000L
    }
}
