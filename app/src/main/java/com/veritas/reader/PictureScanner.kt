package com.veritas.reader

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import com.google.mlkit.vision.common.InputImage
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File

/** Text recognition on slides and pages that are pictures of their text. */
internal object PictureScanner {
    private const val WIDTH = 1_600
    private const val TALLEST = 3_200

    /** One recognition of a whole picture or slide. */
    suspend fun seen(bitmap: Bitmap): List<SeenLine> = DocumentExtractor.recognizeText(InputImage.fromBitmap(bitmap, 0)).textBlocks.flatMap { it.lines }.mapNotNull { line ->
        line.boundingBox?.let { box ->
            SeenLine(line.text, SlideBox(box.left.toFloat() / bitmap.width, box.top.toFloat() / bitmap.height,
                box.right.toFloat() / bitmap.width, box.bottom.toFloat() / bitmap.height), line.confidence)
        }
    }

    /**
     * Draws [pictures] where they stand on one white page and reads that page once. [aspectRatio] is width over height;
     * null takes the shape of the one picture given.
     */
    suspend fun scan(pictures: List<PlacedPicture>, aspectRatio: Float?, load: (String) -> ByteArray?): List<SeenLine> {
        val shape = aspectRatio ?: pictures.firstOrNull()?.let { load(it.path) }?.let(::size)?.let { it.first.toFloat() / it.second } ?: return emptyList()
        val page = Bitmap.createBitmap(WIDTH, (WIDTH / shape).toInt().coerceIn(1, TALLEST), Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(page).apply { drawColor(Color.WHITE) }
            var drawn = false
            for (picture in pictures) {
                currentCoroutineContext().ensureActive()
                // One picture in memory at a time. One that is damaged or too large does not stop the others.
                val bitmap = runCatching { load(picture.path) }.getOrNull()?.let { decode(it, picture) } ?: continue
                val crop = picture.crop
                val from = Rect((crop.left * bitmap.width).toInt(), (crop.top * bitmap.height).toInt(), (crop.right * bitmap.width).toInt(), (crop.bottom * bitmap.height).toInt())
                val box = picture.box
                canvas.drawBitmap(bitmap, from, RectF(box.left * page.width, box.top * page.height, box.right * page.width, box.bottom * page.height), Paint(Paint.FILTER_BITMAP_FLAG))
                bitmap.recycle()
                drawn = true
            }
            return if (drawn) seen(page) else emptyList()
        } finally { page.recycle() }
    }

    private fun size(bytes: ByteArray): Pair<Int, Int>? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        return if (bounds.outWidth > 0 && bounds.outHeight > 0) bounds.outWidth to bounds.outHeight else null
    }

    /** No larger than the page needs. */
    private fun decode(bytes: ByteArray, picture: PlacedPicture): Bitmap? {
        val (width, _) = size(bytes) ?: return null
        val needed = (picture.box.width * WIDTH / picture.crop.width.coerceAtLeast(.01f)).coerceAtLeast(1f)
        val options = BitmapFactory.Options().apply { inSampleSize = 1; while (width / (inSampleSize * 2) >= needed) inSampleSize *= 2 }
        return runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) }.getOrNull()
    }

    /** What to scan: [key] names it within the file. */
    class Job(val key: String, val page: Int, val pictures: List<PlacedPicture>, val aspectRatio: Float?)

    /**
     * Scans the jobs of [file] one by one. Each result is kept until the whole file is done, so an import that was stopped
     * goes on where it was. [onProgress] gets the number done. A page that cannot be
     * read, as on a phone without Google's text recognition, has no words: it does not cost the reader the document.
     */
    suspend fun scanAll(cache: File, file: File, jobs: List<Job>, onProgress: suspend (Int, Int) -> Unit, read: suspend (Job) -> List<SeenLine>): Map<String, List<SeenLine>> {
        if (jobs.isEmpty()) return emptyMap()
        val checksum = java.util.zip.CRC32().also { sum -> file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) { val count = input.read(buffer); if (count < 0) break; sum.update(buffer, 0, count) }
        } }
        val kept = File(cache, "ocr_${file.length()}_${checksum.value}").apply { mkdirs() }
        val found = jobs.withIndex().associate { (done, job) ->
            currentCoroutineContext().ensureActive()
            onProgress(done, jobs.size)
            val stored = File(kept, "page_${job.key}.txt")
            job.key to if (stored.exists()) PictureText.read(stored.readText()) else
                runCatchingCancellable { read(job) }.getOrNull()?.also { stored.writeText(PictureText.write(it)) }.orEmpty()
        }
        kept.deleteRecursively()
        return found
    }
}
