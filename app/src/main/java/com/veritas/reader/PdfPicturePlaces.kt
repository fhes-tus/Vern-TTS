package com.veritas.reader

import android.graphics.Path
import android.graphics.PointF
import com.tom_roush.pdfbox.contentstream.PDFGraphicsStreamEngine
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImage
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject

/** Where the pictures of a PDF page are, as the page is shown. The pictures themselves are not read. */
internal class PdfPicturePlaces private constructor(private val page: PDPage) : PDFGraphicsStreamEngine(page) {
    private val found = mutableListOf<PictureBox>()
    private val path = Path()
    private var clips = false
    private var point = PointF()

    override fun drawImage(image: PDImage) {
        // A stencil is ink in the shape of letters; a faint picture is a watermark behind the text.
        if (image.isStencil || found.size >= MOST || graphicsState.nonStrokeAlphaConstant < .5) return
        val seen = seenPart(image)
        val matrix = graphicsState.currentTransformationMatrix
        val corners = listOf(seen.left to seen.top, seen.right to seen.top, seen.left to seen.bottom, seen.right to seen.bottom)
            .map { (x, y) -> matrix.transformPoint(x, 1 - y) }
        val clip = graphicsState.currentClippingPath.bounds
        val box = page.cropBox
        fun across(x: Float) = ((x - box.lowerLeftX) / box.width).coerceIn(0f, 1f)
        fun down(y: Float) = ((box.upperRightY - y) / box.height).coerceIn(0f, 1f)
        val place = PictureBox(across(maxOf(corners.minOf { it.x }, clip.left.toFloat())), down(minOf(corners.maxOf { it.y }, clip.bottom.toFloat())),
            across(minOf(corners.maxOf { it.x }, clip.right.toFloat())), down(maxOf(corners.minOf { it.y }, clip.top.toFloat())))
        if (place.right > place.left && place.bottom > place.top) found.add(place.turned(page.rotation))
    }

    /** The part of a picture that is not see-through: some have wide empty edges that lie over the text. */
    private fun seenPart(image: PDImage): PictureBox {
        val all = PictureBox(0f, 0f, 1f, 1f)
        val mask = (image as? PDImageXObject)?.let { runCatching { it.softMask }.getOrNull() } ?: return all
        if (mask.width.toLong() * mask.height > 16_000_000L) return all
        return runCatching {
            val small = mask.getImage(null, ((maxOf(mask.width, mask.height) + 255) / 256).coerceAtLeast(1)) ?: return all
            val wide = small.width; val tall = small.height
            val pixels = IntArray(wide * tall)
            small.getPixels(pixels, 0, wide, 0, 0, wide, tall)
            small.recycle()
            var left = wide; var top = tall; var right = -1; var bottom = -1
            pixels.forEachIndexed { index, color ->
                if (color shr 8 and 255 > 24) {
                    val x = index % wide; val y = index / wide
                    left = minOf(left, x); right = maxOf(right, x); top = minOf(top, y); bottom = maxOf(bottom, y)
                }
            }
            if (right < 0) PictureBox(0f, 0f, 0f, 0f)
            else PictureBox(left.toFloat() / wide, top.toFloat() / tall, (right + 1f) / wide, (bottom + 1f) / tall)
        }.getOrDefault(all)
    }

    override fun appendRectangle(p0: PointF, p1: PointF, p2: PointF, p3: PointF) {
        path.moveTo(p0.x, p0.y); path.lineTo(p1.x, p1.y); path.lineTo(p2.x, p2.y); path.lineTo(p3.x, p3.y); path.close()
        point = p0
    }
    override fun clip(windingRule: Path.FillType) { clips = true; path.fillType = windingRule }
    override fun moveTo(x: Float, y: Float) { path.moveTo(x, y); point = PointF(x, y) }
    override fun lineTo(x: Float, y: Float) { path.lineTo(x, y); point = PointF(x, y) }
    override fun curveTo(x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) { path.cubicTo(x1, y1, x2, y2, x3, y3); point = PointF(x3, y3) }
    override fun getCurrentPoint(): PointF = point
    override fun closePath() = path.close()
    override fun endPath() {
        if (clips) graphicsState.intersectClippingPath(Path(path))
        clips = false
        path.reset()
    }
    override fun strokePath() = endPath()
    override fun fillPath(windingRule: Path.FillType) = endPath()
    override fun fillAndStrokePath(windingRule: Path.FillType) = endPath()
    override fun shadingFill(shadingName: COSName) {}
    // The letters are of no interest here, and their fonts take long to read.
    override fun showTextString(string: ByteArray) {}
    override fun showTextStrings(array: com.tom_roush.pdfbox.cos.COSArray) {}

    companion object {
        private const val MOST = 400

        fun of(page: PDPage): List<PictureBox> = PdfPicturePlaces(page).apply { processPage(page) }.found
    }
}
