package com.veritas.reader.ui.screens

import com.veritas.reader.ui.VeritasMotion
import com.veritas.reader.ui.animateVeritasItem
import androidx.compose.ui.platform.testTag

import android.content.Context
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.CardDefaults
import com.veritas.reader.ui.kit.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.core.content.edit
import com.veritas.reader.LibraryViewMode
import com.veritas.reader.ResolvedVeritasFeature
import com.veritas.reader.SavedDocument
import com.veritas.reader.SoftChip
import com.veritas.reader.VeritasFeatureContext
import com.veritas.reader.VeritasFeatureId
import com.veritas.reader.VeritasFeatureRegistry
import com.veritas.reader.VeritasFeatureSurface
import com.veritas.reader.ui.OnboardingController
import com.veritas.reader.ui.ReaderUi
import com.veritas.reader.canReorderLibraryDocuments
import com.veritas.reader.ui.kit.Card
import com.veritas.reader.ui.kit.DropdownMenu
import com.veritas.reader.ui.kit.OutlinedButton
import com.veritas.reader.ui.kit.TextButton


@Composable
internal fun LibraryBooksTab(
    documents: List<SavedDocument>,
    queuedDocuments: List<SavedDocument>,
    uiState: ReaderUi,
    libraryListState: LazyListState,
    libraryQuery: String,
    onLibraryQueryChange: (String) -> Unit,
    statusFilter: String,
    onStatusFilterChange: (String) -> Unit,
    sourceFilter: String,
    onSourceFilterChange: (String) -> Unit,
    collectionFilter: String,
    onCollectionFilterChange: (String) -> Unit,
    readingListFilter: String,
    onReadingListFilterChange: (String) -> Unit,
    sortMode: String,
    onSortModeChange: (String) -> Unit,
    columnCount: Int,
    libraryViewMode: LibraryViewMode,
    onLibraryViewModeChange: (LibraryViewMode) -> Unit,
    selectedDocumentIds: Set<String>,
    onSelectedDocumentIdsChange: (Set<String>) -> Unit,
    onBatchFavoriteDocuments: (Set<String>) -> Unit,
    onBatchQueueDocuments: (Set<String>) -> Unit,
    onShowBatchCollectionDialog: () -> Unit,
    onConfirmBatchDelete: () -> Unit,
    onOpenDocument: (SavedDocument) -> Unit,
    onDeleteDocument: (SavedDocument) -> Unit,
    onToggleQueue: (SavedDocument) -> Unit,
    onMoveQueueUp: (SavedDocument) -> Unit,
    onMoveQueueDown: (SavedDocument) -> Unit,
    onToggleFavorite: (SavedDocument) -> Unit,
    onRenameDocument: (SavedDocument) -> Unit,
    onSetCollection: (SavedDocument) -> Unit,
    onShowDetails: (SavedDocument) -> Unit,
    onManageLists: (SavedDocument) -> Unit,
    onImportFile: () -> Unit,
    onOpenReadingLists: () -> Unit,
    onOpenReadingHistory: () -> Unit,
    onSearchLibraryContent: (String) -> Unit,
    onRefreshMainPage: () -> Unit,
    isQueued: (SavedDocument) -> Boolean,
    customOrder: List<String> = emptyList(),
    onCustomOrder: (List<String>) -> Unit = {},
    onVisibleDocumentIds: (List<String>) -> Unit = {},
    sharedTransitionScope: androidx.compose.animation.SharedTransitionScope? = null,
    animatedVisibilityScope: androidx.compose.animation.AnimatedVisibilityScope? = null,
    filters: @Composable () -> Unit = {},
    onOpenPcBook: (SavedDocument) -> Unit = {},
    onHidePcBook: (SavedDocument) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val floatingBottomPadding = LocalHomeBottomPadding.current

    var lastMainPageRefreshAt by remember { mutableLongStateOf(0L) }
    var showLibraryViewMenu by remember { mutableStateOf(false) }
    var showBatchMenu by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val libraryPrefs = remember { context.getSharedPreferences("veritas_library_settings", Context.MODE_PRIVATE) }
    val selectionMode = selectedDocumentIds.isNotEmpty()
    val syncState by com.veritas.reader.SyncCenter.state.collectAsState()
    val pcBooks = syncState.books
    var askedPc by remember { mutableStateOf(false) }
    PcBookProblem(syncState, askedPc) { askedPc = false }
    val hasActiveFilters = libraryQuery.isNotBlank() || statusFilter != "All" || sourceFilter != "All" ||
        collectionFilter != "All" || readingListFilter != "All"
    // The first drag changes the sort to the reader's own order; the list stays where the book was dropped.
    var sortedByDrag by remember { mutableStateOf(false) }
    LaunchedEffect(libraryQuery, statusFilter, sourceFilter, collectionFilter, readingListFilter, sortMode) {
        if (sortedByDrag) sortedByDrag = false else libraryListState.requestScrollToItem(0)
    }
    val selectedHomeTab = VeritasHomeTab.LIBRARY

    val libraryFeatures = remember(documents.size, queuedDocuments.size) {
        VeritasFeatureRegistry.resolve(
            VeritasFeatureSurface.LIBRARY_OVERFLOW,
            VeritasFeatureContext(
                hasSavedDocument = documents.isNotEmpty(),
                queueCount = queuedDocuments.size
            )
        ).associateBy { it.definition.id }
    }

    val visibleDocuments by remember(documents, queuedDocuments, libraryQuery, statusFilter, sourceFilter, collectionFilter, readingListFilter, sortMode, customOrder, uiState.readingListCatalog) {
        derivedStateOf {
            documents.asSequence()
                .filter { doc ->
                    val q = libraryQuery.trim()
                    q.isBlank() || doc.title.contains(q, ignoreCase = true) || doc.preview.contains(q, ignoreCase = true) || doc.sourceLabel.contains(q, ignoreCase = true) || uiState.readingListCatalog.activeLists.any { list -> list.contains(doc.id) && list.title.contains(q, ignoreCase = true) }
                }
                .filter { doc ->
                    when (statusFilter) {
                        "Favorites" -> doc.favorite
                        "Queued" -> isQueued(doc)
                        "Unread" -> doc.currentIndex <= 0
                        "In progress" -> doc.chunkCount > 1 && doc.currentIndex in 1 until doc.chunkCount - 1
                        "Completed" -> com.veritas.reader.isLibraryDocumentCompleted(doc)
                        else -> true
                    }
                }
                .filter { doc -> sourceFilter == "All" || doc.sourceLabel == sourceFilter }
                .filter { doc ->
                    when (collectionFilter) {
                        "All" -> true
                        "Unfiled" -> doc.collection.isBlank()
                        else -> doc.collection == collectionFilter
                    }
                }
                .filter { doc ->
                    if (readingListFilter == "All") {
                        true
                    } else {
                        val list = uiState.readingListCatalog.list(readingListFilter)
                        list?.contains(doc.id) == true
                    }
                }
                .toList()
                .let { list ->
                    com.veritas.reader.sortLibraryDocuments(
                        list, sortMode,
                        queueOrder = if (statusFilter == "Queued") queuedDocuments.map { it.id } else null,
                        customOrder = customOrder
                    )
                }
        }
    }

    val density = LocalDensity.current
    val reduceMotion = VeritasMotion.scheme.reduceMotion
    val haptic = LocalHapticFeedback.current
    val reorder = rememberLibraryReorderState()
    val tipContext = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(visibleDocuments) { onVisibleDocumentIds(visibleDocuments.map { it.id }) }
    var localDocuments by remember(visibleDocuments) { mutableStateOf(visibleDocuments) }

    LaunchedEffect(visibleDocuments) {
        if (!reorder.active) {
            localDocuments = visibleDocuments
        }
    }


                                Column(modifier = Modifier.fillMaxSize()) {
                                    if (libraryQuery.trim().length >= 3) {
                                        TextButton(
                                            onClick = {
                                                onSearchLibraryContent(libraryQuery)

                                            },
                                            modifier = Modifier.fillMaxWidth().padding(horizontal = PageMargin)
                                        ) {
                                            Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.l10n_dynamic_084, com.veritas.reader.ui.screens.localizedUiValue(libraryQuery.trim())))
                                        }
                                    }

                                    LazyColumn(
                                        modifier = Modifier
                                            .testTag("library-books-list")
                                            .staggeredEntrance(1)
                                            .fillMaxSize()
                                            .libraryReorderGestures(reorder, enabled = !selectionMode, haptic = haptic,
                                                onSelect = { id -> onSelectedDocumentIdsChange(selectedDocumentIds + id) },
                                                onSwap = { dragged, target ->
                                                    val from = localDocuments.indexOfFirst { it.id == dragged }
                                                    val to = localDocuments.indexOfFirst { it.id == target }
                                                    if (from < 0 || to < 0 || !canReorderLibraryDocuments(localDocuments[from], localDocuments[to])) false
                                                    else { localDocuments = localDocuments.toMutableList().apply { add(to, removeAt(from)) }; true }
                                                },
                                                onDrop = { VernTips.markSeen(tipContext, VernTip.ARRANGE)
                                                    // The queue has its own order, which is changed in the queue.
                                                    if (statusFilter == "Queued") localDocuments = visibleDocuments
                                                    else {
                                                        sortedByDrag = sortMode != com.veritas.reader.CUSTOM_ORDER
                                                        onCustomOrder(com.veritas.reader.libraryOrderAfterDrag(
                                                            com.veritas.reader.sortLibraryDocuments(documents, sortMode, customOrder = customOrder).map { it.id },
                                                            localDocuments.map { it.id }))
                                                    }
                                                })
                                            .pointerInput(libraryListState) {
                                                var pullDistance = 0f
                                                detectVerticalDragGestures(
                                                    onDragStart = { pullDistance = 0f },
                                                    onVerticalDrag = { _, dragAmount ->
                                                        val atTop = libraryListState.firstVisibleItemIndex == 0 && libraryListState.firstVisibleItemScrollOffset == 0
                                                        if (atTop && dragAmount > 0f) pullDistance += dragAmount
                                                    },
                                                    onDragEnd = {
                                                        val now = System.currentTimeMillis()
                                                        if (pullDistance > 120f && now - lastMainPageRefreshAt > 1500L) {
                                                            lastMainPageRefreshAt = now
                                                            onRefreshMainPage()
                                                        }
                                                        pullDistance = 0f
                                                    },
                                                    onDragCancel = { pullDistance = 0f }
                                                )
                                            }
                                            .padding(horizontal = PageMargin),
                                        state = libraryListState,
                                        contentPadding = PaddingValues(top = 0.dp, bottom = floatingBottomPadding + 92.dp),
                                        verticalArrangement = Arrangement.spacedBy(if (libraryViewMode == LibraryViewMode.TILES) 16.dp else 6.dp)
                                    ) {
                                        item("library_filters") { filters() }
        if (!selectionMode && documents.isNotEmpty()) item("library-results-summary") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (hasActiveFilters) com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.l10n_dynamic_085, com.veritas.reader.ui.screens.localizedUiValue(visibleDocuments.size), com.veritas.reader.ui.screens.localizedUiValue(documents.size)) else com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.l10n_dynamic_204, com.veritas.reader.ui.screens.localizedUiValue(documents.size)),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (hasActiveFilters) TextButton(onClick = {
                    onLibraryQueryChange("")
                    onStatusFilterChange("All")
                    onSourceFilterChange("All")
                    onCollectionFilterChange("All")
                    onReadingListFilterChange("All")
                }) { Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_reset)) }
                LibrarySortControl(sortMode, onSortModeChange)
            }
        }
        // Picked books show their count and actions in the header and the floating bar (LibraryScreen).

        if (documents.isEmpty()) {
            item { EmptyLibraryCard(onImportFile = onImportFile) }
        } else if (visibleDocuments.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(modifier = Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(if (libraryQuery.isNotBlank()) com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.l10n_dynamic_088, com.veritas.reader.ui.screens.localizedUiValue(libraryQuery.trim())) else com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_no_matching_readings), style = MaterialTheme.typography.titleMedium)
                        Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_clear_the_search_or_change_filters_to_see_more_saved_readings), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        OutlinedButton(
                            onClick = {
                                onLibraryQueryChange("")
                                onStatusFilterChange("All")
                                onSourceFilterChange("All")
                                onCollectionFilterChange("All")
                                onReadingListFilterChange("All")
                            }
                        ) {
                            Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_clear_filters))
                        }
                    }
                }
            }
        } else {
            if (libraryViewMode == LibraryViewMode.TILES) {
                itemsIndexed(localDocuments.chunked(columnCount), key = { index, _ -> "grid-row-$index" }, contentType = { _, _ -> "book-row" }) { _, rowDocs ->
                    // The row holding the lifted book is raised above the other rows, so the book passes over them.
                    BoxWithConstraints(Modifier.fillMaxWidth()
                        .zIndex(if (rowDocs.any { it.id == reorder.draggingId || it.id == reorder.settlingId }) 100f else 0f)) {
                    val tileWidth = (maxWidth - 16.dp * (columnCount - 1)) / columnCount
                    Row(
                        modifier = animateVeritasItem()
                            .fillMaxWidth()
                            .zIndex(if (rowDocs.any { it.id == reorder.draggingId || it.id == reorder.settlingId }) 100f else 1f),
                        horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally)
                    ) {
                        rowDocs.forEach { doc -> androidx.compose.runtime.key(doc.id) {

                            DocumentTileCard(
                                document = doc,
                                isQueued = isQueued(doc),
                                selectionMode = selectionMode,
                                selected = doc.id in selectedDocumentIds,
                                onOpen = { onOpenDocument(doc) },
                                onLongPress = {},
                                onToggleSelected = {
                                    onSelectedDocumentIdsChange(if (doc.id in selectedDocumentIds) selectedDocumentIds - doc.id else selectedDocumentIds + doc.id)
                                },
                                onDelete = { onDeleteDocument(doc) },
                                onToggleQueue = { onToggleQueue(doc) },
                                onMoveQueueUp = { onMoveQueueUp(doc) },
                                onMoveQueueDown = { onMoveQueueDown(doc) },
                                onToggleFavorite = { onToggleFavorite(doc) },
                                onRename = { onRenameDocument(doc) },
                                onSetCollection = { onSetCollection(doc) },
                                onShowDetails = { onShowDetails(doc) },
                                modifier = Modifier.width(tileWidth)
                                    .libraryReorderItem(reorder, doc.id, localDocuments.indexOf(doc), reduceMotion),
                                onManageLists = { onManageLists(doc) },
                                sharedTransitionScope = sharedTransitionScope,
                                animatedVisibilityScope = animatedVisibilityScope
                            )
                        } }
                        val remainder = columnCount - rowDocs.size
                        repeat(remainder) {
                            Spacer(modifier = Modifier.width(tileWidth))
                        }
                    }
                }
                }
            } else {
                itemsIndexed(localDocuments, key = { _, doc -> doc.id }, contentType = { _, _ -> "book" }) { _, doc ->

                    DocumentCard(
                        document = doc,
                        isQueued = isQueued(doc),
                        viewMode = libraryViewMode,
                        selectionMode = selectionMode,
                        selected = doc.id in selectedDocumentIds,
                        onOpen = { onOpenDocument(doc) },
                        onLongPress = {},
                        onToggleSelected = {
                            onSelectedDocumentIdsChange(if (doc.id in selectedDocumentIds) selectedDocumentIds - doc.id else selectedDocumentIds + doc.id)
                        },
                        onDelete = { onDeleteDocument(doc) },
                        onToggleQueue = { onToggleQueue(doc) },
                        onMoveQueueUp = { onMoveQueueUp(doc) },
                        onMoveQueueDown = { onMoveQueueDown(doc) },
                        onToggleFavorite = { onToggleFavorite(doc) },
                        onRename = { onRenameDocument(doc) },
                        onSetCollection = { onSetCollection(doc) },
                        onShowDetails = { onShowDetails(doc) },
                        onManageLists = { onManageLists(doc) },
                        modifier = Modifier
                            .libraryReorderItem(reorder, doc.id, localDocuments.indexOf(doc), reduceMotion),
                        sharedTransitionScope = sharedTransitionScope,
                        animatedVisibilityScope = animatedVisibilityScope
                    )
                }
            }
        }

        if (!selectionMode && !hasActiveFilters && pcBooks.isNotEmpty()) {
            item("pc-shelf") { PcShelfHead() }
            if (libraryViewMode == LibraryViewMode.TILES) itemsIndexed(pcBooks.chunked(columnCount), key = { _, row -> row.first().id }) { _, row ->
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp)) {
                    row.forEach { book -> PcBook(book, book.id in syncState.arriving, true, { askedPc = true; onOpenPcBook(book) }, { onHidePcBook(book) }, Modifier.weight(1f)) }
                    repeat(columnCount - row.size) { Spacer(Modifier.weight(1f)) }
                }
            } else itemsIndexed(pcBooks, key = { _, book -> book.id }) { _, book ->
                PcBook(book, book.id in syncState.arriving, false, { askedPc = true; onOpenPcBook(book) }, { onHidePcBook(book) })
            }
        }

        item { Spacer(modifier = Modifier.height(22.dp)) }
                                    }
                                }

}
