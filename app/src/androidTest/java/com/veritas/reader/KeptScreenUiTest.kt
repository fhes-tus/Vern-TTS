package com.veritas.reader

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.veritas.reader.ui.KeptScreen
import com.veritas.reader.ui.kit.DropdownMenu
import com.veritas.reader.ui.kit.ModalBottomSheet
import com.veritas.reader.ui.rememberLoopPhase
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The rules for a screen that stays loaded under another one. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@RunWith(androidx.test.ext.junit.runners.AndroidJUnit4::class)
class KeptScreenUiTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private var covered by mutableStateOf(false)

    @Test fun aCoveredScreenIsNotDrawnReadOutOrRebuilt() {
        var built = 0
        var drawn = 0
        rule.setContent {
            KeptScreen(covered, { covered }) {
                androidx.compose.runtime.remember { built++ }
                Box(Modifier.fillMaxSize().testTag("under").drawBehind { drawn++ }) { Text("Library") }
            }
        }
        rule.onNodeWithText("Library").assertExists()
        rule.runOnIdle { covered = true }
        rule.onNodeWithText("Library").assertDoesNotExist()
        val before = drawn
        rule.mainClock.advanceTimeBy(500)
        rule.runOnIdle { assertEquals(before, drawn); covered = false }
        rule.onNodeWithText("Library").assertExists()
        rule.runOnIdle { assertEquals(1, built) }
    }

    @Test fun windowsCloseWhenTheirScreenIsCoveredAndStayClosed() {
        var sheet by mutableStateOf(true); var alert by mutableStateOf(true)
        var page by mutableStateOf(true); var menu by mutableStateOf(true)
        rule.setContent {
            VeritasTheme {
                KeptScreen(covered, { covered }) {
                    if (sheet) ModalBottomSheet({ sheet = false }) { Text("Sheet") }
                    if (alert) VernAlertDialog({ alert = false }, confirmButton = {}, text = { Text("Alert") })
                    if (page) VernDialog({ page = false }, DialogProperties(usePlatformDefaultWidth = false)) { Text("Page") }
                    Box { DropdownMenu(menu, { menu = false }) { Text("Menu") } }
                }
            }
        }
        rule.waitForIdle()
        rule.runOnIdle { covered = true }
        rule.waitForIdle()
        for (text in listOf("Sheet", "Alert", "Page", "Menu")) rule.onNodeWithText(text).assertDoesNotExist()
        rule.runOnIdle {
            assertFalse("sheet", sheet); assertFalse("alert", alert); assertFalse("page", page); assertFalse("menu", menu)
            covered = false
        }
        for (text in listOf("Sheet", "Alert", "Page", "Menu")) rule.onNodeWithText(text).assertDoesNotExist()
    }

    @Test fun scrollingInsideASheetDoesNotCloseIt() {
        var open by mutableStateOf(true)
        rule.setContent {
            if (open) ModalBottomSheet({ open = false }, sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
                androidx.compose.foundation.lazy.LazyColumn(Modifier.testTag("list")) { items(60) { Text("Row $it", Modifier.padding(16.dp)) } }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag("list").performTouchInput { swipeUp() }
        repeat(4) { rule.onNodeWithTag("list").performTouchInput { swipeDown(durationMillis = 80) }; rule.waitForIdle() }
        rule.onNodeWithText("Row 0").assertIsDisplayed()
        assertTrue(open)
    }

    @Test fun theBookJustReadIsAtTheStartOfTheShelf() {
        var books by mutableStateOf(listOf("b", "c", "d", "e", "f"))
        lateinit var shelf: androidx.compose.foundation.lazy.LazyListState
        rule.setContent {
            shelf = com.veritas.reader.ui.rememberNewestFirstState(books.first())
            androidx.compose.foundation.lazy.LazyRow(state = shelf) {
                items(books.size, key = { books[it] }) { Text(books[it], Modifier.width(300.dp)) }
            }
        }
        rule.runOnIdle { books = listOf("a") + books }
        rule.runOnIdle { assertEquals(0, shelf.firstVisibleItemIndex) }
    }

    @Test fun loopsRestUnderAFullPageAndCarryOnFromThere() {
        var page by mutableStateOf(false)
        lateinit var under: State<Float>; lateinit var over: State<Float>
        rule.mainClock.autoAdvance = false
        // A new dialog is composed on the main looper, not on the test clock.
        fun advance(millis: Long) = repeat(5) { rule.mainClock.advanceTimeBy(millis / 5); rule.waitForIdle() }
        rule.setContent {
            VeritasTheme {
                under = rememberLoopPhase(4000)
                if (page) VernDialog({ page = false }, DialogProperties(usePlatformDefaultWidth = false)) { over = rememberLoopPhase(4000) }
            }
        }
        advance(1000)
        val moving = under.value
        assertTrue("$moving", moving > .1f)
        rule.runOnUiThread { page = true }
        advance(500)
        val resting = under.value
        advance(1000)
        assertEquals(resting, under.value, 0f)
        assertTrue(over.value > .1f)
        rule.runOnUiThread { page = false }
        advance(500)
        assertTrue("${under.value} after $resting", under.value > resting && under.value < resting + .2f)
    }

    @Test fun closingABookReturnsToTheTabItWasOpenedFrom() {
        val context = rule.activity.applicationContext
        val onJvm = android.os.Build.FINGERPRINT == "robolectric"
        check(onJvm || context.packageName.endsWith(".checks"))
        if (onJvm) androidx.work.WorkManager.initialize(context, androidx.work.Configuration.Builder().build())
        val repository = DocumentRepository(context)
        repository.markOnboardingComplete("Check")
        context.getSharedPreferences("veritas_reader_library", 0).edit().putBoolean("battery_unrestricted_never_ask", true).commit()
        val book = repository.createDocument("Harbour road", (1..80).joinToString(" ") { "Sentence $it walks slowly to the harbour." }, "TXT")
        try {
            rule.setContent { VeritasReaderApp(null, false) }
            val model = androidx.lifecycle.ViewModelProvider(rule.activity)[com.veritas.reader.ui.ReaderViewModel::class.java]
            fun libraryTab() = rule.onNodeWithContentDescription("Library")
            fun exists(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
            rule.waitUntil(20_000) { rule.onAllNodesWithContentDescription("Library").fetchSemanticsNodes().isNotEmpty() }
            libraryTab().performClick()
            rule.waitForIdle()
            libraryTab().assertIsSelected()
            repeat(2) {
                rule.runOnIdle { model.openSavedDocument(book) }
                rule.waitUntil(20_000) { exists("reader-top-controls") }
                rule.waitForIdle()
                assertFalse("The covered library is still read out", exists("home_pager"))
                rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
                rule.waitUntil(20_000) { !exists("reader-top-controls") }
                rule.waitForIdle()
                libraryTab().assertIsSelected()
                assertNull(model.uiState.value.activeDocument)
            }
            // One Back from a tab goes Home, as before: the library answers it again.
            rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
            rule.waitForIdle()
            rule.onNodeWithContentDescription("Home").assertIsSelected()
        } finally { repository.deleteDocument(book.id) }
    }
}
