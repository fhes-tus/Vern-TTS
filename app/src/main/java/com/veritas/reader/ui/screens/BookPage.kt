package com.veritas.reader.ui.screens

import androidx.compose.foundation.Image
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

@Composable
internal fun PageHeader(title: String, modifier: Modifier = Modifier, titleModifier: Modifier = Modifier, actions: @Composable RowScope.() -> Unit = {}) {
    Row(modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = PageMargin, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.onBackground, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = titleModifier.weight(1f).semantics { heading() })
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
    if (progress > 0f && document.currentIndex > 0) LinearProgressIndicator({ progress }, modifier.fillMaxWidth().heightIn(max = 3.dp), color = MaterialTheme.colorScheme.primary)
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
