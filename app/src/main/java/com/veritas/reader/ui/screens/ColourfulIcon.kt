package com.veritas.reader.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.veritas.reader.VeritasPackStyle
import com.veritas.reader.ui.kit.VernMaterial

/** The settings page's six icon colours, light and dark (owner, 15 December 2026). */
internal val VernIconHues = listOf(0xFF1A5FD0, 0xFF7A4BE0, 0xFF0D8578, 0xFFC2336B, 0xFFC95F12, 0xFF23823F).map { Color(it) }
internal val VernIconHuesDark = listOf(0xFF6FA3FF, 0xFFB79BFF, 0xFF5FD0C2, 0xFFFF8DB5, 0xFFFFB070, 0xFF7FD898).map { Color(it) }

/** One of the icon colours for [index], for the page in view. */
@Composable
internal fun vernIconHue(index: Int): Color {
    val hues = if (MaterialTheme.colorScheme.background.luminance() > .5f) VernIconHues else VernIconHuesDark
    return hues[Math.floorMod(index, hues.size)]
}

/**
 * The colourful icon of Settings, for any row or action (16 December 2026): a soft tile of its colour with the
 * icon in it; One UI draws the icon bare; High Contrast keeps the theme's own colours.
 */
@Composable
internal fun ColourfulIcon(painter: Painter, hueIndex: Int, modifier: Modifier = Modifier, tile: Dp = 40.dp, glyph: Dp = 22.dp) {
    val hue = vernIconHue(hueIndex)
    when {
        VernMaterial.highContrast -> Box(modifier.size(tile).background(MaterialTheme.colorScheme.primaryContainer, VeritasPackStyle.compactShape()), Alignment.Center) {
            Icon(painter, null, Modifier.size(glyph), tint = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        VeritasPackStyle.currentPackId() == "one_ui" -> Box(modifier.size(tile), Alignment.Center) {
            Icon(painter, null, Modifier.size(glyph + 4.dp), tint = hue)
        }
        else -> Box(modifier.size(tile).background(hue.copy(alpha = .16f), VeritasPackStyle.compactShape()), Alignment.Center) {
            Icon(painter, null, Modifier.size(glyph), tint = hue)
        }
    }
}

@Composable
internal fun ColourfulIcon(icon: ImageVector, hueIndex: Int, modifier: Modifier = Modifier, tile: Dp = 40.dp, glyph: Dp = 22.dp) =
    ColourfulIcon(rememberVectorPainter(icon), hueIndex, modifier, tile, glyph)
