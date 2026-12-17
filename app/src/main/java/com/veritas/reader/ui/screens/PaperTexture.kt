package com.veritas.reader.ui.screens

import android.graphics.Bitmap
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import com.veritas.reader.PaperToneMode
import kotlin.random.Random

/*
 * Aged paper: the look of an old book leaf drawn under the text.
 *  - fibre grain: a 256 px noise tile, generated once and repeated (cheap to draw);
 *  - foxing: a few soft brown spots at fixed positions so pages don't shimmer;
 *  - edge burn: the margins darken like handled, oxidised paper.
 * Other tones draw nothing here.
 */
internal fun Modifier.paperTexture(tone: PaperToneMode, pageEdges: Boolean = true): Modifier =
    if (tone != PaperToneMode.AGED_PAPER) this else drawBehind {
        drawRect(grainBrush)
        val w = size.width
        val h = size.height
        if (pageEdges) foxing.forEach { (fx, fy, fr) ->
            val center = Offset(w * fx, h * fy)
            val radius = minOf(w, h) * fr
            drawCircle(
                Brush.radialGradient(
                    listOf(Color(0x1E8A5A2B), Color(0x0A8A5A2B), Color.Transparent),
                    center = center,
                    radius = radius
                ),
                radius = radius,
                center = center
            )
        }
        if (pageEdges) drawRect(
            Brush.radialGradient(
                0.55f to Color.Transparent,
                1f to Color(0x2E6B4A22),
                center = Offset(w / 2f, h / 2f),
                radius = maxOf(w, h) * 0.75f
            )
        )
    }

// x, y, radius as fractions of the page.
private val foxing = listOf(
    Triple(0.12f, 0.08f, 0.10f),
    Triple(0.88f, 0.22f, 0.07f),
    Triple(0.78f, 0.86f, 0.12f),
    Triple(0.18f, 0.72f, 0.06f),
    Triple(0.52f, 0.95f, 0.08f)
)

private val grainBrush: ShaderBrush by lazy {
    val size = 256
    val random = Random(1847)
    val pixels = IntArray(size * size) {
        // Mostly transparent; sparse light and dark fibres at low alpha.
        val r = random.nextFloat()
        when {
            r < 0.10f -> android.graphics.Color.argb(16 + random.nextInt(18), 92, 64, 30)
            r < 0.16f -> android.graphics.Color.argb(14 + random.nextInt(14), 255, 248, 230)
            else -> 0
        }
    }
    val bitmap = Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
    ShaderBrush(ImageShader(bitmap.asImageBitmap(), TileMode.Repeated, TileMode.Repeated))
}
