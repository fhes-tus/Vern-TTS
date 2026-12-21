package com.veritas.reader.ui.screens

import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.material3.MaterialTheme
import com.veritas.reader.PaperToneMode
import com.veritas.reader.R

/*
 * Aged paper: a real paper surface under the text (owner, 21 December 2026, after Librera's paper backgrounds).
 *
 * res/drawable-nodpi/vern_aged_paper.webp is a grey map of how much light the leaf gives back: fibre grain from
 * ambientCG's Paper001 photograph (CC0), with yellowed mottling, foxing spots and faint tide marks made for Vern
 * (the script is in progress.md, 21 December 2026). It is stretched over the whole page, as a printed page is one
 * sheet, so it never shows a repeat.
 *  - By day it darkens the page colour where the paper is stained (multiply), so the page tone stays the tone chosen.
 *  - At night the page is dark brown, and the same map lifts the cleaner parts a little, so the leaf still reads as
 *    old paper instead of a flat dark rectangle.
 * The margins darken a little more, as handled, oxidised paper does. Other tones draw nothing here.
 */
@Composable
internal fun Modifier.paperTexture(tone: PaperToneMode, pageEdges: Boolean = true): Modifier {
    if (tone != PaperToneMode.AGED_PAPER) return this
    val image = agedPaperImage(LocalContext.current)
    val night = MaterialTheme.colorScheme.background.luminance() < .4f
    return drawBehind {
        val w = size.width.toInt().coerceAtLeast(1)
        val h = size.height.toInt().coerceAtLeast(1)
        if (night) drawImage(image, srcOffset = IntOffset.Zero, srcSize = IntSize(image.width, image.height),
            dstOffset = IntOffset.Zero, dstSize = IntSize(w, h), colorFilter = NightLift, filterQuality = FilterQuality.Medium)
        else drawImage(image, srcOffset = IntOffset.Zero, srcSize = IntSize(image.width, image.height),
            dstOffset = IntOffset.Zero, dstSize = IntSize(w, h), blendMode = BlendMode.Multiply, filterQuality = FilterQuality.Medium)
        if (pageEdges) drawRect(
            Brush.radialGradient(
                0.55f to Color.Transparent,
                1f to if (night) Color(0x40000000) else Color(0x2E6B4A22),
                center = Offset(size.width / 2f, size.height / 2f),
                radius = maxOf(size.width, size.height) * 0.75f
            )
        )
    }
}

/**
 * The same paper over a page that is a picture with its own white ground (a PDF page, an EPUB chapter drawn as a
 * page): multiplied over it, so the print sits in the paper. By day only; at night those pages keep their tint.
 */
@Composable
internal fun Modifier.paperTextureOver(tone: PaperToneMode): Modifier {
    if (tone != PaperToneMode.AGED_PAPER || MaterialTheme.colorScheme.background.luminance() < .4f) return this
    val image = agedPaperImage(LocalContext.current)
    return drawWithContent {
        drawContent()
        drawImage(image, srcOffset = IntOffset.Zero, srcSize = IntSize(image.width, image.height), dstOffset = IntOffset.Zero,
            dstSize = IntSize(size.width.toInt().coerceAtLeast(1), size.height.toInt().coerceAtLeast(1)),
            blendMode = BlendMode.Multiply, filterQuality = FilterQuality.Medium)
    }
}

/** At night: the grey map as warm light whose strength follows how clean the paper is there (0 to about 12 %). */
private val NightLift = ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(
    0f, 0f, 0f, 0f, 222f,
    0f, 0f, 0f, 0f, 204f,
    0f, 0f, 0f, 0f, 170f,
    .40f, 0f, 0f, 0f, -71f
)))

@Volatile private var agedPaper: ImageBitmap? = null

private fun agedPaperImage(context: android.content.Context): ImageBitmap =
    agedPaper ?: synchronized(PaperToneMode::class) {
        agedPaper ?: BitmapFactory.decodeResource(context.resources, R.drawable.vern_aged_paper)
            .asImageBitmap().also { agedPaper = it }
    }
