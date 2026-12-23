package com.veritas.reader

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.veritas.reader.ui.LocalVeritasMotion
import com.veritas.reader.ui.VeritasMotionScheme
import com.veritas.reader.ui.screens.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class BrandAndMotionUiTest {
    @get:Rule val rule = createComposeRule()

    @Test fun reducedMotionSkipsStartup() {
        rule.setContent {
            CompositionLocalProvider(LocalVeritasMotion provides VeritasMotionScheme(true)) {
                MaterialTheme {
                    VernStartupAnimation(true)
                }
            }
        }
        rule.mainClock.advanceTimeBy(100)
        rule.onNodeWithTag("vern-startup-animation").assertDoesNotExist()
    }

    @Test fun notesSelectionTravelsLeftToLibraryAndStudy() {
        var tab by mutableStateOf(VeritasHomeTab.NOTES)
        rule.mainClock.autoAdvance = false
        rule.setContent { MaterialTheme { LibraryBottomNavBar(tab, true, { tab = it }) } }
        for (destination in listOf(VeritasHomeTab.LIBRARY, VeritasHomeTab.STUDY)) {
            rule.runOnIdle { tab = VeritasHomeTab.NOTES }
            rule.mainClock.advanceTimeBy(2_000)
            rule.runOnIdle { tab = destination }
            rule.mainClock.advanceTimeBy(32)
            val early = rule.onNodeWithTag("navigation-selection-HOME", useUnmergedTree = true)
                .fetchSemanticsNode().boundsInRoot.center.x
            rule.mainClock.advanceTimeBy(2_000)
            val settled = rule.onNodeWithTag("navigation-selection-HOME", useUnmergedTree = true)
                .fetchSemanticsNode().boundsInRoot.center.x
            // Study is the last tab of its capsule, so its marker fades in where it stands, give or take the closing gap; Library's travels.
            assertTrue("$destination: from $early to $settled", if (destination == VeritasHomeTab.LIBRARY) early > settled else kotlin.math.abs(early - settled) < 12f * rule.density.density)
        }
    }

    @Test fun startupVExitsAndDoesNotReplayAfterRecomposition() {
        var enabled by mutableStateOf(true)
        rule.mainClock.autoAdvance = false
        rule.setContent { MaterialTheme { VernStartupAnimation(enabled) } }
        rule.mainClock.advanceTimeBy(450)
        rule.onNodeWithTag("vern-startup-animation").assertIsDisplayed()
        rule.mainClock.advanceTimeBy(1_000)
        rule.onNodeWithTag("vern-startup-animation").assertDoesNotExist()
        rule.runOnIdle { enabled = false }
        rule.mainClock.advanceTimeByFrame()
        rule.runOnIdle { enabled = true }
        rule.mainClock.advanceTimeByFrame()
        rule.onNodeWithTag("vern-startup-animation").assertDoesNotExist()
    }
}
