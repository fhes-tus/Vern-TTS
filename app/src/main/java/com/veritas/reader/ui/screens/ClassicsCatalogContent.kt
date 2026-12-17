package com.veritas.reader.ui.screens
import com.veritas.reader.ui.coverClick
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import com.veritas.reader.VernAlertDialog as AlertDialog

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material3.*
import com.veritas.reader.ui.kit.DropdownMenuItem
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.veritas.reader.*
import com.veritas.reader.R
import kotlinx.coroutines.launch
import com.veritas.reader.ui.kit.DropdownMenu
import com.veritas.reader.ui.kit.FilledTonalButton
import com.veritas.reader.ui.kit.FilterChip
import com.veritas.reader.ui.kit.LinearProgressIndicator
import com.veritas.reader.ui.kit.ModalBottomSheet
import com.veritas.reader.ui.kit.OutlinedButton
import com.veritas.reader.ui.kit.TextButton
import com.veritas.reader.ui.kit.VernMaterial

/** Embedded discovery shelves share Library's card and cover treatment, without dialog chrome. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ClassicsCatalogContent(
    documents: List<SavedDocument>,
    downloads: Map<String, ClassicDownloadState>,
    onDownload: (ClassicBookEntry) -> Unit,
    onCancel: (ClassicBookEntry) -> Unit,
    onOpen: (SavedDocument) -> Unit,
    onBrowse: (String, String, String) -> Unit,
    modifier: Modifier = Modifier,
    headerState: ClassicsHeaderState? = null,
    discoveryTipEnabled: Boolean = true,
    onToggleFavorite: (SavedDocument) -> Unit = {}
) {
    val floatingBottomPadding = LocalHomeBottomPadding.current
    val controls = headerState ?: rememberClassicsHeaderState()
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    var genre by rememberSaveable { mutableStateOf("All") }
    var sort by rememberSaveable { mutableStateOf("Featured") }
    var previewId by rememberSaveable { mutableStateOf<String?>(null) }
    var showExplorer by rememberSaveable { mutableStateOf(false) }
    var explorerQuery by rememberSaveable { mutableStateOf("") }
    val context = LocalContext.current
    val discoveryPreferences = remember(context) {
        context.getSharedPreferences("vern_classics_discovery", Context.MODE_PRIVATE)
    }
    var showDiscoveryTip by rememberSaveable {
        mutableStateOf(!discoveryPreferences.getBoolean("book_explorer_tip_seen", false))
    }
    val explorerTitle = menuString(R.string.book_explorer_title)
    fun dismissDiscoveryTip() {
        discoveryPreferences.edit().putBoolean("book_explorer_tip_seen", true).apply()
        showDiscoveryTip = false
    }
    fun openExplorer() {
        focusManager.clearFocus()
        explorerQuery = controls.query.trim()
        showExplorer = true
    }
    fun downloadOrExplore(book: ClassicBookEntry) {
        if (book.useBookExplorer) {
            previewId = null
            dismissDiscoveryTip()
            openExplorer()
            explorerQuery = "${book.title} ${book.author}"
        } else {
            onDownload(book)
        }
    }
    val listState = rememberLazyListState()
    val genres = remember { listOf("All") + CURATED_CLASSICS.map { it.genre }.distinct() }
    val filtered = remember(controls.query, genre, sort) {
        val result = CURATED_CLASSICS.filter {
            (genre == "All" || it.genre == genre) &&
                (controls.query.isBlank() || listOf(it.title, it.author, it.genre, it.description).any { value -> value.contains(controls.query.trim(), true) })
        }
        when (sort) {
            "Title" -> result.sortedBy { it.title }
            "Author" -> result.sortedBy { it.author }
            "Shortest" -> result.sortedBy { it.estimatedMinutes }
            else -> result
        }
    }
    fun state(book: ClassicBookEntry): ClassicDownloadState {
        if (findCatalogDocument(book, documents) != null) return ClassicDownloadState(ClassicDownloadPhase.AVAILABLE)
        // A completed work record is historical after a book is deleted.
        return catalogDownloadState(book, downloads)
    }
    LazyColumn(state = listState, modifier = modifier.fillMaxSize().testTag("classics_catalog"),
        contentPadding = PaddingValues(bottom = floatingBottomPadding + 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item("genres") {
            LazyRow(contentPadding = PaddingValues(horizontal = PageMargin), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(genres, key = { it }) { value ->
                    FilterChip(genre == value, { genre = value }, label = { Text(localizedCatalogLabel(value)) },
                        modifier = Modifier.testTag("classic_genre_$value"))
                }
            }
        }
        if (headerState == null) item("search") {
            Row(Modifier.padding(horizontal = PageMargin).fillMaxWidth()
                .onGloballyPositioned { com.veritas.reader.ui.OnboardingController.updateBounds("classics_shelves", it) },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LibrarySearchField(controls.query, { controls.query = it }, menuString(com.veritas.reader.R.string.filter_search_classics), Modifier.weight(1f).testTag("classics_search"))
                IconButton({ focusManager.clearFocus(); controls.listMode = !controls.listMode; scope.launch { listState.scrollToItem(0) } },
                    Modifier.size(38.dp).background(MaterialTheme.colorScheme.surfaceVariant, CircleShape).testTag("classics_view_mode")) {
                    Icon(if (controls.listMode) Icons.AutoMirrored.Filled.List else Icons.Filled.GridView,
                        if (controls.listMode) com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_show_horizontal_shelves) else com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_show_vertical_list),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        item("sort") {
            FlowRow(Modifier.fillMaxWidth().padding(horizontal = PageMargin), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(::openExplorer, Modifier.testTag("book_explorer_open"),
                    contentPadding = PaddingValues(vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Filled.Search, null, Modifier.size(18.dp))
                        Text(explorerTitle, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                var expanded by remember { mutableStateOf(false) }
                Box {
                    TextButton({ expanded = true }, Modifier.testTag("classics_sort")) { Text(menuString(com.veritas.reader.R.string.l10n_dynamic_070, localizedCatalogLabel(sort))) }
                    DropdownMenu(expanded, { expanded = false }) {
                        listOf("Featured", "Title", "Author", "Shortest").forEach { value ->
                            DropdownMenuItem({ Text(localizedCatalogLabel(value)) }, { sort = value; expanded = false },
                                modifier = Modifier.testTag("classics_sort_$value"))
                        }
                    }
                }
            }
        }
        if (controls.query.isBlank() && genre == "All" && sort == "Featured") {
            item("featured") {
                val book = getBookOfTheWeek()
                Box(Modifier.fillMaxWidth().testTag("classic_featured").clickable { previewId = book.id }) {
                    Row(Modifier.padding(horizontal = PageMargin, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        ClassicBookCover(book, width = 88.dp, height = 132.dp)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_this_week_s_pick), style = MaterialTheme.typography.labelMedium, color = VernMaterial.ink())
                            Text(book.title, style = MaterialTheme.typography.titleLarge.asBookTitle(), maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(book.author, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.l10n_dynamic_071, com.veritas.reader.ui.screens.localizedCatalogLabel(book.genre), com.veritas.reader.ui.screens.localizedUiValue(book.estimatedMinutes)), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
        if (filtered.isEmpty()) item("empty") {
            LibraryBookSurface(Modifier.padding(horizontal = PageMargin).fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_no_books_found), style = MaterialTheme.typography.titleMedium)
                    if (controls.query.isNotBlank()) {
                        Text(menuString(R.string.book_explorer_search, controls.query.trim(), explorerTitle), style = MaterialTheme.typography.bodyMedium)
                        FREE_BOOK_SITES.forEach { site ->
                            OutlinedButton({ onBrowse(site.url, site.name, controls.query.trim()) }, Modifier.fillMaxWidth()
                                .testTag("classic_archive_${site.name}")) {
                                Icon(Icons.Outlined.Public, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(localizedUiValue(site.name))
                            }
                        }
                    } else Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_try_another_title_author_or_genre), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton({ controls.query = ""; genre = "All" }) { Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_show_all_books)) }
                }
            }
        }
        if (controls.listMode) {
            items(filtered, key = { "book_${it.id}" }) { book ->
                ClassicCatalogRow(book, state(book), { previewId = book.id }, {
                    val installed = findCatalogDocument(book, documents)
                    if (installed != null) onOpen(installed) else if (book.editions.isNotEmpty()) previewId = book.id else downloadOrExplore(book)
                }, { onCancel(book) }, onText = { findCatalogDocument(book, documents)?.let(onOpen) ?: run { previewId = book.id } })
            }
        } else {
        val shelves = if (genre == "All") filtered.groupBy { it.genre } else mapOf(genre to filtered)
        shelves.forEach { (name, books) ->
            item("shelf_$name") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(Modifier.padding(horizontal = PageMargin).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(localizedCatalogLabel(name), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                        Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.l10n_dynamic_074, com.veritas.reader.ui.screens.localizedUiValue(books.size)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    LazyRow(contentPadding = PaddingValues(horizontal = PageMargin), horizontalArrangement = Arrangement.spacedBy(18.dp),
                        modifier = Modifier.testTag("classic_shelf_$name")) {
                        items(books, key = { it.id }) { book ->
                            ClassicShelfCard(book, state(book), { previewId = book.id }, {
                                val installed = findCatalogDocument(book, documents)
                                if (installed != null) onOpen(installed) else if (book.editions.isNotEmpty()) previewId = book.id else downloadOrExplore(book)
                            }, { onCancel(book) }, onText = { findCatalogDocument(book, documents)?.let(onOpen) ?: run { previewId = book.id } })
                        }
                    }
                }
            }
        }
        }
        item("archives") {
            Column(Modifier.padding(horizontal = PageMargin)) {
                TextButton(::openExplorer, Modifier.testTag("book_explorer_footer_open")) {
                    Text(menuString(R.string.book_explorer_open, explorerTitle))
                }
            }
        }
    }
    val pageVisible = LocalLibraryPageVisible.current
    if (showDiscoveryTip && pageVisible && discoveryTipEnabled &&
        com.veritas.reader.ui.OnboardingController.activeStep == null && !showExplorer) {
        AlertDialog(onDismissRequest = ::dismissDiscoveryTip, modifier = Modifier.testTag("book_explorer_intro"),
            title = { Text(menuString(R.string.book_explorer_intro_title)) },
            text = { Text(menuString(R.string.book_explorer_intro_message, explorerTitle)) },
            confirmButton = {
                TextButton({ dismissDiscoveryTip(); openExplorer() }, Modifier.testTag("book_explorer_intro_open")) {
                    Text(menuString(R.string.book_explorer_open, explorerTitle))
                }
            },
            dismissButton = {
                TextButton(::dismissDiscoveryTip, Modifier.testTag("book_explorer_intro_dismiss")) {
                    Text(menuString(R.string.book_explorer_keep_browsing))
                }
            })
    }
    if (showExplorer) BookExplorerSheet(explorerQuery, { showExplorer = false }, onBrowse)
    CURATED_CLASSICS.firstOrNull { it.id == previewId }?.let { book ->
        ClassicBookDetailSheet(book, documents, state(book).busy,
            onDismiss = { previewId = null }, onDownloadBook = ::downloadOrExplore, onOpenBook = onOpen,
            downloadState = state(book), onCancelDownload = { onCancel(book) },
            editionDownloadStates = downloads, onCancelEdition = onCancel, onToggleFavorite = onToggleFavorite)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BookExplorerSheet(query: String, onDismiss: () -> Unit, onBrowse: (String, String, String) -> Unit) {
    val title = menuString(R.string.book_explorer_title)
    ModalBottomSheet(onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = VeritasPackStyle.sheetShape(), containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.testTag("book_explorer_sheet")) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp)) {
            Text(title, Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.titleLarge)
            Text(menuString(R.string.book_explorer_description), Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (query.isNotBlank()) Text(menuString(R.string.book_explorer_search, query, title),
                Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.labelLarge)
            Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                SheetGroup {
                    FREE_BOOK_SITES.forEach { site ->
                        SheetItem(site.name, modifier = Modifier.testTag("book_explorer_site_${site.name}"),
                            trailing = { Icon(Icons.Filled.OpenInNew, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                            onClick = {
                                onDismiss()
                                onBrowse(site.url, site.name, query)
                            })
                    }
                }
            }
        }
    }
}

@Composable
private fun ClassicShelfCard(book: ClassicBookEntry, state: ClassicDownloadState, onPreview: () -> Unit, onAction: () -> Unit, onCancel: () -> Unit,
    onText: () -> Unit = onPreview) {
    val actionLabel = localizedClassicCatalogAction(book, state)
    val previewLabel = menuString(R.string.classic_details_for_book, book.title)
    Column(Modifier.width(112.dp).testTag("classic_card_${book.id}"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        // The cover opens the details; the name opens the book once it is in the library.
        Box(Modifier.coverClick(previewLabel, onClick = onPreview)) { ClassicBookCover(book, width = 112.dp, height = 168.dp) }
        Spacer(Modifier.height(6.dp))
        Column(Modifier.clickable(onClick = onText)) {
            Text(book.title, style = MaterialTheme.typography.titleSmall.asBookTitle(), minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(book.author, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (state.busy) {
            if (state.percent != null) LinearProgressIndicator(progress = { state.percent / 100f }, modifier = Modifier.fillMaxWidth())
            else LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        // One quiet link under each book: a filled button on every cover would shout over the covers.
        TextButton(if (state.busy) onCancel else onAction, contentPadding = PaddingValues(horizontal = 0.dp)) {
            Text(if (state.busy) menuString(R.string.ui_cancel) else actionLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (state.phase == ClassicDownloadPhase.FAILED) Text(menuString(R.string.ui_download_failed_tap_retry),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }
}

@Composable
private fun ClassicCatalogRow(book: ClassicBookEntry, state: ClassicDownloadState,
    onPreview: () -> Unit, onAction: () -> Unit, onCancel: () -> Unit, onText: () -> Unit = onPreview) {
    val actionLabel = localizedClassicCatalogAction(book, state)
    val previewLabel = menuString(R.string.classic_details_for_book, book.title)
    Box(Modifier.padding(horizontal = PageMargin).fillMaxWidth().testTag("classic_row_${book.id}")) {
        Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.coverClick(previewLabel, onClick = onPreview)) {
                ClassicBookCover(book, width = 64.dp, height = 96.dp)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Column(Modifier.clickable(onClick = onText)) {
                    Text(book.title, style = MaterialTheme.typography.titleMedium.asBookTitle(),
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("${book.author} · ${localizedCatalogLabel(book.genre)}", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(book.description, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.l10n_dynamic_076, com.veritas.reader.ui.screens.localizedUiValue(book.estimatedMinutes)), Modifier.weight(1f), style = MaterialTheme.typography.labelSmall)
                    FilledTonalButton(if (state.busy) onCancel else onAction,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                        Text(if (state.busy) menuString(R.string.ui_cancel) else actionLabel, style = MaterialTheme.typography.labelSmall)
                    }
                }
                if (state.busy) {
                    Text(actionLabel, style = MaterialTheme.typography.labelSmall)
                    if (state.percent != null) LinearProgressIndicator(progress = { state.percent / 100f }, modifier = Modifier.fillMaxWidth())
                    else LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                if (state.phase == ClassicDownloadPhase.FAILED)
                    Text(com.veritas.reader.ui.screens.menuString(com.veritas.reader.R.string.ui_download_failed_tap_retry), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}
