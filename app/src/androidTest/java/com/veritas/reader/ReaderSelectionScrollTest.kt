package com.veritas.reader

import android.content.Intent
import android.graphics.Rect
import android.os.SystemClock
import android.text.Selection
import android.text.Spannable
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.TextView
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.veritas.reader.ui.ReaderViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

/** A selection on a real page: it scrolls the page, survives a new page number, and the voice does not pull the page away.
 *  No Compose rule on purpose: its own clock stops page animations half way. */
class ReaderSelectionScrollTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test fun selectionScrollsAndStaysInPages() = check("pages")
    @Test fun selectionScrollsAndStaysInScrolling() = check("scroll")
    @Test fun aTappedPageDoesNotComeBackAfterThePageTurns() = check("pages", tapAndTurn = true)

    private fun await(label: String, predicate: () -> Boolean) {
        val end = SystemClock.elapsedRealtime() + 15_000
        while (true) {
            if (predicate()) return
            check(SystemClock.elapsedRealtime() < end) { label }
            SystemClock.sleep(100)
        }
    }

    private fun touch(action: Int, down: Long, x: Float, y: Float) {
        val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0)
        event.source = InputDevice.SOURCE_TOUCHSCREEN
        try { check(instrumentation.uiAutomation.injectReaderTestTouch(event, true)) } finally { event.recycle() }
    }

    private fun find(view: View): TextView? {
        if (view is TextView && view.text.startsWith("Selection page 1 ") && view.getGlobalVisibleRect(Rect())) return view
        if (view is ViewGroup) for (i in 0 until view.childCount) find(view.getChildAt(i))?.let { return it }
        return null
    }

    private fun check(layout: String, tapAndTurn: Boolean = false) {
        check(context.packageName.endsWith(".checks"))
        val repository = DocumentRepository(context)
        val previousSettings = repository.loadReaderSettings()
        repository.saveReaderSettings(previousSettings.copy(readingLayout = layout, pageTurnStyle = "slide", fontSizeSp = 18,
            showGestureTips = false, collapsibleReaderBars = true))
        repository.markOnboardingComplete("Selection preview")
        context.getSharedPreferences("veritas_reader_library", 0).edit().putBoolean("battery_unrestricted_never_ask", true).commit()
        val text = (1..3).joinToString("\n\n") { page -> "[[VERITAS_PAGE:$page]]\n" + (1..16).joinToString("\n\n") {
            "Selection page $page paragraph $it continues with enough words for two lines of text on a phone screen."
        } }
        val saved = repository.createDocument("Selection fixture ${UUID.randomUUID()}", text, "TXT", pageCount = 3)
        val previousMode = PlaybackStateStore.readerMode
        PlaybackStateStore.readerMode = ReaderMode.TEXT
        try {
            ActivityScenario.launch<MainActivity>(Intent(context, MainActivity::class.java)).use { scenario ->
                lateinit var vm: ReaderViewModel
                scenario.onActivity { vm = ViewModelProvider(it)[ReaderViewModel::class.java] }
                await("Library starts") { vm.uiState.value.documents.any { it.id == saved.id } }
                scenario.onActivity {
                    vm.updateState { it.copy(showReleaseNotesDialog = false, showTutorial = false, navStack = emptyList()) }
                    vm.openSavedDocument(saved, 0)
                }
                var prose: TextView? = null
                await("Page 1 shows") { scenario.onActivity { prose = find(it.window.decorView) }; prose?.layout != null }
                SystemClock.sleep(800)
                val view = prose!!
                fun top(): Int { var y = 0; scenario.onActivity { y = IntArray(2).also(view::getLocationInWindow)[1] }; return y }
                // A touch lands on whatever is on top, so nothing may cover the page: a dialog, or another app.
                await("The page is on top") { var on = false; scenario.onActivity { on = it.hasWindowFocus() }; on }
                fun selected(): Boolean { var on = false; scenario.onActivity { on = view.hasSelection() }; return on }

                var x = 0f; var y = 0f
                scenario.onActivity {
                    val place = IntArray(2).also(view::getLocationOnScreen)
                    val line = view.layout.getLineForVertical(it.resources.displayMetrics.heightPixels / 4)
                    x = place[0] + view.layout.getPrimaryHorizontal(view.layout.getLineStart(line) + 4)
                    y = place[1] + (view.layout.getLineTop(line) + view.layout.getLineBottom(line)) / 2f
                }
                if (tapAndTurn) {
                    val tapped = SystemClock.uptimeMillis()
                    touch(MotionEvent.ACTION_DOWN, tapped, x, y)
                    touch(MotionEvent.ACTION_UP, tapped, x, y)
                    SystemClock.sleep(800)
                    val width = view.resources.displayMetrics.widthPixels
                    val swiped = SystemClock.uptimeMillis()
                    touch(MotionEvent.ACTION_DOWN, swiped, width * .9f, y)
                    for (step in 1..15) { SystemClock.sleep(16); touch(MotionEvent.ACTION_MOVE, swiped, width * (.9f - step * .05f), y) }
                    touch(MotionEvent.ACTION_UP, swiped, width * .15f, y)
                    SystemClock.sleep(2_000)
                    assertFalse("Page 1 stays turned", view.isAttachedToWindow && view.getGlobalVisibleRect(Rect()))
                    return
                }
                val pressed = SystemClock.uptimeMillis()
                touch(MotionEvent.ACTION_DOWN, pressed, x, y)
                SystemClock.sleep(ViewConfiguration.getLongPressTimeout() + 250L)
                touch(MotionEvent.ACTION_UP, pressed, x, y)
                await("A long press selects") { selected() }

                // The voice goes on while the reader chooses words.
                fun voiceAt(sentence: Int) = scenario.onActivity {
                    PlaybackStateStore.activeDocumentId = saved.id
                    PlaybackStateStore.isPlaying = true
                    PlaybackStateStore.currentIndex = sentence
                }
                for (sentence in 1..6) {
                    voiceAt(sentence)
                    SystemClock.sleep(500)
                    assertTrue("Sentence $sentence keeps the selection", selected())
                }

                // Move the end of the selection to a line at the bottom of the screen, as its handle would.
                val beforeEdge = top()
                scenario.onActivity {
                    val place = IntArray(2).also(view::getLocationInWindow)
                    val bottomLine = view.layout.getLineForVertical(it.window.decorView.height - place[1])
                    Selection.setSelection(view.text as Spannable, view.selectionStart, view.layout.getLineEnd(bottomLine) - 1)
                }
                await("The page follows the end of the selection") { top() < beforeEdge - 40 }
                assertTrue(selected())
                SystemClock.sleep(400)

                val beforeDrag = top()
                val dragged = SystemClock.uptimeMillis()
                touch(MotionEvent.ACTION_DOWN, dragged, x, y)
                for (step in 1..12) { SystemClock.sleep(20); touch(MotionEvent.ACTION_MOVE, dragged, x, y - step * 25f) }
                touch(MotionEvent.ACTION_UP, dragged, x, y - 300f)
                await("A drag scrolls the page while text is selected") { top() < beforeDrag - 100 }
                SystemClock.sleep(900)
                assertTrue("Scrolling keeps the selection", selected())

                val beforeVoice = top()
                voiceAt(20)
                SystemClock.sleep(1_200)
                assertEquals("The voice does not move the page", beforeVoice, top())
                assertTrue("A new page number keeps the selection", selected())
                assertTrue("The page with the selection stays in view", view.getGlobalVisibleRect(Rect()))
            }
        } finally {
            PlaybackStateStore.reset()
            repository.deleteDocument(saved.id)
            repository.saveReaderSettings(previousSettings)
            PlaybackStateStore.readerMode = previousMode
        }
    }
}
