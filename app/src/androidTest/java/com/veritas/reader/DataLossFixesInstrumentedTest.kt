package com.veritas.reader

import android.Manifest
import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelStore
import androidx.test.platform.app.InstrumentationRegistry
import com.veritas.reader.ui.*
import com.veritas.reader.ui.screens.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

/** One check for each way Vern lost the reader's work or closed (26 December 2026). */
class DataLossFixesInstrumentedTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @org.junit.Before fun allowRecording() = InstrumentationRegistry.getInstrumentation().uiAutomation
        .grantRuntimePermission(context.packageName, Manifest.permission.RECORD_AUDIO)

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext.also {
        check(it.packageName.endsWith(".checks")) { "Run against the isolated checks application." }
    }

    private fun memo(value: Int) = File(context.filesDir, "voice_notes").apply { mkdirs() }
        .let { File(it, "${UUID.randomUUID()}.m4a") }.apply { writeBytes(byteArrayOf(value.toByte(), 2, 3)) }

    @Test fun marksOfADeletedBookStayAndComeBackFromABackup() {
        val repository = DocumentRepository(context)
        val book = repository.createDocument("Deleted book ${UUID.randomUUID()}", "One sentence. Another sentence.", "TXT")
        fun marks() = DocumentRepository(context).loadAllAnnotations().filter { it.documentId == book.id }.map { it.type }.toSet()
        try {
            repository.upsertAnnotation(book.id, 0, AnnotationType.BOOKMARK)
            repository.upsertAnnotation(book.id, 1, AnnotationType.NOTE, note = "Keep me")
            repository.deleteDocument(book.id)
            assertEquals(setOf(AnnotationType.BOOKMARK, AnnotationType.NOTE), marks())
            assertEquals("Reading them must not remove them", 2, marks().size)
            val backup = ByteArrayOutputStream().also(repository::writeFullBackupZip).toByteArray()
            repository.removeAnnotations(repository.loadAllAnnotations().filter { it.documentId == book.id }.map { it.stableKey }.toSet())
            assertTrue(marks().isEmpty())
            repository.restoreBackupAuto(ByteArrayInputStream(backup), replaceExisting = false)
            assertEquals(2, marks().size)
        } finally {
            repository.removeAnnotations(repository.loadAllAnnotations().filter { it.documentId == book.id }.map { it.stableKey }.toSet())
            repository.deleteDocument(book.id)
        }
    }

    @Test fun oneTwoAndThreeMemosAndBooknotesMemosSurviveABackup() {
        val repository = DocumentRepository(context)
        val book = repository.createDocument("Memo book ${UUID.randomUUID()}", "First one. Second one. Third one.", "TXT")
        val files = mutableListOf<File>()
        fun next() = memo(files.size + 1).also(files::add)
        try {
            val notes = (1..3).map { count -> List(count) { next() } }
            notes.forEachIndexed { index, memos ->
                repository.upsertAnnotation(book.id, index, AnnotationType.NOTE, note = "Note $index", audioPath = memos.joinToString("||") { it.path },
                    audioDurationSeconds = memos.size, replaceAudio = true)
            }
            // The first memo is replaced, so the note's attachment id now belongs to another file.
            repository.upsertAnnotation(book.id, 1, AnnotationType.NOTE, note = "Note 1", audioPath = notes[1].reversed().joinToString("||") { it.path },
                audioDurationSeconds = 2, replaceAudio = true)
            repository.saveDocumentNoteAudio(book.id, listOf(next().path to 7))
            val wanted = listOf(notes[0], notes[1].reversed(), notes[2]).map { memos -> memos.map { it.readBytes().toList() } }
            val general = files.last().readBytes().toList()
            val zip = ByteArrayOutputStream().also(repository::writeFullBackupZip).toByteArray()
            repository.deleteDocument(book.id)
            repository.removeAnnotations(repository.loadAllAnnotations().filter { it.documentId == book.id }.map { it.stableKey }.toSet())
            repository.saveDocumentNoteAudio(book.id, emptyList())
            files.forEach { it.delete() }

            repository.restoreBackupAuto(ByteArrayInputStream(zip), replaceExisting = false)
            val restored = repository.loadDocuments().single { it.title == book.title }
            val back = repository.loadAnnotations(restored.id).filter { it.type == AnnotationType.NOTE }.sortedBy { it.chunkIndex }.map { it.audioPaths }
            assertEquals(wanted, back.map { paths -> paths.map { File(it).readBytes().toList() } })
            val (path, seconds) = repository.loadDocumentNoteAudio(restored.id).single()
            assertEquals(general, File(path).readBytes().toList())
            assertEquals(7, seconds)
            files += back.flatten().map(::File) + File(path)
            repository.removeAnnotations(repository.loadAllAnnotations().filter { it.documentId == restored.id }.map { it.stableKey }.toSet())
            repository.saveDocumentNoteAudio(restored.id, emptyList())
            repository.deleteDocument(restored.id)
        } finally {
            repository.deleteDocument(book.id)
            files.forEach { it.delete() }
        }
    }

    @Test fun aBackupFromBeforeTheFixStillRestoresAndKeepsTheMemosOnThePhone() {
        val repository = DocumentRepository(context)
        val book = repository.createDocument("Old backup book ${UUID.randomUUID()}", "First one. Second one.", "TXT")
        val file = memo(9)
        try {
            repository.saveDocumentNoteAudio(book.id, listOf(file.path to 3))
            val old = JSONObject(repository.buildBackupJson()).apply { remove("documentNoteAudio") }
            repository.restoreBackupAuto(ByteArrayInputStream(old.toString().toByteArray()), replaceExisting = false)
            assertEquals(listOf(file.path to 3), repository.loadDocumentNoteAudio(book.id))
        } finally {
            repository.saveDocumentNoteAudio(book.id, emptyList())
            repository.deleteDocument(book.id)
            file.delete()
        }
    }

    @Test fun aPhotoOf48MegapixelsIsDrawnSmaller() {
        val photo = File(context.cacheDir, "${UUID.randomUUID()}.jpg")
        try {
            val huge = Bitmap.createBitmap(8000, 6000, Bitmap.Config.RGB_565)
            photo.outputStream().use { huge.compress(Bitmap.CompressFormat.JPEG, 60, it) }
            huge.recycle()
            rule.setContent { MaterialTheme { Box { NoteImageBlockItem(NoteBlock.Image(path = photo.path), 0, 1, androidx.compose.ui.graphics.Color.Black, {}, {}, {}, {}, {}) } } }
            rule.waitUntil(15_000) { rule.onAllNodesWithContentDescription(context.getString(R.string.l10n_inline_note_image)).fetchSemanticsNodes().isNotEmpty() }
            rule.waitForIdle()
            assertTrue(loadNoteBitmap(context, photo.path, 4096)!!.allocationByteCount < 100_000_000)
        } finally { photo.delete() }
    }

    @Test fun backKeepsTheTextAndTheRunningRecordingOfASentenceNote() {
        val document = ReaderDocument("back-note", "Book", "TXT", "First one. Second one.", listOf("First one.", "Second one."))
        var draft by mutableStateOf("")
        var audio by mutableStateOf<String?>(null)
        var saved: Pair<String, String?>? = null
        rule.setContent { MaterialTheme { SentenceNoteDialog(document, listOf(0), draft, audio, 0, { draft = it }, { path, _ -> audio = path },
            onSave = { saved = draft to audio }, onDelete = {}, onDismiss = { fail("Back dropped the note") }) } }
        rule.onNodeWithTag("sentence-note-input").performTextInput("Typed, not saved")
        rule.runOnIdle { assertNotNull(VoiceNoteRecorder.startRecording(context, "back-note", 0)) }
        Thread.sleep(1_500)
        rule.onNodeWithContentDescription(context.getString(R.string.ui_back)).performClick()
        rule.waitForIdle()
        assertEquals("Typed, not saved", saved?.first)
        val file = File(requireNotNull(saved?.second))
        assertTrue(file.length() > 0)
        file.delete()
    }

    @Test fun backKeepsTheTextAndTheRunningRecordingOfBooknotes() {
        val document = ReaderDocument("back-booknotes", "Book", "TXT", "First one. Second one.", listOf("First one.", "Second one."))
        val repository = DocumentRepository(context)
        var draft by mutableStateOf("")
        var saved: String? = null
        var closed = false
        try {
            rule.setContent { MaterialTheme { BooknotesDialog(document, emptyList(), draft, 0, { draft = it }, { saved = draft }, {}, {}, {}, onDismiss = { closed = true }) } }
            rule.onNode(hasSetTextAction()).performTextInput("Typed, not saved")
            rule.runOnIdle { assertNotNull(VoiceNoteRecorder.startRecording(context, "back-booknotes", -1)) }
            Thread.sleep(1_500)
            rule.onNodeWithContentDescription(context.getString(R.string.ui_back)).performClick()
            rule.waitForIdle()
            assertTrue(closed)
            assertEquals("Typed, not saved", saved)
            assertTrue(File(repository.loadDocumentNoteAudio("back-booknotes").single().first).length() > 0)
        } finally {
            repository.loadDocumentNoteAudio("back-booknotes").forEach { File(it.first).delete() }
            repository.saveDocumentNoteAudio("back-booknotes", emptyList())
        }
    }

    @Test fun scrollingLayoutOpensAtThePlaceAndMovesItOnlyWhenTheReaderScrolls() {
        val raw = (1..3).joinToString("\n\n") { page -> "[[VERITAS_PAGE:$page]]\n" +
            (1..60).joinToString("\n\n") { "Sentence number $it of chapter $page has enough words to wrap over more than one line." } }
        val model = ReaderTextIndex.build(raw, 3)
        val doc = ReaderDocument("scroll-place", "A long book", "TXT", raw, model.sentences.map { it.text }, 3)
        val middle = model.sentences.indexOfFirst { it.pageNumber == 2 && it.text.startsWith("Sentence number 30 ") }
        var index by mutableIntStateOf(middle)
        val clicks = mutableListOf<Int>()
        rule.setContent {
            CompositionLocalProvider(LocalVeritasMotion provides VeritasMotionScheme(true)) {
                MaterialTheme {
                    val state = ReaderScreenState(doc, index, false, false, 1f, 1f, "", 0, false, emptyList(), 0,
                        ReaderSettings(readingLayout = "scroll", fontSizeSp = 18, reduceMotion = true, showGestureTips = false),
                        VoiceSettings(), NarrationSettings(), AskAiSettings(), "", emptyList(), 0, emptyList(), false,
                        0L, 0L, VeritasSleepTimerAction.PAUSE, 0, 0, emptyList(), ReaderMode.TEXT)
                    ReaderScreen(state, androidx.compose.foundation.lazy.rememberLazyListState(), false,
                    onBackToLibrary = {},
                    onSentenceClick = { index = it; clicks += it },
                    onSentenceDoubleTap = {},
                    onPlayPause = {},
                    onStop = {},
                    onPrevious = {},
                    onNext = {},
                    onRateChange = {},
                    onPitchChange = {},
                    onFontSizeChange = {},
                    onToggleQueue = {},
                    onToggleBookmark = {},
                    onEditNote = {},
                    onEditNotes = {},
                    onSearchQueryChange = {},
                    onNextSearchMatch = {},
                    onPreviousSearchMatch = {},
                    onOpenReaderSettings = {},
                    onOpenPronunciationRules = {},
                    onOpenVoiceStudio = {},
                    onOpenNarrationStudio = {},
                    onOpenDocumentNotes = {},
                    onOpenCanvas = {},
                    onOpenStudyTools = {},
                    onOpenTranslationTools = {},
                    onOpenSleepTimer = {},
                    onOpenReadingLists = {},
                    onOpenReadingHistory = {},
                    onAskCurrentSection = {},
                    onSelectAskAiAssistant = { _, _ -> },
                    onOpenTextEditor = {},
                    onStartRecord = {},
                    onExportAudio = {},
                    onCopySelection = {},
                    onShareSelection = {},
                    onDefineSelection = {},
                    onTranslateSelection = {},
                    onAskAiSelection = {},
                    onEditSpeechSelection = {},
                    onReadSelection = {},
                    onEditExtractedSelection = {},
                    onPlayQueue = {},
                    onVoiceSelected = {},
                    onReaderModeChange = {},
                    )
                }
            }
        }
        rule.waitForIdle()
        Thread.sleep(1_500)
        rule.waitForIdle()
        assertEquals("Opening the book moved the place", emptyList<Int>(), clicks)
        rule.onRoot().performTouchInput { swipeUp(durationMillis = 600) }
        rule.waitForIdle()
        Thread.sleep(500)
        assertTrue("The reader's own scroll moves the place forward from the middle: $clicks", clicks.isNotEmpty() && clicks.last() > middle)
    }

    /** Closing one used to scroll the page to the start of the text, and in the scrolling layout the place went along. */
    @Test fun closingASelectionIsNotADrag() {
        val moved = mutableListOf<Int>()
        rule.setContent { Box {} }
        rule.runOnIdle {
            val view = com.veritas.reader.ui.screens.ReaderSelectableText(rule.activity)
            view.setText("Some words of the book", android.widget.TextView.BufferType.SPANNABLE)
            view.onSelectionMoved = { moved += it }
            val text = view.text as android.text.Spannable
            android.text.Selection.setSelection(text, 5, 10)
            moved.clear()
            android.text.Selection.setSelection(text, 5, 13)
            assertEquals("Dragging one end", listOf(13), moved)
            android.text.Selection.removeSelection(text)
            assertEquals("Closing the selection", listOf(13), moved)
        }
    }

    @Test fun removingAPlayingBookFromContinueReadingKeepsItsPlace() {
        val repository = DocumentRepository(context)
        val text = (1..40).joinToString(" ") { "This is sentence number $it of the book that is playing." }
        val book = repository.createDocument("Playing book ${UUID.randomUUID()}", text, "TXT")
        val store = ViewModelStore()
        lateinit var viewModel: ReaderViewModel
        try {
            rule.setContent { Box {} }
            repository.saveProgress(book.id, 20, book)
            rule.runOnIdle {
                viewModel = ReaderViewModel(context.applicationContext as Application).also { store.put("forget", it) }
                sendPlaybackIntent(context, PlaybackActions.ACTION_PLAY, book.id, 20)
            }
            rule.waitUntil(20_000) { PlaybackStateStore.isPlaying && PlaybackStateStore.activeDocumentId == book.id }
            rule.runOnIdle { viewModel.clearContinueReading(book) }
            Thread.sleep(3_000)
            assertFalse(PlaybackStateStore.isPlaying)
            assertTrue("Place: ${repository.findDocument(book.id)?.currentIndex}", repository.findDocument(book.id)!!.currentIndex >= 20)
        } finally {
            rule.runOnIdle { context.stopService(android.content.Intent(context, PlaybackService::class.java)); PlaybackStateStore.reset(); store.clear() }
            repository.deleteDocument(book.id)
        }
    }

    @Test fun aVeryLongChapterCanBeEditedAndLeft() {
        // Android refuses one message above 1 MB, so about 310,000 letters were enough to close Vern.
        val chapter = (1..1_600).joinToString("\n\n") { paragraph -> (1..5).joinToString(" ") { "Sentence $it of paragraph $paragraph is part of a long chapter." } }
        assertTrue(chapter.length > 400_000)
        val document = ReaderDocument("long-chapter", "Long book", "TXT", chapter, ReaderTextIndex.build(chapter, 1).sentences.map { it.text }, 1)
        var saves = 0
        rule.setContent { MaterialTheme { TextEditorDialog(document, "", VeritasTextEditTarget.Page(1, "Page 1"), false, null, {}, { _, _ -> saves++ }, {}, {}) } }
        repeat(2) {
            rule.onNodeWithTag("editor-text").performTextInput("Typed $it ")
            rule.waitForIdle()
            rule.onNodeWithTag("editor-save").performClick()
        }
        assertEquals(2, saves)
        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        Thread.sleep(2_000)
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        rule.onNodeWithTag("editor-text").assertTextContains("Typed 0", substring = true)
    }

    @Test fun leavingWithThousandsOfSelectedFilesKeepsVernOpen() {
        val files = (1..2_000).map { VeritasBrowserFile(Uri.parse("content://many/$it"), "Fixture $it", "application/pdf", 900L, 11L, "Test root",
            "Folder with a rather long name/Fixture $it.pdf", VeritasBrowserTab.PDF, false, true, filePath = "/storage/emulated/0/Folder with a rather long name/Fixture $it.pdf") }
        var imported = 0
        rule.setContent { MaterialTheme { FileBrowserDialog(emptyList(), files, null, false, false, null, true, false, "",
            {}, {}, {}, {}, {}, {}, {}, {}, {}, { selected, _ -> imported = selected.size }) } }
        rule.onNodeWithText("Fixture 1").performTouchInput { longClick() }
        rule.onNodeWithTag("notes-select-all").performClick()
        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        Thread.sleep(2_000)
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        rule.onNodeWithTag("browser-bulk-import").performClick()
        assertEquals(2_000, imported)
    }
}
