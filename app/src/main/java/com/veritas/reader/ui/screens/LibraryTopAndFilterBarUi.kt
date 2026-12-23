package com.veritas.reader.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.Spa
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.veritas.reader.SavedDocument
import com.veritas.reader.VeritasPackStyle
import com.veritas.reader.VeritasWordmark
import com.veritas.reader.ui.OnboardingController
import com.veritas.reader.ui.ReaderUi
import java.util.Locale
import com.veritas.reader.ui.kit.Surface
import com.veritas.reader.ui.kit.TextButton
import com.veritas.reader.ui.kit.FilterChip


/** The greeting is Home's title, so Home has a name in the same place as the other tabs. */
@Composable
private fun homeTitle(name: String): String {
    val context = androidx.compose.ui.platform.LocalContext.current
    val now = remember { System.currentTimeMillis() }
    val lastVisit = remember { context.getSharedPreferences("vern_home_greeting", android.content.Context.MODE_PRIVATE).getLong("last_visit", 0L) }
    return localizedHomeGreeting(name, java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY),
        welcomeBack = lastVisit > 0 && now - lastVisit >= 36 * 60 * 60 * 1000L)
}

@Composable
internal fun LibraryTopAndFilterBar(
    activeNavTab: VeritasHomeTab,
    documents: List<SavedDocument>,
    queuedDocuments: List<SavedDocument>,
    uiState: ReaderUi,
    currentStreak: Int,
    statusFilter: String,
    onStatusFilterChange: (String) -> Unit,
    sourceFilter: String,
    onSourceFilterChange: (String) -> Unit,
    collectionFilter: String,
    onCollectionFilterChange: (String) -> Unit,
    readingListFilter: String,
    onReadingListFilterChange: (String) -> Unit,
    selectedGeneralNoteTag: String,
    onSelectedGeneralNoteTagChange: (String) -> Unit,
    onOpenHomeSidebar: () -> Unit,
    onOpenSettingsHub: () -> Unit,
    isActiveHeader: Boolean = true,
    onOpenNotesSettings: () -> Unit = onOpenSettingsHub,
    headerActions: @Composable () -> Unit = {},
    notesSearch: @Composable () -> Unit = {},
    modifier: Modifier = Modifier,
    includeStatusBar: Boolean = true,
    /** Replaces the tab's name, e.g. "Trash" while the Notes tab shows its trash. */
    titleOverride: String? = null,
    /** Shown in place of the title row while items are picked. */
    selectionHeader: (@Composable () -> Unit)? = null
) {
    Surface(color = VeritasPackStyle.headerColor(MaterialTheme.colorScheme), modifier = modifier.fillMaxWidth().testTag("shared_home_header")) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Column(Modifier.widthIn(max = if (activeNavTab == VeritasHomeTab.HOME) com.veritas.reader.ui.kit.homeWidth() else if (activeNavTab == VeritasHomeTab.STUDY) com.veritas.reader.ui.kit.ContentWidth
                else com.veritas.reader.ui.kit.gridWidth()).fillMaxWidth().then(if (includeStatusBar) Modifier.statusBarsPadding() else Modifier)) {
                if (selectionHeader != null) selectionHeader() else PageHeader(
                    title = titleOverride ?: if (activeNavTab == VeritasHomeTab.HOME) homeTitle(uiState.userName) else menuString(activeNavTab.labelResource),
                    titleModifier = if (activeNavTab == VeritasHomeTab.STUDY) Modifier.testTag("study-title") else Modifier
                ) {
                    // On a tablet the menu opens from the rail.
                    if (activeNavTab == VeritasHomeTab.HOME && !com.veritas.reader.ui.kit.isTablet()) IconButton(onClick = onOpenHomeSidebar,
                        modifier = Modifier.onGloballyPositioned { if (isActiveHeader) OnboardingController.updateBounds("insights_trigger", it) }) {
                        Icon(Icons.Filled.Menu, menuString(com.veritas.reader.R.string.ui_menu))
                    }
                    headerActions()
                    // Notes keeps its settings in its own menu, which also leads to the app's.
                    if (activeNavTab != VeritasHomeTab.NOTES) IconButton(onClick = onOpenSettingsHub,
                        modifier = Modifier.onGloballyPositioned { if (isActiveHeader) OnboardingController.updateBounds("settings_trigger", it) }) {
                        Icon(Icons.Outlined.Settings, menuString(com.veritas.reader.R.string.ui_settings), Modifier.size(22.dp))
                    }
                }
                if (activeNavTab == VeritasHomeTab.NOTES) Box(Modifier.padding(horizontal = PageMargin - 6.dp)) { notesSearch() }
            }
        }
    }
}

private val LibrarySectionTabHeight = 40.dp
private val LibrarySectionIndicatorHeight = 3.dp
internal val LibrarySectionPickerHeight = LibrarySectionTabHeight + LibrarySectionIndicatorHeight

@Composable
internal fun LibrarySectionPicker(
    selected: LibrarySection,
    progress: () -> Float,
    onSelect: (LibrarySection) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        color = VeritasPackStyle.headerColor(scheme),
        contentColor = scheme.onSurface) {
        SectionTabs(
            labels = LibrarySection.entries.map { it.labelResource },
            selectedIndex = selected.ordinal,
            progress = progress,
            onSelect = { onSelect(LibrarySection.entries[it]) },
            modifier = Modifier.padding(horizontal = PageMargin),
            indicatorModifier = Modifier.testTag("library_section_indicator")
                .semantics { this[LibraryTabProgress] = progress().coerceIn(0f, 1f) }
        )
    }
}

@Composable
internal fun SectionTabs(
    labels: List<Int>,
    selectedIndex: Int,
    progress: () -> Float,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    indicatorModifier: Modifier = Modifier,
    isTabEnabled: (Int) -> Boolean = { true }
) {
    val scheme = MaterialTheme.colorScheme
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val density = androidx.compose.ui.platform.LocalDensity.current
    val widths = remember(labels) { androidx.compose.runtime.mutableStateListOf<Float>().apply { repeat(labels.size) { add(0f) } } }
    val gap = 24.dp
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(gap)) {
            labels.forEachIndexed { index, label ->
                Box(
                    Modifier.height(LibrarySectionTabHeight).onGloballyPositioned { widths[index] = it.size.width.toFloat() }
                        .selectable(index == selectedIndex, enabled = isTabEnabled(index), role = androidx.compose.ui.semantics.Role.Tab, onClick = { onSelect(index) }),
                    contentAlignment = Alignment.Center
                ) {
                    Text(menuString(label), style = MaterialTheme.typography.titleMedium, maxLines = 1, fontWeight = FontWeight.SemiBold,
                        color = if (index == selectedIndex) scheme.onBackground else scheme.onSurfaceVariant)
                }
            }
        }
        Canvas(Modifier.fillMaxWidth().height(LibrarySectionIndicatorHeight).then(indicatorModifier)) {
            val position = progress().coerceIn(0f, labels.lastIndex.toFloat())
            val from = position.toInt(); val to = minOf(from + 1, labels.lastIndex); val part = position - from
            fun startOf(index: Int) = widths.take(index).sum() + index * with(density) { gap.toPx() }
            val start = startOf(from) + (startOf(to) - startOf(from)) * part
            val width = widths[from] + (widths[to] - widths[from]) * part
            drawRoundRect(
                color = scheme.primary,
                topLeft = Offset(if (rtl) size.width - start - width else start, 0f),
                size = Size(width, size.height),
                cornerRadius = CornerRadius(size.height / 2f)
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
internal fun LibraryTopAndFilterBarPreview() {
    MaterialTheme {
        LibraryTopAndFilterBar(
            activeNavTab = VeritasHomeTab.HOME,
            documents = emptyList(),
            queuedDocuments = emptyList(),
            uiState = ReaderUi(),
            currentStreak = 3,
            statusFilter = "All",
            onStatusFilterChange = {},
            sourceFilter = "All",
            onSourceFilterChange = {},
            collectionFilter = "All",
            onCollectionFilterChange = {},
            readingListFilter = "All",
            onReadingListFilterChange = {},
            selectedGeneralNoteTag = "All",
            onSelectedGeneralNoteTagChange = {},
            onOpenHomeSidebar = {},
            onOpenSettingsHub = {}
        )
    }
}

@Composable
internal fun LibraryDocumentFilters(
    documents: List<SavedDocument>, queuedDocuments: List<SavedDocument>, uiState: ReaderUi,
    statusFilter: String, onStatusFilterChange: (String) -> Unit,
    sourceFilter: String, onSourceFilterChange: (String) -> Unit,
    collectionFilter: String, onCollectionFilterChange: (String) -> Unit,
    readingListFilter: String, onReadingListFilterChange: (String) -> Unit
) {
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.material3.LocalMinimumInteractiveComponentSize provides androidx.compose.ui.unit.Dp.Unspecified
    ) {
        Row(
            modifier = Modifier
                .pageBleed()
                .padding(top = 14.dp)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = PageMargin),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
                                        // Dynamic filters based on actual available document states and collections
                                        val hasFavorites = remember(documents) { documents.any { it.favorite } }
                                        val hasUnread = remember(documents) { documents.any { it.currentIndex <= 0 } }
                                        val hasInProgress = remember(documents) { documents.any { it.chunkCount > 1 && it.currentIndex in 1 until it.chunkCount - 1 } }
                                        val hasCompleted = remember(documents) { documents.any { it.chunkCount > 0 && it.currentIndex >= it.chunkCount - 1 } }

                                        val inProgressCount = remember(documents) { documents.count { it.chunkCount > 1 && it.currentIndex in 1 until it.chunkCount - 1 } }
                                        val unreadCount = remember(documents) { documents.count { it.currentIndex <= 0 } }
                                        val completedCount = remember(documents) { documents.count { it.chunkCount > 0 && it.currentIndex >= it.chunkCount - 1 } }
                                        val favoritesCount = remember(documents) { documents.count { it.favorite } }

                                        val collections = uiState.readingListCatalog.activeLists
                                        val formats = remember(documents) {
                                            documents.map { it.sourceLabel.trim() }.filter { it.isNotBlank() }.distinct().sorted()
                                        }

                                        data class LibraryChip(
                                            val label: String,
                                            val active: Boolean,
                                            val count: Int,
                                            val catalog: Boolean = true,
                                            val apply: () -> Unit
                                        )

                                        fun reset() {
                                            onStatusFilterChange("All")
                                            onSourceFilterChange("All")
                                            onCollectionFilterChange("All")
                                            onReadingListFilterChange("All")
                                        }

                                        val chips = buildList {
                                            add(LibraryChip(
                                                "All",
                                                statusFilter == "All" && sourceFilter == "All" &&
                                                    collectionFilter == "All" && readingListFilter == "All",
                                                documents.size
                                            ) { reset() })

                                            if (hasInProgress || statusFilter == "In progress") {
                                                add(LibraryChip("In progress", statusFilter == "In progress", inProgressCount) {
                                                    if (statusFilter == "In progress") reset() else { reset(); onStatusFilterChange("In progress") }
                                                })
                                            }

                                            if (hasUnread || statusFilter == "Unread") {
                                                add(LibraryChip("Unread", statusFilter == "Unread", unreadCount) {
                                                    if (statusFilter == "Unread") reset() else { reset(); onStatusFilterChange("Unread") }
                                                })
                                            }

                                            if (hasCompleted || statusFilter == "Completed") {
                                                add(LibraryChip("Completed", statusFilter == "Completed", completedCount) {
                                                    if (statusFilter == "Completed") reset() else { reset(); onStatusFilterChange("Completed") }
                                                })
                                            }

                                            if (hasFavorites || statusFilter == "Favorites") {
                                                add(LibraryChip("Favorites", statusFilter == "Favorites", favoritesCount) {
                                                    if (statusFilter == "Favorites") reset() else { reset(); onStatusFilterChange("Favorites") }
                                                })
                                            }

                                            if (queuedDocuments.isNotEmpty()) {
                                                add(LibraryChip("Queue", statusFilter == "Queued", queuedDocuments.size) {
                                                    reset(); onStatusFilterChange("Queued")
                                                })
                                            }

                                            collections.forEach { readingList ->
                                                val count = documents.count { readingList.contains(it.id) }
                                                add(LibraryChip(readingList.title, readingListFilter == readingList.id, count, catalog = false) {
                                                    if (readingListFilter == readingList.id) reset() else { reset(); onReadingListFilterChange(readingList.id) }
                                                })
                                            }

                                            formats.forEach { fmt ->
                                                val count = documents.count { it.sourceLabel.trim().equals(fmt, ignoreCase = true) }
                                                add(LibraryChip(fmt, sourceFilter == fmt, count) {
                                                    if (sourceFilter == fmt) reset() else { reset(); onSourceFilterChange(fmt) }
                                                })
                                            }
                                        }

                                        chips.forEach { chip ->
                                            val label = if (chip.catalog) localizedCatalogLabel(chip.label) else chip.label
                                            val countedLabel = menuString(com.veritas.reader.R.string.filter_count, label, localizedUiValue(chip.count))
                                            FilterChip(selected = chip.active, onClick = chip.apply, label = { Text(countedLabel) })
                                        }
                                    }
    }
}
