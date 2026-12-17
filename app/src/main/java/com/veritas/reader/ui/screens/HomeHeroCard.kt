package com.veritas.reader.ui.screens

import com.veritas.reader.ui.coverClick
import com.veritas.reader.vernScatteredCard

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.veritas.reader.PlaybackStateStore
import com.veritas.reader.R
import com.veritas.reader.ReaderMode
import com.veritas.reader.SavedDocument
import com.veritas.reader.VeritasPackStyle
import com.veritas.reader.VeritasHeroColors
import com.veritas.reader.ui.kit.Button
import com.veritas.reader.ui.kit.Card
import com.veritas.reader.ui.kit.FilledTonalIconButton
import com.veritas.reader.ui.kit.LinearProgressIndicator
import com.veritas.reader.ui.kit.TextButton

/** Reading is Home's primary action; Listen opens the reader on its Listen tab. */
@Composable
internal fun VeritasHomeHeroCard(
    continueDocument: SavedDocument?,
    weeklyBook: ClassicBookEntry?,
    colors: VeritasHeroColors,
    onOpen: (SavedDocument) -> Unit,
    onClear: (SavedDocument) -> Unit,
    onAddContent: () -> Unit,
    onPreviewClassic: (ClassicBookEntry) -> Unit,
    onShowDetails: (SavedDocument) -> Unit = onOpen
) {
    val doc = continueDocument
    val onCardColor = colors.content
    Card(
        modifier = Modifier.fillMaxWidth().vernScatteredCard("home-hero", amount = .5f).testTag("home-hero-card"),
        shape = VeritasPackStyle.cardShape(),
        colors = CardDefaults.cardColors(containerColor = colors.container)) {
        Box(Modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth().padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (doc == null && weeklyBook != null) {
                WeeklyPickContent(weeklyBook, colors) { onPreviewClassic(weeklyBook) }
            } else if (doc == null) {
                Icon(Icons.Filled.AutoStories, null, tint = onCardColor, modifier = Modifier.size(32.dp))
                Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_your_next_read_starts_here), style = MaterialTheme.typography.headlineSmall, color = onCardColor)
                Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_add_a_book_document_or_article_to_read_and_listen_at_your_own_pac),
                    style = MaterialTheme.typography.bodyMedium, color = colors.secondaryContent)
                Button(onClick = onAddContent,
                    colors = ButtonDefaults.buttonColors(containerColor = colors.actionContainer, contentColor = colors.actionContent),
                    modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(Icons.Filled.Add, null, Modifier.size(20.dp))
                    Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_add_your_first_read), Modifier.padding(start = 8.dp))
                }
            } else {
                val index = if (PlaybackStateStore.activeDocumentId == doc.id) PlaybackStateStore.currentIndex else doc.currentIndex
                val fraction = com.veritas.reader.progressFraction(doc.copy(currentIndex = index))
                val progress by animateFloatAsState(fraction,
                    animationSpec = com.veritas.reader.ui.VeritasMotion.spatial(), label = "homeReadingProgress")
                // Amber text darkened toward the ink so the small label stays readable on the tinted card.
                val labelColor = if (colors.vibrant) colors.secondaryContent
                    else com.veritas.reader.blendColors(colors.progress, colors.content, .3f)
                Box(Modifier.fillMaxWidth()) {
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        // Beside the cover the buttons line up with its foot. Very narrow or large text needs the full width.
                        val below = maxWidth < 280.dp || LocalDensity.current.fontScale >= 1.3f
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(16.dp),
                                verticalAlignment = Alignment.Top) {
                                // The cover opens the book's details; its name and the buttons open the book.
                                BookCover(doc, Modifier.width(112.dp).bookCoverMotion("hero-${doc.id}").coverClick(
                                    menuString(R.string.ui_book_summary_details)) { onShowDetails(doc) }, elevation = 8.dp)
                                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        // End padding leaves room for the dismiss button in the corner.
                                        Text(menuString(R.string.ui_continue_reading), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
                                            color = labelColor, modifier = Modifier.padding(top = 2.dp, end = 32.dp))
                                        Text(doc.title, style = MaterialTheme.typography.titleLarge.asBookTitle(),
                                            color = onCardColor, maxLines = if (below) 3 else 2, overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.clickable { onOpen(doc) })
                                    }
                                    Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        val read = if (index <= 0) menuString(R.string.ui_ready_to_begin)
                                            else menuString(R.string.l10n_dynamic_080, localizedUiValue((fraction * 100).toInt()))
                                        Text(listOf(doc.sourceLabel, read).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.labelMedium,
                                            color = colors.secondaryContent, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(5.dp),
                                            active = com.veritas.reader.PlaybackStateStore.isPlaying && com.veritas.reader.PlaybackStateStore.activeDocumentId == doc.id,
                                            color = colors.progress, trackColor = colors.progress.copy(alpha = 0.18f))
                                        if (!below) HeroReadingActions(doc, onOpen, colors, beside = true)
                                    }
                                }
                            }
                            if (below) HeroReadingActions(doc, onOpen, colors, beside = false)
                        }
                    }
                    IconButton(onClick = { onClear(doc) },
                        modifier = Modifier.align(Alignment.TopEnd).offset(x = 12.dp, y = (-12).dp).size(48.dp)) {
                        Icon(Icons.Filled.Close, com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_dismiss_continue_reading), tint = colors.secondaryContent,
                            modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
        }
    }
}

/**
 * Continue opens the reader where it was left. Listen opens the same document on the reader's
 * Listen tab; it does not start playback. `returnToLibrary()` resets the tab to Text.
 */
@Composable
private fun HeroReadingActions(doc: SavedDocument, onOpen: (SavedDocument) -> Unit, colors: VeritasHeroColors, beside: Boolean) {
    val onListen = {
        onOpen(doc)
        PlaybackStateStore.readerMode = ReaderMode.LISTEN
    }
    if (!beside) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            ContinueReadingAction(doc, onOpen, colors, Modifier.fillMaxWidth())
            ListenAction(onListen, colors, Modifier.fillMaxWidth())
        }
    } else {
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            ContinueReadingAction(doc, onOpen, colors, Modifier.weight(1f))
            // The name would not fit beside Continue, so it stays as the spoken label.
            FilledTonalIconButton(onClick = onListen, modifier = Modifier.size(48.dp).testTag("home-hero-listen"), colors =
                IconButtonDefaults.filledTonalIconButtonColors(containerColor = colors.content.copy(alpha = .10f), contentColor = colors.content)) {
                Icon(Icons.Filled.Headphones, menuString(R.string.ui_listen), Modifier.size(22.dp))
            }
        }
    }
}

@Composable
private fun ContinueReadingAction(doc: SavedDocument, onOpen: (SavedDocument) -> Unit, colors: VeritasHeroColors, modifier: Modifier) {
    Button(onClick = { onOpen(doc) },
        colors = ButtonDefaults.buttonColors(containerColor = colors.actionContainer, contentColor = colors.actionContent),
        modifier = modifier.heightIn(min = 48.dp).testTag("home-hero-continue")) {
        Icon(Icons.Filled.AutoStories, null, Modifier.size(20.dp))
        Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_continue), Modifier.padding(start = 8.dp), maxLines = 1)
    }
}

@Composable
private fun ListenAction(onListen: () -> Unit, colors: VeritasHeroColors, modifier: Modifier = Modifier) {
    TextButton(onClick = onListen,
        colors = ButtonDefaults.textButtonColors(contentColor = colors.content),
        modifier = modifier.heightIn(min = 48.dp).testTag("home-hero-listen")) {
        Icon(Icons.Filled.Headphones, null, Modifier.size(20.dp))
        Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_listen), Modifier.padding(start = 8.dp), maxLines = 1)
    }
}

@Composable
private fun WeeklyPickContent(book: ClassicBookEntry, colors: VeritasHeroColors, onPreview: () -> Unit) {
    val onCardColor = colors.content
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_book_of_the_week), style = MaterialTheme.typography.titleSmall, color = onCardColor)
        Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_a_new_classic_every_monday), style = MaterialTheme.typography.bodySmall,
            color = colors.secondaryContent)
    }
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        ClassicBookCover(book, modifier = Modifier.clickable(onClick = onPreview), width = 96.dp, height = 144.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(book.title, style = MaterialTheme.typography.headlineSmall.asBookTitle(),
                color = onCardColor, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text(book.author, style = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Content),
                color = colors.secondaryContent, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(book.genre, style = MaterialTheme.typography.labelMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Content), color = colors.secondaryContent)
        }
    }
    Text(book.description, style = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Content), color = colors.secondaryContent,
        maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
    Button(onClick = onPreview,
        colors = ButtonDefaults.buttonColors(containerColor = colors.actionContainer, contentColor = colors.actionContent),
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Icon(Icons.Filled.AutoStories, null, Modifier.size(20.dp))
        Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_preview_book), Modifier.padding(start = 8.dp))
    }
}
