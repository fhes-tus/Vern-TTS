package com.veritas.reader.ui.screens

import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.HorizontalDivider
import com.veritas.reader.R
import com.veritas.reader.ui.kit.VernMaterial
import androidx.compose.material.icons.automirrored.outlined.MenuBook

import androidx.compose.ui.text.TextLayoutResult
import com.veritas.reader.ui.NotesPaperTemplate

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatIndentDecrease
import androidx.compose.material.icons.automirrored.filled.FormatIndentIncrease
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.EditCalendar
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.StrikethroughS
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Title
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.NotificationAdd
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.ButtonDefaults
import com.veritas.reader.ui.kit.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.veritas.reader.ui.kit.Checkbox
import com.veritas.reader.ui.kit.DropdownMenu
import com.veritas.reader.ui.kit.TextButton

enum class NotesToolbarMenu {
    NONE,
    FORMATTING,
    ATTACHMENTS
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NotesTopAppBar(
    isPinned: Boolean,
    reminderAt: Long?,
    showReminderMenu: Boolean,
    cardBgColor: Color,
    onCardColor: Color,
    onBack: () -> Unit,
    onTogglePin: () -> Unit,
    onShowReminderMenu: () -> Unit,
    onDismissReminderMenu: () -> Unit,
    onSetReminderLaterToday: () -> Unit,
    onSetReminderTomorrow: () -> Unit,
    onPickReminderDateTime: () -> Unit,
    onRemoveReminder: () -> Unit,
    onSave: () -> Unit,
    onOpenSettings: () -> Unit = {}
) {
    TopAppBar(
        title = { },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = menuString(R.string.ui_back))
            }
        },
        actions = {
            IconButton(onClick = onOpenSettings) { Icon(Icons.Default.Settings, menuString(R.string.ui_notes_settings_cc5a665)) }
            IconButton(onClick = onTogglePin) {
                Icon(
                    imageVector = if (isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                    contentDescription = menuString(R.string.ui_pin_note_ae126ef),
                    tint = if (isPinned) VernMaterial.ink(on = cardBgColor) else onCardColor.copy(alpha = 0.8f)
                )
            }

            Box {
                IconButton(onClick = onShowReminderMenu) {
                    Icon(
                        imageVector = if (reminderAt != null) Icons.Filled.NotificationsActive else Icons.Outlined.NotificationAdd,
                        contentDescription = menuString(R.string.ui_reminder),
                        tint = if (reminderAt != null) VernMaterial.ink(on = cardBgColor) else onCardColor.copy(alpha = 0.8f)
                    )
                }
                DropdownMenu(expanded = showReminderMenu, onDismissRequest = onDismissReminderMenu) {
                    DropdownMenuItem(
                        text = { Text(menuString(R.string.ui_later_today_3_hrs)) },
                        onClick = onSetReminderLaterToday,
                        leadingIcon = { Icon(Icons.Filled.Schedule, contentDescription = null) }
                    )
                    DropdownMenuItem(
                        text = { Text(menuString(R.string.ui_tomorrow_morning_9_am)) },
                        onClick = onSetReminderTomorrow,
                        leadingIcon = { Icon(Icons.Filled.WbSunny, contentDescription = null) }
                    )
                    DropdownMenuItem(
                        text = { Text(menuString(R.string.ui_pick_date_time)) },
                        onClick = onPickReminderDateTime,
                        leadingIcon = { Icon(Icons.Filled.EditCalendar, contentDescription = null) }
                    )
                    if (reminderAt != null) {
                        DropdownMenuItem(
                            text = { Text(menuString(R.string.ui_remove_reminder)) },
                            onClick = onRemoveReminder,
                            leadingIcon = { Icon(Icons.Filled.NotificationsOff, contentDescription = null) }
                        )
                    }
                }
            }

            IconButton(onClick = onSave) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = menuString(R.string.ui_save_note),
                    tint = onCardColor.copy(alpha = 0.8f)
                )
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = cardBgColor,
            titleContentColor = onCardColor,
            actionIconContentColor = onCardColor.copy(alpha = 0.8f),
            navigationIconContentColor = onCardColor
        )
    )
}

val noteColorPalette: List<Pair<String, String?>> = listOf(
    "Default" to null,
    "Red" to "#FFCDD2",
    "Orange" to "#FFE0B2",
    "Yellow" to "#FFF9C4",
    "Green" to "#C8E6C9",
    "Teal" to "#B2DFDB",
    "Blue" to "#B3E5FC",
    "DarkBlue" to "#C5CAE9",
    "Purple" to "#D1C4E9",
    "Pink" to "#F8BBD0",
    "Brown" to "#D7CCC8"
)

@Composable
internal fun NotesColorPaletteRow(
    selectedColorHex: String?,
    onColorSelected: (String?) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
        noteColorPalette.forEach { (_, hex) -> NoteColorSwatch(hex, selectedColorHex.equals(hex, ignoreCase = true)) { onColorSelected(hex) } }
    }
}

@Composable
internal fun NoteChecklistSection(
    items: SnapshotStateList<Pair<Boolean, TextFieldValue>>,
    focusRequesters: MutableMap<Int, FocusRequester>,
    onCardColor: Color,
    onChecklistChanged: () -> Unit,
    moveCheckedToBottom: Boolean = true,
    addNewItemsToTop: Boolean = false,
    paperTemplate: NotesPaperTemplate = NotesPaperTemplate.BLANK,
    modifier: Modifier = Modifier
) {
    val coroutineScope = rememberCoroutineScope()

    // The boxes carry their own touch margin; pull them back so they line up with the title.
    Column(modifier = modifier.fillMaxWidth().offset(x = (-14).dp)) {
        items.forEachIndexed { idx, (checked, tfv) ->
            val focusRequester = remember(idx) { focusRequesters.getOrPut(idx) { FocusRequester() } }
            var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
            Row {
                Checkbox(
                    checked = checked,
                    onCheckedChange = { isChecked ->
                        VeritasNoteEditing.toggleChecklistItem(items, idx, isChecked, moveCheckedToBottom = moveCheckedToBottom)
                        onChecklistChanged()
                    }
                )
                BasicTextField(
                    value = tfv,
                    onTextLayout = { layout = it },
                    onValueChange = { newTfv ->
                        items[idx] = checked to newTfv
                        onChecklistChanged()
                    },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        color = if (checked) onCardColor.copy(alpha = .6f) else onCardColor,
                        textDecoration = if (checked) TextDecoration.LineThrough else null
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .padding(vertical = 12.dp)
                        .notesTextPaper(paperTemplate, onCardColor.copy(alpha = .10f), layout)
                        .focusRequester(focusRequester)
                        .onPreviewKeyEvent { keyEvent ->
                            if (keyEvent.key == Key.Enter && keyEvent.type == KeyEventType.KeyDown) {
                                val cursor = tfv.selection.start
                                val textBefore = tfv.text.substring(0, cursor)
                                val textAfter = tfv.text.substring(cursor)

                                items[idx] = checked to tfv.copy(text = textBefore, selection = TextRange(textBefore.length))
                                val newItem = false to TextFieldValue(textAfter, TextRange(0))
                                val insertAt = if (addNewItemsToTop) 0 else idx + 1
                                items.add(insertAt, newItem)
                                onChecklistChanged()

                                coroutineScope.launch {
                                    delay(50)
                                    focusRequesters[insertAt]?.requestFocus()
                                }
                                true
                            } else {
                                false
                            }
                        }
                )
                IconButton(
                    onClick = {
                        if (items.size > 1) {
                            items.removeAt(idx)
                            onChecklistChanged()
                        } else {
                            items[0] = false to TextFieldValue("")
                            onChecklistChanged()
                        }
                    },
                    modifier = Modifier.offset(x = 14.dp)
                ) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = menuString(R.string.ui_remove_item),
                        tint = onCardColor.copy(alpha = 0.5f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        TextButton(
            onClick = {
                val nextIdx = VeritasNoteEditing.addNewChecklistItem(
                    items = items,
                    addNewItemsToTop = addNewItemsToTop,
                    moveCheckedToBottom = moveCheckedToBottom
                )
                onChecklistChanged()
                coroutineScope.launch {
                    delay(50)
                    focusRequesters[nextIdx]?.requestFocus()
                }
            },
            colors = ButtonDefaults.textButtonColors(contentColor = onCardColor)
        ) {
            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(12.dp))
            Text(menuString(R.string.ui_add_list_item))
        }
    }
}

@Composable
internal fun NotesBottomToolbar(
    onNotebooks: () -> Unit = {},
    onCardColor: Color,
    cardBgColor: Color,
    expandedMenu: NotesToolbarMenu,
    showColorPicker: Boolean,
    noteColor: String?,
    isChecklist: Boolean,
    isRecording: Boolean,
    hasAudio: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    hasExistingNote: Boolean,
    onCloseMenu: () -> Unit,
    onOpenAttachments: () -> Unit,
    onOpenFormatting: () -> Unit,
    onToggleColorPicker: () -> Unit,
    onToggleRecording: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    onCopy: () -> Unit,
    onColorSelected: (String?) -> Unit,
    // Formatting callbacks
    onCycleHeading: () -> Unit,
    isMarkerActive: (String) -> Boolean,
    onApplyMarker: (String) -> Unit,
    onToggleQuote: () -> Unit,
    onApplyLinePrefix: (String) -> Unit,
    onToggleTask: () -> Unit,
    onApplyOutdent: () -> Unit,
    onApplyIndent: () -> Unit,
    // Attachment callbacks
    onToggleChecklist: () -> Unit,
    onPickImage: () -> Unit,
    onPickVideo: () -> Unit,
    onPickFile: () -> Unit = {},
    onTakePhoto: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(cardBgColor)
            .navigationBarsPadding()
            .imePadding()
    ) {
        HorizontalDivider(color = onCardColor.copy(alpha = .08f))
        if (showColorPicker) NotesColorPaletteRow(selectedColorHex = noteColor, onColorSelected = onColorSelected)

        val accent = VernMaterial.ink(on = cardBgColor)
        val recordTint = when {
            isRecording -> MaterialTheme.colorScheme.error
            hasAudio -> accent
            else -> onCardColor
        }
        @Composable
        fun RecordButton() = FormatToolbarButton(if (isRecording) Icons.Filled.Stop else Icons.Outlined.Mic,
            menuString(if (isRecording) R.string.ui_stop_recording else R.string.ui_record_audio_9ede70b), recordTint, onClick = onToggleRecording)

        @Composable
        fun ChecklistButton() = IconToggleButton(checked = isChecklist, onCheckedChange = { onToggleChecklist() },
            colors = IconButtonDefaults.iconToggleButtonColors(contentColor = onCardColor,
                checkedContainerColor = onCardColor.copy(alpha = .10f), checkedContentColor = accent)) {
            Icon(if (isChecklist) Icons.Filled.Checklist else Icons.Outlined.Checklist, menuString(R.string.ui_checklist_toggle), Modifier.size(22.dp))
        }

        @Composable
        fun Tools(content: @Composable RowScope.() -> Unit) = Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FormatToolbarButton(Icons.Filled.Close, menuString(R.string.ui_close_menu), onCardColor, onClick = onCloseMenu)
            content()
        }

        when (expandedMenu) {
            NotesToolbarMenu.FORMATTING -> Tools {
                FormatToolbarButton(Icons.Filled.Title, menuString(R.string.l10n_heading), onCardColor) { onCycleHeading() }
                FormatToolbarButton(Icons.Filled.FormatBold, menuString(R.string.l10n_bold), onCardColor, active = isMarkerActive("**")) { onApplyMarker("**") }
                FormatToolbarButton(Icons.Filled.FormatItalic, menuString(R.string.l10n_italic), onCardColor, active = isMarkerActive("*")) { onApplyMarker("*") }
                FormatToolbarButton(Icons.Filled.FormatUnderlined, menuString(R.string.l10n_underline), onCardColor, active = isMarkerActive("__")) { onApplyMarker("__") }
                FormatToolbarButton(Icons.Filled.StrikethroughS, menuString(R.string.l10n_strikethrough), onCardColor, active = isMarkerActive("~~")) { onApplyMarker("~~") }
                FormatToolbarButton(Icons.Filled.FormatQuote, menuString(R.string.l10n_quote), onCardColor) { onToggleQuote() }
                FormatToolbarButton(Icons.Filled.Code, menuString(R.string.l10n_monospace), onCardColor, active = isMarkerActive("`")) { onApplyMarker("`") }
                FormatToolbarButton(Icons.AutoMirrored.Filled.FormatListBulleted, menuString(R.string.l10n_bullet_list), onCardColor) { onApplyLinePrefix("- ") }
                FormatToolbarButton(Icons.Filled.FormatListNumbered, menuString(R.string.l10n_numbered_list), onCardColor) { onApplyLinePrefix("1. ") }
                FormatToolbarButton(Icons.Filled.CheckBoxOutlineBlank, menuString(R.string.l10n_task), onCardColor) { onToggleTask() }
                FormatToolbarButton(Icons.AutoMirrored.Filled.FormatIndentDecrease, menuString(R.string.l10n_outdent), onCardColor) { onApplyOutdent() }
                FormatToolbarButton(Icons.AutoMirrored.Filled.FormatIndentIncrease, menuString(R.string.ui_indent), onCardColor) { onApplyIndent() }
            }
            NotesToolbarMenu.ATTACHMENTS -> Tools {
                ChecklistButton()
                FormatToolbarButton(Icons.Outlined.PhotoCamera, menuString(R.string.ui_take_photo), onCardColor, onClick = onTakePhoto)
                FormatToolbarButton(Icons.Outlined.Image, menuString(R.string.ui_attach_image), onCardColor, onClick = onPickImage)
                FormatToolbarButton(Icons.Outlined.VideoLibrary, menuString(R.string.ui_attach_video), onCardColor, onClick = onPickVideo)
                FormatToolbarButton(Icons.Outlined.AttachFile, menuString(R.string.ui_attach_file), onCardColor, onClick = onPickFile)
                RecordButton()
            }
            NotesToolbarMenu.NONE -> Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FormatToolbarButton(Icons.Filled.AddBox, menuString(R.string.ui_add_attachments), onCardColor, onClick = onOpenAttachments)
                RecordButton()
                FormatToolbarButton(Icons.Outlined.Palette, menuString(R.string.ui_color_picker), onCardColor, onClick = onToggleColorPicker)
                if (isChecklist) ChecklistButton()
                else FormatToolbarButton(Icons.Filled.TextFields, menuString(R.string.ui_formatting_tools), onCardColor, onClick = onOpenFormatting)
                Spacer(Modifier.weight(1f))
                FormatToolbarButton(Icons.AutoMirrored.Filled.Undo, menuString(R.string.ui_undo), onCardColor, enabled = canUndo, onClick = onUndo)
                FormatToolbarButton(Icons.AutoMirrored.Filled.Redo, menuString(R.string.ui_redo), onCardColor, enabled = canRedo, onClick = onRedo)

                var showOverflow by remember { mutableStateOf(false) }
                Box {
                    FormatToolbarButton(Icons.Filled.MoreVert, menuString(R.string.ui_more_options), onCardColor) { showOverflow = true }
                    DropdownMenu(expanded = showOverflow, onDismissRequest = { showOverflow = false }) {
                        DropdownMenuItem(text = { Text(menuString(R.string.ui_notebooks)) },
                            leadingIcon = { Icon(Icons.AutoMirrored.Outlined.MenuBook, null) },
                            onClick = { showOverflow = false; onNotebooks() })
                        DropdownMenuItem(text = { Text(menuString(R.string.ui_share)) },
                            leadingIcon = { Icon(Icons.Filled.Share, null) },
                            onClick = { showOverflow = false; onShare() })
                        if (hasExistingNote) {
                            DropdownMenuItem(text = { Text(menuString(R.string.ui_make_a_copy)) },
                                leadingIcon = { Icon(Icons.Filled.ContentCopy, null) },
                                onClick = { showOverflow = false; onCopy() })
                            DropdownMenuItem(text = { Text(menuString(R.string.ui_delete), color = MaterialTheme.colorScheme.error) },
                                leadingIcon = { Icon(Icons.Filled.Delete, null, tint = MaterialTheme.colorScheme.error) },
                                onClick = { showOverflow = false; onDelete() })
                        }
                    }
                }
            }
        }
    }
}
