package com.veritas.reader

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.view.FrameMetrics
import android.view.Window
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.veritas.reader.ui.ReaderViewModel
import com.veritas.reader.ui.screens.VeritasHomeTab
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Opens a book and comes back, as a reader does all day, and logs what every frame cost under the tag VernFrames. */
class LibraryReturnInstrumentedTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val repository = DocumentRepository(context)
    private val books = mutableListOf<SavedDocument>()
    private val metricsThread = HandlerThread("frames").apply { start() }
    private lateinit var scenario: ActivityScenario<MainActivity>
    private lateinit var model: ReaderViewModel

    @Before fun setUp() {
        check(context.packageName.endsWith(".checks"))
        repository.markOnboardingComplete("Check")
        repeat(30) { n ->
            val text = (1..120).joinToString(" ") { "Book $n, sentence $it, walks slowly down the long road towards the harbour." }
            books += repository.createDocument("The harbour road, part ${n + 1}", text, "TXT")
            if (n % 3 == 0) repository.updateProgress(books.last().id, 20 + n, 120)
        }
        scenario = ActivityScenario.launch(Intent(context, MainActivity::class.java))
        scenario.onActivity { model = ViewModelProvider(it)[ReaderViewModel::class.java] }
        SystemClock.sleep(4_000)
    }

    @After fun tearDown() {
        scenario.close()
        books.forEach { repository.deleteDocument(it.id) }
        metricsThread.quitSafely()
    }

    private fun frames(label: String, settle: Long = 1_500, action: () -> Unit): List<Float> {
        val costs = java.util.Collections.synchronizedList(mutableListOf<Float>())
        val phases = linkedMapOf("animation" to FrameMetrics.ANIMATION_DURATION, "layout" to FrameMetrics.LAYOUT_MEASURE_DURATION,
            "draw" to FrameMetrics.DRAW_DURATION, "sync" to FrameMetrics.SYNC_DURATION, "issue" to FrameMetrics.COMMAND_ISSUE_DURATION,
            "swap" to FrameMetrics.SWAP_BUFFERS_DURATION) + if (android.os.Build.VERSION.SDK_INT >= 31) mapOf("gpu" to FrameMetrics.GPU_DURATION) else emptyMap()
        val spent = java.util.concurrent.ConcurrentHashMap<String, Float>()
        val seenAt = java.util.Collections.synchronizedSet(mutableSetOf<Long>())
        val listener = Window.OnFrameMetricsAvailableListener { _, metrics, _ ->
            if (seenAt.add(metrics.getMetric(FrameMetrics.INTENDED_VSYNC_TIMESTAMP))) {
                costs += metrics.getMetric(FrameMetrics.TOTAL_DURATION) / 1_000_000f
                for ((name, id) in phases) spent.merge(name, metrics.getMetric(id) / 1_000_000f, Float::plus)
            }
        }
        scenario.onActivity { it.window.addOnFrameMetricsAvailableListener(listener, Handler(metricsThread.looper)); action() }
        SystemClock.sleep(settle)
        scenario.onActivity { it.window.removeOnFrameMetricsAvailableListener(listener) }
        val seen = costs.toList()
        Log.i("VernFrames", "%-18s frames=%3d worst=%4.0f middle=%4.0f | each frame: %s".format(label, seen.size, seen.maxOrNull() ?: 0f,
            seen.sorted().getOrElse(seen.size / 2) { 0f }, phases.keys.joinToString { "$it %.1f".format((spent[it] ?: 0f) / seen.size.coerceAtLeast(1)) }))
        return seen
    }

    @Test fun openingAndLeavingABook() {
        for (tab in listOf(VeritasHomeTab.LIBRARY, VeritasHomeTab.HOME)) {
            scenario.onActivity { model.updateState { state -> state.copy(targetHomeTab = tab) } }
            SystemClock.sleep(2_000)
            repeat(5) { round ->
                frames("$tab open $round") { model.openSavedDocument(books[round]) }
                assertTrue(model.uiState.value.activeDocument != null)
                val back = frames("$tab back $round") { model.returnToLibrary() }
                assertTrue(back.isNotEmpty())
            }
        }
        val idle = frames("idle library", 3_000) {}
        scenario.onActivity { model.openSavedDocument(books[0]) }
        SystemClock.sleep(2_500)
        val reading = frames("idle reader", 3_000) {}
        Log.i("VernFrames", "idle frames: library ${idle.size}, reader ${reading.size}")
    }
}
