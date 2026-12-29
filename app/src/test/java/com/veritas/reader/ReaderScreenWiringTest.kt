package com.veritas.reader

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * ReaderScreen gives some callbacks an empty default so tests and previews can leave them out.
 * The app itself must pass every one of them, or the action silently does nothing: the
 * 14 December redesign dropped the coloured bookmark and Share to AI callbacks this way.
 */
class ReaderScreenWiringTest {
    @Test
    fun appPassesEveryCallbackThatDefaultsToNothing() {
        val screen = File("src/main/java/com/veritas/reader/ui/screens/ReaderScreen.kt").readText().replace("\r\n", "\n")
        val app = File("src/main/java/com/veritas/reader/VeritasReaderAppUi.kt").readText().replace("\r\n", "\n")
        val start = screen.indexOf("fun ReaderScreen(")
        assertTrue(start >= 0)
        val signature = screen.substring(start, screen.indexOf(") {\n", start))
        val emptyDefaults = Regex("""\n\s+(\w+): [^\n]*?= \{\s*(?:[_, ]+->\s*)?\}""")
            .findAll(signature).map { it.groupValues[1] }.toList()
        assertTrue("No callbacks with empty defaults were found; the pattern needs updating", emptyDefaults.isNotEmpty())
        val missing = emptyDefaults.filterNot { Regex("""\b$it = """).containsMatchIn(app) }
        assertTrue("VeritasReaderAppUi does not pass: $missing", missing.isEmpty())
    }

    @Test
    fun aTableOpensItsOriginalAndTheReaderStaysLoadedUnderIt() {
        val app = File("src/main/java/com/veritas/reader/VeritasReaderAppUi.kt").readText()
        assertTrue("onOpenOriginalTable = " in app)
        assertTrue("KeptScreen(visitedTable != null" in app)
    }
}
