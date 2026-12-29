package com.veritas.reader.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.background
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.veritas.reader.R
import com.veritas.reader.ui.VeritasMotion

/**
 * Where the reader came from, worked out from what they did (owner, 21 December 2026):
 *  - while Vern reads aloud, the place is the page being spoken, so any page away from it offers the way back;
 *  - otherwise the place is the last page they stayed on long enough to read, so a quick run of two or more pages
 *    away (a fling, the scrubber, a contents jump) offers the way back, while turning one page at a time does not.
 * [visiblePage] follows the finger, so the pill comes up while the reader is still swiping.
 * Returns the page index to go back to, or null when the reader is where they were.
 */
internal fun returnToPlaceTarget(playing: Boolean, visiblePage: Int, spokenPage: Int, restingPage: Int?): Int? = when {
    playing -> spokenPage.takeIf { it != visiblePage && it >= 0 }
    restingPage == null -> null
    else -> restingPage.takeIf { kotlin.math.abs(it - visiblePage) >= 2 }
}

/** How long a page must stay on screen before it counts as the reader's place. */
internal const val RestingPageMillis = 5_000L

/** One action over the page, above the dock: skip what is being read, or go on selecting. */
@Composable
internal fun ReaderPillButton(label: String, tag: String, onClick: () -> Unit) {
    Text(label, Modifier.shadow(6.dp, CircleShape).background(MaterialTheme.colorScheme.primaryContainer, CircleShape)
        .clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 14.dp).testTag(tag),
        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
}

/**
 * A small pill over the page, never a dialog: it does not stop the reader turning pages, and it goes away by itself
 * once they settle somewhere new.
 */
@Composable
internal fun ReturnToPlacePill(targetPageLabel: String?, pageColor: androidx.compose.ui.graphics.Color, modifier: Modifier = Modifier, onReturn: () -> Unit) {
    OnPageGlass(pageColor) {
        AnimatedVisibility(targetPageLabel != null, modifier,
            enter = fadeIn(VeritasMotion.effectsFast()) + scaleIn(VeritasMotion.spatialFast(), initialScale = .9f),
            exit = fadeOut(VeritasMotion.effectsFast()) + scaleOut(VeritasMotion.spatialFast(), targetScale = .9f)) {
            // Solid glass: sampling the page from inside it can make the page draw itself without end (see SelectionActionBar).
            androidx.compose.runtime.CompositionLocalProvider(com.veritas.reader.LocalVeritasBackdrop provides null) {
            val chrome = rememberDockChrome()
            val ink = MaterialTheme.colorScheme.onSurface
            Row(Modifier.clip(CircleShape).dockSurface(CircleShape, chrome).clickable(onClick = onReturn)
                .padding(horizontal = 16.dp, vertical = 9.dp).testTag("reader-return-to-place"),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.AutoMirrored.Filled.Undo, null, Modifier.size(18.dp), tint = ink)
                Text(menuString(R.string.reader_return_to_place, targetPageLabel.orEmpty()), style = MaterialTheme.typography.labelLarge, color = ink)
            }
            }
        }
    }
}
