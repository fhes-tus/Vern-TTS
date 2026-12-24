package com.veritas.reader

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Text recognition on made-up decks and Word files whose pages are pictures. */
@RunWith(AndroidJUnit4::class)
class PicturePagesInstrumentedTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun drawn(width: Int, height: Int, draw: (Canvas, Paint) -> Unit): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        draw(Canvas(bitmap).apply { drawColor(Color.WHITE) }, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK })
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it); bitmap.recycle() }.toByteArray()
    }
    private fun slide(title: String, lines: List<String>) = drawn(1280, 720) { canvas, paint ->
        paint.textSize = 72f; canvas.drawText(title, 80f, 120f, paint)
        paint.textSize = 36f; lines.forEachIndexed { index, line -> canvas.drawText(line, 80f, 260f + index * 90f, paint) }
    }
    private fun file(name: String, parts: Map<String, ByteArray>) = File(context.cacheDir, name).also { file ->
        ZipOutputStream(file.outputStream()).use { zip -> parts.forEach { (path, bytes) -> zip.putNextEntry(ZipEntry(path)); zip.write(bytes); zip.closeEntry() } }
    }
    private fun deck(name: String, slides: List<List<Pair<ByteArray, String>>>): File {
        val parts = linkedMapOf("ppt/presentation.xml" to """<p:presentation><p:sldSz cx="1280" cy="720"/></p:presentation>""".toByteArray())
        slides.forEachIndexed { index, pictures ->
            val n = index + 1
            parts["ppt/slides/slide$n.xml"] = ("""<p:sld xmlns:p="p" xmlns:a="a" xmlns:r="r"><p:cSld><p:spTree>""" + pictures.mapIndexed { i, (_, place) ->
                """<p:pic><p:blipFill><a:blip r:embed="r$i"/></p:blipFill><p:spPr><a:xfrm>$place</a:xfrm></p:spPr></p:pic>""" }.joinToString("") + "</p:spTree></p:cSld></p:sld>").toByteArray()
            parts["ppt/slides/_rels/slide$n.xml.rels"] = ("<Relationships>" + pictures.indices.joinToString("") { """<Relationship Id="r$it" Target="../media/s${n}_$it.png"/>""" } + "</Relationships>").toByteArray()
            pictures.forEachIndexed { i, (bytes, _) -> parts["ppt/media/s${n}_$i.png"] = bytes }
        }
        return file(name, parts)
    }
    private val whole = """<a:off x="0" y="0"/><a:ext cx="1280" cy="720"/>"""
    private fun ready() = runBlocking {
        // The recogniser comes with Google Play services and may not have been fetched yet.
        val blank = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        assumeTrue("text recognition is not ready", runCatching { PictureScanner.seen(blank) }.isSuccess)
    }

    @Test fun aDeckOfPicturesReadsLikeATypedOne() = runBlocking<Unit> {
        ready()
        val strips = slide("Cooling the milk", listOf("Keep it below four degrees", "Warm it before use")).let { png ->
            val all = android.graphics.BitmapFactory.decodeByteArray(png, 0, png.size)
            (0 until 6).map { i ->
                val strip = Bitmap.createBitmap(all, 0, i * 120, 1280, 120)
                ByteArrayOutputStream().also { strip.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray() to """<a:off x="0" y="${i * 120}"/><a:ext cx="1280" cy="120"/>"""
            }
        }
        val file = deck("picture-deck.pptx", listOf(listOf(slide("Heat Pumps", listOf("Heat moves from cold to warm", "It needs work")) to whole), strips))
        try {
            val steps = mutableListOf<Int>()
            val result = DocumentExtractor.extract(context, Uri.fromFile(file), "Deck", onProgress = { done, total -> steps += done; assertEquals(2, total) })
            val pages = result.text.split("[[VERITAS_PAGE:").drop(1).map { it.replace(Regex("""\[\[VERITAS_IMAGE:\d+]]"""), "").lines().drop(1).map(String::trim).filter(String::isNotEmpty) }
            assertEquals(listOf(listOf("Heat Pumps", "Heat moves from cold to warm", "It needs work"), listOf("Cooling the milk", "Keep it below four degrees", "Warm it before use")), pages)
            assertEquals(listOf(0, 1), steps)
            assertEquals(2, result.picturePages)
        } finally { file.delete() }
    }

    @Test fun aStoppedImportGoesOnWhereItWas() = runBlocking<Unit> {
        ready()
        val file = deck("stopped.pptx", listOf("One", "Two", "Three").map { listOf(slide("Slide $it", listOf("Some words of slide $it")) to whole) })
        try {
            runCatching { DocumentExtractor.extract(context, Uri.fromFile(file), "Deck", onProgress = { done, _ -> if (done == 2) throw CancellationException("stopped") }) }
            val kept = context.cacheDir.listFiles { found -> found.name.startsWith("ocr_${file.length()}_") }.orEmpty().single()
            assertEquals(2, kept.list()?.size)
            assertTrue(DocumentExtractor.extract(context, Uri.fromFile(file), "Deck").text.contains("Slide Three"))
            assertTrue("nothing is left behind", !kept.exists())
        } finally { file.delete() }
    }

    @Test fun aScannedWordPageIsRead() = runBlocking<Unit> {
        ready()
        val file = file("scan.docx", mapOf("word/document.xml" to """<w:document xmlns:w="w" xmlns:a="a" xmlns:r="r"><w:body><w:p><w:r><w:drawing><a:blip r:embed="r1"/></w:drawing></w:r></w:p></w:body></w:document>""".toByteArray(),
            "word/_rels/document.xml.rels" to """<Relationships><Relationship Id="r1" Target="media/1.png"/></Relationships>""".toByteArray(),
            "word/media/1.png" to slide("Minutes of the meeting", listOf("Everyone was there"))))
        try {
            val result = DocumentExtractor.extract(context, Uri.fromFile(file), "Scan")
            assertTrue(result.text, result.text.contains("[[VERITAS_IMAGE:0]]\n\n## Minutes of the meeting\n\nEveryone was there"))
        } finally { file.delete() }
    }
}
