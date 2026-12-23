package com.veritas.reader

import android.content.Intent
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** Voices opened from the PDF viewer close back to the PDF; they used to replace the viewer and end on Home. */
class PdfVoicesInstrumentedTest {
    @get:Rule val rule = createEmptyComposeRule()

    @Test fun voiceListOpensOverThePdfAndLeavingItStaysInThePdf() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        ActivityScenario.launch<VeritasPdfViewerActivity>(Intent(context, VeritasPdfViewerActivity::class.java)).use { scenario ->
            scenario.onActivity { it.buildLayout("Voices check") }
            rule.onNodeWithTag("viewer-tt").performClick()
            rule.onNodeWithTag("viewer-open-voice-list").performClick()
            rule.waitUntil(10_000) { rule.onAllNodesWithTag("reader-voice-list-sheet").fetchSemanticsNodes().isNotEmpty() }
            Espresso.pressBack()
            rule.waitUntil(10_000) { rule.onAllNodesWithTag("reader-voice-list-sheet").fetchSemanticsNodes().isEmpty() }
            assertEquals(Lifecycle.State.RESUMED, scenario.state)
            rule.onNodeWithTag("viewer-top-bar").assertExists()
        }
    }
}
