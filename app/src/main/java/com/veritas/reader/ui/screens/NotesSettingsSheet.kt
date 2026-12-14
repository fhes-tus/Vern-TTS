package com.veritas.reader.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.Close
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.veritas.reader.R
import com.veritas.reader.VeritasPackStyle
import com.veritas.reader.VernAlertDialog as AlertDialog
import com.veritas.reader.ui.NotesPaperTemplate
import com.veritas.reader.ui.NotesSettings
import com.veritas.reader.ui.kit.FilterChip
import com.veritas.reader.ui.kit.Surface
import com.veritas.reader.ui.kit.TextButton
import com.veritas.reader.ui.kit.VernMaterial

@Composable
fun NotesSettingsSheet(notesSettings: NotesSettings, onSaveNotesSettings: (NotesSettings) -> Unit, onDismiss: () -> Unit) {
    var confirmReset by remember { mutableStateOf(false) }
    PagedSheet("notes-settings", page = Unit, onBack = null, onDismiss = onDismiss) {
        SheetHeader(menuString(R.string.ui_notes_settings), trailing = {
            IconButton(onDismiss) { Icon(Icons.Default.Close, menuString(R.string.ui_close_notes_settings)) }
        })
        NotesSettingsGroup(menuString(R.string.settings_notes_page)) {
            NotesChoices(menuString(R.string.settings_layout),
                listOf(true to menuString(R.string.settings_grid), false to menuString(R.string.settings_list)), notesSettings.isGridView) {
                onSaveNotesSettings(notesSettings.copy(isGridView = it))
            }
            NotesChoices(menuString(R.string.ui_sort_by),
                listOf("date" to menuString(R.string.settings_last_edited), "created" to menuString(R.string.settings_newest), "title" to menuString(R.string.ui_title)),
                notesSettings.defaultSortOrder) {
                onSaveNotesSettings(notesSettings.copy(defaultSortOrder = it))
            }
            NotesChoices(menuString(R.string.settings_text_previews),
                listOf(0 to menuString(R.string.settings_hidden), 2 to menuString(R.string.settings_short), 5 to menuString(R.string.settings_standard), 8 to menuString(R.string.settings_long)),
                notesSettings.previewLines) {
                onSaveNotesSettings(notesSettings.copy(previewLines = it))
            }
            SheetSwitchItem(menuString(R.string.settings_display_rich_link_previews), menuString(R.string.notes_link_cards_privacy), notesSettings.showRichLinkPreviews) {
                onSaveNotesSettings(notesSettings.copy(showRichLinkPreviews = it))
            }
            SheetSwitchItem(menuString(R.string.settings_attachment_thumbnails), menuString(R.string.settings_show_images_and_video_previews_on_note_cards), notesSettings.richAttachmentPreviews) {
                onSaveNotesSettings(notesSettings.copy(richAttachmentPreviews = it))
            }
            SheetSwitchItem(menuString(R.string.settings_attachment_badges), menuString(R.string.settings_show_the_kinds_of_media_in_each_note), notesSettings.showAttachmentBadges) {
                onSaveNotesSettings(notesSettings.copy(showAttachmentBadges = it))
            }
            SheetSwitchItem(menuString(R.string.settings_book_sources), menuString(R.string.settings_show_the_book_linked_to_a_reading_note), notesSettings.showBookSourceBadges) {
                onSaveNotesSettings(notesSettings.copy(showBookSourceBadges = it))
            }
            SheetSwitchItem(menuString(R.string.settings_voice_waveforms), menuString(R.string.settings_show_the_waveform_beside_a_voice_memo), notesSettings.voiceMemoWaveformPreview) {
                onSaveNotesSettings(notesSettings.copy(voiceMemoWaveformPreview = it))
            }
        }
        NotesSettingsGroup(menuString(R.string.settings_writing)) {
            NotesChoices(menuString(R.string.settings_new_notes),
                listOf(false to menuString(R.string.ui_text), true to menuString(R.string.ui_checklist)), notesSettings.newNoteIsChecklist) {
                onSaveNotesSettings(notesSettings.copy(newNoteIsChecklist = it))
            }
            NotesPaperChoices(notesSettings.paperTemplate) { onSaveNotesSettings(notesSettings.copy(paperTemplate = it)) }
            NotesChoices(menuString(R.string.ui_text_size),
                listOf(0.85f to menuString(R.string.settings_small), 1f to menuString(R.string.ui_default), 1.15f to menuString(R.string.settings_large), 1.25f to menuString(R.string.settings_larger)),
                notesSettings.editorFontScale) {
                onSaveNotesSettings(notesSettings.copy(editorFontScale = it))
            }
            NotesChoices(menuString(R.string.ui_line_spacing),
                listOf(1f to menuString(R.string.ui_default), 1.25f to menuString(R.string.settings_relaxed), 1.5f to menuString(R.string.settings_wide)), notesSettings.editorLineSpacing) {
                onSaveNotesSettings(notesSettings.copy(editorLineSpacing = it))
            }
            NotesWritingPreview(notesSettings)
        }
        SheetNote(menuString(R.string.ui_text_size_and_spacing_apply_only_while_writing_notes))
        NotesSettingsGroup(menuString(R.string.settings_checklists)) {
            SheetSwitchItem(menuString(R.string.settings_completed_items_at_the_bottom), menuString(R.string.settings_move_an_item_down_when_you_check_it), notesSettings.moveCheckedToBottom) {
                onSaveNotesSettings(notesSettings.copy(moveCheckedToBottom = it))
            }
            SheetSwitchItem(menuString(R.string.settings_add_new_items_at_the_top), menuString(R.string.settings_start_a_new_item_above_the_existing_list), notesSettings.addNewItemsToTop) {
                onSaveNotesSettings(notesSettings.copy(addNewItemsToTop = it))
            }
        }
        SheetHeading(menuString(R.string.settings_saving_backup))
        SheetNote(menuString(R.string.ui_notes_save_automatically_as_you_write_the_editor_shows_when_your))
        SheetNote(menuString(R.string.ui_app_backups_include_notes_and_these_preferences_zip_backups_also))
        TextButton({ confirmReset = true }) { Text(menuString(R.string.ui_reset_notes_preferences)) }
    }
    if (confirmReset) AlertDialog(onDismissRequest = { confirmReset = false },
        title = { Text(menuString(R.string.ui_reset_notes_preferences_c9adb9e)) },
        text = { Text(menuString(R.string.ui_restore_the_default_layout_and_writing_preferences_your_notes_and)) },
        confirmButton = { TextButton({ onSaveNotesSettings(NotesSettings()); confirmReset = false }) { Text(menuString(R.string.ui_reset_preferences)) } },
        dismissButton = { TextButton({ confirmReset = false }) { Text(menuString(R.string.ui_cancel)) } })
}

@Composable
private fun NotesSettingsGroup(title: String, rows: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SheetHeading(title)
        SheetGroup(rows)
    }
}

/** A row of a [SheetGroup] that holds its own controls instead of a switch. */
@Composable
private fun NotesSettingsRow(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().sheetRow().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
        content()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> NotesChoices(label: String, options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) = NotesSettingsRow(label) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (value, text) -> FilterChip(selected == value, { onSelect(value) }, label = { Text(text) }) }
    }
}

@Composable
private fun NotesPaperChoices(selectedTemplate: NotesPaperTemplate, onSelect: (NotesPaperTemplate) -> Unit) = NotesSettingsRow(menuString(R.string.ui_paper)) {
    val scheme = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        NotesPaperTemplate.entries.forEach { template ->
            val active = template == selectedTemplate
            Surface(shape = VeritasPackStyle.compactShape(), border = if (active) BorderStroke(2.dp, scheme.primary) else null,
                modifier = Modifier.weight(1f).semantics { selected = active }.clickable(role = Role.RadioButton) { onSelect(template) }) {
                Column(Modifier.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.fillMaxWidth().height(46.dp).notesPaperSwatch(template, scheme.onSurface.copy(alpha = .28f)))
                    Text(localizedSettingsOption(template.label), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
                        minLines = 2, maxLines = 2, color = if (active) VernMaterial.ink() else scheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun NotesWritingPreview(settings: NotesSettings) = NotesSettingsRow(menuString(R.string.ui_live_preview), Modifier.testTag("notes_writing_preview")) {
    val scheme = MaterialTheme.colorScheme
    val body = MaterialTheme.typography.bodyLarge.let {
        it.copy(fontSize = it.fontSize * settings.editorFontScale, lineHeight = it.lineHeight * settings.editorFontScale * settings.editorLineSpacing)
    }
    Column(Modifier.heightIn(min = 160.dp).padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(menuString(R.string.ui_a_thought_worth_keeping), style = MaterialTheme.typography.titleLarge, color = scheme.onSurface)
        if (settings.newNoteIsChecklist) {
            NotesPreviewItem(false, menuString(R.string.l10n_capture_one_good_idea), body, settings.paperTemplate)
            NotesPreviewItem(true, menuString(R.string.l10n_make_a_little_space_to_begin), body, settings.paperTemplate)
        } else NotesPreviewText(menuString(R.string.l10n_ideas_become_clearer_when_you_give_them_a_little_room_keep_the_wo), body, settings.paperTemplate)
    }
}

@Composable
private fun NotesPreviewItem(checked: Boolean, text: String, style: TextStyle, template: NotesPaperTemplate) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(if (checked) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank, null, Modifier.size(20.dp), tint = quiet)
        NotesPreviewText(text, if (checked) style.copy(textDecoration = TextDecoration.LineThrough, color = quiet) else style, template)
    }
}

@Composable
private fun NotesPreviewText(text: String, style: TextStyle, template: NotesPaperTemplate) {
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    Box(Modifier.fillMaxWidth().notesTextPaper(template, MaterialTheme.colorScheme.onSurface.copy(alpha = .12f), layout)) {
        Text(text, style = style, onTextLayout = { layout = it })
    }
}
