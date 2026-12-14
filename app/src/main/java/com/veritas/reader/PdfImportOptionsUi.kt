package com.veritas.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import com.veritas.reader.ui.kit.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.veritas.reader.ui.VeritasSwitch
import com.veritas.reader.ui.kit.Button
import com.veritas.reader.ui.kit.OutlinedTextField
import com.veritas.reader.ui.screens.FullScreenSettingsScaffold
import com.veritas.reader.ui.screens.PickItem
import com.veritas.reader.ui.screens.RestorePageDefaults
import com.veritas.reader.ui.screens.SettingsSection
import com.veritas.reader.ui.screens.SheetGroup
import com.veritas.reader.ui.screens.SheetSwitchItem
import com.veritas.reader.ui.screens.localizedSettingsOption
import com.veritas.reader.ui.screens.menuString

@Composable
internal fun PdfImportOptionsDialog(
    options: PdfImportOptions,
    textOptions: TextImportOptions,
    onOptionsChange: (PdfImportOptions) -> Unit,
    onTextOptionsChange: (TextImportOptions) -> Unit,
    onPickPdf: () -> Unit,
    onRestoreDefaults: () -> Unit,
    onDismiss: () -> Unit
) {
    var startPageDraft by remember(options.startPage) {
        mutableStateOf(
            options.startPage?.toString().orEmpty()
        )
    }
    var endPageDraft by remember(options.endPage) {
        mutableStateOf(
            options.endPage?.toString().orEmpty()
        )
    }
    val extractionModes = remember {
        listOf(
            "HTML with images",
            "Plain text",
            "Prefer OCR when text is poor",
            "Force OCR"
        )
    }
    val selectedEncoding = TextImportEncodingCatalog.byId(textOptions.encodingId)

    FullScreenSettingsScaffold(menuString(R.string.ui_pdf_import_tools), onDismiss) {
        Text(menuString(R.string.ui_control_how_pdfs_and_text_files_are_imported_before_they_enter_th), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = startPageDraft,
                    onValueChange = { value ->
                        startPageDraft = value.filter { it.isDigit() }.take(5)
                        onOptionsChange(options.copy(startPage = startPageDraft.toIntOrNull()?.takeIf { it > 0 }))
                    },
                    label = { Text(menuString(R.string.ui_start_page)) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = endPageDraft,
                    onValueChange = { value ->
                        endPageDraft = value.filter { it.isDigit() }.take(5)
                        onOptionsChange(options.copy(endPage = endPageDraft.toIntOrNull()?.takeIf { it > 0 }))
                    },
                    label = { Text(menuString(R.string.ui_end_page)) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
            SheetGroup {
                PickItem(menuString(R.string.ui_extraction_mode), localizedSettingsOption(options.extractionMode.ifBlank { menuString(R.string.ui_html_with_images) })) { close ->
                    extractionModes.forEach { mode ->
                        DropdownMenuItem(
                            text = { Text(localizedSettingsOption(mode)) },
                            onClick = {
                                close()
                                onOptionsChange(
                                    options.copy(
                                        extractionMode = mode,
                                        forceOcr = mode == "Force OCR",
                                        preferOcrWhenLowText = mode != "Plain text"
                                    )
                                )
                            }
                        )
                    }
                }
                PickItem(menuString(R.string.ui_text_encoding), localizedSettingsOption(selectedEncoding.label)) { close ->
                    TextImportEncodingCatalog.options.forEach { encoding ->
                        DropdownMenuItem(
                            text = { Text(localizedSettingsOption(encoding.label)) },
                            onClick = {
                                close()
                                onTextOptionsChange(textOptions.copy(encodingId = encoding.id))
                            }
                        )
                    }
                }
            }
        }
        SettingsSection(menuString(R.string.import_page_cleanup)) {
            SheetGroup {
                SheetSwitchItem(menuString(R.string.settings_clean_repeated_headers_and_footers), null, options.cleanupRepeatedLines) { onOptionsChange(options.copy(cleanupRepeatedLines = it)) }
                SheetSwitchItem(menuString(R.string.settings_remove_page_numbers), null, options.removePageNumbers) { onOptionsChange(options.copy(removePageNumbers = it)) }
                SheetSwitchItem(menuString(R.string.settings_repair_hyphenated_line_breaks), null, options.repairHyphenation) { onOptionsChange(options.copy(repairHyphenation = it)) }
                SheetSwitchItem(menuString(R.string.settings_remove_top_page_noise), null, options.removeTopPageNoise) { onOptionsChange(options.copy(removeTopPageNoise = it)) }
                SheetSwitchItem(menuString(R.string.settings_remove_bottom_page_noise), null, options.removeBottomPageNoise) { onOptionsChange(options.copy(removeBottomPageNoise = it)) }
                SheetSwitchItem(menuString(R.string.settings_manual_crop_before_extract), null, options.manualCropBeforeExtract) { onOptionsChange(options.copy(manualCropBeforeExtract = it)) }
            }
        }
        SettingsSection(menuString(R.string.import_reading_text)) {
            SheetGroup {
                SheetSwitchItem(menuString(R.string.settings_match_original_layout_where_possible), null, options.markPdfLinesForCanvas) { onOptionsChange(options.copy(markPdfLinesForCanvas = it)) }
                SheetSwitchItem(menuString(R.string.settings_separate_words_when_font_changes), null, options.separateWordsOnFontChange) { onOptionsChange(options.copy(separateWordsOnFontChange = it)) }
                SheetSwitchItem(menuString(R.string.settings_prefer_ocr_when_pdf_text_is_weak), null, options.preferOcrWhenLowText) { onOptionsChange(options.copy(preferOcrWhenLowText = it)) }
                SheetSwitchItem(menuString(R.string.settings_force_ocr_for_pdf_import), null, options.forceOcr) { onOptionsChange(options.copy(forceOcr = it)) }
                SheetSwitchItem(menuString(R.string.settings_force_fresh_extraction), null, options.forceFreshExtraction) { onOptionsChange(options.copy(forceFreshExtraction = it)) }
            }
            OutlinedTextField(
                value = options.minWordGap,
                onValueChange = { value ->
                    onOptionsChange(options.copy(minWordGap = value.filter { it.isDigit() || it == '.' }
                        .take(6).ifBlank { "0.1" }))
                },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(menuString(R.string.ui_minimum_word_gap)) },
                singleLine = true
            )
        }
        Button(onClick = onPickPdf, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(menuString(R.string.ui_open_file_browser)) }
        RestorePageDefaults(onRestoreDefaults)
    }
}

@Composable
internal fun PdfImportToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(title, modifier = Modifier.weight(1f))
        VeritasSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
