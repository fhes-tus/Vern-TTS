package com.veritas.reader

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF
import com.tom_roush.pdfbox.contentstream.PDFGraphicsStreamEngine
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImage
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.text.PDFTextStripperByArea

/** [width] and [height] are the size of the picture in the file; [bitmap] can be smaller. */
internal data class PdfIllustration(val bitmap: Bitmap, val followingText: String?, val width: Int, val height: Int)

/** Use drawn image positions (including Form XObjects), not resource enumeration order. */
internal class PdfIllustrationExtractor(private val sourcePage: PDPage, private val longest: Int, private val only: Int?,
    private val draw: ((PdfLineBox) -> Bitmap?)?, columnLayout: () -> PdfColumnLayout?) : PDFGraphicsStreamEngine(sourcePage) {
    private val columns by lazy(columnLayout)
    val illustrations = mutableListOf<PdfIllustration>()
    private var found = 0
    private var point = PointF()
    override fun drawImage(image: PDImage) {
        if (found >= MOST || image.width < 80 || image.height < 80) return
        // Rotation/crop geometry needs its own transform; retain a bottom illustration
        // rather than inventing an inline anchor for these pages.
        val box = sourcePage.cropBox
        val matrix = graphicsState.currentTransformationMatrix
        val corners = listOf(matrix.transformPoint(0f, 0f), matrix.transformPoint(0f, 1f),
            matrix.transformPoint(1f, 0f), matrix.transformPoint(1f, 1f))
        val left = corners.minOf { it.x } - box.lowerLeftX
        val right = corners.maxOf { it.x } - box.lowerLeftX
        val bottom = box.upperRightY - corners.minOf { it.y }
        val top = box.upperRightY - corners.maxOf { it.y }
        if (right - left < 30f || bottom - top < 30f) return
        // A scan of the whole page under its own words is no illustration; small ones were always shown.
        if (right - left > box.width * .9f && bottom - top > box.height * .9f && image.width.toLong() * image.height > 4_000_000L) return
        if (found++ != (only ?: found - 1)) return
        val bitmap = decoded(image) ?: draw?.invoke(PdfLineBox(left, top, right, bottom)) ?: return
        illustrations.add(PdfIllustration(bitmap, followingText(left, right, bottom), image.width, image.height))
    }

    /** Null when it cannot be read, so that one such picture does not take the others of the page with it. */
    private fun decoded(image: PDImage): Bitmap? = try {
        val step = (maxOf(image.width, image.height) + longest - 1) / longest
        when {
            step <= 1 || image.suffix != "jpg" -> image.getImage(null, step.coerceAtLeast(1))
            // PDFBox leaves a JPEG packed and, asked to shrink it, takes the packed bytes for pixels. Android reads it instead, but not its mask.
            (image as? PDImageXObject)?.let { it.softMask != null || it.mask != null } == true -> null
            else -> {
                val size = DecodeSize.toFit(image.width, image.height, longest, longest)
                val read = image.createInputStream().use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = size.sample }) }
                if (read == null || read.width <= size.width) read
                else Bitmap.createScaledBitmap(read, size.width, size.height, true).also { read.recycle() }
            }
        }
    } catch (_: Exception) { null } catch (_: OutOfMemoryError) { null }

    /** The first line below, in the same column. */
    private fun followingText(left: Float, right: Float, bottom: Float): String? {
        val box = sourcePage.cropBox
        return if (sourcePage.rotation == 0 && bottom < box.height - 12f) {
            val columns = this.columns
            val center = (left + right) / 2f
            val regionLeft = if (columns != null && center >= columns.splitX) columns.splitX else 0f
            val regionRight = if (columns != null && center < columns.splitX) columns.splitX else box.width
            val stripper = PDFTextStripperByArea().apply {
                sortByPosition = true
                addRegion("after", RectF(regionLeft, bottom + 1f, regionRight, box.height))
            }
            stripper.extractRegions(sourcePage)
            stripper.getTextForRegion("after").lineSequence().map { it.trim() }.firstOrNull { it.length >= 12 }
        } else null
    }

    /** What is drawn with lines, not stored as a picture: [draw] cuts it out of the page. */
    private fun addDrawnFigures(words: List<PdfLineBox>, draw: (PdfLineBox) -> Bitmap?) {
        for (figure in PdfDrawnFigures.find(ink, words, sourcePage.cropBox.width, sourcePage.cropBox.height)) {
            if (found >= MOST) return
            if (found++ != (only ?: found - 1)) continue
            val bitmap = draw(figure) ?: continue
            illustrations.add(PdfIllustration(bitmap, followingText(figure.left, figure.right, figure.bottom),
                ((figure.right - figure.left) * 2).toInt(), ((figure.bottom - figure.top) * 2).toInt()))
        }
    }

    private val ink = mutableListOf<InkBox>()
    private var left = Float.MAX_VALUE; private var low = Float.MAX_VALUE; private var right = -Float.MAX_VALUE; private var high = -Float.MAX_VALUE
    private var ruled = true
    private var start = PointF()
    private fun reach(x: Float, y: Float) { left = minOf(left, x); right = maxOf(right, x); low = minOf(low, y); high = maxOf(high, y); point = PointF(x, y) }
    private fun forget() {
        if (clips && right >= left) graphicsState.intersectClippingPath(Path().apply { addRect(left, low, right, high, Path.Direction.CW) })
        clips = false; left = Float.MAX_VALUE; low = Float.MAX_VALUE; right = -Float.MAX_VALUE; high = -Float.MAX_VALUE; ruled = true
    }
    private var clips = false
    private fun drawn() {
        val box = sourcePage.cropBox
        // What a chart draws outside its window is not seen.
        val seen = graphicsState.currentClippingPath.bounds
        left = maxOf(left, seen.left.toFloat()); right = minOf(right, seen.right.toFloat())
        low = maxOf(low, seen.top.toFloat()); high = minOf(high, seen.bottom.toFloat())
        if (right >= left && high >= low && ink.size < MOST_PATHS) ink.add(InkBox(left - box.lowerLeftX, box.upperRightY - high, right - box.lowerLeftX, box.upperRightY - low, ruled))
        forget()
    }
    override fun appendRectangle(p0: PointF, p1: PointF, p2: PointF, p3: PointF) { for (p in listOf(p1, p2, p3, p0)) reach(p.x, p.y); start = p0 }
    override fun clip(windingRule: Path.FillType) { clips = true }
    override fun moveTo(x: Float, y: Float) { reach(x, y); start = PointF(x, y) }
    override fun lineTo(x: Float, y: Float) { if (kotlin.math.abs(x - point.x) > .5f && kotlin.math.abs(y - point.y) > .5f) ruled = false; reach(x, y) }
    override fun curveTo(x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) { ruled = false; reach(x1, y1); reach(x2, y2); reach(x3, y3) }
    override fun getCurrentPoint(): PointF = point
    override fun closePath() { point = start }
    override fun endPath() = forget()
    override fun strokePath() = drawn()
    override fun fillPath(windingRule: Path.FillType) = drawn()
    override fun fillAndStrokePath(windingRule: Path.FillType) = drawn()
    override fun shadingFill(shadingName: COSName) {}

    companion object {
        private const val MOST = 12
        private const val MOST_PATHS = 50_000

        /** The pictures of a page, at most [longest] pixels long, or only picture [only] of them. Drawn figures come last, when [draw] can cut them out; it also cuts out a picture that cannot be read. */
        fun extract(document: PDDocument, pageNumber: Int, longest: Int = 720, only: Int? = null, draw: ((PdfLineBox) -> Bitmap?)? = null): List<PdfIllustration> {
            val page = document.getPage(pageNumber - 1)
            val box = page.cropBox
            val probe by lazy { PdfLayoutProbeStripper.extract(document, pageNumber) }
            return PdfIllustrationExtractor(page, longest, only, draw.takeIf { page.rotation == 0 }) {
                if (page.rotation == 0) PdfColumnDetector.detect(probe.segments, box.width, box.height) else null
            }.apply {
                processPage(page)
                if (draw != null && page.rotation == 0 && ink.size >= 20)
                    addDrawnFigures(probe.segments.map { PdfLineBox(it.minX, it.y - it.height * 1.2f, it.maxX, it.y + it.height * .3f) }, draw)
            }.illustrations
        }
    }
}
