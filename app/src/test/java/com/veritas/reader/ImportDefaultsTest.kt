package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Test

class ImportDefaultsTest {
    @Test fun choicesOfTheImportToolsComeBackAsTheyWereSaved() {
        val pdf = PdfImportOptions(startPage = 3, endPage = 9, removePageNumbers = false, forceOcr = true,
            extractionMode = "Force OCR", removeTopPageNoise = false, forceFreshExtraction = true)
        val text = TextImportOptions("utf_8")
        assertEquals(pdf to text, parseImportDefaults(importDefaultsJson(pdf, text)))
        assertEquals(PdfImportOptions() to TextImportOptions(), parseImportDefaults(null))
        assertEquals(PdfImportOptions() to TextImportOptions(), parseImportDefaults("broken"))
    }

    @Test fun topAndBottomLinesAreKeptWhenTheirSwitchIsOff() {
        val pages = (1..4).map { page -> "THE LONG VOYAGE\n" + (1..8).joinToString("\n") { "Page $page has its own line $it of the story here." } + "\nHarbour Press Limited" }
        fun clean(options: PdfImportOptions) = PdfTextCleaner.cleanPages(pages, options = options).text
        assertEquals(false, clean(PdfImportOptions()).contains("THE LONG VOYAGE"))
        val top = clean(PdfImportOptions(removeTopPageNoise = false))
        assertEquals(true to false, top.contains("THE LONG VOYAGE") to top.contains("Harbour Press"))
        val bottom = clean(PdfImportOptions(removeBottomPageNoise = false))
        assertEquals(false to true, bottom.contains("THE LONG VOYAGE") to bottom.contains("Harbour Press"))
    }
}
