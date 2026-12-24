package com.veritas.reader

import android.graphics.Bitmap

/** Where a picture stands on its page, from 0 to 1. */
internal data class PictureBox(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    /** The place on a page shown turned clockwise by [degrees]. */
    fun turned(degrees: Int): PictureBox = when (Math.floorMod(degrees, 360)) {
        90 -> PictureBox(1 - bottom, left, 1 - top, right)
        180 -> PictureBox(1 - right, 1 - bottom, 1 - left, 1 - top)
        270 -> PictureBox(top, 1 - right, bottom, 1 - left)
        else -> this
    }
}

/** What a dark tone does to one page: turn it dark but for [pictures], or leave it whole. [dimmed]: a bright photo that fills the page. */
internal data class PageLook(val turned: Boolean, val pictures: List<PictureBox> = emptyList(), val dimmed: Boolean = false)

/**
 * Real pages in a dark tone (24 December 2026). Before, every colour of the page was inverted, its photos too. Now the paper goes
 * dark and the text light while colours keep their family, pictures keep their own colours, and a page that is dark already stays.
 */
internal object DarkPage {
    /** Pictures give a little light less, so that a white one does not glare at night. */
    val DIM = floatArrayOf(.88f, 0f, 0f, 0f, 0f, 0f, .88f, 0f, 0f, 0f, 0f, 0f, .88f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)

    /** White becomes [paper], black becomes [ink]; between them light and dark change places and the hue stays. */
    fun matrix(paper: Int, ink: Int): FloatArray {
        val light = floatArrayOf(.2126f, .7152f, .0722f)
        val out = FloatArray(20)
        for (row in 0..2) {
            val shift = 16 - row * 8
            val low = (paper shr shift and 255).toFloat(); val high = (ink shr shift and 255).toFloat()
            val scale = (high - low) / 255f
            // Inverting turns the hue half round; turning it back is 2 x lightness - colour.
            for (column in 0..2) out[row * 5 + column] = -scale * (2 * light[column] - if (row == column) 1f else 0f)
            out[row * 5 + 4] = high
        }
        out[18] = 1f
        return out
    }

    /** [page] is the drawn page; [pictures] what is known of its pictures. */
    fun look(page: Bitmap, pictures: List<PictureBox>): PageLook {
        val height = (page.height * WIDE / page.width.coerceAtLeast(1)).coerceIn(8, WIDE * 4)
        val small = Bitmap.createScaledBitmap(page, WIDE, height, true)
        val pixels = IntArray(WIDE * height)
        small.getPixels(pixels, 0, WIDE, 0, 0, WIDE, height)
        if (small !== page) small.recycle()
        return look(pixels, WIDE, height, pictures)
    }

    fun look(pixels: IntArray, width: Int, height: Int, pictures: List<PictureBox>): PageLook {
        val covered = BooleanArray(pixels.size)
        for (box in pictures) {
            val across = (box.left * width).toInt().coerceAtLeast(0) until kotlin.math.ceil(box.right * width - .01f).toInt().coerceAtMost(width)
            for (y in (box.top * height).toInt().coerceAtLeast(0) until kotlin.math.ceil(box.bottom * height - .01f).toInt().coerceAtMost(height))
                for (x in across) covered[y * width + x] = true
        }
        val whole = covered.count { it } >= covered.size * .9f
        val shades = pixels.filterIndexed { index, _ -> whole || !covered[index] }
        val middle = shades.map(::lightness).sorted().let { it.getOrElse(it.size / 2) { 1f } }
        if (middle < .35f) return PageLook(turned = false)
        // One picture for the whole page: a scan of paper is turned like paper, a photo or a cover is not.
        if (whole) return if (shades.count(::isPaper) >= shades.size * .55f) PageLook(turned = true) else PageLook(turned = false, dimmed = true)
        return PageLook(turned = true, join(pictures).filter { it.right - it.left >= .03f && it.bottom - it.top >= .02f })
    }

    private fun lightness(color: Int) = (.2126f * (color shr 16 and 255) + .7152f * (color shr 8 and 255) + .0722f * (color and 255)) / 255f

    private fun isPaper(color: Int): Boolean {
        val r = color shr 16 and 255; val g = color shr 8 and 255; val b = color and 255
        return lightness(color) > .6f && maxOf(r, g, b) - minOf(r, g, b) < 60
    }

    /** Some programs save one picture as many strips. */
    private fun join(boxes: List<PictureBox>): List<PictureBox> {
        fun near(a: Float, b: Float) = kotlin.math.abs(a - b) < .004f
        val joined = mutableListOf<PictureBox>()
        for (box in boxes.take(MOST).sortedWith(compareBy({ it.top }, { it.left }))) {
            val at = joined.indexOfLast { near(it.left, box.left) && near(it.right, box.right) && box.top <= it.bottom + .004f ||
                near(it.top, box.top) && near(it.bottom, box.bottom) && box.left <= it.right + .004f && it.left <= box.right + .004f }
            if (at < 0) joined.add(box) else joined[at] = joined[at].let {
                PictureBox(minOf(it.left, box.left), minOf(it.top, box.top), maxOf(it.right, box.right), maxOf(it.bottom, box.bottom))
            }
        }
        return joined
    }

    private const val WIDE = 48
    private const val MOST = 400
}
