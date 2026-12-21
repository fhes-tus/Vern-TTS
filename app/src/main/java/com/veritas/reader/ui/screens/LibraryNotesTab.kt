package com.veritas.reader.ui.screens

import androidx.compose.ui.res.vectorResource
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Restore
import com.veritas.reader.ui.kit.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.veritas.reader.GeneralNote
import com.veritas.reader.MathText
import com.veritas.reader.NoteNotebook
import com.veritas.reader.NoteRevision
import com.veritas.reader.R
import com.veritas.reader.SavedDocument
import com.veritas.reader.VeritasPackStyle
import com.veritas.reader.VernAlertDialog as AlertDialog
import com.veritas.reader.ui.NotesSettings
import com.veritas.reader.ui.ReaderUi
import com.veritas.reader.ui.animateVeritasItem
import com.veritas.reader.ui.kit.DropdownMenu
import com.veritas.reader.ui.kit.FilledTonalButton
import com.veritas.reader.ui.kit.FilterChip
import com.veritas.reader.ui.kit.TextButton
import com.veritas.reader.ui.kit.VernMaterial
import com.veritas.reader.ui.kit.VernPanel
import com.veritas.reader.ui.kit.dangerTextColors
import com.veritas.reader.ui.kit.inkOn
import com.veritas.reader.ui.kit.rememberSource
import com.veritas.reader.ui.relativeTime
import com.veritas.reader.ui.rememberVeritasHaptics
import com.veritas.reader.vernScatteredCard
import java.text.DateFormat
import java.util.Date

private val NOTE_VIDEO_TAG_REGEX = Regex("""\[video(?::[^]]*)?\]\([^)]+\)|\[video:[^]]+\]""", RegexOption.IGNORE_CASE)
private val NOTE_IMAGE_TAG_REGEX = Regex("""!\[[^\]]*\]\([^)]+\)|\[image(?::[^]]*)?\]\([^)]+\)|\[image:[^]]+\]""", RegexOption.IGNORE_CASE)
private val NOTE_AUDIO_TAG_REGEX = Regex("""\[audio(?::[^]]*)?\]\([^)]+\)|\[audio:[^]]+\]""", RegexOption.IGNORE_CASE)

data class NoteCollectionActions(
    val createNotebook: (String) -> Unit,
    val moveNote: (String, String?) -> Unit,
    val setLabels: (String, List<String>) -> Unit = { _, _ -> },
    val createLabel: suspend (String) -> com.veritas.reader.NoteNotebook = { error("Label creation is unavailable") },
    val setDraftLabels: (List<String>) -> Unit = {},
    val renameNotebook: (String, String) -> Unit,
    val deleteNotebook: (String) -> Unit,
    val restoreNote: (String) -> Unit,
    val permanentlyDeleteNote: (String) -> Unit,
    val revisionsFor: suspend (String) -> List<NoteRevision>,
    val restoreRevision: (NoteRevision) -> Unit
)

private fun extractPathFromTag(tag: String): String {
    val parenStart = tag.indexOf('(')
    val parenEnd = tag.lastIndexOf(')')
    if (parenStart != -1 && parenEnd > parenStart) {
        return tag.substring(parenStart + 1, parenEnd).trim()
    }
    val colonIndex = tag.indexOf(':')
    if (colonIndex != -1) {
        return tag.substring(colonIndex + 1).removeSuffix("]").trim()
    }
    return tag
}

@Composable
internal fun LibraryNotesTab(
    documents: List<SavedDocument>,
    uiState: ReaderUi,
    notesListState: LazyListState,
    annotationFilter: String,
    selectedGeneralNoteTag: String,
    onSelectedGeneralNoteTagChange: (String) -> Unit = {},
    selectedAnnotationKeys: Set<String>,
    onSelectedAnnotationKeysChange: (Set<String>) -> Unit,
    onConfirmAnnotationDelete: () -> Unit,
    onOpenDocument: (SavedDocument) -> Unit,
    onOpenDocumentAt: (SavedDocument, Int) -> Unit,
    onEditGeneralNote: (GeneralNote) -> Unit,
    onDeleteGeneralNote: (String) -> Unit,
    onToggleGeneralNotePin: (String) -> Unit,
    onChangeGeneralNoteColor: (String, String?) -> Unit,
    onDeleteAnnotations: (Set<String>) -> Unit,
    onWriteGeneralNote: () -> Unit,
    onNavigateToTab: (VeritasHomeTab) -> Unit,
    onImportFile: () -> Unit,
    notesSettings: NotesSettings = uiState.notesSettings,
    noteSearchQuery: String = "",
    collectionActions: NoteCollectionActions? = null,
    showTrash: Boolean,
    selectedNotebookId: String?,
    onSelectedNotebookChange: (String?) -> Unit,
    createNotebookDialog: Boolean,
    onCreateNotebookDialogChange: (Boolean) -> Unit,
    manageNotebooksDialog: Boolean,
    onManageNotebooksDialogChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    /** Notes picked by a long press (owner, 21 December 2026); the header shows the count while any are picked. */
    selectedNoteIds: Set<String> = emptySet(),
    onSelectedNoteIdsChange: (Set<String>) -> Unit = {}
) {
    LaunchedEffect(uiState.noteNotebooks, selectedNotebookId) {
        if (selectedNotebookId != null && uiState.noteNotebooks.none { it.id == selectedNotebookId }) onSelectedNotebookChange(null)
    }
    if (collectionActions != null) NotebookDialogs(uiState.noteNotebooks, collectionActions, createNotebookDialog,
        onCreateNotebookDialogChange, manageNotebooksDialog, onManageNotebooksDialogChange)

    val allNotes = remember(uiState.generalNotes) { uiState.generalNotes.filterNot { it.title.startsWith("__vocab__") } }
    val notes = remember(allNotes, uiState.trashedGeneralNotes, showTrash, selectedNotebookId, selectedGeneralNoteTag, noteSearchQuery, notesSettings.defaultSortOrder) {
        val source = if (showTrash) uiState.trashedGeneralNotes
            else allNotes.filter { (selectedNotebookId == null || selectedNotebookId in it.allLabelIds) && it.matchesFilter(selectedGeneralNoteTag) }
        val found = source.filter {
            noteSearchQuery.isBlank() || it.title.contains(noteSearchQuery, ignoreCase = true) || it.content.contains(noteSearchQuery, ignoreCase = true)
        }
        when (if (showTrash) "deleted" else notesSettings.defaultSortOrder) {
            "deleted" -> found.sortedByDescending { it.deletedAt }
            "title" -> found.sortedBy { it.title.lowercase() }
            "created" -> found.sortedByDescending { it.createdAt }
            else -> found.sortedByDescending { it.updatedAt }
        }
    }
    val (pinned, others) = notes.partition { it.pinned && !showTrash }
    val selecting = selectedNoteIds.isNotEmpty()
    var menuFor by remember { mutableStateOf<String?>(null) }
    var confirmBulk by remember { mutableStateOf<NotesBulkAction?>(null) }
    // A note that left the list (restored, deleted, filtered away) cannot stay picked.
    LaunchedEffect(notes, selectedNoteIds) {
        val visible = notes.mapTo(HashSet()) { it.id }
        if (selectedNoteIds.any { it !in visible }) onSelectedNoteIdsChange(selectedNoteIds.filterTo(HashSet()) { it in visible })
    }
    fun toggle(id: String) = onSelectedNoteIdsChange(if (id in selectedNoteIds) selectedNoteIds - id else selectedNoteIds + id)
    confirmBulk?.let { action ->
        val ids = if (action == NotesBulkAction.EMPTY_TRASH) uiState.trashedGeneralNotes.map { it.id } else selectedNoteIds.toList()
        AlertDialog(
            onDismissRequest = { confirmBulk = null },
            title = { Text(menuString(when (action) {
                NotesBulkAction.EMPTY_TRASH -> R.string.notes_empty_trash_title
                NotesBulkAction.DELETE_FOREVER -> R.string.notes_delete_forever_title
                NotesBulkAction.MOVE_TO_TRASH -> R.string.ui_move_to_trash
            })) },
            text = { Text(menuString(when (action) {
                NotesBulkAction.MOVE_TO_TRASH -> R.string.ui_you_can_restore_this_note_from_trash
                else -> R.string.notes_delete_forever_message
            })) },
            confirmButton = { TextButton(onClick = {
                confirmBulk = null
                onSelectedNoteIdsChange(emptySet())
                ids.forEach { id -> when (action) {
                    NotesBulkAction.MOVE_TO_TRASH -> onDeleteGeneralNote(id)
                    else -> collectionActions?.permanentlyDeleteNote?.invoke(id)
                } }
            }, colors = dangerTextColors(), modifier = Modifier.testTag("notes-bulk-confirm")) {
                Text(menuString(if (action == NotesBulkAction.MOVE_TO_TRASH) R.string.ui_move_to_trash_572a73d else R.string.ui_delete_permanently_e63b515))
            } },
            dismissButton = { TextButton(onClick = { confirmBulk = null }) { Text(menuString(R.string.ui_cancel)) } }
        )
    }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val columns = if (notesSettings.isGridView) vernCollectionColumns(maxWidth.value - PageMargin.value * 2,
            if (maxWidth < 600.dp) 156f else 220f, LocalDensity.current.fontScale) else 1
        Column(Modifier.fillMaxSize().testTag("notes-layout-$columns")) {
            if (!showTrash) NoteFilters(uiState, selectedGeneralNoteTag, onSelectedGeneralNoteTagChange)

            if (!showTrash && selectedGeneralNoteTag == "Highlights") {
                NotesHighlights(documents, uiState.allAnnotations, noteSearchQuery, onOpenDocumentAt, onDeleteAnnotations)
            } else LazyColumn(
                modifier = Modifier.fillMaxSize().testTag("notes-list"),
                state = notesListState,
                contentPadding = PaddingValues(start = PageMargin, end = PageMargin, top = 4.dp, bottom = LocalHomeBottomPadding.current + 92.dp)
            ) {
                fun section(key: String, notes: List<GeneralNote>) {
                    @Composable
                    fun NoteItem(note: GeneralNote, modifier: Modifier = Modifier) = GeneralNoteCard(
                        note, modifier, notesSettings, documents, uiState.noteNotebooks, showTrash, collectionActions,
                        onEditGeneralNote, onDeleteGeneralNote, onToggleGeneralNotePin, onChangeGeneralNoteColor, onOpenDocument, onSelectedNotebookChange,
                        selecting = selecting, selected = note.id in selectedNoteIds, onToggleSelect = { toggle(note.id) },
                        menuRequested = menuFor == note.id, onMenuShown = { menuFor = null })
                    if (notesSettings.isGridView) item(key = "general-notes-grid-$key") {
                        AdaptiveNoteColumns(notes, columns, animateVeritasItem()) { NoteItem(it) }
                    } else items(notes, key = { "$key-${it.id}" }) { NoteItem(it, animateVeritasItem()) }
                }

                if (notes.isEmpty()) item {
                    when {
                        noteSearchQuery.isNotBlank() -> NotesEmptyState(menuString(R.string.ui_no_matching_notes), menuString(R.string.ui_try_searching_for_a_different_keyword))
                        showTrash -> NotesEmptyState(menuString(R.string.ui_trash_is_empty), menuString(R.string.ui_deleted_notes_appear_here_until_you_restore_or_permanently_delete))
                        allNotes.isEmpty() -> NotesEmptyState(menuString(R.string.notes_empty_title), menuString(R.string.notes_empty_detail)) { WriteNoteButton(onWriteGeneralNote) }
                        else -> NotesEmptyState(menuString(R.string.ui_no_notes_found), menuString(R.string.ui_try_another_filter_or_create_a_note)) { WriteNoteButton(onWriteGeneralNote) }
                    }
                } else if (!showTrash) item("notes_menu_hint") { NoteMenuHint() }

                if (pinned.isNotEmpty()) {
                    // The Pinned filter already says what these are.
                    if (selectedGeneralNoteTag != "Pinned") item { SectionHeader(menuString(R.string.ui_pinned)) }
                    section("pinned", pinned)
                }
                if (others.isNotEmpty()) {
                    if (pinned.isNotEmpty()) item { SectionHeader(menuString(R.string.ui_others), Modifier.padding(top = 16.dp)) }
                    section("other", others)
                }
                // Clear trash sits at the foot of the trash list (owner, 21 December 2026).
                if (showTrash && uiState.trashedGeneralNotes.isNotEmpty() && collectionActions != null) item("notes-empty-trash") {
                    Box(Modifier.fillMaxWidth().padding(top = 16.dp), contentAlignment = Alignment.Center) {
                        TextButton(onClick = { confirmBulk = NotesBulkAction.EMPTY_TRASH }, colors = dangerTextColors(),
                            modifier = Modifier.testTag("notes-empty-trash")) {
                            Icon(Icons.Filled.Delete, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                            Text(menuString(R.string.notes_empty_trash))
                        }
                    }
                }
            }
        }
        NotesSelectionBar(
            visible = selecting, trash = showTrash, single = selectedNoteIds.size == 1,
            allPinned = selectedNoteIds.isNotEmpty() && notes.filter { it.id in selectedNoteIds }.all { it.pinned },
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = LocalHomeBottomPadding.current + 12.dp),
            onRestore = {
                val ids = selectedNoteIds.toList()
                onSelectedNoteIdsChange(emptySet())
                ids.forEach { collectionActions?.restoreNote?.invoke(it) }
            },
            onPin = {
                val chosen = notes.filter { it.id in selectedNoteIds }
                val pin = !chosen.all { it.pinned }
                chosen.filter { it.pinned != pin }.forEach { onToggleGeneralNotePin(it.id) }
                onSelectedNoteIdsChange(emptySet())
            },
            onDelete = { confirmBulk = if (showTrash) NotesBulkAction.DELETE_FOREVER else NotesBulkAction.MOVE_TO_TRASH },
            onMore = { menuFor = selectedNoteIds.singleOrNull(); onSelectedNoteIdsChange(emptySet()) }
        )
    }
}

/** A filled check when picked, an empty ring when not. */
@Composable
private fun SelectionMark(selected: Boolean, ring: Color, modifier: Modifier) {
    if (selected) Icon(Icons.Filled.CheckCircle, null, modifier, tint = MaterialTheme.colorScheme.primary)
    else Box(modifier.padding(2.dp).border(2.dp, ring, CircleShape))
}

private enum class NotesBulkAction { MOVE_TO_TRASH, DELETE_FOREVER, EMPTY_TRASH }

/** The header of the Notes page while notes are picked: All, how many, Cancel (Voice Recorder's pattern). */
@Composable
internal fun NotesSelectionHeader(count: Int, allSelected: Boolean, onToggleAll: () -> Unit, onCancel: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = PageMargin - 8.dp).testTag("notes-selection-header"),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.clickable(onClick = onToggleAll).padding(8.dp).testTag("notes-select-all"),
            horizontalAlignment = Alignment.CenterHorizontally) {
            SelectionMark(allSelected, MaterialTheme.colorScheme.onSurfaceVariant, Modifier.size(24.dp))
            Text(menuString(R.string.ui_all), style = MaterialTheme.typography.labelSmall)
        }
        Text(menuString(R.string.l10n_dynamic_020, localizedUiValue(count)), Modifier.weight(1f).padding(horizontal = 8.dp),
            style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface)
        TextButton(onClick = onCancel, modifier = Modifier.testTag("notes-selection-cancel")) { Text(menuString(R.string.ui_cancel)) }
    }
}

/** One action of a [SelectionActionBar]. */
internal class SelectionAction(val icon: ImageVector, val label: Int, val tag: String, val onClick: () -> Unit)

/**
 * The floating actions for picked items (Voice Recorder's pattern, owner 21 December 2026): used by Notes, the
 * Library and the file browser alike.
 */
@Composable
internal fun SelectionActionBar(visible: Boolean, actions: List<SelectionAction>, modifier: Modifier, tag: String = "selection-bar") {
    androidx.compose.animation.AnimatedVisibility(visible, modifier,
        enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.slideInVertically { it / 2 },
        exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.slideOutVertically { it / 2 }) {
        // The bar sits inside the page that Liquid Glass samples for its blur; sampling that page from inside it made
        // the page draw itself without end and the app closed (native stack overflow, owner's phone 21 December 2026).
        // So it takes the glass's solid fallback, which needs no page behind it.
        androidx.compose.runtime.CompositionLocalProvider(com.veritas.reader.LocalVeritasBackdrop provides null) {
        val chrome = rememberDockChrome()
        Row(Modifier.padding(horizontal = 24.dp).dockSurface(RoundedCornerShape(28.dp), chrome).padding(horizontal = 8.dp, vertical = 4.dp)
            .testTag(tag), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            actions.forEach { action ->
                Column(
                    Modifier.clip(RoundedCornerShape(20.dp)).clickable(onClick = action.onClick).padding(horizontal = 14.dp, vertical = 8.dp).testTag(action.tag),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Icon(action.icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurface)
                    Text(menuString(action.label), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
                }
            }
        }
    }
        }
}

/** The floating actions for picked notes: Restore and Delete in the trash; Pin, Delete and More elsewhere. */
@Composable
private fun NotesSelectionBar(
    visible: Boolean, trash: Boolean, single: Boolean, allPinned: Boolean, modifier: Modifier,
    onRestore: () -> Unit, onPin: () -> Unit, onDelete: () -> Unit, onMore: () -> Unit
) = SelectionActionBar(visible, if (trash) listOf(
    SelectionAction(Icons.Outlined.Restore, R.string.ui_restore, "notes-bulk-restore", onRestore),
    SelectionAction(Icons.Filled.Delete, R.string.ui_delete, "notes-bulk-delete", onDelete)
) else listOfNotNull(
    SelectionAction(Icons.Filled.PushPin, if (allPinned) R.string.ui_unpin else R.string.ui_pin, "notes-bulk-pin", onPin),
    SelectionAction(Icons.Filled.Delete, R.string.ui_delete, "notes-bulk-delete", onDelete),
    if (single) SelectionAction(Icons.Filled.MoreVert, R.string.ui_more, "notes-bulk-more", onMore) else null
), modifier, "notes-selection-bar")

/** The header while items are picked: All, how many, Cancel. */
@Composable
internal fun SelectionHeader(count: Int, allSelected: Boolean, onToggleAll: () -> Unit, onCancel: () -> Unit, tag: String = "selection-header") =
    NotesSelectionHeader(count, allSelected, onToggleAll, onCancel)

private fun GeneralNote.matchesFilter(filter: String): Boolean = when (filter) {
    "General" -> !isChecklist && reminderAt == null && allAudioUrls.isEmpty()
    "Reminder", "Reminders" -> reminderAt != null
    "Pinned" -> pinned
    "Audio", "Voice Memos" -> allAudioUrls.isNotEmpty()
    "Checklists" -> isChecklist
    else -> true
}

@Composable
private fun WriteNoteButton(onClick: () -> Unit) = FilledTonalButton(onClick, Modifier.padding(top = 8.dp)) {
    Icon(Icons.Outlined.EditNote, null, Modifier.size(20.dp))
    Spacer(Modifier.width(8.dp))
    Text(menuString(R.string.ui_write_note))
}

@Composable
private fun NoteFilters(uiState: ReaderUi, selected: String, onSelect: (String) -> Unit) {
    val options = remember(uiState.generalNotes, uiState.allAnnotations) {
        val notes = uiState.generalNotes
        buildList {
            add("All Notes" to "All")
            if (notes.any { it.pinned }) add("Pinned" to "Pinned")
            if (notes.any { it.allAudioUrls.isNotEmpty() }) add("Voice Memos" to "Audio")
            if (notes.any { it.isChecklist }) add("Checklists" to "Checklists")
            if (notes.any { it.reminderAt != null }) add("Reminders" to "Reminders")
            if (uiState.allAnnotations.isNotEmpty()) add("Highlights" to "Highlights")
        }
    }
    LazyRow(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = PageMargin, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(options, key = { it.first }) { (label, value) ->
            FilterChip(selected == value, { onSelect(value) }, label = { Text(localizedCatalogLabel(label)) },
                modifier = Modifier.testTag("note_filter_$label"))
        }
    }
}

/** Pinning, colour and sharing sit behind a long press, which nothing on a card shows. */
@Composable
private fun NoteMenuHint() {
    val context = LocalContext.current
    var visible by remember { mutableStateOf(!VernActionHintManager.isDismissed(context, "notes_menu_hint")) }
    if (visible) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(menuString(R.string.notes_menu_hint), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        IconButton(onClick = { VernActionHintManager.dismissPermanently(context, "notes_menu_hint"); visible = false }) {
            Icon(Icons.Filled.Close, menuString(R.string.ui_dismiss), Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun NotebookDialogs(
    notebooks: List<NoteNotebook>, actions: NoteCollectionActions, creating: Boolean, onCreatingChange: (Boolean) -> Unit,
    managing: Boolean, onManagingChange: (Boolean) -> Unit
) {
    var toDelete by remember { mutableStateOf<NoteNotebook?>(null) }
    var toRename by remember { mutableStateOf<NoteNotebook?>(null) }
    var newName by remember { mutableStateOf("") }
    var renamed by remember { mutableStateOf("") }
    if (creating) NotebookNameDialog(menuString(R.string.ui_new_notebook), newName, { newName = it }, notebooks,
        onDismiss = { onCreatingChange(false) },
        onSave = { actions.createNotebook(newName.trim()); newName = ""; onCreatingChange(false) })
    if (managing) AlertDialog(
        onDismissRequest = { onManagingChange(false) }, title = { Text(menuString(R.string.ui_manage_notebooks)) },
        text = {
            Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                SheetGroup {
                    notebooks.forEach { notebook ->
                        val rename = { onManagingChange(false); toRename = notebook; renamed = notebook.name }
                        SheetItem(notebook.name, onClick = rename) {
                            Row {
                                IconButton(onClick = rename) { Icon(Icons.Default.Edit, "Rename ${notebook.name}") }
                                IconButton(onClick = { onManagingChange(false); toDelete = notebook }) { Icon(Icons.Default.Delete, "Delete ${notebook.name}") }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onManagingChange(false) }) { Text(menuString(R.string.ui_done)) } }
    )
    toDelete?.let { notebook ->
        AlertDialog(
            onDismissRequest = { toDelete = null }, title = { Text(menuString(R.string.ui_delete_label)) },
            text = { Text(menuString(R.string.l10n_dynamic_111, localizedUiValue(notebook.name))) },
            confirmButton = { TextButton(onClick = { actions.deleteNotebook(notebook.id); toDelete = null }, colors = dangerTextColors()) { Text(menuString(R.string.ui_delete)) } },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text(menuString(R.string.ui_cancel)) } }
        )
    }
    toRename?.let { notebook ->
        NotebookNameDialog(menuString(R.string.l10n_rename_label), renamed, { renamed = it }, notebooks, editingId = notebook.id,
            onDismiss = { toRename = null },
            onSave = { actions.renameNotebook(notebook.id, renamed.trim()); toRename = null })
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GeneralNoteCard(
    note: GeneralNote, modifier: Modifier, settings: NotesSettings, documents: List<SavedDocument>, notebooks: List<NoteNotebook>,
    trashed: Boolean, actions: NoteCollectionActions?, onEdit: (GeneralNote) -> Unit, onDelete: (String) -> Unit, onTogglePin: (String) -> Unit,
    onChangeColor: (String, String?) -> Unit, onOpenBook: (SavedDocument) -> Unit, onSelectNotebook: (String?) -> Unit,
    selecting: Boolean = false, selected: Boolean = false, onToggleSelect: () -> Unit = {},
    menuRequested: Boolean = false, onMenuShown: () -> Unit = {}
) {
    var showMenu by remember { mutableStateOf(false) }
    LaunchedEffect(menuRequested) { if (menuRequested) { showMenu = true; onMenuShown() } }
    val haptics = rememberVeritasHaptics()
    val source = rememberSource(null)
    val paper = notePaper(note.color)
    val ink = VernMaterial.ink(MaterialTheme.colorScheme.onSurface, paper)
    val quiet = VernMaterial.ink(MaterialTheme.colorScheme.onSurfaceVariant, paper)
    val inset = VeritasPackStyle.cardInset(VeritasPackStyle.currentPackId())

    Box(modifier.padding(vertical = 4.dp)) {
        VernPanel(
            Modifier.fillMaxWidth().testTag("note_card_${note.id}").vernScatteredCard(note.id),
            VeritasPackStyle.compactShape(), paper, ink, source = source,
            click = Modifier.combinedClickable(source, ripple(),
                onClick = { if (selecting) onToggleSelect() else if (trashed) showMenu = true else onEdit(note) },
                // A long press picks the note; its own menu is under More when it is the only one picked.
                onLongClick = { haptics.longPress(); onToggleSelect() })
                .semantics { this.selected = selected }
        ) {
            Column {
                Box {
                    Column(Modifier.fillMaxWidth().padding(inset), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        NoteCardContent(note, settings, ink, quiet)
                        if (settings.showBookSourceBadges) {
                            val book = remember(note.content, note.title, documents) {
                                documents.firstOrNull { it.title.isNotBlank() && (note.content.contains(it.title, ignoreCase = true) || note.title.contains(it.title, ignoreCase = true)) }
                            }
                            if (book != null) Row(
                                Modifier.fillMaxWidth().clickable(enabled = !trashed) { onOpenBook(book) }.heightIn(min = 48.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                BookCover(book, Modifier.width(26.dp), elevation = 2.dp)
                                Text(book.title, style = MaterialTheme.typography.bodySmall.asBookTitle(), color = quiet, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        NoteLabelsRow(notebooks, note.allLabelIds, compact = true, onLabel = { if (!trashed) onSelectNotebook(it) })
                        NoteDate(note, quiet)
                    }
                    // A full-size target whose icon still lines up with the date and the card's margin.
                    if (note.pinned) IconButton({ onTogglePin(note.id) }, Modifier.align(Alignment.BottomEnd)
                        .padding(end = (inset - 15.dp).coerceAtLeast(0.dp), bottom = (inset - 16.dp).coerceAtLeast(0.dp))) {
                        Icon(Icons.Filled.PushPin, menuString(R.string.ui_unpin_note), Modifier.size(18.dp),
                            tint = VernMaterial.ink(MaterialTheme.colorScheme.primary, paper))
                    }
                }
                if (settings.showRichLinkPreviews) NoteLinks.read(note.content).firstOrNull()?.let { NoteLinkCard(it, footer = true) }
            }
        }
        if (selecting) SelectionMark(selected, quiet, Modifier.align(Alignment.TopEnd).padding(10.dp).size(24.dp).testTag("note_check_${note.id}"))
        NoteMenu(note, showMenu, { showMenu = false }, trashed, notebooks, actions, onDelete, onTogglePin, onChangeColor)
    }
}

@Composable
private fun NoteDate(note: GeneralNote, ink: Color) {
    val locale = LocalConfiguration.current.locales[0]
    val updated = remember(note.updatedAt, locale) {
        val elapsed = System.currentTimeMillis() - note.updatedAt
        if (elapsed < 7L * 24 * 60 * 60 * 1000) relativeTime(elapsed, locale)
        else DateFormat.getDateInstance(DateFormat.MEDIUM, locale).format(Date(note.updatedAt))
    }
    Text(updated, style = MaterialTheme.typography.bodySmall, color = ink)
}

@Composable
private fun NoteCardContent(note: GeneralNote, settings: NotesSettings, ink: Color, quiet: Color) {
    val blocks = remember(note.content) { VeritasNoteEditing.parseNoteBlocks(NoteLinks.strip(note.content)) }
    val text = remember(blocks) { blocks.filterIsInstance<NoteBlock.Text>().joinToString("\n") { it.value.text }.trim() }

    if (settings.richAttachmentPreviews) NoteCardThumbnail(note)
    if (note.title.isNotBlank()) Text(note.title, style = MaterialTheme.typography.titleMedium.asBookTitle(), color = ink,
        maxLines = 2, overflow = TextOverflow.Ellipsis)

    val showText = settings.previewLines > 0 && text.isNotBlank()
    if (showText && note.isChecklist) NoteCardChecklist(text, settings.previewLines, ink, quiet)
    else if (showText) Text(RichTextFormatter.transform(MathText.beautify(text)).text, style = MaterialTheme.typography.bodyMedium, color = ink,
        maxLines = settings.previewLines, overflow = TextOverflow.Ellipsis)

    // With nothing to read, the attachments are the note, so they are named even when badges are off.
    val named = settings.showAttachmentBadges || !showText
    val media = noteMedia(note, blocks)
    if (media.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        media.forEach { item ->
            Row(Modifier.weight(1f, fill = false), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(item.icon, if (named) null else item.description, Modifier.size(16.dp), tint = quiet)
                if (named) Text(item.label, style = MaterialTheme.typography.bodySmall, color = quiet, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

private class NoteMedia(val icon: ImageVector, val label: String, val description: String)

@Composable
private fun noteMedia(note: GeneralNote, blocks: List<NoteBlock>): List<NoteMedia> {
    val audioPath = remember(note.content, note.allAudioUrls) {
        note.allAudioUrls.firstOrNull() ?: NOTE_AUDIO_TAG_REGEX.find(note.content)?.value?.let(::extractPathFromTag)
    }
    val length = rememberNoteAudioDurationMillis(audioPath.orEmpty(), revision = note.updatedAt)?.takeIf { it >= 1000 }
    val file = blocks.firstNotNullOfOrNull { it as? NoteBlock.File }
    val hasVideo = note.allVideoUrls.isNotEmpty() || NOTE_VIDEO_TAG_REGEX.containsMatchIn(note.content)
    val hasImage = !note.imageUrl.isNullOrBlank() || note.allImageUrls.isNotEmpty() || NOTE_IMAGE_TAG_REGEX.containsMatchIn(note.content)
    return listOfNotNull(
        if (hasVideo) NoteMedia(Icons.Default.Videocam, menuString(R.string.ui_video), menuString(R.string.ui_video_attachment)) else null,
        if (hasImage) NoteMedia(Icons.Default.Image, menuString(R.string.ui_image), menuString(R.string.ui_image_attachment)) else null,
        if (file != null) NoteMedia(Icons.Default.AttachFile,
            file.fileName.substringAfterLast('.', "").uppercase().take(4).ifBlank { menuString(R.string.ui_file) }, menuString(R.string.ui_file_attachment)) else null,
        if (audioPath != null) NoteMedia(Icons.Default.Mic,
            length?.let { formatNoteAudioDuration(it) } ?: menuString(R.string.ui_audio), menuString(R.string.ui_audio_attachment)) else null
    )
}

@Composable
private fun NoteCardChecklist(text: String, shown: Int, ink: Color, quiet: Color) {
    val lines = remember(text) {
        text.lines().map { it.trim() }.filter { it.removePrefix("[ ] ").removePrefix("[x] ").isNotBlank() }
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        lines.take(shown).forEach { line ->
            val checked = line.startsWith("[x]")
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(if (checked) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank, null, Modifier.size(18.dp), tint = quiet)
                Text(RichTextFormatter.transform(line.removePrefix("[ ] ").removePrefix("[x] ")).text, style = MaterialTheme.typography.bodyMedium,
                    color = if (checked) quiet else ink, textDecoration = if (checked) TextDecoration.LineThrough else null,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (lines.size > shown) Text(menuString(R.string.l10n_dynamic_112, localizedUiValue(lines.size - shown)),
            Modifier.padding(start = 26.dp), style = MaterialTheme.typography.bodySmall, color = quiet)
    }
}

@Composable
private fun NoteMenu(
    note: GeneralNote, expanded: Boolean, onClose: () -> Unit, trashed: Boolean, notebooks: List<NoteNotebook>, actions: NoteCollectionActions?,
    onDelete: (String) -> Unit, onTogglePin: (String) -> Unit, onChangeColor: (String, String?) -> Unit
) {
    val context = LocalContext.current
    var confirmDelete by remember { mutableStateOf(false) }
    var showNotebooks by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }

    @Composable
    fun Item(label: Int, icon: ImageVector, onClick: () -> Unit) = DropdownMenuItem(
        text = { Text(menuString(label)) }, leadingIcon = { Icon(icon, null) }, onClick = { onClose(); onClick() })

    DropdownMenu(expanded = expanded, onDismissRequest = onClose) {
        if (trashed) Item(R.string.ui_restore, Icons.Outlined.Restore) { actions?.restoreNote?.invoke(note.id) }
        else {
            Row(Modifier.padding(horizontal = 6.dp)) {
                listOf(null, "#FFF59D", "#A5D6A7", "#90CAF9", "#F48FB1", "#FFCC80").forEach { hex ->
                    NoteColorSwatch(hex, note.color.equals(hex, ignoreCase = true)) { onChangeColor(note.id, hex); onClose() }
                }
            }
            Item(if (note.pinned) R.string.ui_unpin else R.string.ui_pin, if (note.pinned) Icons.Filled.PushPin else Icons.Outlined.PushPin) { onTogglePin(note.id) }
            if (actions != null) {
                Item(R.string.ui_notebooks, androidx.compose.ui.graphics.vector.ImageVector.vectorResource(R.drawable.ic_vern_journal)) { showNotebooks = true }
                Item(R.string.ui_revision_history, Icons.Outlined.History) { showHistory = true }
            }
            Item(R.string.ui_share, Icons.Filled.Share) { shareGeneralNote(context, note) }
        }
        Item(if (trashed) R.string.ui_delete_permanently_e63b515 else R.string.ui_move_to_trash_572a73d, Icons.Filled.Delete) { confirmDelete = true }
    }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text(menuString(if (trashed) R.string.ui_delete_permanently else R.string.ui_move_to_trash)) },
        text = { Text(menuString(if (trashed) R.string.ui_this_note_will_be_permanently_deleted_its_attachment_files_are_ke else R.string.ui_you_can_restore_this_note_from_trash)) },
        confirmButton = {
            TextButton(onClick = {
                confirmDelete = false
                if (trashed) actions?.permanentlyDeleteNote?.invoke(note.id) else onDelete(note.id)
            }, colors = dangerTextColors()) { Text(menuString(if (trashed) R.string.ui_delete_permanently_e63b515 else R.string.ui_move_to_trash_572a73d)) }
        },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(menuString(R.string.action_cancel)) } }
    )
    if (showNotebooks && actions != null) NoteLabelsDialog(notebooks, note.allLabelIds,
        onSave = { actions.setLabels(note.id, it); showNotebooks = false }, onDismiss = { showNotebooks = false }, onCreate = actions.createLabel)
    if (showHistory && actions != null) NoteRevisionHistoryDialog(note.id, actions, onDismiss = { showHistory = false })
}

/** One paper colour to choose; null is plain paper. */
@Composable
internal fun NoteColorSwatch(hex: String?, selected: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val fill = hex?.let { Color(android.graphics.Color.parseColor(it)) } ?: scheme.surface
    Box(Modifier.size(width = 42.dp, height = 48.dp).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Box(Modifier.size(30.dp).clip(CircleShape).background(fill).border(1.dp, scheme.onSurface.copy(alpha = .16f), CircleShape), contentAlignment = Alignment.Center) {
            if (selected) Icon(Icons.Filled.Check, menuString(R.string.ui_selected), Modifier.size(18.dp), tint = inkOn(fill))
        }
    }
}
