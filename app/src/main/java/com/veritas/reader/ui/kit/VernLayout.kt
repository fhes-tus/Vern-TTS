package com.veritas.reader.ui.kit

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp

/** The widest a column of cards, rows or text gets, page margins included: past this a row's two ends stop reading as one line. */
internal val ContentWidth = 640.dp

/** For grids, which use the extra room for more columns. */
internal val GridWidth = 760.dp

/**
 * Keeps a page's column in the middle of a wide screen and stops its cards stretching from edge to edge.
 * On a scrolling page put it after the scroll, so the empty sides still scroll.
 */
internal fun Modifier.centredContent(max: Dp = ContentWidth): Modifier =
    fillMaxWidth().wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = max).fillMaxWidth()

/** The same column as side padding, for a lazy list: the list keeps the whole width, so its empty sides still scroll. */
internal fun contentGutter(available: Dp, margin: Dp, max: Dp = ContentWidth): Dp =
    ((available - max) / 2).coerceAtLeast(0.dp) + margin

/** A phone on its side: too short for large titles that open a page. */
@Composable
@ReadOnlyComposable
internal fun isShortWindow(): Boolean = LocalConfiguration.current.screenHeightDp < 480

/** A tablet, or a phone unfolded: the rail stands at the left with a menu that pushes the page aside. */
@Composable
@ReadOnlyComposable
internal fun isTablet(): Boolean = LocalConfiguration.current.let { it.screenWidthDp >= 600 && it.screenHeightDp >= 480 }

/** Room for a list and what was chosen in it. A phone on its side is wide enough but too short. */
@Composable
@ReadOnlyComposable
internal fun hasTwoPanes(): Boolean = LocalConfiguration.current.let { it.screenWidthDp >= 840 && it.screenHeightDp >= 480 }

/** The widest a grid gets here. */
@Composable
@ReadOnlyComposable
internal fun gridWidth(): Dp = if (isTablet()) 1080.dp else GridWidth

/** Home has two cards to a row on a tablet, so it takes more than one column of reading. */
@Composable
@ReadOnlyComposable
internal fun homeWidth(): Dp = if (hasTwoPanes()) 920.dp else ContentWidth
