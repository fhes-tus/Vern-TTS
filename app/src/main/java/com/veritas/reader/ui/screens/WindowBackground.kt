package com.veritas.reader.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.toSize

/** Where a still part of the screen stands in its window. */
internal class WindowPlace {
    var at by mutableStateOf(Offset.Zero)
    var window by mutableStateOf(Size.Zero)
}

internal fun Modifier.tracksPlace(place: WindowPlace): Modifier = onGloballyPositioned {
    place.at = it.positionInRoot()
    place.window = it.findRootCoordinates().size.toSize()
}

/** The window's background as seen through this part of it. Drawn at the part's own size, it left a seam beside the rail. */
internal fun Modifier.windowBackground(brush: Brush, place: WindowPlace): Modifier = drawBehind {
    if (place.window.isEmpty()) return@drawBehind drawRect(brush)
    // A gradient is sized by the drawing area, not by drawRect's size, so the area itself is widened to the window.
    clipRect {
        inset(-place.at.x, -place.at.y, place.at.x + size.width - place.window.width, place.at.y + size.height - place.window.height) { drawRect(brush) }
    }
}
