package com.veritas.reader

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.view.View
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import androidx.pdf.PdfPoint
import androidx.pdf.view.PdfView

/**
 * Holds the PDF viewer and gives it a dark tone: everything is drawn through the tone's colours, then the pictures (and pages
 * that are dark already) are drawn once more in their own. Light tones stay a paint on the layer.
 */
internal class PdfPaperLayout(context: Context) : FrameLayout(context) {
    var pdf: PdfView? = null
        set(value) { field = value; invalidate() }
    /** The size of a page in points, once the viewer knows it. */
    var pageSize: (Int) -> Pair<Float, Float>? = { null }
    private val looks = HashMap<Int, PageLook>()
    private var dark: Paint? = null
    private val dim = Paint().apply { colorFilter = ColorMatrixColorFilter(DarkPage.DIM) }
    private val dimmed = Path()
    private val plain = Path()
    private val moved = Rect()

    // The viewer draws itself without asking its parent, and the pictures must move with it.
    private val follow = ViewTreeObserver.OnPreDrawListener { if (dark != null && pdf?.isDirty == true) invalidate(); true }

    fun light(paint: Paint?) {
        dark = null
        setLayerType(if (paint == null) View.LAYER_TYPE_NONE else View.LAYER_TYPE_HARDWARE, paint)
        invalidate()
    }

    fun dark(paper: Int, ink: Int) {
        dark = Paint().apply { colorFilter = ColorMatrixColorFilter(DarkPage.matrix(paper, ink)) }
        setLayerType(View.LAYER_TYPE_NONE, null)
        invalidate()
    }

    val isDark: Boolean get() = dark != null
    fun knows(page: Int) = page in looks
    fun look(page: Int, look: PageLook) { looks[page] = look; invalidate() }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); viewTreeObserver.addOnPreDrawListener(follow) }
    override fun onDetachedFromWindow() { viewTreeObserver.removeOnPreDrawListener(follow); super.onDetachedFromWindow() }

    override fun dispatchDraw(canvas: Canvas) {
        val paint = dark ?: return super.dispatchDraw(canvas)
        layer(canvas, paint) { canvas.drawColor(Color.WHITE); super.dispatchDraw(canvas) }
        // After the first drawing: the viewer moves its page while it draws, during a fling.
        findPlaces()
        for ((places, own) in listOf(dimmed to dim, plain to null)) if (!places.isEmpty) {
            val all = canvas.save()
            canvas.clipPath(places)
            if (own == null) super.dispatchDraw(canvas) else layer(canvas, own) { super.dispatchDraw(canvas) }
            canvas.restoreToCount(all)
        }
    }

    private inline fun layer(canvas: Canvas, paint: Paint, draw: () -> Unit) {
        val layer = canvas.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), paint)
        draw()
        canvas.restoreToCount(layer)
    }

    private fun findPlaces() {
        dimmed.rewind(); plain.rewind()
        val view = pdf ?: return
        if (view.pdfDocument == null) return
        // Android takes off the scroll of the viewer here, and the viewer has taken it off its points already.
        moved.set(view.scrollX, view.scrollY, view.scrollX, view.scrollY)
        runCatching { offsetDescendantRectToMyCoords(view, moved) }.onFailure { return }
        val first = view.firstVisiblePage
        for (page in first..first + view.visiblePagesCount) {
            val look = looks[page] ?: continue
            val size = pageSize(page) ?: continue
            val start = view.pdfToViewPoint(PdfPoint(page, 0f, 0f)) ?: continue
            val end = view.pdfToViewPoint(PdfPoint(page, size.first, size.second)) ?: continue
            fun Path.add(box: PictureBox) = addRect(moved.left + start.x + box.left * (end.x - start.x), moved.top + start.y + box.top * (end.y - start.y),
                moved.left + start.x + box.right * (end.x - start.x), moved.top + start.y + box.bottom * (end.y - start.y), Path.Direction.CW)
            if (look.turned) look.pictures.forEach { dimmed.add(it) } else (if (look.dimmed) dimmed else plain).add(PictureBox(0f, 0f, 1f, 1f))
        }
    }
}
