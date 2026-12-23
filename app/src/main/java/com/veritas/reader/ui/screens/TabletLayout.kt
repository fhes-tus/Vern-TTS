package com.veritas.reader.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.veritas.reader.ui.VeritasMotion

/** Half of what the closed rail leaves, so the list and the chosen thing are equal. */
@Composable
internal fun detailPaneWidth(): Dp = (LocalConfiguration.current.screenWidthDp.dp - NavRailSpace) / 2

/** Stands [content] at the right of the list on a tablet; elsewhere it fills the window. */
@Composable
internal fun BesideList(beside: Boolean, content: @Composable () -> Unit) {
    val arrival = remember { MutableTransitionState(!beside) }.apply { targetState = true }
    // One tree for both, so turning the tablet does not lose what is being written.
    Box(if (beside) Modifier.fillMaxSize().wrapContentWidth(Alignment.End).width(detailPaneWidth()).fillMaxHeight().testTag("detail-pane")
        else Modifier.fillMaxSize()) {
        AnimatedVisibility(arrival, enter = fadeIn(VeritasMotion.effectsFast()) + slideInHorizontally(VeritasMotion.spatial()) { it / 4 }) {
            Box(if (beside) Modifier.clip(RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp)) else Modifier) { content() }
        }
    }
}

/** What to do once the open note has saved itself and closed, such as opening the next note picked in the list. */
internal object OpenNote {
    var next by mutableStateOf<(() -> Unit)?>(null)
}
