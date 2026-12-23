package com.veritas.reader

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.veritas.reader.ui.*
import com.veritas.reader.ui.screens.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

class MobilePolishUiTest {
    @get:Rule val rule = createComposeRule()

    @Test fun addedTilesKeepBaseAndActionsWithEdgeToEdgeCoverBackground() {
        var dark by mutableStateOf(false)
        var opens = 0
        var details = 0
        val documents = listOf(
            SavedDocument("polish-book", "October — Reading notes", "polish.txt", "DOCX", 1, 1, 3, 10, 200, "Reading notes"),
            SavedDocument("polish-classic", "A Tale of Two Cities", "polish-classic.txt", "Classic Book", 1, 1, 0, 100, 2000, "A classic"))
        rule.setContent {
            CompositionLocalProvider(LocalVeritasPackId provides "material_you", LocalVeritasMotion provides VeritasMotionScheme(true)) {
                MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme(), typography = veritasTypography(VeritasUiFont.CRISP)) {
                    Row(Modifier.width(412.dp).background(MaterialTheme.colorScheme.background).padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        documents.forEachIndexed { index, doc ->
                            DocumentTileCard(doc, false, false, false, { opens++ }, {}, {}, {}, {}, {}, {}, {}, {}, {}, { details++ },
                                modifier = Modifier.weight(1f).testTag("polish-tile-$index"))
                        }
                    }
                }
            }
        }
        // The cover opens the book's details; the rest of the tile opens the book.
        rule.onNodeWithTag("polish-tile-0").performTouchInput { click(androidx.compose.ui.geometry.Offset(centerX, height * .3f)) }
        assertEquals(1 to 0, details to opens)
        rule.onNodeWithTag("polish-tile-0").performTouchInput { click(androidx.compose.ui.geometry.Offset(width * .3f, height * .93f)) }
        assertEquals(1 to 1, details to opens)
        capture("added-joined-light")
        rule.runOnIdle { dark = true }
        capture("added-joined-dark")
    }

    private fun capture(name: String) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        File(context.getExternalFilesDir(null), "mobile-polish/$name.png").apply { parentFile!!.mkdirs() }
            .outputStream().use { rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
