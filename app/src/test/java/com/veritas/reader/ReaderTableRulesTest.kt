package com.veritas.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderTableRulesTest {
    private fun header(vararg rows: String) = ReaderTableRules.hasHeader(rows.map { row -> row.split(',').map { it.trim() } })

    @Test fun aFirstRowOfWordsIsAHeader() = assertTrue(header("Crop, Yield", "Maize, 2.4"))
    @Test fun yearsMayBeAHeader() = assertTrue(header("Crop, 2024, 2025", "Maize, 1.9, 2.4"))
    @Test fun aFirstRowOfDataIsNot() {
        assertFalse(header("Maize, 2.4", "Rice, 3.1"))
        assertFalse(header("Maize, 14.0 t/ha", "Rice, 3.1 t/ha"))
        assertFalse(header("1, Maize", "2, Rice"))
    }
    @Test fun aFirstRowWithAnEmptyCellIsNot() {
        assertFalse(header("Name:, ", "Date:, "))
        assertTrue(header(", Dry season", "Maize, 2.4"))
        assertFalse("a title over the table", header("Results of 2025", "Maize, 2.4"))
    }
    @Test fun aLongFirstRowIsNot() = assertFalse(header("a".repeat(80) + ", b", "c, d"))
    @Test fun aTableOfOneRowAlwaysShows() = assertFalse(header("Crop, Yield"))

    @Test fun columnsShareOneWidth() {
        val rows = listOf(listOf("30", "400", "90"), listOf("10", "20"))
        assertEquals(listOf(60f, 240f, 90f), ReaderTableRules.columnWidths(rows, 300f, 60f, 240f) { it.toFloat() })
    }
    @Test fun narrowTablesFillThePage() =
        assertEquals(listOf(150f, 150f), ReaderTableRules.columnWidths(listOf(listOf("100", "100")), 300f, 60f, 240f) { it.toFloat() })
}
