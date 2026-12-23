package com.veritas.reader.ui.screens

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.TargetedFlingBehavior
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.veritas.reader.ReaderSettings
import com.veritas.reader.ui.kit.hasTwoPanes
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/** Whether this window could show an open book: a tablet on its side. */
@Composable
internal fun canShowTwoPages(): Boolean = hasTwoPanes() && LocalConfiguration.current.let { it.screenWidthDp > it.screenHeightDp }

@Composable
internal fun showsTwoPages(settings: ReaderSettings): Boolean =
    settings.twoPages && settings.readingLayout != "scroll" && canShowTwoPages()

/** The left page of the pair [page] is in; [page] itself when one page shows at a time. */
internal fun leftPage(page: Int, twoPages: Boolean): Int = if (twoPages) page / 2 * 2 else page

/** Pages the pager holds. A pair is always whole, so an odd last page gets an empty one beside it. */
internal fun pagerPages(pages: Int, twoPages: Boolean): Int = pages.coerceAtLeast(1).let { if (twoPages) (it + 1) / 2 * 2 else it }

/** The pair a turn ends on: the one a flick points at, or the nearest. [position] is in pages and may be between two. */
internal fun pairAfterTurn(position: Float, velocity: Float, flick: Float, pages: Int): Int {
    val pair = position / 2f
    val landed = when {
        abs(velocity) < flick -> pair.roundToInt()
        velocity > 0 -> ceil(pair).toInt()
        else -> floor(pair).toInt()
    }
    return (landed * 2).coerceIn(0, leftPage(pages - 1, true).coerceAtLeast(0))
}

internal object HalfWidthPage : PageSize {
    override fun Density.calculateMainAxisPageSize(availableSpace: Int, pageSpacing: Int): Int = availableSpace / 2
}

/** Turns both pages together. The stock snap stops at any page, which could leave the pair split. */
internal class PairTurn(private val pager: PagerState, private val density: Density, private val spec: AnimationSpec<Float>) : TargetedFlingBehavior {
    override suspend fun ScrollScope.performFling(initialVelocity: Float, onRemainingDistanceUpdated: (Float) -> Unit): Float {
        val position = pager.currentPage + pager.currentPageOffsetFraction
        val target = pairAfterTurn(position, initialVelocity, with(density) { 400.dp.toPx() }, pager.pageCount)
        val distance = (target - position) * pager.layoutInfo.pageSize
        var moved = 0f
        animate(0f, distance, initialVelocity, spec) { value, _ ->
            moved += scrollBy(value - moved)
            onRemainingDistanceUpdated(distance - moved)
        }
        return 0f
    }
}
