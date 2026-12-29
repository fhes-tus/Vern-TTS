package com.veritas.reader

import android.os.Debug
import android.util.Log
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * The page renderer inside Vern on a real phone. Files put in the test app's own external folder "original" are timed as
 * well (log tag OriginalProof); without them only the small documents made here are drawn.
 */
class OriginalRendererProofTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val target = InstrumentationRegistry.getInstrumentation().targetContext

    private fun zip(vararg parts: Pair<String, String>) = ByteArrayOutputStream().also { bytes ->
        ZipOutputStream(bytes).use { out -> parts.forEach { (name, text) -> out.putNextEntry(ZipEntry(name)); out.write(text.toByteArray()); out.closeEntry() } }
    }.toByteArray()

    private val word = zip(
        "[Content_Types].xml" to """<?xml version="1.0"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/></Types>""",
        "_rels/.rels" to """<?xml version="1.0"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="r1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/></Relationships>""",
        "word/document.xml" to """<?xml version="1.0"?><w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>${(1..8).joinToString("") { """<w:p>${if (it > 1) "<w:pPr><w:pageBreakBefore/></w:pPr>" else ""}<w:r><w:t>This is page number $it of the letter.</w:t></w:r></w:p>""" }}<w:sectPr><w:pgSz w:w="11906" w:h="16838"/></w:sectPr></w:body></w:document>""")

    private fun files(bytes: ByteArray) = object : BookFiles {
        override fun whole() = bytes.inputStream()
        override fun part(path: String) = null
    }

    private fun <T> withRenderer(book: BookFiles, kind: RenderedKind, work: suspend (OriginalRenderer) -> T): T {
        lateinit var renderer: OriginalRenderer
        rule.runOnUiThread {
            renderer = OriginalRenderer(rule.activity, book, "proof-${System.nanoTime()}", kind)
            (rule.activity.window.decorView as ViewGroup).addView(renderer.view, if (kind == RenderedKind.CHAPTERS) FrameLayout.LayoutParams(900, 1400) else FrameLayout.LayoutParams(1, 1))
        }
        try { return runBlocking { withContext(Dispatchers.Main) { work(renderer) } } } finally { rule.runOnUiThread { renderer.close(); (renderer.view.parent as? ViewGroup)?.removeView(renderer.view) } }
    }

    private suspend fun OriginalRenderer.opened() = withTimeout(60_000) { pages.first { it > 0 }; counting.first { !it }; failure.value }

    @Test fun aWordPageIsDrawnWithItsWordsWhileTheWebViewIsOneDotLarge() = withRenderer(files(word), RenderedKind.WORD) { renderer ->
        assertNull(renderer.opened())
        assertEquals(8, renderer.pages.value)
        val page = requireNotNull(renderer.page(2, 1080, true))
        assertEquals(1080, page.bitmap.width)
        assertEquals("This is page number 3 of the letter.", page.words.joinToString(" ") { it.text })
        assertFalse(page.blank)
        assertSame("drawn once", page.bitmap, renderer.page(2, 1080, true)!!.bitmap)
    }

    @Test fun wordsAndPagesMayBeAskedForFromAnyThread() = withRenderer(files(word), RenderedKind.WORD) { renderer ->
        renderer.opened()
        withContext(Dispatchers.Default) {
            assertEquals("This is page number 5 of the letter.", renderer.words(4)!!.joinToString(" ") { it.text })
            assertNotNull(renderer.page(5, 1080, true))
        }
    }

    @Test fun theNewestPageComesFirst() = withRenderer(files(word), RenderedKind.WORD) { renderer ->
        renderer.opened()
        val order = mutableListOf<Int>()
        coroutineScope { listOf(0, 5, 6, 7).forEach { page -> launch { renderer.page(page, 1080, true); order.add(page) } } }
        assertEquals("$order", 7, order[1])
    }

    @Test fun aStoppedPageProcessIsReplacedOnce() = withRenderer(files(word), RenderedKind.WORD) { renderer ->
        renderer.opened()
        (renderer.view.getChildAt(0) as WebView).loadUrl("chrome://crash")
        assertNotNull(withTimeout(60_000) { renderer.page(4, 1080, true) })
        assertNull(renderer.failure.value)
    }

    @Test fun aFileItCannotReadGivesTheSimpleView() = withRenderer(files(ByteArray(500)), RenderedKind.SLIDES) { renderer ->
        assertEquals(SimpleViewReason.FILE_FAILED, withTimeout(60_000) { renderer.failure.first { it != null } })
    }

    @Test fun aChapterIsShownAndItsScriptsDoNotRun() {
        val chapter = """<html xmlns="http://www.w3.org/1999/xhtml"><head><title/></head><body><p>The keeper went to the shore.</p><script>parent.ran = 1</script></body></html>"""
        val book = object : BookFiles {
            override fun whole() = "".byteInputStream()
            override fun part(path: String) = chapter.takeIf { path == "a b/one.xhtml" }?.byteInputStream()
        }
        withRenderer(book, RenderedKind.CHAPTERS) { renderer ->
            val shown = kotlinx.coroutines.CompletableDeferred<OriginalMessage>()
            renderer.reader = ChapterReader({ shown.complete(it) }, { _, _, _ -> }, {})
            withTimeout(30_000) { renderer.ready.first { it > 0 } }
            renderer.run("vern.open([{path:'a b/one.xhtml'}])")
            assertEquals(OriginalMessage.Shown(0, "a b/one.xhtml"), withTimeout(30_000) { shown.await() })
            suspend fun ask(script: String) = kotlinx.coroutines.CompletableDeferred<String?>().also { answer -> renderer.run(script) { answer.complete(it) } }.await()
            assertEquals("null", ask("window.ran ?? null"))
            assertNotEquals("0", ask("vern.highlight(0,'The keeper went to the shore.')"))
        }
    }

    @Test fun filesOfTheOwnerAreTimed() {
        val given = File(target.getExternalFilesDir(null), "original").listFiles().orEmpty().sortedBy { it.name }
        for (file in given) {
            val kind = when (file.extension.lowercase()) { "docx" -> RenderedKind.WORD; "pptx" -> RenderedKind.SLIDES; "ppt" -> RenderedKind.OLD_SLIDES; else -> continue }
            val start = System.nanoTime()
            fun since(from: Long) = (System.nanoTime() - from) / 1_000_000
            withRenderer(StoredBookFiles(file), kind) { renderer ->
                withTimeout(90_000) { while (renderer.pages.value == 0 && renderer.failure.value == null) kotlinx.coroutines.delay(20) }
                val first = since(start)
                if (renderer.failure.value == null) renderer.opened()
                val times = (0 until minOf(renderer.pages.value, 30)).map { page -> val from = System.nanoTime(); renderer.page(page, 1080, true); since(from) }
                val memory = Debug.MemoryInfo().also(Debug::getMemoryInfo).totalPss / 1024
                Log.d("OriginalProof", "${file.name}: ${renderer.pages.value} pages, first ${first}ms, all ${since(start)}ms, page ${times.sorted().getOrNull(times.size / 2)}ms (most ${times.maxOrNull()}ms), app ${memory}MB, ${renderer.failure.value}")
            }
        }
    }
}
