package com.veritas.reader.ui.screens

import com.veritas.reader.ui.coverClick
import com.veritas.reader.vernScatteredCard

import android.graphics.BitmapFactory
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.CardDefaults
import com.veritas.reader.rememberSaveBookToPhone
import com.veritas.reader.ui.kit.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veritas.reader.BrandMark
import com.veritas.reader.LibraryViewMode
import com.veritas.reader.SavedDocument
import com.veritas.reader.SoftChip
import com.veritas.reader.VeritasPackStyle
import com.veritas.reader.formatUpdated
import com.veritas.reader.progressFraction
import com.veritas.reader.ui.pressScale
import com.veritas.reader.ui.kit.Button
import com.veritas.reader.ui.kit.Card
import com.veritas.reader.ui.kit.DropdownMenu
import com.veritas.reader.ui.kit.LinearProgressIndicator
import com.veritas.reader.ui.kit.VernMaterial


@Composable
internal fun rememberDocumentCover(documentId: String, title: String, originalFileName: String, catalogId: String = ""): android.graphics.Bitmap? {
    val context = LocalContext.current
    val cover by androidx.compose.runtime.produceState<android.graphics.Bitmap?>(null, documentId, catalogId) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            com.veritas.reader.BookCoverLoader.document(context, documentId, catalogId)
        }
    }
    return cover
}

@Composable
internal fun HomeRecentBookGridItem(
    document: SavedDocument,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    onShowDetails: () -> Unit = onOpen
) {
    // The cover opens the book's details; the name and progress under it open the book.
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        BookCover(document, Modifier.fillMaxWidth().coverClick(menuString(com.veritas.reader.R.string.ui_book_summary_details), onClick = onShowDetails))
        Column(Modifier.clickable(role = Role.Button, onClick = onOpen), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            BookText(document, shelfStatus(document), titleStyle = MaterialTheme.typography.titleSmall)
            ReadingProgress(document)
        }
    }
}

/** Short enough to sit under a cover: "27%", "Finished" or "Not started". */
@Composable
internal fun shelfStatus(document: SavedDocument): String {
    val percent = com.veritas.reader.progressPercent(document)
    return when {
        percent >= 100 || document.id in com.veritas.reader.FinishedBooks.ids -> menuString(com.veritas.reader.R.string.ui_finished)
        document.currentIndex <= 0 || percent <= 0 -> menuString(com.veritas.reader.R.string.shelf_not_started)
        else -> menuString(com.veritas.reader.R.string.library_read_percent, localizedUiPercent(percent))
    }
}

@Composable
fun EmptyLibraryCard(onImportFile: () -> Unit) {
    Card(
        modifier = Modifier.vernScatteredCard("empty-library", amount = .5f),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = VeritasPackStyle.surfaceAlpha())),
        shape = VeritasPackStyle.cardShape()) {
        Column(modifier = Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            BrandMark(compact = true)
            Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_no_saved_readings_yet), style = MaterialTheme.typography.titleLarge)
            Text(
                com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_import_a_file_or_paste_text_to_create_your_first_local_reading_it),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(onClick = onImportFile) { Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_import_first_file)) }
        }
    }
}

@Composable
fun DocumentCard(
    document: SavedDocument,
    isQueued: Boolean,
    viewMode: LibraryViewMode,
    selectionMode: Boolean,
    selected: Boolean,
    onOpen: () -> Unit,
    onLongPress: () -> Unit,
    onToggleSelected: () -> Unit,
    onDelete: () -> Unit,
    onToggleQueue: () -> Unit,
    onMoveQueueUp: () -> Unit = {},
    onMoveQueueDown: () -> Unit = {},
    onToggleFavorite: () -> Unit,
    onRename: () -> Unit,
    onSetCollection: () -> Unit,
    onShowDetails: () -> Unit,
    onManageLists: () -> Unit = {},
    modifier: Modifier = Modifier,
    sharedTransitionScope: androidx.compose.animation.SharedTransitionScope? = null,
    animatedVisibilityScope: androidx.compose.animation.AnimatedVisibilityScope? = null
) {
    val progress = progressFraction(document)
    var showActions by remember { mutableStateOf(false) }
    val saveBookToPhone = rememberSaveBookToPhone(document)
    val selectionScale by animateFloatAsState(
        targetValue = if (selected) 0.965f else 1f,
        animationSpec = com.veritas.reader.ui.VeritasMotion.spatialFast(),
        label = "documentCardSelectionScale"
    )
    val coverWidth = when (viewMode) {
        LibraryViewMode.SMALL, LibraryViewMode.LIST -> 44.dp
        LibraryViewMode.DETAILS -> 68.dp
        else -> 56.dp
    }
    val showChips = viewMode == LibraryViewMode.MEDIUM || viewMode == LibraryViewMode.DETAILS
    val showPreview = viewMode == LibraryViewMode.DETAILS

    // Dips the card while held. DocumentCard drives taps through
    // detectTapGestures, so the press flag is tracked here rather than
    // observed from an InteractionSource.
    var pressed by remember { mutableStateOf(false) }
    val isNonTile = viewMode != LibraryViewMode.TILES
    Card(
        modifier = modifier.vernScatteredCard(document.id, !selectionMode && com.veritas.reader.VeritasThemeState.scatteredCards && !isNonTile)
            .fillMaxWidth()
            .graphicsLayer(scaleX = selectionScale, scaleY = selectionScale)
            .pressScale(pressed)
            .pointerInput(selectionMode, selected, document.id) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        tryAwaitRelease()
                        pressed = false
                    },
                    onLongPress = { onLongPress() },
                    onTap = {
                        if (selectionMode) onToggleSelected() else onOpen()
                    }
                )
            },
        shape = if (isNonTile) RoundedCornerShape(8.dp) else VeritasPackStyle.compactShape(),
        border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
        colors = CardDefaults.cardColors(
            containerColor = when {
                selected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = VeritasPackStyle.surfaceAlpha())
                isNonTile -> Color.Transparent
                else -> com.veritas.reader.VeritasPackStyle.panelColor(MaterialTheme.colorScheme)
            }
        )
    ) {
        Row(
            // Covers line up with the page margin; while choosing, the highlight needs room around them.
            modifier = if (isNonTile) Modifier.padding(horizontal = if (selectionMode) 8.dp else 0.dp, vertical = 8.dp) else Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // The cover opens the book's details; the rest of the row opens the book.
            BookCover(document, Modifier.width(coverWidth).then(
                if (selectionMode) Modifier else Modifier.coverClick(menuString(com.veritas.reader.R.string.ui_book_summary_details), onClick = onShowDetails)
            ).then(
                if (sharedTransitionScope != null && animatedVisibilityScope != null) with(sharedTransitionScope) {
                    Modifier.sharedElement(rememberSharedContentState(key = "cover_${document.id}"), animatedVisibilityScope)
                } else Modifier), elevation = 3.dp) {
                if (document.favorite && !selected) Icon(Icons.Filled.Star, menuString(com.veritas.reader.R.string.ui_favorite), tint = Color.White,
                    modifier = Modifier.align(Alignment.TopEnd).padding(3.dp).background(Color.Black.copy(alpha = .45f), CircleShape).padding(2.dp).size(10.dp))
                if (selected) Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.primary.copy(alpha = .55f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Check, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(24.dp))
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    document.title,
                    style = MaterialTheme.typography.titleMedium.asBookTitle(),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    localizedLibraryReadingSummary(document),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (showPreview) {
                    Text(document.preview, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (viewMode != LibraryViewMode.LIST) {
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = MaterialTheme.colorScheme.primary)
                }
                if (showChips) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (isQueued) SoftChip(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.settings_queued))
                        if (document.favorite) SoftChip(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_favorite))
                        SoftChip(formatUpdated(document.updatedAt))
                    }
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (selectionMode) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .background(
                                if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.05f),
                                CircleShape
                            )
                            .clickable { onToggleSelected() },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(if (selected) "✓" else "+", color = VernMaterial.ink(), fontWeight = FontWeight.Bold)
                    }
                } else {
                    Box {
                        IconButton(onClick = { showActions = true }, modifier = Modifier.size(34.dp)) {
                            Icon(
                                imageVector = Icons.Filled.MoreVert,
                                contentDescription = com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_document_actions),
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                            )
                        }
                        DropdownMenu(
                            expanded = showActions,
                            onDismissRequest = { showActions = false },
                            modifier = Modifier.width(240.dp)
                        ) {
                            DropdownMenuItem(text = { Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_details)) }, onClick = { showActions = false; onShowDetails() })
                            DropdownMenuItem(text = { Text(if (document.favorite) com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_remove_from_favorites) else com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_add_to_favorites)) }, onClick = { showActions = false; onToggleFavorite() })
                            DropdownMenuItem(text = { Text(if (isQueued) com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_remove_from_queue) else com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_add_to_queue)) }, onClick = { showActions = false; onToggleQueue() })
                            DropdownMenuItem(text = { Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_save_to_collection)) }, onClick = { showActions = false; onManageLists() })
                            DropdownMenuItem(text = { Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_rename)) }, onClick = { showActions = false; onRename() })
                            DropdownMenuItem(text = { Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_save_to_phone)) }, onClick = { showActions = false; saveBookToPhone() })
                            DropdownMenuItem(text = { Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_delete), color = MaterialTheme.colorScheme.error) }, onClick = { showActions = false; onDelete() })
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DocumentTileCard(
    document: SavedDocument,
    isQueued: Boolean,
    selectionMode: Boolean,
    selected: Boolean,
    onOpen: () -> Unit,
    onLongPress: () -> Unit,
    onToggleSelected: () -> Unit,
    onDelete: () -> Unit,
    onToggleQueue: () -> Unit,
    onMoveQueueUp: () -> Unit = {},
    onMoveQueueDown: () -> Unit = {},
    onToggleFavorite: () -> Unit,
    onRename: () -> Unit,
    onSetCollection: () -> Unit,
    onShowDetails: () -> Unit,
    modifier: Modifier = Modifier,
    onManageLists: () -> Unit = {},
    sharedTransitionScope: androidx.compose.animation.SharedTransitionScope? = null,
    animatedVisibilityScope: androidx.compose.animation.AnimatedVisibilityScope? = null
) {
    var showActions by remember { mutableStateOf(false) }
    val saveBookToPhone = rememberSaveBookToPhone(document)
    val selectionScale by animateFloatAsState(
        targetValue = if (selected) 0.965f else 1f,
        animationSpec = com.veritas.reader.ui.VeritasMotion.spatialFast(),
        label = "documentTileSelectionScale"
    )
    var pressed by remember { mutableStateOf(false) }
    Column(
        modifier.vernScatteredCard(document.id, !selectionMode && com.veritas.reader.VeritasThemeState.scatteredCards)
            .fillMaxWidth().graphicsLayer(scaleX = selectionScale, scaleY = selectionScale).pressScale(pressed)
            .pointerInput(selectionMode, selected, document.id) {
                detectTapGestures(
                    onPress = { pressed = true; tryAwaitRelease(); pressed = false },
                    onLongPress = { onLongPress() },
                    onTap = { if (selectionMode) onToggleSelected() else onOpen() }
                )
            }
            .semantics(mergeDescendants = true) {
                this.selected = selected
                onClick { if (selectionMode) onToggleSelected() else onOpen(); true }
                onLongClick { onLongPress(); true }
            },
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        BookCover(document, Modifier.fillMaxWidth().bookCoverMotion("cover-${document.id}").then(
            if (selectionMode) Modifier else Modifier.coverClick(menuString(com.veritas.reader.R.string.ui_book_summary_details), onClick = onShowDetails)
        ).then(
            if (sharedTransitionScope != null && animatedVisibilityScope != null) with(sharedTransitionScope) {
                Modifier.sharedElement(rememberSharedContentState(key = "cover_${document.id}"), animatedVisibilityScope)
            } else Modifier)) {
            if (document.favorite && !selected) Icon(Icons.Filled.Star, menuString(com.veritas.reader.R.string.ui_favorite), tint = Color.White,
                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).background(Color.Black.copy(alpha = .45f), CircleShape).padding(4.dp).size(13.dp))
            if (selected) Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.primary.copy(alpha = .55f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Check, menuString(com.veritas.reader.R.string.ui_selected), tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(32.dp))
            }
        }
        Box(Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BookText(document, shelfStatus(document), titleStyle = MaterialTheme.typography.titleSmall)
                ReadingProgress(document)
            }
            if (!selectionMode) Box(Modifier.align(Alignment.BottomEnd)) {
                // Sits at the end of the status line; the touch area reaches up over the empty part of the title.
                Box(Modifier.size(44.dp).clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null,
                    role = androidx.compose.ui.semantics.Role.Button) { showActions = true }, contentAlignment = Alignment.BottomEnd) {
                    Icon(Icons.Filled.MoreVert, menuString(com.veritas.reader.R.string.ui_document_actions), tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = if (document.currentIndex > 0) 10.dp else 0.dp).size(18.dp))
                }
                DropdownMenu(expanded = showActions, onDismissRequest = { showActions = false }) {
                    @Composable
                    fun action(label: Int, color: Color = MaterialTheme.colorScheme.onSurface, run: () -> Unit) =
                        DropdownMenuItem(text = { Text(menuString(label), color = color) }, onClick = { showActions = false; run() })
                    action(if (document.favorite) com.veritas.reader.R.string.ui_remove_favorite else com.veritas.reader.R.string.ui_add_favorite, run = onToggleFavorite)
                    action(if (isQueued) com.veritas.reader.R.string.ui_remove_from_queue else com.veritas.reader.R.string.ui_add_to_queue, run = onToggleQueue)
                    if (isQueued) {
                        action(com.veritas.reader.R.string.ui_move_up_in_queue, run = onMoveQueueUp)
                        action(com.veritas.reader.R.string.ui_move_down_in_queue, run = onMoveQueueDown)
                    }
                    action(com.veritas.reader.R.string.ui_save_to_collection, run = onManageLists)
                    action(com.veritas.reader.R.string.ui_rename, run = onRename)
                    action(com.veritas.reader.R.string.ui_save_to_phone, run = saveBookToPhone)
                    action(com.veritas.reader.R.string.ui_details, run = onShowDetails)
                    action(com.veritas.reader.R.string.ui_delete, MaterialTheme.colorScheme.error, onDelete)
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
internal fun LibraryDocumentCardsPreview() {
    val sampleDoc = remember {
        SavedDocument(
            id = "doc_preview_1",
            title = "The Art of War",
            fileName = "art_of_war.txt",
            sourceLabel = "TXT",
            createdAt = 1700000000000L,
            updatedAt = 1700000000000L,
            currentIndex = 25,
            chunkCount = 100,
            charCount = 50000,
            preview = "Sun Tzu said: The art of war is of vital importance to the State.",
            favorite = true,
            collection = "Philosophy"
        )
    }
    MaterialTheme {
        Column(modifier = Modifier.padding(16.dp)) {
            DocumentCard(
                document = sampleDoc,
                isQueued = false,
                viewMode = LibraryViewMode.MEDIUM,
                selectionMode = false,
                selected = false,
                onOpen = {},
                onLongPress = {},
                onToggleSelected = {},
                onDelete = {},
                onToggleQueue = {},
                onToggleFavorite = {},
                onRename = {},
                onSetCollection = {},
                onShowDetails = {}
            )
        }
    }
}
