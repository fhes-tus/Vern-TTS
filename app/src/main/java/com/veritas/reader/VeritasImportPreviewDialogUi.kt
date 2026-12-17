package com.veritas.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.veritas.reader.ui.VeritasPendingImport
import com.veritas.reader.ui.kit.Button
import com.veritas.reader.ui.kit.OutlinedTextField
import com.veritas.reader.ui.screens.ChoiceItem
import com.veritas.reader.ui.screens.PagedSheet
import com.veritas.reader.ui.screens.SheetGroup
import com.veritas.reader.ui.screens.SheetHeader
import com.veritas.reader.ui.screens.SheetHeading
import com.veritas.reader.ui.screens.SheetItem
import com.veritas.reader.ui.screens.SheetNote
import com.veritas.reader.ui.screens.SheetSwitchItem
import com.veritas.reader.ui.screens.localizedUiValue
import com.veritas.reader.ui.screens.menuString
import java.util.Locale

@Composable
fun VeritasImportPreviewDialog(
    pendingImport: VeritasPendingImport,
    onConfirm: (String, PdfImportOptions, TextImportOptions, PptxImportOptions) -> Unit,
    onCancel: () -> Unit
) {
    var title by remember { mutableStateOf(cleanDocumentTitle(pendingImport.name)) }
    var pdfOptions by remember { mutableStateOf(pendingImport.pdfOptions) }
    var textOptions by remember { mutableStateOf(pendingImport.textOptions) }
    var pptxOptions by remember { mutableStateOf(pendingImport.pptxOptions) }

    var startPageDraft by remember { mutableStateOf(pdfOptions.startPage?.toString().orEmpty()) }
    var endPageDraft by remember { mutableStateOf(pdfOptions.endPage?.toString().orEmpty()) }

    val extractionModes = remember {
        listOf(
            "HTML with images",
            "Plain text",
            "Prefer OCR when text is poor",
            "Force OCR"
        )
    }
    val selectedEncoding = TextImportEncodingCatalog.byId(textOptions.encodingId)

    val sizeKB = pendingImport.sizeBytes / 1024.0
    val sizeMB = sizeKB / 1024.0
    val sizeText = if (sizeMB >= 1.0) {
        String.format(Locale.US, "%.2f MB", sizeMB)
    } else {
        String.format(Locale.US, "%.1f KB", sizeKB)
    }

    val pageCount = pendingImport.pageCount
    val isPageRangeInvalid = pendingImport.isPdf && pageCount > 0 && !importPageRangeFits(startPageDraft, endPageDraft, pageCount)

    var page by remember { mutableStateOf("") } // "" is the settings; the others are the two lists of choices.
    val importing = { onConfirm(title.ifBlank { pendingImport.name }, pdfOptions, textOptions, pptxOptions) }
    val isText = !pendingImport.isPdf && (pendingImport.mimeType.contains("text") || pendingImport.mimeType.contains("html") ||
        listOf(".txt", ".html", ".htm").any { pendingImport.name.endsWith(it, ignoreCase = true) })

    PagedSheet(
        "import-settings-sheet", page, onBack = if (page.isEmpty()) null else ({ page = "" }), onDismiss = onCancel,
        footer = if (page.isNotEmpty()) null else ({
            Button(onClick = importing, enabled = !isPageRangeInvalid, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Text(menuString(R.string.ui_import))
            }
        })
    ) {
        when (page) {
            "mode" -> {
                SheetHeader(menuString(R.string.ui_extraction_mode), onBack = { page = "" })
                SheetGroup {
                    extractionModes.forEach { mode ->
                        ChoiceItem(mode, selected = mode == pdfOptions.extractionMode.ifBlank { extractionModes.first() }) {
                            pdfOptions = pdfOptions.copy(extractionMode = mode, forceOcr = mode == "Force OCR", preferOcrWhenLowText = mode != "Plain text")
                            page = ""
                        }
                    }
                }
            }
            "encoding" -> {
                SheetHeader(menuString(R.string.ui_text_encoding), onBack = { page = "" })
                SheetGroup {
                    TextImportEncodingCatalog.options.forEach { encoding ->
                        ChoiceItem(encoding.label, selected = encoding.id == selectedEncoding.id) {
                            textOptions = textOptions.copy(encodingId = encoding.id)
                            page = ""
                        }
                    }
                }
            }
            else -> {
                SheetHeader(
                    menuString(R.string.ui_import_settings),
                    menuString(R.string.l10n_dynamic_061, localizedUiValue(sizeText)) +
                        if (pendingImport.isPdf && pageCount > 0) menuString(R.string.l10n_dynamic_062, localizedUiValue(pageCount)) else ""
                )
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text(menuString(R.string.ui_document_title)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                if (pendingImport.isPptx) {
                    SheetHeading(menuString(R.string.ui_slides_options))
                    SheetGroup {
                        SheetSwitchItem(menuString(R.string.ui_speaker_notes_3d6e76c), menuString(R.string.ui_read_presenter_notes_after_each_slide),
                            pptxOptions.includeSpeakerNotes) { pptxOptions = pptxOptions.copy(includeSpeakerNotes = it) }
                        SheetSwitchItem(menuString(R.string.ui_auto_punctuate), menuString(R.string.ui_add_end_punctuation_to_unpunctuated_lines_for_smoother_listening),
                            pptxOptions.autoPunctuate) { pptxOptions = pptxOptions.copy(autoPunctuate = it) }
                        SheetSwitchItem(menuString(R.string.ui_read_text_in_slide_images), menuString(R.string.ui_ocr_screenshots_and_figures_large_decks_import_slower),
                            pptxOptions.ocrSlideImages) { pptxOptions = pptxOptions.copy(ocrSlideImages = it) }
                    }
                }
                if (pendingImport.isPdf) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(value = startPageDraft, onValueChange = { value ->
                            startPageDraft = value.filter { it.isDigit() }.take(5)
                            pdfOptions = pdfOptions.copy(startPage = startPageDraft.toIntOrNull())
                        }, label = { Text(menuString(R.string.ui_start_page)) }, singleLine = true, keyboardOptions = PageNumberKeyboard, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = endPageDraft, onValueChange = { value ->
                            endPageDraft = value.filter { it.isDigit() }.take(5)
                            pdfOptions = pdfOptions.copy(endPage = endPageDraft.toIntOrNull())
                        }, label = { Text(menuString(R.string.ui_end_page)) }, singleLine = true, keyboardOptions = PageNumberKeyboard, modifier = Modifier.weight(1f))
                    }
                    if (isPageRangeInvalid) SheetNote(menuString(R.string.l10n_dynamic_063, localizedUiValue(pageCount)), error = true)
                    SheetGroup {
                        SheetItem(menuString(R.string.ui_extraction_mode), pdfOptions.extractionMode.ifBlank { menuString(R.string.ui_html_with_images) }, onClick = { page = "mode" })
                    }
                    SheetHeading(menuString(R.string.ui_pdf_options))
                    SheetGroup {
                        SheetSwitchItem(menuString(R.string.settings_clean_repeated_headers_and_footers), null, pdfOptions.cleanupRepeatedLines) { pdfOptions = pdfOptions.copy(cleanupRepeatedLines = it) }
                        SheetSwitchItem(menuString(R.string.settings_remove_page_numbers), null, pdfOptions.removePageNumbers) { pdfOptions = pdfOptions.copy(removePageNumbers = it) }
                        SheetSwitchItem(menuString(R.string.settings_repair_hyphenated_line_breaks), null, pdfOptions.repairHyphenation) { pdfOptions = pdfOptions.copy(repairHyphenation = it) }
                        SheetSwitchItem(menuString(R.string.settings_include_page_markers), null, pdfOptions.includePageMarkers) { pdfOptions = pdfOptions.copy(includePageMarkers = it) }
                        SheetSwitchItem(menuString(R.string.settings_remove_top_page_noise), null, pdfOptions.removeTopPageNoise) { pdfOptions = pdfOptions.copy(removeTopPageNoise = it) }
                        SheetSwitchItem(menuString(R.string.settings_remove_bottom_page_noise), null, pdfOptions.removeBottomPageNoise) { pdfOptions = pdfOptions.copy(removeBottomPageNoise = it) }
                    }
                } else if (isText) SheetGroup {
                    SheetItem(menuString(R.string.ui_text_encoding), selectedEncoding.label, onClick = { page = "encoding" })
                }
            }
        }
    }
}

/** An empty box means the book's own first or last page. */
internal fun importPageRangeFits(start: String, end: String, pageCount: Int): Boolean {
    val first = if (start.isBlank()) 1 else start.toIntOrNull() ?: return false
    val last = if (end.isBlank()) pageCount else end.toIntOrNull() ?: return false
    return first in 1..pageCount && last in first..pageCount
}

private val PageNumberKeyboard = KeyboardOptions(keyboardType = KeyboardType.Number)
