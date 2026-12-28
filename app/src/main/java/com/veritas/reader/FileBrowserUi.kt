package com.veritas.reader

import androidx.compose.material.icons.filled.Add
import android.content.Context
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import com.veritas.reader.ui.kit.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.veritas.reader.VernDialog as Dialog
import com.veritas.reader.ui.kit.Button
import com.veritas.reader.ui.kit.DropdownMenu
import com.veritas.reader.ui.kit.FilterChip
import com.veritas.reader.ui.kit.TextButton
import com.veritas.reader.ui.kit.vernWell
import com.veritas.reader.ui.screens.FeatureDropdownMenuItem
import com.veritas.reader.ui.screens.PageMargin
import com.veritas.reader.ui.screens.localizedCatalogLabel
import com.veritas.reader.ui.screens.localizedUiValue
import com.veritas.reader.ui.screens.menuString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

private val browserSelectionSaver = InMemorySaver<SnapshotStateList<VeritasBrowserFile>>()

@Composable
internal fun FileBrowserDialog(
    roots: List<VeritasBrowserRoot>,
    entries: List<VeritasBrowserFile>,
    location: VeritasBrowserLocation?,
    canGoUp: Boolean,
    scanning: Boolean,
    message: String?,
    allFilesAccessGranted: Boolean,
    importing: Boolean,
    importingName: String,
    onDismiss: () -> Unit,
    onPickFolder: () -> Unit,
    onRequestAllFilesAccess: () -> Unit,
    onOpenFilePicker: () -> Unit,
    onRefresh: () -> Unit,
    onGoUp: () -> Unit,
    onEnterDirectory: (VeritasBrowserFile) -> Unit,
    onRemoveAllAccess: () -> Unit,
    onImportFile: (VeritasBrowserFile) -> Unit,
    onImportMultipleFiles: (List<VeritasBrowserFile>, Boolean) -> Unit,
    onDeleteFiles: (List<VeritasBrowserFile>) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val selectedFiles = rememberSaveable(saver = browserSelectionSaver) { mutableStateListOf<VeritasBrowserFile>() }
    // Deleting reaches the user's own storage and cannot be undone, so nothing is removed
    // until this is confirmed with the files named.
    var pendingDelete by remember { mutableStateOf<List<VeritasBrowserFile>>(emptyList()) }

    FileBrowserDeleteConfirmationDialog(
        doomedFiles = pendingDelete,
        onConfirmDelete = {
            onDeleteFiles(pendingDelete)
            selectedFiles.clear()
            pendingDelete = emptyList()
        },
        onDismiss = { pendingDelete = emptyList() }
    )

    var query by rememberSaveable { mutableStateOf("") }
    var selectionLocation by rememberSaveable { mutableStateOf(location.toString()) }
    LaunchedEffect(location) {
        // The words looked for in one folder say nothing about the next.
        if (selectionLocation != location.toString()) { selectedFiles.clear(); query = "" }
        selectionLocation = location.toString()
    }

    var selectedTab by rememberSaveable { mutableStateOf(VeritasBrowserTab.ALL) }
    // Phone storage lists every readable file first, so folders need their own way in.
    var foldersOnly by rememberSaveable { mutableStateOf(false) }
    var sortMode by rememberSaveable { mutableStateOf(VeritasBrowserSort.NAME) }
    var sortAscending by rememberSaveable { mutableStateOf(true) }
    var showMoreMenu by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val browserPrefs = remember { context.getSharedPreferences("veritas_library_settings", Context.MODE_PRIVATE) }
    var viewMode by remember {
        mutableStateOf(
            runCatching {
                LibraryViewMode.valueOf(
                    browserPrefs.getString("file_view_mode", LibraryViewMode.TILES.name) ?: LibraryViewMode.TILES.name
                )
            }.getOrDefault(LibraryViewMode.TILES)
        )
    }
    var showSortDialog by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showViewMenu by remember { mutableStateOf(false) }
    val browserFeatures = remember(roots, allFilesAccessGranted) {
        VeritasFeatureRegistry.resolve(
            VeritasFeatureSurface.FILE_BROWSER_OVERFLOW,
            VeritasFeatureContext(hasFileBrowserSession = roots.isNotEmpty() || allFilesAccessGranted)
        ).associateBy { it.definition.id }
    }
    val activeQuery = query.trim()
    val activeTab = selectedTab
    val activeSort = sortMode
    val ascending = sortAscending
    val sortLocale = LocalLocale.current.platformLocale
    var displayedEntries by remember(location, activeTab, activeQuery) {
        mutableStateOf<List<VeritasBrowserFile>?>(null)
    }
    LaunchedEffect(location, entries, activeQuery, activeTab, activeSort, ascending, sortLocale) {
        displayedEntries = withContext(Dispatchers.Default) {
            val jobContext = currentCoroutineContext()
            val filtered = entries.filter { file ->
                jobContext.ensureActive()
                (activeTab == VeritasBrowserTab.ALL || file.isDirectory || file.type == activeTab) &&
                    (activeQuery.isEmpty() ||
                        file.name.contains(activeQuery, ignoreCase = true) ||
                        file.rootLabel.contains(activeQuery, ignoreCase = true) ||
                        file.relativePath.contains(activeQuery, ignoreCase = true))
            }
            val comparator = when (activeSort) {
                VeritasBrowserSort.NAME -> compareBy<VeritasBrowserFile> { it.name.lowercase(sortLocale) }
                VeritasBrowserSort.DATE -> compareBy { it.modifiedAt }
                VeritasBrowserSort.SIZE -> compareBy { it.sizeBytes }
                VeritasBrowserSort.PATH -> compareBy { it.relativePath.lowercase(sortLocale) }
            }
            val prioritized = compareBy<VeritasBrowserFile> { it.type == VeritasBrowserTab.OCR }
                .then(if (ascending) comparator else comparator.reversed())
                .thenByDescending { it.modifiedAt }
            filtered.sortedWith(prioritized)
        }
    }
    val visibleEntries = displayedEntries.orEmpty()
    val tabCounts = remember(entries) {
        IntArray(VeritasBrowserTab.entries.size).also { counts ->
            for (file in entries) {
                if (file.isDirectory) continue
                counts[VeritasBrowserTab.ALL.ordinal]++
                if (file.type != VeritasBrowserTab.ALL) counts[file.type.ordinal]++
            }
        }
    }

    val folders = remember(visibleEntries, canGoUp, activeQuery) {
        val list = visibleEntries.filter { it.isDirectory }
        if (canGoUp && activeQuery.isEmpty()) {
            listOf(
                VeritasBrowserFile(
                    uri = Uri.parse("vern://parent_directory"),
                    name = GO_UP_FILE_NAME,
                    mimeType = "",
                    sizeBytes = 0L,
                    modifiedAt = 0L,
                    rootLabel = "",
                    relativePath = "",
                    isDirectory = true,
                    isSupported = true,
                    targetLocation = VeritasBrowserLocation(rootLabel = "Parent")
                )
            ) + list
        } else {
            list
        }
    }
    val files = remember(visibleEntries, foldersOnly) {
        if (foldersOnly) emptyList() else visibleEntries.filterNot { it.isDirectory }
    }

    val selectedUris by remember { derivedStateOf { selectedFiles.mapTo(HashSet()) { it.uri } } }
    val visibleSelectedCount = remember(files, selectedUris) {
        if (selectedUris.isEmpty()) 0 else files.count { it.uri in selectedUris }
    }
    val selectable = remember(files) { files.filter { it.isSupported } } // An approved folder also lists files Vern cannot read.
    val allVisibleSelected = selectable.isNotEmpty() && visibleSelectedCount == selectable.size

    val toggleSelectAllForActiveFilter: () -> Unit = {
        if (allVisibleSelected) {
            val visibleUris = files.map { it.uri }.toSet()
            selectedFiles.removeAll { it.uri in visibleUris }
        } else {
            val toAdd = selectable.filter { it.uri !in selectedUris }
            selectedFiles.addAll(toAdd)
        }
    }

    val floatingGlass = VeritasPackStyle.glassChromeEnabled() && isDeviceGlassCapable()
    val fileBackdrop = if (floatingGlass) rememberVeritasLayerBackdrop() else null
    Dialog(
        // Back undoes one step at a time: the selection, the search, the folder, then the browser.
        onDismissRequest = {
            when {
                selectedFiles.isNotEmpty() -> selectedFiles.clear()
                query.isNotEmpty() -> query = ""
                canGoUp -> onGoUp()
                else -> onDismiss()
            }
        },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        val dialogView = LocalView.current
        val lightBars = MaterialTheme.colorScheme.background.luminance() > .45f
        SideEffect {
            (dialogView.parent as? DialogWindowProvider)?.window?.let { window ->
                androidx.core.view.WindowCompat.getInsetsController(window, dialogView).apply {
                    isAppearanceLightStatusBars = lightBars
                    isAppearanceLightNavigationBars = lightBars
                }
            }
        }
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
        VeritasBackdropProvider(fileBackdrop) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .background(VeritasPackStyle.backgroundBrush(MaterialTheme.colorScheme)),
            contentAlignment = Alignment.TopCenter
        ) {
                BoxWithConstraints(
                    modifier.widthIn(max = com.veritas.reader.ui.kit.gridWidth()).fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)
                ) {
                val columnCount = when { maxWidth >= 900.dp -> 5; maxWidth >= 600.dp -> 3; else -> 2 }
                val density = LocalDensity.current
                val headerHeightLimit = maxHeight * if (com.veritas.reader.ui.kit.isShortWindow()) .65f else .5f
                var browseHeight by remember { mutableIntStateOf(0) }
                val browseClearance = with(density) { browseHeight.toDp() } + 44.dp
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .recordVeritasBackdrop(fileBackdrop, floatingGlass)
                        .background(VeritasPackStyle.backgroundBrush(MaterialTheme.colorScheme))
                        .testTag("file-browser-content")
                ) {
                // Nothing inside the recorded page may sample that recording: it would draw itself without end
                // (Notes selection bar crash, 21 December 2026). Glass in here takes its solid look.
                androidx.compose.runtime.CompositionLocalProvider(com.veritas.reader.LocalVeritasBackdrop provides null) {
                    Column(Modifier.fillMaxWidth().heightIn(max = headerHeightLimit)
                        .verticalScroll(rememberScrollState()).testTag("file-browser-header")) {
                    if (selectedFiles.isNotEmpty()) {
                        // Picked files: the same header and floating actions as Notes and the Library (owner, 21 December 2026).
                        com.veritas.reader.ui.screens.NotesSelectionHeader(selectedFiles.size, allVisibleSelected,
                            onToggleAll = toggleSelectAllForActiveFilter, onCancel = { selectedFiles.clear() })
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 60.dp)
                                .padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                IconButton(
                                    onClick = {
                                        if (canGoUp) {
                                            onGoUp()
                                        } else {
                                            onDismiss()
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = menuString(R.string.ui_back),
                                        tint = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                Spacer(modifier = Modifier.width(4.dp))
                                Column {
                                    Text(
                                        menuString(R.string.ui_file_browser),
                                        style = MaterialTheme.typography.headlineMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        when {
                                            allFilesAccessGranted -> menuString(R.string.l10n_dynamic_194, localizedUiValue(location?.label ?: menuString(R.string.l10n_fragment_phone_storage)))
                                            roots.isEmpty() -> menuString(R.string.ui_no_folders_approved)
                                            else -> location?.label
                                                ?: menuString(R.string.l10n_dynamic_195, localizedUiValue(roots.size))
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Box {
                                IconButton(
                                    onClick = { showMoreMenu = true },
                                    enabled = !importing
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.MoreVert,
                                        contentDescription = menuString(R.string.ui_more_options_86c0a35),
                                        tint = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                DropdownMenu(
                                    expanded = showMoreMenu,
                                    onDismissRequest = { showMoreMenu = false }) {
                                    DropdownMenuItem(
                                        text = { Text(menuString(R.string.ui_import_with_file_picker)) },
                                        enabled = !importing,
                                        onClick = {
                                            showMoreMenu = false
                                            onOpenFilePicker()
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(menuString(R.string.ui_go_up_25874ec)) },
                                        enabled = canGoUp,
                                        onClick = {
                                            showMoreMenu = false
                                            onGoUp()
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(menuString(R.string.ui_refresh_files)) },
                                        enabled = (roots.isNotEmpty() || allFilesAccessGranted) && !scanning,
                                        onClick = {
                                            showMoreMenu = false
                                            onRefresh()
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(if (allFilesAccessGranted) menuString(R.string.ui_all_files_access_granted) else menuString(R.string.ui_grant_all_files_access)) },
                                        enabled = !allFilesAccessGranted,
                                        onClick = {
                                            showMoreMenu = false
                                            onRequestAllFilesAccess()
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(menuString(R.string.ui_folders_to_scan)) },
                                        onClick = {
                                            showMoreMenu = false
                                            onPickFolder()
                                        }
                                    )
                                    FeatureDropdownMenuItem(
                                        feature = browserFeatures.requireResolvedFeature(
                                            VeritasFeatureId.FILE_BROWSER_SORTING
                                        ),
                                        label = menuString(R.string.l10n_sort_files),
                                        onClick = {
                                            showMoreMenu = false
                                            showSortDialog = true
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(menuString(R.string.ui_remove_all_files_access)) },
                                        enabled = roots.isNotEmpty(),
                                        onClick = {
                                            showMoreMenu = false
                                            onRemoveAllAccess()
                                        }
                                    )
                                }
                            }
                        }
                    }

                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .padding(horizontal = PageMargin)
                            .vernWell(VeritasPackStyle.fieldShape()),
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                        singleLine = true,
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.onSurface),
                        decorationBox = { innerTextField ->
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Search,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                                Box(
                                    modifier = Modifier.weight(1f),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    if (query.isEmpty()) {
                                        Text(
                                            text = menuString(R.string.ui_search_files),
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    innerTextField()
                                }
                            }
                        }
                    )

                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = PageMargin, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        VeritasBrowserTab.entries.forEach { tab ->
                            FilterChip(!foldersOnly && selectedTab == tab, { foldersOnly = false; selectedTab = tab }, label = {
                                Text("${localizedCatalogLabel(tab.label)} ${localizedUiValue(tabCounts[tab.ordinal])}", maxLines = 1)
                            })
                            if (tab == VeritasBrowserTab.ALL) FilterChip(foldersOnly, { foldersOnly = true; selectedTab = VeritasBrowserTab.ALL },
                                modifier = Modifier.testTag("file-browser-folders"), label = { Text(menuString(R.string.ui_folders), maxLines = 1) })
                        }
                    }

                    // Text buttons carry their own inset, so the row starts that much further out.
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box {
                            TextButton(onClick = { showSortMenu = true }) {
                                Text(localizedCatalogLabel(sortMode.label), maxLines = 1)
                                Icon(if (sortAscending) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                                    menuString(if (sortAscending) R.string.ui_ascending_order else R.string.ui_descending_order), Modifier.padding(start = 4.dp).size(18.dp))
                            }
                            DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                                VeritasBrowserSort.entries.forEach { mode ->
                                    DropdownMenuItem(
                                        text = { Text(menuString(R.string.l10n_dynamic_025, localizedUiValue(localizedCatalogLabel(mode.label)))) },
                                        trailingIcon = if (mode == sortMode) { { Icon(Icons.Filled.Check, null) } } else null,
                                        onClick = {
                                            sortMode = mode
                                            showSortMenu = false
                                        }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text(if (sortAscending) menuString(R.string.ui_descending_order) else menuString(R.string.ui_ascending_order)) },
                                    onClick = {
                                        sortAscending = !sortAscending
                                        showSortMenu = false
                                    }
                                )
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        if (selectable.isNotEmpty()) TextButton(onClick = toggleSelectAllForActiveFilter, enabled = !importing) {
                            Text(if (allVisibleSelected) menuString(R.string.ui_deselect_tab) else menuString(R.string.l10n_dynamic_023, localizedUiValue(selectable.size)),
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Box {
                            IconButton(onClick = { showViewMenu = true }) {
                                Icon(if (viewMode == LibraryViewMode.TILES) Icons.Filled.GridView else Icons.AutoMirrored.Filled.List, viewMode.label)
                            }
                            DropdownMenu(expanded = showViewMenu, onDismissRequest = { showViewMenu = false }) {
                                LibraryViewMode.entries.forEach { mode ->
                                    DropdownMenuItem(
                                        text = { Text(localizedCatalogLabel(mode.label)) },
                                        trailingIcon = if (mode == viewMode) { { Icon(Icons.Filled.Check, null) } } else null,
                                        onClick = {
                                            viewMode = mode
                                            browserPrefs.edit().putString("file_view_mode", mode.name).apply()
                                            showViewMenu = false
                                        }
                                    )
                                }
                                Spacer(Modifier.height(8.dp))
                                DropdownMenuItem(
                                    text = { Text(menuString(R.string.ui_refresh_files)) },
                                    onClick = {
                                        onRefresh()
                                        showViewMenu = false
                                    }
                                )
                            }
                        }
                    }
                    message?.let {
                        Text(
                            it,
                            modifier = Modifier.padding(horizontal = PageMargin, vertical = 4.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (importing) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = PageMargin, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                strokeWidth = 2.dp
                            )
                            Text(
                                menuString(R.string.l10n_dynamic_196, localizedUiValue(importingName.ifBlank { menuString(R.string.l10n_fragment_selected_file) })),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    }
                    when {
                        roots.isEmpty() && !allFilesAccessGranted -> FileBrowserEmptyState(
                            onPickFolder = onPickFolder,
                            onRequestAllFilesAccess = onRequestAllFilesAccess
                        )

                        (scanning && visibleEntries.isEmpty()) || (entries.isNotEmpty() && displayedEntries == null) -> Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CircularProgressIndicator()
                                Text(
                                    menuString(R.string.ui_opening_folder),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        files.isEmpty() && folders.isEmpty() -> Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                menuString(R.string.ui_no_files_or_folders_match_this_view),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        else -> LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("file-browser-files")
                                .padding(horizontal = PageMargin),
                            verticalArrangement = Arrangement.spacedBy(if (viewMode == LibraryViewMode.TILES) 12.dp else 0.dp),
                            contentPadding = PaddingValues(top = 12.dp, bottom = if (selectedFiles.isEmpty()) browseClearance.coerceAtLeast(12.dp) else 12.dp)
                        ) {

                            if (scanning) {
                                item("scan-progress") { Text(menuString(R.string.ui_finding_more_files), style = MaterialTheme.typography.bodySmall) }
                            }

                            if (viewMode == LibraryViewMode.TILES) {
                                items((files.size + columnCount - 1) / columnCount) { rowIndex ->
                                    val start = rowIndex * columnCount
                                    val rowFiles = files.subList(start, minOf(start + columnCount, files.size))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        rowFiles.forEach { file ->
                                            val isSelected = file.uri in selectedUris
                                            FileBrowserFileTileCard(
                                                file = file,
                                                importing = importing,
                                                onOpenDirectory = { onEnterDirectory(file) },
                                                onImport = { onImportFile(file) },
                                                isSelected = isSelected,
                                                onSelectedChange = { checked ->
                                                    if (checked) {
                                                        if (selectedFiles.none { it.uri == file.uri }) selectedFiles.add(file)
                                                    } else {
                                                        selectedFiles.removeAll { it.uri == file.uri }
                                                    }
                                                },
                                                selectionMode = selectedFiles.isNotEmpty(),
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                        val remainder = columnCount - rowFiles.size
                                        repeat(remainder) {
                                            Spacer(modifier = Modifier.weight(1f))
                                        }
                                    }
                                }
                            } else {
                                items(files, key = { it.uri.toString() }) { file ->
                                    val isSelected = file.uri in selectedUris
                                    FileBrowserFileRow(
                                        file = file,
                                        viewMode = viewMode,
                                        importing = importing,
                                        onOpenDirectory = { onEnterDirectory(file) },
                                        onImport = { onImportFile(file) },
                                        isSelected = isSelected,
                                        onSelectedChange = { checked ->
                                            if (checked) {
                                                if (selectedFiles.none { it.uri == file.uri }) selectedFiles.add(file)
                                            } else {
                                                selectedFiles.removeAll { it.uri == file.uri }
                                            }
                                        },
                                        selectionMode = selectedFiles.isNotEmpty()
                                    )
                                }
                            }
                            if (folders.isNotEmpty()) {
                                item("folders-header") {
                                    Text(
                                        menuString(R.string.ui_folders),
                                        style = MaterialTheme.typography.titleLarge,
                                        modifier = Modifier.padding(top = 12.dp)
                                    )
                                }
                            }
                            if (viewMode == LibraryViewMode.TILES) {
                                items((folders.size + columnCount - 1) / columnCount) { rowIndex ->
                                    val start = rowIndex * columnCount
                                    val rowFolders = folders.subList(start, minOf(start + columnCount, folders.size))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        rowFolders.forEach { folder ->
                                            FileBrowserFileTileCard(
                                                file = folder,
                                                importing = importing,
                                                onOpenDirectory = {
                                                    if (folder.name == GO_UP_FILE_NAME) {
                                                        onGoUp()
                                                    } else {
                                                        foldersOnly = false
                                                        onEnterDirectory(folder)
                                                    }
                                                },
                                                onImport = { onImportFile(folder) },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                        val remainder = columnCount - rowFolders.size
                                        repeat(remainder) {
                                            Spacer(modifier = Modifier.weight(1f))
                                        }
                                    }
                                }
                            } else {
                                items(folders, key = { it.uri.toString() }) { folder ->
                                    FileBrowserFileRow(
                                        file = folder,
                                        viewMode = viewMode,
                                        importing = importing,
                                        onOpenDirectory = {
                                            if (folder.name == GO_UP_FILE_NAME) {
                                                onGoUp()
                                            } else {
                                                foldersOnly = false
                                                onEnterDirectory(folder)
                                            }
                                        },
                                        onImport = { onImportFile(folder) }
                                    )
                                }
                            }
                        }
                    }
                }
}
                com.veritas.reader.ui.screens.SelectionActionBar(selectedFiles.isNotEmpty() && !importing, listOf(
                    com.veritas.reader.ui.screens.SelectionAction(Icons.Filled.Add, R.string.ui_import, "browser-bulk-import") {
                        onImportMultipleFiles(VeritasFileBrowserScanner.deduplicateBrowserFiles(selectedFiles.toList()), false)
                        selectedFiles.clear()
                    },
                    com.veritas.reader.ui.screens.SelectionAction(androidx.compose.material.icons.Icons.AutoMirrored.Filled.List, R.string.ui_queue, "browser-bulk-queue") {
                        onImportMultipleFiles(VeritasFileBrowserScanner.deduplicateBrowserFiles(selectedFiles.toList()), true)
                        selectedFiles.clear()
                    },
                    com.veritas.reader.ui.screens.SelectionAction(Icons.Outlined.Delete, R.string.ui_delete, "browser-bulk-delete") {
                        pendingDelete = selectedFiles.toList()
                    }
                ), Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 16.dp), "file-browser-selection-bar")
                if (selectedFiles.isEmpty()) Button(
                    onClick = onOpenFilePicker,
                    enabled = !importing,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .navigationBarsPadding()
                        .padding(22.dp)
                        .onSizeChanged { browseHeight = it.height }
                        .testTag("file-browser-browse")
                        .veritasGlassBackdrop(VeritasPackStyle.chipShape(), floatingGlass, surfaceOpacity = .36f),
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                        containerColor = if (floatingGlass) androidx.compose.ui.graphics.Color.Transparent else MaterialTheme.colorScheme.primary,
                        contentColor = if (floatingGlass) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onPrimary),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp)
                ) {
                    Icon(Icons.Outlined.Folder, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(menuString(R.string.ui_browse_storage))
                }
                if (showSortDialog) {
                    FileBrowserSortDialog(
                        sortMode = sortMode,
                        sortAscending = sortAscending,
                        onSortModeChange = { sortMode = it },
                        onSortAscendingChange = { sortAscending = it },
                        onDismiss = { showSortDialog = false }
                    )
                }
                }
            }
        }
        }
        }
    }
