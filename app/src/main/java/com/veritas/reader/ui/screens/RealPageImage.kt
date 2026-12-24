package com.veritas.reader.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.veritas.reader.DarkPage
import com.veritas.reader.PageLook
import com.veritas.reader.PictureBox
import kotlin.math.roundToInt

private val Dim = ColorFilter.colorMatrix(ColorMatrix(DarkPage.DIM))

/** A drawn page in the tone of the reader. [pictures] is null in light tones, where [colorFilter] colours the whole page. */
@Composable
internal fun RealPageImage(bitmap: Bitmap, description: String?, colorFilter: ColorFilter?, pictures: List<PictureBox>?, modifier: Modifier = Modifier) {
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    val look = remember(bitmap, pictures) { pictures?.let { DarkPage.look(bitmap, it) } ?: PageLook(turned = true) }
    val own = if (look.pictures.isEmpty()) Modifier else Modifier.drawWithContent {
        drawContent()
        val scale = minOf(size.width / image.width, size.height / image.height)
        val shown = IntSize((image.width * scale).roundToInt(), (image.height * scale).roundToInt())
        val at = IntOffset(((size.width - shown.width) / 2).roundToInt(), ((size.height - shown.height) / 2).roundToInt())
        val places = Path().apply {
            for (box in look.pictures) addRect(Rect(at.x + box.left * shown.width, at.y + box.top * shown.height, at.x + box.right * shown.width, at.y + box.bottom * shown.height))
        }
        clipPath(places) { drawImage(image, dstOffset = at, dstSize = shown, colorFilter = Dim) }
    }
    Image(image, description, modifier.then(own), contentScale = ContentScale.Fit,
        colorFilter = if (look.turned) colorFilter else if (look.dimmed) Dim else null)
}
