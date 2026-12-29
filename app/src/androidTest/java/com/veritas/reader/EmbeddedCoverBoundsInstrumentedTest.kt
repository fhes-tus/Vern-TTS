package com.veritas.reader

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Covers embedded in office and EPUB archives follow the same bounds as photo covers. */
class EmbeddedCoverBoundsInstrumentedTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun png(color: Int) = ByteArrayOutputStream().also { output ->
        val original = Bitmap.createBitmap(2400, 1600, Bitmap.Config.ARGB_8888)
        try {
            original.eraseColor(color)
            assertTrue(original.compress(Bitmap.CompressFormat.PNG, 100, output))
        } finally { original.recycle() }
    }.toByteArray()

    @Test fun anEmptyWhiteThumbnailIsNotACover() {
        withArchive("white.pptx", "ppt/presentation.xml" to "<p:presentation/>".toByteArray(),
            "docProps/thumbnail.png" to png(Color.WHITE)) { file, id ->
            assertNull(CoverExtractor.extractCoverFromFile(context, id, file))
        }
        withArchive("white.docx", "word/document.xml" to "<w:document/>".toByteArray(),
            "docProps/thumbnail.png" to png(Color.WHITE), "word/media/image1.png" to png(Color.BLUE)) { file, id ->
            assertEquals("$id.cover.webp", CoverExtractor.extractCoverFromFile(context, id, file))
        }
    }

    @Test fun largeDocxThumbnailIsDownscaledLikePhotoCovers() {
        val png = png(Color.BLUE)
        withArchive("large-thumbnail.docx", "word/document.xml" to "<w:document/>".toByteArray(),
            "docProps/thumbnail.png" to png) { file, id ->
            assertEquals("$id.cover.webp", CoverExtractor.extractCoverFromFile(context, id, file))
            val decoded = requireNotNull(BitmapFactory.decodeFile(File(CoverExtractor.coversDir(context), "$id.cover.webp").path))
            try {
                assertEquals(600, decoded.width)
                assertEquals(400, decoded.height)
            } finally { decoded.recycle() }
        }
    }

    @Test fun compressedBombThumbnailsAreRefusedWithoutACover() {
        // 17 MiB of zeros deflates to a few KiB but exceeds the 16 MiB per-entry budget.
        val bomb = ByteArray(17 * 1024 * 1024)
        withArchive("bomb.docx", "word/document.xml" to "<w:document/>".toByteArray(),
            "docProps/thumbnail.jpeg" to bomb) { file, id ->
            assertNull(CoverExtractor.extractCoverFromFile(context, id, file))
            assertNull(CoverExtractor.coverFile(context, id))
        }
        withArchive("bomb.pptx", "ppt/presentation.xml" to "<p:presentation/>".toByteArray(),
            "docProps/thumbnail.jpeg" to bomb) { file, id ->
            assertNull(CoverExtractor.extractCoverFromFile(context, id, file))
            assertNull(CoverExtractor.coverFile(context, id))
        }
        val container = """<container><rootfiles><rootfile full-path="content.opf"/></rootfiles></container>"""
        withArchive("bomb.epub", "META-INF/container.xml" to container.toByteArray(),
            "content.opf" to "<package/>".toByteArray(), "cover.jpg" to bomb) { file, id ->
            assertNull(CoverExtractor.extractEpubCover(context, id, Uri.fromFile(file)))
            assertNull(CoverExtractor.coverFile(context, id))
        }
    }

    private fun withArchive(name: String, vararg entries: Pair<String, ByteArray>, check: (File, String) -> Unit) {
        val id = "embedded-cover-bounds-$name"
        val file = File(context.cacheDir, "embedded-cover-bounds/$name").apply { parentFile!!.mkdirs() }
        try {
            ZipOutputStream(file.outputStream()).use { zip ->
                entries.forEach { (entry, bytes) -> zip.putNextEntry(ZipEntry(entry)); zip.write(bytes); zip.closeEntry() }
            }
            check(file, id)
        } finally {
            file.delete()
            CoverExtractor.deleteCover(context, id)
        }
    }
}
