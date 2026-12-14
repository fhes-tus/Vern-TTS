package com.veritas.reader.ui.screens

import com.veritas.reader.ui.kit.VernMaterial
import com.veritas.reader.ui.kit.Card
import com.veritas.reader.VeritasPackStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Check
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.MoreVert
import com.veritas.reader.ui.kit.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.veritas.reader.R
import com.veritas.reader.SavedDocument
import com.veritas.reader.VeritasReadingList
import com.veritas.reader.VeritasReadingListCatalog
import com.veritas.reader.VeritasReadingListSortMode
import com.veritas.reader.VernAlertDialog as AlertDialog
import com.veritas.reader.ui.kit.Button
import com.veritas.reader.ui.kit.Checkbox
import com.veritas.reader.ui.kit.DropdownMenu
import com.veritas.reader.ui.kit.FilledTonalButton
import com.veritas.reader.ui.kit.OutlinedTextField
import com.veritas.reader.ui.kit.TextButton
import com.veritas.reader.ui.kit.dangerTextColors

@Composable
fun ReadingListsDialog(
    catalog: VeritasReadingListCatalog,
    documents: List<SavedDocument>,
    activeDocumentId: String?,
    onDismiss: () -> Unit,
    onCreateList: (String) -> Unit,
    onRenameList: (String, String) -> Unit,
    onQueueList: (String) -> Unit,
    onTransferDocument: (String, String, String) -> Unit,
    onAddDocument: (String, String) -> Unit,
    onRemoveDocument: (String, String) -> Unit,
    onOpenDocument: (SavedDocument) -> Unit,
    onMoveDocument: (String, String, Int) -> Unit,
    onSetSortMode: (String, VeritasReadingListSortMode) -> Unit,
    onArchiveList: (String) -> Unit,
    onDeleteList: (String) -> Unit
) {
    var openList by rememberSaveable { mutableStateOf<String?>(null) }
    var naming by rememberSaveable { mutableStateOf(false) }
    val activeLists = catalog.activeLists
    val documentTitles = remember(documents) { documents.associate { it.id to it.title } }
    val documentsById = remember(documents) { documents.associateBy { it.id } }

    FullScreenSettingsScaffold(title = menuString(R.string.ui_collections), onBack = onDismiss) {
        (activeLists + null).chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(14.dp)) {
                row.forEach { list ->
                    if (list == null) NewCollectionTile(Modifier.weight(1f).fillMaxHeight()) { naming = true }
                    else CollectionTile(list, list.orderedItems(documentTitles).mapNotNull { documentsById[it.documentId] }, Modifier.weight(1f).fillMaxHeight()) { openList = list.id }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
    if (naming) {
        var name by rememberSaveable { mutableStateOf("") }
        PagedSheet("collection-new-sheet", Unit, null, { naming = false }, footer = {
            Button({ onCreateList(name.trim()); naming = false }, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = name.isNotBlank()) { Text(menuString(R.string.ui_create)) }
        }) {
            SheetHeader(menuString(R.string.cl_new))
            OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth().testTag("collection-new-name"), singleLine = true, label = { Text(menuString(R.string.collection_name)) })
        }
    }
    activeLists.firstOrNull { it.id == openList }?.let { list ->
        key(list.id) { CollectionPage(
            list = list,
            documentsById = documentsById,
            documentTitles = documentTitles,
            activeDocument = documents.firstOrNull { it.id == activeDocumentId },
            onBack = { openList = null },
            onAddDocument = onAddDocument,
            onRenameList = onRenameList,
            onQueueList = onQueueList,
            onTransferDocument = onTransferDocument,
            destinations = activeLists.filter { it.id != list.id },
            onRemoveDocument = onRemoveDocument,
            onOpenDocument = onOpenDocument,
            onMoveDocument = onMoveDocument,
            onSetSortMode = onSetSortMode,
            onArchiveList = onArchiveList,
            onDeleteList = onDeleteList
        ) }
    }
}

/** A collection is a small pile of its own covers. */
@Composable
private fun CollectionTile(list: VeritasReadingList, books: List<SavedDocument>, modifier: Modifier, onOpen: () -> Unit) {
    Card(onClick = onOpen, modifier = modifier.testTag("collection-${list.id}"), shape = VeritasPackStyle.cardShape()) {
        Column(Modifier.fillMaxWidth().padding(14.dp), Arrangement.spacedBy(2.dp)) {
            Box(Modifier.fillMaxWidth().height(112.dp).padding(bottom = 10.dp)) {
                val pile = books.take(3)
                if (pile.isEmpty()) Icon(Icons.Outlined.CollectionsBookmark, null, Modifier.align(Alignment.Center).size(36.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                pile.reversed().forEachIndexed { index, book ->
                    val depth = pile.size - 1 - index // 0 is the book on top.
                    BookCover(book, Modifier.padding(start = 4.dp + 24.dp * depth, top = 4.dp).width(62.dp)
                        .graphicsLayer { rotationZ = if (pile.size == 1) 0f else floatArrayOf(-5f, 1f, 8f)[depth] }, elevation = 4.dp)
                }
            }
            Text(list.title, style = MaterialTheme.typography.titleMedium.asBookTitle(), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(collectionSummary(books), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
        }
    }
}

@Composable
private fun collectionSummary(books: List<SavedDocument>): String {
    val finished = books.count { com.veritas.reader.progressFraction(it) >= .995f }
    return menuString(R.string.l10n_dynamic_217, localizedUiValue(books.size)) + if (finished > 0) " · " + menuString(R.string.cl_finished, finished) else ""
}

@Composable
private fun NewCollectionTile(modifier: Modifier, onClick: () -> Unit) {
    val line = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .55f)
    Column(
        modifier.heightIn(min = 170.dp).clip(RoundedCornerShape(24.dp)).clickable(role = Role.Button, onClick = onClick).testTag("collection-new")
            .drawBehind { drawRoundRect(line, Offset(1.dp.toPx(), 1.dp.toPx()), Size(size.width - 2.dp.toPx(), size.height - 2.dp.toPx()), CornerRadius(23.dp.toPx()), style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 6.dp.toPx())))) }
            .padding(14.dp),
        Arrangement.spacedBy(8.dp, Alignment.CenterVertically), Alignment.CenterHorizontally
    ) {
        Icon(Icons.Filled.Add, null, Modifier.size(28.dp), tint = VernMaterial.ink())
        Text(menuString(R.string.cl_new), style = MaterialTheme.typography.labelLarge, color = VernMaterial.ink(), textAlign = TextAlign.Center)
    }
}

@Composable
private fun CollectionPage(
    list: VeritasReadingList,
    onBack: () -> Unit,
    documentsById: Map<String, SavedDocument>,
    documentTitles: Map<String, String>,
    activeDocument: SavedDocument?,
    destinations: List<VeritasReadingList>,
    onRenameList: (String, String) -> Unit,
    onQueueList: (String) -> Unit,
    onTransferDocument: (String, String, String) -> Unit,
    onAddDocument: (String, String) -> Unit,
    onRemoveDocument: (String, String) -> Unit,
    onOpenDocument: (SavedDocument) -> Unit,
    onMoveDocument: (String, String, Int) -> Unit,
    onSetSortMode: (String, VeritasReadingListSortMode) -> Unit,
    onArchiveList: (String) -> Unit,
    onDeleteList: (String) -> Unit
) {
    var showSortMenu by remember { mutableStateOf(false) }
    var confirmDelete by remember(list.id) { mutableStateOf(false) }
    var showActions by remember(list.id) { mutableStateOf(false) }
    var showAdd by remember(list.id) { mutableStateOf(false) }
    var confirmQueue by remember(list.id) { mutableStateOf(false) }
    var listenAfter by remember(list.id) { mutableStateOf(false) }
    var newName by remember(list.id) { mutableStateOf<String?>(null) }
    var movingDocument by remember(list.id) { mutableStateOf<SavedDocument?>(null) }
    val orderedDocuments = remember(list, documentsById, documentTitles) {
        list.orderedItems(documentTitles).mapNotNull { documentsById[it.documentId] }
    }
    val containsActive = activeDocument?.let { list.contains(it.id) } == true
    val manualOrder = list.sortMode == VeritasReadingListSortMode.MANUAL

    SettingsPage(list.title, onBack, actions = {
        IconButton(onClick = { showActions = true }) { Icon(Icons.Filled.MoreVert, menuString(R.string.collection_actions)) }
        DropdownMenu(expanded = showActions, onDismissRequest = { showActions = false }) {
            DropdownMenuItem(text = { Text(menuString(R.string.collection_rename)) }, onClick = { showActions = false; newName = list.title })
            DropdownMenuItem(text = { Text(menuString(R.string.collection_queue)) }, enabled = orderedDocuments.isNotEmpty(),
                onClick = { showActions = false; confirmQueue = true })
            DropdownMenuItem(text = { Text(menuString(R.string.ui_archive)) }, onClick = { showActions = false; onArchiveList(list.id) })
            DropdownMenuItem(text = { Text(menuString(R.string.ui_delete), color = MaterialTheme.colorScheme.error) },
                onClick = { showActions = false; confirmDelete = true })
        }
    }) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(collectionSummary(orderedDocuments), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
                Button({ listenAfter = true; confirmQueue = true }, Modifier.weight(1f).heightIn(min = 50.dp).testTag("collection-listen"), enabled = orderedDocuments.isNotEmpty()) {
                    Icon(Icons.Filled.PlayArrow, null, Modifier.size(20.dp))
                    Text(menuString(R.string.cl_listen_all), Modifier.padding(start = 8.dp), maxLines = 1)
                }
                FilledTonalButton({ showAdd = true }, Modifier.heightIn(min = 50.dp)) {
                    Icon(Icons.Filled.Add, null, Modifier.size(18.dp))
                    Text(menuString(R.string.cl_add_books), Modifier.padding(start = 6.dp), maxLines = 1)
                }
            }
        }
        Column {
            if (orderedDocuments.isEmpty()) Text(menuString(R.string.ui_this_list_is_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
            else Box(Modifier.offset(x = (-12).dp)) {
                TextButton(onClick = { showSortMenu = true }) {
                    Text(sortModeLabel(list.sortMode))
                    Icon(Icons.Filled.ArrowDropDown, null)
                }
                DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                    VeritasReadingListSortMode.entries.forEach { mode ->
                        DropdownMenuItem(
                            text = { Text(sortModeLabel(mode)) },
                            trailingIcon = if (mode == list.sortMode) { { Icon(Icons.Filled.Check, null) } } else null,
                            onClick = {
                                showSortMenu = false
                                onSetSortMode(list.id, mode)
                            }
                        )
                    }
                }
            }
            orderedDocuments.forEachIndexed { index, document ->
                ReadingListDocumentRow(
                    document = document,
                    canMoveUp = manualOrder && index > 0,
                    canMoveDown = manualOrder && index < orderedDocuments.lastIndex,
                    onOpen = { onOpenDocument(document) },
                    onMoveUp = { onMoveDocument(list.id, document.id, -1) },
                    onMoveDown = { onMoveDocument(list.id, document.id, 1) },
                    onRemove = { onRemoveDocument(list.id, document.id) },
                    onTransfer = if (destinations.isEmpty()) null else ({ movingDocument = document })
                )
            }
        }
        if (activeDocument != null) CheckRow(
            menuString(if (containsActive) R.string.ui_current_reading_is_in_this_list else R.string.ui_add_current_reading), containsActive
        ) { if (containsActive) onRemoveDocument(list.id, activeDocument.id) else onAddDocument(list.id, activeDocument.id) }
    }
    newName?.let { name ->
        AlertDialog(onDismissRequest = { newName = null },
            title = { Text(menuString(R.string.collection_rename)) },
            text = { OutlinedTextField(name, { newName = it }, label = { Text(menuString(R.string.collection_name)) }, singleLine = true) },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = { newName = null; onRenameList(list.id, name) }) {
                    Text(menuString(R.string.ui_save))
                }
            },
            dismissButton = { TextButton(onClick = { newName = null }) { Text(menuString(R.string.ui_cancel)) } })
    }
    if (confirmQueue) {
        AlertDialog(onDismissRequest = { confirmQueue = false; listenAfter = false },
            title = { Text(menuString(if (listenAfter) R.string.cl_listen_all else R.string.collection_queue)) },
            text = { Text(menuString(R.string.collection_queue_description)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmQueue = false
                    onQueueList(list.id)
                    if (listenAfter) orderedDocuments.firstOrNull()?.let { first ->
                        onOpenDocument(first)
                        com.veritas.reader.PlaybackStateStore.readerMode = com.veritas.reader.ReaderMode.LISTEN
                    }
                }) {
                    Text(menuString(R.string.collection_replace_queue))
                }
            },
            dismissButton = { TextButton(onClick = { confirmQueue = false; listenAfter = false }) { Text(menuString(R.string.ui_cancel)) } })
    }
    movingDocument?.let { document ->
        AlertDialog(onDismissRequest = { movingDocument = null },
            title = { Text(menuString(R.string.collection_move)) },
            text = {
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    SheetGroup {
                        destinations.forEach { destination ->
                            SheetItem(destination.title, onClick = {
                                movingDocument = null
                                onTransferDocument(list.id, destination.id, document.id)
                            })
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { movingDocument = null }) { Text(menuString(R.string.ui_cancel)) } })
    }
    if (showAdd) {
        val available = documentsById.values.filterNot { list.contains(it.id) }.sortedBy { it.title.lowercase() }
        PagedSheet("collection-add-sheet", Unit, null, { showAdd = false }) {
            SheetHeader(menuString(R.string.cl_add_books), list.title)
            if (available.isEmpty()) SheetNote(menuString(R.string.collection_no_more_files))
            Column {
                available.forEach { document ->
                    BookLine(document, document.sourceLabel, Modifier.clickable { onAddDocument(list.id, document.id) }, coverWidth = 40.dp) {
                        Icon(Icons.Filled.Add, menuString(R.string.collection_add_files), tint = VernMaterial.ink())
                    }
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(menuString(R.string.ui_delete_list)) },
            text = { Text(menuString(R.string.ui_this_removes_the_list_only_saved_readings_stay_in_your_library)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        onDeleteList(list.id)
                    }, colors = dangerTextColors()) {
                    Text(menuString(R.string.ui_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(menuString(R.string.ui_cancel)) }
            }
        )
    }
}

@Composable
private fun ReadingListDocumentRow(
    document: SavedDocument,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onOpen: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
    onTransfer: (() -> Unit)?
) {
    var showActions by remember(document.id) { mutableStateOf(false) }
    BookLine(document, document.sourceLabel.ifBlank { menuString(R.string.ui_text) }, Modifier.clickable { onOpen() }) {
        Box {
            IconButton(onClick = { showActions = true }) {
                Icon(Icons.Filled.MoreVert, menuString(R.string.collection_file_actions, document.title))
            }
            DropdownMenu(expanded = showActions, onDismissRequest = { showActions = false }) {
                if (canMoveUp) DropdownMenuItem(text = { Text(menuString(R.string.ui_up)) },
                    onClick = { showActions = false; onMoveUp() })
                if (canMoveDown) DropdownMenuItem(text = { Text(menuString(R.string.ui_down)) },
                    onClick = { showActions = false; onMoveDown() })
                if (onTransfer != null) DropdownMenuItem(text = { Text(menuString(R.string.collection_move)) },
                    onClick = { showActions = false; onTransfer() })
                DropdownMenuItem(text = { Text(menuString(R.string.ui_remove)) },
                    onClick = { showActions = false; onRemove() })
            }
        }
    }
}

private fun sortModeLabel(mode: VeritasReadingListSortMode): String =
    when (mode) {
        VeritasReadingListSortMode.MANUAL -> "Manual"
        VeritasReadingListSortMode.TITLE_ASCENDING -> "Title A-Z"
        VeritasReadingListSortMode.TITLE_DESCENDING -> "Title Z-A"
        VeritasReadingListSortMode.NEWEST_ADDED -> "Newest"
        VeritasReadingListSortMode.OLDEST_ADDED -> "Oldest"
    }

@Composable
fun ManageDocumentListsDialog(
    document: SavedDocument,
    catalog: VeritasReadingListCatalog,
    onDismiss: () -> Unit,
    onCreateReadingList: (String) -> Unit,
    onAddDocumentToReadingList: (String, String) -> Unit,
    onRemoveDocumentFromReadingList: (String, String) -> Unit
) {
    var newListTitle by rememberSaveable { mutableStateOf("") }
    val activeLists = catalog.activeLists

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            Button(onClick = onDismiss) { Text(menuString(R.string.ui_close)) }
        },
        title = {
            Text(
                text = menuString(R.string.ui_save_to_collection),
                style = MaterialTheme.typography.titleLarge)
        },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = menuString(R.string.ui_choose_collections_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (activeLists.isEmpty()) Text(menuString(R.string.ui_no_collections_yet), color = MaterialTheme.colorScheme.onSurfaceVariant)
                else Column {
                    activeLists.forEach { list ->
                        val containsDoc = list.contains(document.id)
                        CheckRow(list.title, containsDoc) {
                            if (containsDoc) onRemoveDocumentFromReadingList(list.id, document.id) else onAddDocumentToReadingList(list.id, document.id)
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(newListTitle, { newListTitle = it }, Modifier.weight(1f), singleLine = true,
                        label = { Text(menuString(R.string.ui_new_collection_name)) })
                    FilledTonalButton(enabled = newListTitle.isNotBlank(), onClick = {
                        onCreateReadingList(newListTitle)
                        newListTitle = ""
                    }) { Text(menuString(R.string.ui_create)) }
                }
            }
        }
    )
}

@Composable
private fun CheckRow(label: String, checked: Boolean, onToggle: () -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox) { onToggle() }.heightIn(min = 48.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Checkbox(checked, null)
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
