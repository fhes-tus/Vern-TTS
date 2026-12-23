package com.veritas.reader.ui.screens

import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.Image
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veritas.reader.SavedDocument
import com.veritas.reader.progressFraction
import com.veritas.reader.ui.kit.LinearProgressIndicator
import com.veritas.reader.ui.kit.TextButton
import com.veritas.reader.ui.kit.VernMaterial
import com.veritas.reader.ui.kit.glassPane

/*
 * The parts every tab is built from, so Home, Library, Study and Notes read as one book app:
 *
 *   PageHeader     the page's name in the book face, with its actions on the right
 *   SectionHeader  a smaller name in the same face, with one quiet link
 *   BookCover      a book standing on the page; its cover brings the colour
 *   ShelfBook      a cover with its name and progress under it
 *   BookLine       the same book as a row
 *
 * Covers stand directly on the page. Cards are kept for things that are not books.
 */

/** The book face: Literata, or the reader's own choice when they picked another app font. */
val LocalVernBookFace = staticCompositionLocalOf<FontFamily?> { null }

/** Side margin shared by every tab and settings page. */
internal val PageMargin = 20.dp

/** Widens a row of chips or covers past the [PageMargin]s around it. Running off the edge shows there is more of it. */
internal fun Modifier.pageBleed(): Modifier = layout { measurable, constraints ->
    val margin = PageMargin.roundToPx()
    val placeable = measurable.measure(constraints.copy(minWidth = constraints.maxWidth + margin * 2, maxWidth = constraints.maxWidth + margin * 2))
    layout(constraints.maxWidth, placeable.height) { placeable.place(-margin, 0) }
}

/** Any text style set in the book face, for the names of books, decks and notes. */
@Composable
@ReadOnlyComposable
internal fun TextStyle.asBookTitle(weight: FontWeight = FontWeight.SemiBold): TextStyle =
    copy(fontFamily = LocalVernBookFace.current ?: fontFamily, fontWeight = weight, textDirection = TextDirection.Content)

/**
 * One UI opens a page on a large centred title that folds into the bar as the page scrolls (owner, 15 December 2026:
 * the main tabs do what Settings already does in that pack). The page lends its scrolling through [connection];
 * the title gives up height before the list moves, and takes it back once the list is at its top.
 */
@Stable
internal class FoldingTitleState {
    var rangePx by mutableFloatStateOf(0f)
    var offsetPx by mutableFloatStateOf(0f)
    val progress: Float get() = if (rangePx <= 0f) 0f else (offsetPx / rangePx).coerceIn(0f, 1f)
    val connection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (available.y >= 0f || rangePx <= 0f) return Offset.Zero
            val target = (offsetPx - available.y).coerceAtMost(rangePx)
            val used = target - offsetPx
            offsetPx = target
            return Offset(0f, -used)
        }
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (available.y <= 0f || offsetPx <= 0f) return Offset.Zero
            val target = (offsetPx - available.y).coerceAtLeast(0f)
            val used = offsetPx - target
            offsetPx = target
            return Offset(0f, used)
        }
    }
}

/** Set by a page that folds its title; null everywhere else, and outside the One UI pack. */
internal val LocalFoldingTitle = staticCompositionLocalOf<FoldingTitleState?> { null }

@Composable
internal fun rememberFoldingTitle(): FoldingTitleState? =
    if (com.veritas.reader.VeritasPackStyle.currentPackId() == "one_ui" && !VernMaterial.highContrast && !com.veritas.reader.ui.kit.isShortWindow()) remember { FoldingTitleState() } else null

/** The largest size, from [max] down to [wrapAt], that keeps the text on one line; at [wrapAt] it may wrap, and shrink on to 16. */
internal data class OneLineFirst(val max: Float, val wrapAt: Float = 22f) : androidx.compose.foundation.text.TextAutoSize {
    override fun androidx.compose.foundation.text.modifiers.TextAutoSizeLayoutScope.getFontSize(
        constraints: Constraints, text: androidx.compose.ui.text.AnnotatedString
    ): androidx.compose.ui.unit.TextUnit {
        var size = max
        while (size > 16f) {
            val layout = performLayout(constraints, text, size.sp)
            if (!layout.hasVisualOverflow && (layout.lineCount == 1 || size <= wrapAt)) break
            size -= 1f
        }
        return size.sp
    }
}

@Composable
internal fun PageHeader(title: String, modifier: Modifier = Modifier, titleModifier: Modifier = Modifier, actions: @Composable RowScope.() -> Unit = {}) {
    val folding = LocalFoldingTitle.current
    if (folding != null) {
        Column(modifier.fillMaxWidth()) {
            // The bar with the page's buttons stays on top (owner); the small title appears in it once the large one folds.
            Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = PageMargin, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).graphicsLayer { alpha = ((folding.progress - .5f) * 2f).coerceIn(0f, 1f) }
                        .semantics { if (folding.progress >= .5f) heading() })
                CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) { actions() }
            }
            // The large title: its natural height is the range it can fold through.
            Box(Modifier.fillMaxWidth().clipToBounds().layout { measurable, constraints ->
                val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
                folding.rangePx = placeable.height.toFloat()
                val shown = (placeable.height - folding.offsetPx).toInt().coerceIn(0, placeable.height)
                layout(placeable.width, shown) { placeable.place(0, shown - placeable.height) }
            }) {
                val large = MaterialTheme.typography.displaySmall
                androidx.compose.foundation.text.BasicText(title, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = large.copy(color = MaterialTheme.colorScheme.onBackground, textAlign = TextAlign.Center, lineHeight = large.fontSize * 1.15f),
                    autoSize = OneLineFirst(large.fontSize.value),
                    modifier = titleModifier.fillMaxWidth().padding(start = PageMargin, end = PageMargin, top = 20.dp, bottom = 36.dp)
                        .graphicsLayer { alpha = 1f - folding.progress * 1.4f }
                        .semantics { if (folding.progress < .5f) heading() })
            }
        }
        return
    }
    Row(modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = PageMargin, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        // A long name in the greeting shrinks on one line, and wraps only once it is down to [OneLineFirst]'s cap
        // (owner, 23 December 2026); it always keeps a gap before the buttons.
        val titleStyle = MaterialTheme.typography.headlineLarge
        androidx.compose.foundation.text.BasicText(title, style = titleStyle.copy(color = MaterialTheme.colorScheme.onBackground,
            lineHeight = titleStyle.fontSize * 1.15f), maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            autoSize = OneLineFirst(titleStyle.fontSize.value),
            modifier = titleModifier.weight(1f).padding(end = 12.dp).semantics { heading() })
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
            if (VernMaterial.glass()) Row(Modifier.padding(end = PageMargin - 8.dp).glassPane(CircleShape, lift = 4.dp), verticalAlignment = Alignment.CenterVertically) { actions() }
            else actions()
        }
    }
}

@Composable
internal fun SectionHeader(title: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) {
    Row(modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f).semantics { heading() })
        // Pushed out by the button's own padding, so the word itself ends on the page margin.
        if (action != null) TextButton(onClick = onAction, modifier = Modifier.offset(x = 12.dp)) { Text(action) }
    }
}

private val CoverShape = RoundedCornerShape(topStart = 3.dp, bottomStart = 3.dp, topEnd = 7.dp, bottomEnd = 7.dp)

/** A 2:3 cover with the crease of its spine and a soft shadow, so it looks like a book and not a thumbnail. */
@Composable
internal fun BookCover(document: SavedDocument, modifier: Modifier = Modifier, shape: Shape = CoverShape, elevation: Dp = 5.dp, overlay: @Composable BoxScope.() -> Unit = {}) {
    val cover = rememberDocumentCover(document.id, document.title, document.originalFileName, document.catalogId)
    Box(modifier.aspectRatio(2f / 3f).bookObject(shape, elevation)) {
        if (cover != null) Image(cover.asImageBitmap(), localizedBookCoverDescription(document.title), Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else VeritasCoverPlaceholder(document.id, document.title, document.sourceLabel, Modifier.fillMaxSize(), shape = RectangleShape) // Already cut to [shape].
        overlay()
    }
}

/** Shadow, spine crease and a hairline edge, for anything that should look like a cover. */
@Composable
internal fun Modifier.bookObject(shape: Shape = CoverShape, elevation: Dp = 5.dp): Modifier =
    shadow(elevation, shape, ambientColor = Color.Black.copy(alpha = .5f), spotColor = Color.Black.copy(alpha = .6f))
        .clip(shape).background(MaterialTheme.colorScheme.surfaceVariant)
        .drawWithContent {
            drawContent()
            val crease = size.width * .055f
            drawRect(Brush.horizontalGradient(0f to Color.White.copy(alpha = .16f), .35f to Color.Transparent, .7f to Color.Black.copy(alpha = .14f),
                1f to Color.Transparent, endX = crease * 2f), size = size.copy(width = crease * 2f))
        }
        // White covers would otherwise dissolve into a white page.
        .border(.5.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = .12f), shape)

/** Progress only once there is some; an unopened book says so in words. */
@Composable
internal fun ReadingProgress(document: SavedDocument, modifier: Modifier = Modifier) {
    val progress = progressFraction(document)
    if (progress > 0f && document.currentIndex > 0) LinearProgressIndicator({ progress }, modifier.fillMaxWidth().heightIn(max = 3.dp), color = MaterialTheme.colorScheme.primary,
        active = com.veritas.reader.PlaybackStateStore.isPlaying && com.veritas.reader.PlaybackStateStore.activeDocumentId == document.id)
}

@Composable
internal fun BookText(document: SavedDocument, detail: String, modifier: Modifier = Modifier, titleStyle: TextStyle = MaterialTheme.typography.titleMedium, titleLines: Int = 2) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(document.title, style = titleStyle.asBookTitle(), color = MaterialTheme.colorScheme.onBackground, maxLines = titleLines, overflow = TextOverflow.Ellipsis)
        Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A book as a row: cover, name, where you are, and one thing on the right. */
@Composable
internal fun BookLine(document: SavedDocument, detail: String, modifier: Modifier = Modifier, coverWidth: Dp = 46.dp, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        BookCover(document, Modifier.width(coverWidth), elevation = 3.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            BookText(document, detail)
            ReadingProgress(document)
        }
        trailing()
    }
}

/** A streak's mark: Material's fire symbol in a warm orange, where the app used the 🔥 emoji (owner, 15 December 2026). */
@Composable
internal fun StreakFlame(modifier: Modifier = Modifier, size: androidx.compose.ui.unit.Dp = 18.dp) = androidx.compose.material3.Icon(
    androidx.compose.material.icons.Icons.Filled.LocalFireDepartment, null, modifier.size(size),
    tint = if (MaterialTheme.colorScheme.background.luminance() > .5f) Color(0xFFE8590C) else Color(0xFFFF9248))

/** An award: Material's trophy in gold, where the app used the 🏆 emoji. */
@Composable
internal fun AwardMark(modifier: Modifier = Modifier, size: androidx.compose.ui.unit.Dp = 28.dp) = androidx.compose.material3.Icon(
    androidx.compose.material.icons.Icons.Filled.EmojiEvents, null, modifier.size(size),
    tint = if (MaterialTheme.colorScheme.background.luminance() > .5f) Color(0xFFB7791F) else Color(0xFFF2C14E))
