package com.veritas.reader.ui.kit

import android.graphics.Bitmap
import android.graphics.Canvas
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap

/*
 * Soft shadows drawn once (owner's phone trace, 21 December 2026): Neumorphic and Liquid Glass cards drew their shadows
 * with Paint.setShadowLayer, which the GPU blurs again on every frame for every card; the Library spent about 20 ms a
 * frame rendering while scrolling (budget 11 ms at 90 Hz). Each shadow is now rasterised once, as an alpha-only mask,
 * and drawn as a picture tinted to its colour. Cards of the same size and shape share one mask.
 */
internal object ShadowMasks {
    private val cache = object : LruCache<String, ImageBitmap>(16 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height
    }

    /** The mask for [key], [width] × [height] pixels, drawn by [draw] onto an empty alpha canvas the first time. */
    fun get(key: String, width: Int, height: Int, draw: (Canvas) -> Unit): ImageBitmap {
        val full = "$key|$width×$height"
        cache.get(full)?.let { return it }
        val bitmap = Bitmap.createBitmap(width.coerceAtLeast(1), height.coerceAtLeast(1), Bitmap.Config.ALPHA_8)
        draw(Canvas(bitmap))
        bitmap.prepareToDraw()
        return bitmap.asImageBitmap().also { cache.put(full, it) }
    }
}
