package com.veritas.reader

import android.widget.Toast
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.lifecycleScope
import com.veritas.reader.ui.screens.ViewerAction
import com.veritas.reader.ui.screens.ViewerDock
import com.veritas.reader.ui.screens.ViewerMoreSheet
import com.veritas.reader.ui.screens.ViewerSettings
import com.veritas.reader.ui.screens.ViewerTextSheet
import com.veritas.reader.ui.screens.ViewerTopBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * What the PDF viewer's Compose bars show (owner approved, 15 December 2026). The viewer itself is built from Android
 * views; its bars are the same Compose bars as the original view's (DocumentViewerChrome.kt), placed inside the
 * existing bar containers so the show, hide and auto-hide logic stays as it was.
 */
internal class PdfChromeState {
    val page = mutableIntStateOf(0)
    val pageCount = mutableIntStateOf(0)
    val tone = mutableStateOf(PaperToneMode.ACTIVE_THEME)
    val swipe = mutableStateOf(true)
    val sync = mutableStateOf(true)
    val landscape = mutableStateOf(false)
    val showSettings = mutableStateOf(false)
    val showMore = mutableStateOf(false)
    /** "bookmarks" or "notes" while that panel is open over the PDF. */
    val panel = mutableStateOf<String?>(null)
    /** The voice list or, from it, the full voice settings, open over the PDF. */
    val voices = mutableStateOf<PdfVoiceScreen?>(null)
    val panelDocument = mutableStateOf<ReaderDocument?>(null)
    val annotations = mutableStateOf<List<ReaderAnnotation>>(emptyList())
    val noteDraft = mutableStateOf("")
    /** The sentence whose note is being written, over the PDF; null when no note is open. */
    val noteSentence = mutableStateOf<Int?>(null)
    val sentenceNoteDraft = mutableStateOf("")
    val sentenceNoteAudio = mutableStateOf<Pair<String?, Int>>(null to 0)
}

/**
 * Opens the reader's own sentence-note screen over the PDF (16 December 2026; it was an old Android dialog in
 * English). The book's text and notes are read off the main thread first.
 */
internal fun VeritasPdfViewerActivity.openPdfSentenceNote(sentenceIndex: Int) {
    val metadata = document ?: return
    lifecycleScope.launch {
        val (doc, annotations) = withContext(Dispatchers.IO) {
            (pdfChrome.panelDocument.value ?: buildReaderDocument(metadata, repository.readText(metadata))) to
                repository.loadAnnotations(metadata.id)
        }
        val existing = annotations.firstOrNull { it.chunkIndex == sentenceIndex && it.type == AnnotationType.NOTE }
        pdfChrome.panelDocument.value = doc
        pdfChrome.annotations.value = annotations
        pdfChrome.sentenceNoteDraft.value = existing?.note.orEmpty()
        pdfChrome.sentenceNoteAudio.value = existing?.audioPath to (existing?.audioDurationSeconds ?: 0)
        pdfChrome.noteSentence.value = sentenceIndex
    }
}

private fun VeritasPdfViewerActivity.leaveForListen() {
    PlaybackStateStore.readerMode = ReaderMode.LISTEN
    finish()
}

internal fun VeritasPdfViewerActivity.pdfTopBar(title: String): ComposeView = ComposeView(this).apply {
    setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
    setContent {
        VeritasTheme { androidx.compose.runtime.CompositionLocalProvider(com.veritas.reader.ui.kit.LocalGlassBehindUnavailable provides true) {
            val state = pdfChrome
            val page = state.page.intValue + 1
            val count = state.pageCount.intValue
            ViewerTopBar(
                title = title,
                subtitle = listOfNotNull(
                    if (count > 0) getString(R.string.reader_dock_page, localNumber(page), localNumber(count)) else null, "PDF"
                ).joinToString(" · "),
                onBack = { finish() },
                onContents = { showTableOfContentsDialog() },
                isLandscape = state.landscape.value,
                onToggleOrientation = { rotateViewer() },
                onSearch = { toggleSearch() },
                onMore = { state.showMore.value = true },
                onListen = { leaveForListen() },
                onTextSettings = { state.showSettings.value = true },
                pageColor = com.veritas.reader.getCanvasColors(state.tone.value).first
            )
        }
    }}
}

internal fun VeritasPdfViewerActivity.pdfDock(): ComposeView = ComposeView(this).apply {
    setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
    setContent {
        VeritasTheme { androidx.compose.runtime.CompositionLocalProvider(com.veritas.reader.ui.kit.LocalGlassBehindUnavailable provides true) {
            val state = pdfChrome
            val activity = this@pdfDock
            val count = state.pageCount.intValue
            ViewerDock(
                isPlaying = PlaybackStateStore.isPlaying,
                isPreparing = PlaybackStateStore.isPreparingFor(document?.id),
                pageLabel = if (count > 0) getString(R.string.reader_dock_page, localNumber(state.page.intValue + 1), localNumber(count)) else "",
                canGoPrevious = PlaybackStateStore.currentIndex > 0,
                canGoNext = PlaybackStateStore.chunkCount == 0 || PlaybackStateStore.currentIndex < PlaybackStateStore.chunkCount - 1,
                isLandscape = state.landscape.value,
                onPlayPause = {
                    val preparing = PlaybackStateStore.isPreparingFor(document?.id)
                    sendPlaybackIntent(activity, if (PlaybackStateStore.isPlaying || preparing) PlaybackActions.ACTION_PAUSE else PlaybackActions.ACTION_PLAY,
                        documentId = document?.id)
                },
                onPrevious = { sendPlaybackIntent(activity, PlaybackActions.ACTION_PREVIOUS) },
                onNext = { sendPlaybackIntent(activity, PlaybackActions.ACTION_NEXT) },
                onListen = { leaveForListen() },
                onText = {
                    PlaybackStateStore.readerMode = ReaderMode.TEXT
                    finish()
                },
                onTextSettings = { state.showSettings.value = true },
                vertical = state.landscape.value,
                compactPageLabel = if (count > 0) localNumber(state.page.intValue + 1) + "/" + localNumber(count) else "",
                pageColor = com.veritas.reader.getCanvasColors(state.tone.value).first
            )
            if (state.showSettings.value) ViewerTextSheet(ViewerSettings(
                paperTone = state.tone.value,
                onPaperTone = { tone -> setPdfPaperTone(tone) },
                // The PDF is drawn by the system's PDF viewer, which has no page effects; Scrolling is its scroll mode.
                scrolling = !state.swipe.value,
                onScrolling = { scroll -> setPdfNavigationMode(if (scroll) "scroll" else "swipe"); state.swipe.value = !scroll },
                pageEffect = null,
                onBookmarks = { openPdfPanel("bookmarks") },
                onBookNotes = { openPdfPanel("notes") },
                rate = bookDelivery.of(document?.id).first,
                pitch = bookDelivery.of(document?.id).second,
                onRate = { rate -> document?.let { bookDelivery.change(it.id, rate = rate) } },
                onPitch = { pitch -> document?.let { bookDelivery.change(it.id, pitch = pitch) } },
                onOpenVoices = { state.voices.value = PdfVoiceScreen.LIST }
            )) { state.showSettings.value = false }
            if (state.showMore.value) ViewerMoreSheet(listOf(
                ViewerAction(getString(R.string.ui_jump_to_page), R.drawable.ic_m3_jump_page, "viewer-jump") { showJumpToPageDialog() },
                ViewerAction(getString(R.string.ui_contents), R.drawable.ic_m3_toc, "viewer-more-contents") { showTableOfContentsDialog() },
                ViewerAction(getString(R.string.pdf_live_sync), R.drawable.ic_m3_link, "viewer-sync",
                    detail = getString(if (state.sync.value) R.string.pdf_sync_enabled else R.string.pdf_sync_disabled)) { togglePdfSync() },
                ViewerAction(getString(R.string.ui_document_info), R.drawable.ic_m3_info, "viewer-info") { showDocInfoDialog() },
                ViewerAction(getString(R.string.ui_open_in_external_app), R.drawable.ic_m3_open_in_new, "viewer-open-external") { openOriginal() },
                ViewerAction(getString(R.string.ui_share), R.drawable.ic_m3_share, "viewer-share") { sharePdf() }
            )) { state.showMore.value = false }
            PdfPanels(state)
            PdfVoices(state)
        }
    }}
}

/** Reads what the Bookmarks or Book notes panel shows, off the main thread, then opens it over the PDF. */
internal fun VeritasPdfViewerActivity.openPdfPanel(kind: String) {
    val metadata = document ?: return
    lifecycleScope.launch {
        val (doc, annotations, note) = withContext(Dispatchers.IO) {
            Triple(buildReaderDocument(metadata, repository.readText(metadata)), repository.loadAnnotations(metadata.id),
                if (kind == "notes") repository.loadDocumentNote(metadata.id) else "")
        }
        pdfChrome.panelDocument.value = doc
        pdfChrome.annotations.value = annotations
        pdfChrome.noteDraft.value = note
        pdfChrome.panel.value = kind
    }
}

/** The sentence the PDF is showing: the one being read aloud, or the first on the page in view. */
private fun VeritasPdfViewerActivity.pdfCurrentSentence(): Int {
    val metadata = document
    if (metadata != null && PlaybackStateStore.activeDocumentId == metadata.id) return PlaybackStateStore.currentIndex
    val page = pdfChrome.page.intValue + 1
    return readerTextModel?.sentences?.indexOfFirst { it.pageNumber >= page }?.takeIf { it >= 0 } ?: 0
}

/** Shows the page a sentence is on. */
private fun VeritasPdfViewerActivity.showPdfSentence(index: Int) {
    val page = readerTextModel?.sentences?.getOrNull(index)?.pageNumber ?: return
    navigateToPdfPage(page - 1)
}

/** Bookmarks and Book notes, opened over the PDF from the Tt sheet (owner, 15 December 2026). */
@androidx.compose.runtime.Composable
private fun VeritasPdfViewerActivity.PdfPanels(state: PdfChromeState) {
    val doc = state.panelDocument.value ?: return
    val close = { state.panel.value = null }
    val keepBookNote = {
        val draft = state.noteDraft.value
        close()
        doc.id?.let { id -> lifecycleScope.launch(Dispatchers.IO) { repository.saveDocumentNote(id, draft) } }
        Unit
    }
    when (state.panel.value.takeIf { state.noteSentence.value == null }) {
        "bookmarks" -> com.veritas.reader.ui.screens.BookmarksOverviewDialog(
            document = doc,
            annotations = state.annotations.value,
            onJumpToSection = { index -> close(); showPdfSentence(index) },
            onDismiss = close
        )
        "notes" -> com.veritas.reader.ui.screens.DocumentNotesDialog(
            document = doc,
            annotations = state.annotations.value,
            documentNote = state.noteDraft.value,
            currentIndex = pdfCurrentSentence(),
            onDocumentNoteChange = { state.noteDraft.value = it },
            onSaveDocumentNote = keepBookNote,
            onAddCurrentNote = { keepBookNote(); openPdfSentenceNote(pdfCurrentSentence()) },
            onJumpToSection = { index -> close(); showPdfSentence(index) },
            onExportNotes = { sharePdfNotes(doc, state.annotations.value, state.noteDraft.value) },
            onDismiss = close,
            onEditSentenceNote = { indexes -> keepBookNote(); openPdfSentenceNote(indexes.first()) }
        )
    }
    val noteIndex = state.noteSentence.value
    if (noteIndex != null) {
        val closeNote = { state.noteSentence.value = null }
        com.veritas.reader.SentenceNoteDialog(
            document = doc,
            sentenceIndexes = listOf(noteIndex),
            noteDraft = state.sentenceNoteDraft.value,
            audioPath = state.sentenceNoteAudio.value.first,
            audioDuration = state.sentenceNoteAudio.value.second,
            onNoteChange = { state.sentenceNoteDraft.value = it },
            onAudioChange = { path, seconds -> state.sentenceNoteAudio.value = path to seconds },
            onSave = {
                val id = doc.id
                val text = state.sentenceNoteDraft.value.trim()
                val (audio, seconds) = state.sentenceNoteAudio.value
                closeNote()
                if (id != null) lifecycleScope.launch(Dispatchers.IO) {
                    if (text.isBlank() && audio.isNullOrBlank()) repository.removeAnnotation(id, noteIndex, AnnotationType.NOTE)
                    else repository.upsertAnnotation(id, noteIndex, AnnotationType.NOTE, note = text, audioPath = audio,
                        audioDurationSeconds = seconds, replaceAudio = true)
                    withContext(Dispatchers.Main) {
                        Toast.makeText(this@PdfPanels, AppText.get(this@PdfPanels, R.string.toast_note_saved), Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onDelete = {
                val id = doc.id
                closeNote()
                if (id != null) lifecycleScope.launch(Dispatchers.IO) { repository.removeAnnotation(id, noteIndex, AnnotationType.NOTE) }
            },
            onDismiss = closeNote
        )
    }
}

/** Sends this book's notes to another app, as the reader's Book notes do. */
private fun VeritasPdfViewerActivity.sharePdfNotes(doc: ReaderDocument, annotations: List<ReaderAnnotation>, note: String) {
    val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(android.content.Intent.EXTRA_SUBJECT, doc.title)
        putExtra(android.content.Intent.EXTRA_TEXT, buildDocumentNotesExport(doc, annotations, note))
    }
    startActivity(android.content.Intent.createChooser(send, null))
}

/** Live sync on or off, from the ⋯ sheet: the highlight follows the voice and the pages follow it. */
internal fun VeritasPdfViewerActivity.togglePdfSync() {
    isSyncEnabled = !isSyncEnabled
    pdfChrome.sync.value = isSyncEnabled
    updateSyncPillUi()
    if (isSyncEnabled) {
        pendingManualPageSync = true
        lifecycleScope.launch { updateSentenceHighlight(forceSync = true) }
    }
    Toast.makeText(this, if (isSyncEnabled) R.string.pdf_sync_enabled else R.string.pdf_sync_disabled, Toast.LENGTH_SHORT).show()
}

/** A paper chosen in the Tt sheet: shown at once, saved off the main thread. */
internal fun VeritasPdfViewerActivity.setPdfPaperTone(tone: PaperToneMode) {
    paperToneMode = tone
    pdfChrome.tone.value = tone
    applyPaperToneMode()
    lifecycleScope.launch(Dispatchers.IO) {
        repository.saveReaderSettings(repository.loadReaderSettings().copy(paperToneMode = tone.name.lowercase()))
    }
}
