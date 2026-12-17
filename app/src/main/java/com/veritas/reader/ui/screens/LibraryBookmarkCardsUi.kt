package com.veritas.reader.ui.screens

import com.veritas.reader.ui.expandTurn
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.PictureAsPdf
import com.veritas.reader.ui.kit.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.veritas.reader.R
import com.veritas.reader.ReaderAnnotation
import com.veritas.reader.SavedDocument
import com.veritas.reader.StudyGuidePdfExporter
import com.veritas.reader.VernAlertDialog as AlertDialog
import com.veritas.reader.copyTextToClipboard
import com.veritas.reader.getBookAndAuthor
import com.veritas.reader.shareBookmarkAsImage
import com.veritas.reader.shareBookmarkAsWords
import com.veritas.reader.ui.VeritasMotion
import com.veritas.reader.ui.kit.DropdownMenu
import com.veritas.reader.ui.kit.TextButton
import com.veritas.reader.ui.kit.dangerTextColors
import java.util.UUID

data class BookmarkGroup(
    val id: String,
    val document: SavedDocument,
    val annotations: List<ReaderAnnotation>,
    val highlightColor: String?,
    val startSentence: Int,
    val endSentence: Int
)

fun groupBookmarks(
    document: SavedDocument,
    annotations: List<ReaderAnnotation>
): List<BookmarkGroup> {
    val sorted = annotations.sortedBy { it.chunkIndex }
    val groups = mutableListOf<BookmarkGroup>()

    val withGroup = sorted.filter { !it.selectionGroupId.isNullOrBlank() }
    val withoutGroup = sorted.filter { it.selectionGroupId.isNullOrBlank() }

    val groupedById = withGroup.groupBy { it.selectionGroupId }
    groupedById.forEach { (groupId, groupAnnots) ->
        val sortedAnnots = groupAnnots.sortedBy { it.chunkIndex }
        val start = sortedAnnots.first().chunkIndex
        val end = sortedAnnots.last().chunkIndex
        val color = sortedAnnots.first().highlightColor ?: "#FFE082"
        groups.add(
            BookmarkGroup(
                id = groupId ?: UUID.randomUUID().toString(),
                document = document,
                annotations = sortedAnnots,
                highlightColor = color,
                startSentence = start,
                endSentence = end
            )
        )
    }

    if (withoutGroup.isNotEmpty()) {
        var currentRun = mutableListOf<ReaderAnnotation>()
        for (ann in withoutGroup) {
            if (currentRun.isEmpty()) {
                currentRun.add(ann)
            } else {
                val lastAnn = currentRun.last()
                if (ann.chunkIndex == lastAnn.chunkIndex + 1 && ann.highlightColor == lastAnn.highlightColor) {
                    currentRun.add(ann)
                } else {
                    val start = currentRun.first().chunkIndex
                    val end = currentRun.last().chunkIndex
                    val color = currentRun.first().highlightColor ?: "#FFE082"
                    groups.add(
                        BookmarkGroup(
                            id = "legacy-${document.id}-$start-$end",
                            document = document,
                            annotations = currentRun,
                            highlightColor = color,
                            startSentence = start,
                            endSentence = end
                        )
                    )
                    currentRun = mutableListOf(ann)
                }
            }
        }
        if (currentRun.isNotEmpty()) {
            val start = currentRun.first().chunkIndex
            val end = currentRun.last().chunkIndex
            val color = currentRun.first().highlightColor ?: "#FFE082"
            groups.add(
                BookmarkGroup(
                    id = "legacy-${document.id}-$start-$end",
                    document = document,
                    annotations = currentRun,
                    highlightColor = color,
                    startSentence = start,
                    endSentence = end
                )
            )
        }
    }

    return groups.sortedBy { it.startSentence }
}


/** A book with the passages marked in it. A handful show straight away; a long list waits until the book is tapped. */
@Composable
internal fun BookmarkDocumentCard(
    document: SavedDocument,
    groups: List<BookmarkGroup>,
    sentenceTextLookup: (Int) -> String?,
    onOpenAt: (Int) -> Unit,
    onDeleteAnnotations: (Set<String>) -> Unit
) {
    var expanded by rememberSaveable(document.id) { mutableStateOf(groups.size <= 3) }
    var confirmDelete by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    val context = LocalContext.current

    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text(menuString(R.string.ui_delete_all_bookmarks)) },
        text = { Text(menuString(R.string.l10n_dynamic_083, localizedUiValue(groups.size), localizedUiValue(document.title))) },
        confirmButton = {
            TextButton(onClick = {
                onDeleteAnnotations(groups.flatMap { it.annotations.map { a -> a.stableKey } }.toSet())
                confirmDelete = false
            }, colors = dangerTextColors()) { Text(menuString(R.string.ui_delete_all)) }
        },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(menuString(R.string.ui_cancel)) } }
    )

    Column(Modifier.fillMaxWidth().animateContentSize(VeritasMotion.spatial())) {
        BookLine(document, menuString(R.string.l10n_dynamic_203, localizedUiValue(groups.size)), Modifier.clickable { expanded = !expanded }) {
            Row {
                Box {
                    IconButton(onClick = { showMenu = true }) {
                        Icon(Icons.Filled.MoreVert, menuString(R.string.ui_batch_actions), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                        DropdownMenuItem(
                            text = { Text(menuString(R.string.ui_share_as_pdf)) },
                            onClick = {
                                showMenu = false
                                StudyGuidePdfExporter.generateBookmarksBatchPdf(
                                    context = context, documentTitle = document.title,
                                    bookmarks = groups.flatMap { it.annotations }, sentenceTextLookup = sentenceTextLookup
                                )?.let { StudyGuidePdfExporter.sharePdfFile(context, it, "Share Bookmarks PDF") }
                            },
                            leadingIcon = { Icon(Icons.Outlined.PictureAsPdf, null) }
                        )
                        DropdownMenuItem(
                            text = { Text(menuString(R.string.ui_copy_all)) },
                            onClick = {
                                showMenu = false
                                copyTextToClipboard(context, "Bookmarks Batch", groups.joinToString("\n\n") { g ->
                                    val text = (g.startSentence..g.endSentence).mapNotNull { sentenceTextLookup(it) }.joinToString(" ")
                                    "• $text [Sentence ${g.startSentence + 1}]"
                                })
                            },
                            leadingIcon = { Icon(Icons.Filled.ContentPaste, null) }
                        )
                        DropdownMenuItem(
                            text = { Text(menuString(R.string.ui_delete_all_0817058), color = MaterialTheme.colorScheme.error) },
                            onClick = { showMenu = false; confirmDelete = true },
                            leadingIcon = { Icon(Icons.Filled.Delete, null, tint = MaterialTheme.colorScheme.error) }
                        )
                    }
                }
                IconButton(onClick = { expanded = !expanded }) {
                    Icon(Icons.Filled.KeyboardArrowDown, menuString(if (expanded) R.string.ui_collapse else R.string.ui_expand),
                        Modifier.expandTurn(expanded), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (expanded) groups.forEach { group ->
            BookmarkGroupCard(
                group = group,
                sentenceTextLookup = sentenceTextLookup,
                onOpenAt = onOpenAt,
                onDeleteGroup = { onDeleteAnnotations(group.annotations.map { it.stableKey }.toSet()) }
            )
        }
    }
}

@Composable
internal fun BookmarkGroupCard(
    group: BookmarkGroup,
    sentenceTextLookup: (Int) -> String?,
    onOpenAt: (Int) -> Unit,
    onDeleteGroup: () -> Unit,
    source: (@Composable androidx.compose.foundation.layout.RowScope.() -> Unit)? = null
) {
    val context = LocalContext.current
    val (title, author) = remember(group.document.title) { getBookAndAuthor(group.document.title) }
    val quote = group.annotations.mapNotNull { sentenceTextLookup(it.chunkIndex) }.joinToString(" ")
    Passage(
        source = source,
        id = group.id, first = group.startSentence, last = group.endSentence, quote = quote, highlight = group.highlightColor,
        onOpen = { onOpenAt(group.startSentence) },
        menu = {
            PassageMenu(
                onShareText = { shareBookmarkAsWords(context = context, bookTitle = title, text = quote) },
                onShareImage = {
                    shareBookmarkAsImage(context = context, bookTitle = title, authorName = author, highlightedText = quote,
                        highlightColorHex = group.highlightColor ?: DefaultHighlight)
                },
                onCopy = { copyTextToClipboard(context, "Bookmark Text", quote) },
                onDelete = onDeleteGroup
            )
        }
    )
}
