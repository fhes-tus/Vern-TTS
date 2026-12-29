package com.veritas.reader

import androidx.core.content.edit
import org.json.JSONObject

private const val KEY_IMPORT_DEFAULTS = "import_defaults"

/** The import choices as the import worker reads them; the crop area is not kept with the defaults. */
internal fun importOptionsData(pdf: PdfImportOptions, text: TextImportOptions): Array<Pair<String, Any?>> = arrayOf(
    "pdf_startPage" to (pdf.startPage ?: -1),
    "pdf_endPage" to (pdf.endPage ?: -1),
    "pdf_cleanupRepeatedLines" to pdf.cleanupRepeatedLines,
    "pdf_removePageNumbers" to pdf.removePageNumbers,
    "pdf_repairHyphenation" to pdf.repairHyphenation,
    "pdf_includePageMarkers" to pdf.includePageMarkers,
    "pdf_forceOcr" to pdf.forceOcr,
    "pdf_preferOcrWhenLowText" to pdf.preferOcrWhenLowText,
    "pdf_extractionMode" to pdf.extractionMode,
    "pdf_removeTopPageNoise" to pdf.removeTopPageNoise,
    "pdf_removeBottomPageNoise" to pdf.removeBottomPageNoise,
    "pdf_forceFreshExtraction" to pdf.forceFreshExtraction,
    "text_encodingId" to text.encodingId
)

internal fun importDefaultsJson(pdf: PdfImportOptions, text: TextImportOptions): String =
    JSONObject(importOptionsData(pdf, text).toMap()).toString()

internal fun parseImportDefaults(raw: String?): Pair<PdfImportOptions, TextImportOptions> {
    val pdf = PdfImportOptions()
    val text = TextImportOptions()
    val json = raw?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return pdf to text
    return PdfImportOptions(
        startPage = json.optInt("pdf_startPage", -1).takeIf { it > 0 },
        endPage = json.optInt("pdf_endPage", -1).takeIf { it > 0 },
        cleanupRepeatedLines = json.optBoolean("pdf_cleanupRepeatedLines", pdf.cleanupRepeatedLines),
        removePageNumbers = json.optBoolean("pdf_removePageNumbers", pdf.removePageNumbers),
        repairHyphenation = json.optBoolean("pdf_repairHyphenation", pdf.repairHyphenation),
        includePageMarkers = json.optBoolean("pdf_includePageMarkers", pdf.includePageMarkers),
        forceOcr = json.optBoolean("pdf_forceOcr", pdf.forceOcr),
        preferOcrWhenLowText = json.optBoolean("pdf_preferOcrWhenLowText", pdf.preferOcrWhenLowText),
        extractionMode = json.optString("pdf_extractionMode", pdf.extractionMode),
        removeTopPageNoise = json.optBoolean("pdf_removeTopPageNoise", pdf.removeTopPageNoise),
        removeBottomPageNoise = json.optBoolean("pdf_removeBottomPageNoise", pdf.removeBottomPageNoise),
        forceFreshExtraction = json.optBoolean("pdf_forceFreshExtraction", pdf.forceFreshExtraction)
    ) to TextImportOptions(json.optString("text_encodingId", text.encodingId))
}

internal fun DocumentRepository.saveImportDefaults(pdf: PdfImportOptions, text: TextImportOptions) =
    prefs.edit { putString(KEY_IMPORT_DEFAULTS, importDefaultsJson(pdf, text)) }

internal fun DocumentRepository.loadImportDefaults(): Pair<PdfImportOptions, TextImportOptions> =
    parseImportDefaults(prefs.getString(KEY_IMPORT_DEFAULTS, null))
